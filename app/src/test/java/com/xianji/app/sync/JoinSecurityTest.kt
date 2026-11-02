package com.xianji.app.sync

import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.DataOutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import kotlin.concurrent.thread

/**
 * 邀请码加入的安全性（验收报告 F-03）：
 * 旧做法发的是邀请码的 HMAC，中间人截到后 1 秒就能试完 100 万个码；换成 SPAKE2 后截到的数据没法离线试码，
 * 每连一次只能猜一个，同时开很多连接也只有 5 次机会。
 */
class JoinSecurityTest {
    private val sockets = mutableListOf<java.io.Closeable>()

    @After fun tearDown() = sockets.forEach { runCatching { it.close() } }

    private fun FakePhone.open(): InetSocketAddress = listen(ServerSocket(0).also { sockets += it })

    /** 和 SyncPeer 一样的分帧：4 字节长度 + 内容。 */
    private class RawFrames(socket: Socket) {
        private val input = DataInputStream(socket.getInputStream())
        private val output = DataOutputStream(socket.getOutputStream())
        fun write(bytes: ByteArray) = output.run { writeInt(bytes.size); write(bytes); flush() }
        fun read(): ByteArray = ByteArray(input.readInt()).also(input::readFully)
        fun writeMsg(msg: Msg) = write(SyncJson.encodeToString(Msg.serializer(), msg).toByteArray())
        fun readMsg(): Msg = SyncJson.decodeFromString(Msg.serializer(), String(read()))
    }

    // ---- SPAKE2 的点运算 ----

    @Test fun scalarMultiplicationMatchesJavaEc() {
        // 用 Java 自带的 P-256 生成密钥对，比较「私钥 × G」和它算出的公钥
        repeat(5) {
            val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
            val s = (pair.private as ECPrivateKey).s
            val w = (pair.public as ECPublicKey).w
            assertEquals(Spake2.Point(w.affineX, w.affineY), Spake2.mul(Spake2.G, s))
        }
        assertEquals(null, Spake2.mul(Spake2.G, Spake2.ORDER))
    }

    @Test fun fixedPointsAreOnTheCurveAndDistinct() {
        assertTrue(Spake2.onCurve(Spake2.M))
        assertTrue(Spake2.onCurve(Spake2.N))
        assertNotEquals(Spake2.M, Spake2.N)
        assertNotEquals(Spake2.G, Spake2.M)
    }

    @Test fun sameCodeAgreesWrongCodeDoesNot() {
        val a = Spake2.Party("246810", client = true)
        val b = Spake2.Party("246810", client = false)
        assertTrue(a.shared(b.share).contentEquals(b.shared(a.share)))
        val c = Spake2.Party("246811", client = false)
        assertFalse(a.shared(c.share).contentEquals(c.shared(a.share)))
    }

    @Test fun pointsOffTheCurveAreRejected() {
        val bad = SyncCrypto.encode(byteArrayOf(4) + ByteArray(31) + byteArrayOf(1) + ByteArray(31) + byteArrayOf(2))
        assertTrue(runCatching { Spake2.Party("246810", client = true).shared(bad) }.isFailure)
    }

    // ---- 协议 ----

    /**
     * 中间人冒充主人，截下加入方发出的请求，然后离线把候选邀请码都试一遍：猜错的那一次，
     * 连真正的邀请码也解不开；只有在线时恰好猜中才行。
     */
    @Test fun interceptorCannotTestCodesOffline() {
        fun intercept(guess: String, candidates: List<String>): List<String> {
            val server = ServerSocket(0).also { sockets += it }
            val kid = FakePhone("小雨")
            val joining = thread(isDaemon = true) {
                runBlocking { kid.peer.join({ connect(InetSocketAddress("127.0.0.1", server.localPort)) }, "246810", "小雨") }
            }
            val socket = server.accept().also { sockets += it }
            val io = RawFrames(socket)
            val hello = io.readMsg() as Hello
            assertTrue("加入方要发 SPAKE2 点", hello.pake != null)

            // 冒充主人：自己的 ECDH 密钥 + 按猜的码做 SPAKE2
            val keys = SyncCrypto.newKeyPair()
            val y = BigInteger("123456789abcdef", 16)
            val share = Spake2.add(Spake2.mul(Spake2.G, y), Spake2.mul(Spake2.N, Spake2.passwordScalar(guess)))!!
            val reply = Hello(SyncPeer.VERSION, hello.purpose, SyncCrypto.publicKeyText(keys), "n", "attacker", "fam", Spake2.encode(share))
            io.writeMsg(reply)
            val request = io.read()
            val ecdh = SyncCrypto.agree(keys.private, hello.pub)
            val transcript = SyncPeer.transcript(hello, reply)

            // 离线试码：对每个候选码算出共享值，看能不能解开截下的请求
            val x = Spake2.decode(hello.pake!!)
            val opened = candidates.filter { c ->
                val k = Spake2.mul(Spake2.add(x, Spake2.negate(Spake2.mul(Spake2.M, Spake2.passwordScalar(c))))!!, y)!!
                runCatching { SyncCrypto.open(SyncPeer.joinKey(ecdh, Spake2.bytes32(k.x), transcript), request) }.isSuccess
            }
            socket.close()
            joining.join(5_000)
            return opened
        }

        val candidates = listOf("000000", "111111", "123456", "246810", "999999")
        assertEquals("猜错时离线试不出任何码", emptyList<String>(), intercept(guess = "111111", candidates))
        assertEquals("只有在线猜中才行", listOf("246810"), intercept(guess = "246810", candidates))
    }

    /** 和 App 里的 FamilySync 一样，每个连接单独处理（FakePhone.listen 是一个接一个处理的）。 */
    private fun FakePhone.openConcurrently(): InetSocketAddress {
        val server = ServerSocket(0).also { sockets += it }
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runBlocking { peer.serve(SocketLink(socket)) } }
            }
        }
        return InetSocketAddress("127.0.0.1", server.localPort)
    }

    @Test fun parallelGuessesShareTheFiveAttempts() = runBlocking {
        val mom = FakePhone("妈妈").apply { createFamily("我们家") }
        val address = mom.openConcurrently()
        mom.peer.startInvite("246810")
        // 同时开 5 个加入连接，只发握手不往下走，把 5 次机会占满
        val held = (1..5).map {
            val socket = Socket().apply { connect(address, 3_000) }.also { sockets += it }
            val io = RawFrames(socket)
            val party = Spake2.Party("00000$it", client = true)
            val keys = SyncCrypto.newKeyPair()
            io.writeMsg(Hello(SyncPeer.VERSION, "join", SyncCrypto.publicKeyText(keys), "n$it", "guess$it", pake = party.share))
            io.readMsg() as Hello
            socket
        }
        // 机会占满后，拿着正确的码也进不来
        assertEquals(JoinResult.NoInvite, FakePhone("小雨").peer.join({ connect(address) }, "246810", "小雨"))
        // 那 5 个连接断开后算猜错，邀请码换新的
        held.forEach { it.close() }
        val changed = async { repeat(50) { if (mom.peer.inviteCode.value != "246810") return@async true; kotlinx.coroutines.delay(100) }; false }
        assertTrue(changed.await())
    }

    @Test fun oldStyleJoinIsRefusedWithUpgrade() {
        // 1.3 之前的加入方：握手里没有 SPAKE2 点，接着发邀请码的 HMAC
        val mom = FakePhone("妈妈").apply { createFamily("我们家") }
        val address = mom.open()
        mom.peer.startInvite("246810")
        val socket = Socket().apply { connect(address, 3_000) }.also { sockets += it }
        val io = RawFrames(socket)
        val keys = SyncCrypto.newKeyPair()
        val hello = Hello(SyncPeer.VERSION, "join", SyncCrypto.publicKeyText(keys), "n", "old")
        io.writeMsg(hello)
        val reply = io.readMsg() as Hello
        assertEquals(null, reply.pake)
        val key = SyncPeer.joinKey(SyncCrypto.agree(keys.private, reply.pub), null, SyncPeer.transcript(hello, reply))
        val answer = SyncJson.decodeFromString(Msg.serializer(), String(SyncCrypto.open(key, io.read())))
        assertEquals(Reject("upgrade"), answer)
        assertTrue(mom.joinedEvents.isEmpty())
    }

    @Test fun newPhoneWillNotHandTheCodeToAnOldOne() {
        // 对方是旧版本（回的握手里没有 SPAKE2 点）：不发加入请求，提示两边升级
        val server = ServerSocket(0).also { sockets += it }
        var result: JoinResult? = null
        val joining = thread(isDaemon = true) {
            result = runBlocking { FakePhone("小雨").peer.join({ connect(InetSocketAddress("127.0.0.1", server.localPort)) }, "246810", "小雨") }
        }
        val socket = server.accept().also { sockets += it }
        val io = RawFrames(socket)
        val hello = io.readMsg() as Hello
        io.writeMsg(Hello(SyncPeer.VERSION, hello.purpose, SyncCrypto.publicKeyText(SyncCrypto.newKeyPair()), "n", "old", "fam"))
        joining.join(5_000)
        assertEquals(JoinResult.NeedsUpgrade, result)
        assertTrue("不应再发出任何东西", runCatching { io.read() }.isFailure)
    }
}
