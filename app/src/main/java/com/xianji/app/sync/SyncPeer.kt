package com.xianji.app.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom

/** 一条双向连接：Wi-Fi 下是 TCP，蓝牙下是 RFCOMM。 */
interface Link : Closeable {
    val input: InputStream
    val output: OutputStream
}

/** 本机的数据。合并规则在 [SyncMerge]。 */
interface SyncStore {
    suspend fun allItems(): List<ItemDto>
    /** 合并家人发来的物品，返回本机还缺的照片文件名。 */
    suspend fun mergeItems(remote: List<ItemDto>): List<String>
    suspend fun allMembers(): List<MemberDto>
    /** 合并成员，返回这次新出现的成员。 */
    suspend fun mergeMembers(remote: List<MemberDto>): List<MemberDto>
    suspend fun allMessages(): List<MessageDto>
    /** 合并家庭群消息，返回这次新收到的消息。 */
    suspend fun mergeMessages(remote: List<MessageDto>): List<MessageDto>
    fun readPhoto(name: String): ByteArray?
    fun writePhoto(name: String, bytes: ByteArray)
}

data class Identity(val me: MemberDto, val family: FamilyInfo?)

/** 同步过程中需要应用层处理的事。 */
interface SyncHost {
    suspend fun identity(): Identity
    /** 加入家庭成功，保存家庭信息和自己的成员记录。 */
    suspend fun onJoinedFamily(family: FamilyInfo, me: MemberDto)
    /** 有新成员加入（本机加入之后才加入的人），要提示用户。 */
    suspend fun onMembersJoined(family: FamilyInfo, members: List<MemberDto>)
    /** 收到家人发的新消息（被 @ 时要提醒）。 */
    suspend fun onNewMessages(family: FamilyInfo, me: MemberDto, messages: List<MessageDto>)
    /** 有人摇一摇申请加入，问主人同不同意。 */
    suspend fun approveJoin(family: FamilyInfo, member: MemberDto): Boolean
    suspend fun onSynced(peer: MemberDto?, peerId: String)
}

sealed interface JoinResult {
    data class Joined(val family: FamilyInfo, val peerId: String) : JoinResult
    data object WrongCode : JoinResult
    data object NoInvite : JoinResult
    data object Declined : JoinResult
    data class Failed(val error: Throwable) : JoinResult
}

/**
 * 家人手机之间的同步协议，不关心底层是 Wi-Fi 还是蓝牙。
 *
 * 加入有两种方式：
 * - 邀请码：主人手机显示 6 位码，新成员用它证明自己；
 * - 摇一摇（只在局域网）：主人打开摇一摇后，新成员摇手机发出申请，主人点同意才能加入。
 * 加入后主人把家庭密钥发过去。之后同步时双方都用家庭密钥派生会话密钥，
 * 不知道密钥的设备连第一条消息都解不开。双方交换成员、物品和家庭群消息，
 * 每件物品以最后修改的为准，再补传缺的照片。
 */
class SyncPeer(
    private val store: SyncStore,
    private val host: SyncHost,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Invite(val code: String, var attempts: Int = 0)

    @Volatile private var invite: Invite? = null
    private val _inviteCode = MutableStateFlow<String?>(null)
    val inviteCode: StateFlow<String?> = _inviteCode.asStateFlow()

    private val _shakeOpen = MutableStateFlow(false)
    val shakeOpen: StateFlow<Boolean> = _shakeOpen.asStateFlow()

    /** 同一时间只处理一个摇一摇申请，避免主人手机上同时弹出好几个。 */
    private val approving = Mutex()

    /** 打开邀请页时调用；同一个邀请码输错 5 次就换一个。 */
    fun startInvite(code: String = newCode()): String {
        invite = Invite(code)
        _inviteCode.value = code
        return code
    }

    fun stopInvite() {
        invite = null
        _inviteCode.value = null
    }

    fun setShakeOpen(open: Boolean) {
        _shakeOpen.value = open
    }

    /** 处理别人连过来的请求，成功返回对方成员 id。 */
    suspend fun serve(link: Link): String? = session(link) { io ->
        val hello = decodePlain(io.read(MAX_HELLO)) as? Hello ?: return@session null
        if (hello.v != VERSION) return@session null
        val id = host.identity()
        val family = id.family ?: return@session null
        when (hello.purpose) {
            PURPOSE_SYNC -> if (hello.family != family.id) return@session null
            PURPOSE_JOIN, PURPOSE_KNOCK -> Unit
            else -> return@session null
        }
        val keys = SyncCrypto.newKeyPair()
        val reply = Hello(VERSION, hello.purpose, SyncCrypto.publicKeyText(keys), nonce(), id.me.id, family.id)
        io.write(encodePlain(reply))
        val transcript = transcript(hello, reply)
        val salt = if (hello.purpose == PURPOSE_SYNC) SyncCrypto.decode(family.secret) else JOIN_SALT
        val channel = Channel(io, SyncCrypto.hkdf(SyncCrypto.agree(keys.private, hello.pub), salt, transcript))

        if (hello.purpose != PURPOSE_SYNC) {
            val request = channel.receive() as? JoinRequest ?: return@session null
            val rejection = if (hello.purpose == PURPOSE_JOIN) checkCode(request, transcript) else askOwner(family, request.member)
            if (rejection != null) {
                channel.send(Reject(rejection))
                return@session null
            }
            reportJoined(family, id.me, store.mergeMembers(listOf(request.member)))
            channel.send(Welcome(family))
        }

        val theirs = channel.receive() as? State ?: return@session null
        reportJoined(family, id.me, store.mergeMembers(theirs.members))
        val want = store.mergeItems(theirs.items)
        reportMessages(family, id.me, store.mergeMessages(theirs.messages))
        channel.send(State(store.allMembers(), store.allItems(), want.take(MAX_PHOTOS), store.allMessages()))
        val photos = channel.receive() as? Photos ?: return@session null
        savePhotos(photos.files)
        channel.send(Photos(readPhotos(photos.want)))
        host.onSynced(store.allMembers().firstOrNull { it.id == hello.member }, hello.member)
        hello.member
    }

    /** 主动和家人同步，成功返回对方成员 id。 */
    suspend fun sync(open: () -> Link): String? {
        val id = host.identity()
        val family = id.family ?: return null
        return runCatching { open() }.getOrNull()?.let { link ->
            session(link) { io ->
                val keys = SyncCrypto.newKeyPair()
                val hello = Hello(VERSION, PURPOSE_SYNC, SyncCrypto.publicKeyText(keys), nonce(), id.me.id, family.id)
                io.write(encodePlain(hello))
                val reply = decodePlain(io.read(MAX_HELLO)) as? Hello ?: return@session null
                if (reply.family != family.id || reply.member == id.me.id) return@session null
                val key = SyncCrypto.hkdf(SyncCrypto.agree(keys.private, reply.pub), SyncCrypto.decode(family.secret), transcript(hello, reply))
                exchangeAsClient(Channel(io, key), id.me, family)
                host.onSynced(store.allMembers().firstOrNull { it.id == reply.member }, reply.member)
                reply.member
            }
        }
    }

    /** 用邀请码加入对方的家庭。本机已有的物品会一起共享给家人。 */
    suspend fun join(open: () -> Link, code: String, myName: String): JoinResult = requestJoin(open, PURPOSE_JOIN, code, myName)

    /** 摇一摇加入：不用邀请码，等主人在手机上点同意。 */
    suspend fun knock(open: () -> Link, myName: String): JoinResult = requestJoin(open, PURPOSE_KNOCK, null, myName)

    private suspend fun requestJoin(open: () -> Link, purpose: String, code: String?, myName: String): JoinResult {
        val link = try {
            withContext(Dispatchers.IO) { open() }
        } catch (e: Exception) {
            return JoinResult.Failed(e)
        }
        var result: JoinResult = JoinResult.Failed(IOException("连接中断"))
        session(link) { io ->
            val id = host.identity()
            val keys = SyncCrypto.newKeyPair()
            val hello = Hello(VERSION, purpose, SyncCrypto.publicKeyText(keys), nonce(), id.me.id)
            io.write(encodePlain(hello))
            val reply = decodePlain(io.read(MAX_HELLO)) as? Hello ?: return@session null
            val transcript = transcript(hello, reply)
            val channel = Channel(io, SyncCrypto.hkdf(SyncCrypto.agree(keys.private, reply.pub), JOIN_SALT, transcript))
            val now = clock()
            val me = MemberDto(id.me.id, myName, joinedAt = now, updatedAt = now)
            channel.send(JoinRequest(code?.let { proof(it, transcript) } ?: "", me))
            when (val answer = channel.receive()) {
                is Reject -> result = when (answer.reason) {
                    REJECT_WRONG_CODE -> JoinResult.WrongCode
                    REJECT_DECLINED -> JoinResult.Declined
                    else -> JoinResult.NoInvite
                }
                is Welcome -> {
                    host.onJoinedFamily(answer.family, me)
                    result = JoinResult.Joined(answer.family, reply.member)
                    exchangeAsClient(channel, me, answer.family)
                    host.onSynced(store.allMembers().firstOrNull { it.id == reply.member }, reply.member)
                }
                else -> Unit
            }
            reply.member
        }
        return result
    }

    private fun checkCode(request: JoinRequest, transcript: ByteArray): String? {
        val current = invite ?: return REJECT_NO_INVITE
        if (SyncCrypto.sameText(request.proof, proof(current.code, transcript))) return null
        current.attempts++
        if (current.attempts >= MAX_ATTEMPTS) startInvite()
        return REJECT_WRONG_CODE
    }

    private suspend fun askOwner(family: FamilyInfo, member: MemberDto): String? {
        if (!_shakeOpen.value) return REJECT_NO_INVITE
        if (!approving.tryLock()) return REJECT_NO_INVITE
        return try {
            if (host.approveJoin(family, member)) null else REJECT_DECLINED
        } finally {
            approving.unlock()
        }
    }

    private suspend fun exchangeAsClient(channel: Channel, me: MemberDto, family: FamilyInfo) {
        channel.send(State(store.allMembers(), store.allItems(), messages = store.allMessages()))
        val theirs = channel.receive() as? State ?: throw IOException("unexpected reply")
        reportJoined(family, me, store.mergeMembers(theirs.members))
        val want = store.mergeItems(theirs.items)
        reportMessages(family, me, store.mergeMessages(theirs.messages))
        channel.send(Photos(readPhotos(theirs.want), want.take(MAX_PHOTOS)))
        val photos = channel.receive() as? Photos ?: throw IOException("unexpected reply")
        savePhotos(photos.files)
    }

    private suspend fun reportJoined(family: FamilyInfo, me: MemberDto, added: List<MemberDto>) {
        val joinedAfterMe = added.filter { it.id != me.id && it.joinedAt > me.joinedAt }
        if (joinedAfterMe.isNotEmpty()) host.onMembersJoined(family, joinedAfterMe)
    }

    private suspend fun reportMessages(family: FamilyInfo, me: MemberDto, added: List<MessageDto>) {
        val fromOthers = added.filter { it.authorId != me.id }
        if (fromOthers.isNotEmpty()) host.onNewMessages(family, me, fromOthers)
    }

    private fun readPhotos(names: List<String>): Map<String, String> = names.take(MAX_PHOTOS)
        .mapNotNull { name -> SyncMerge.safePhotoName(name)?.let { safe -> store.readPhoto(safe)?.let { safe to SyncCrypto.encode(it) } } }
        .toMap()

    private fun savePhotos(files: Map<String, String>) {
        files.forEach { (name, data) ->
            SyncMerge.safePhotoName(name)?.let { safe -> runCatching { store.writePhoto(safe, SyncCrypto.decode(data)) } }
        }
    }

    /** 统一处理超时和关闭：蓝牙读写没有超时，到时间直接关掉连接。 */
    private suspend fun <T> session(link: Link, block: suspend (FrameIO) -> T?): T? = withContext(Dispatchers.IO) {
        coroutineScope {
            val watchdog = launch {
                delay(SESSION_TIMEOUT_MS)
                runCatching { link.close() }
            }
            try {
                block(FrameIO(link))
            } catch (e: Exception) {
                null
            } finally {
                watchdog.cancel()
                runCatching { link.close() }
            }
        }
    }

    private class FrameIO(link: Link) {
        private val input = DataInputStream(BufferedInputStream(link.input))
        private val output = DataOutputStream(BufferedOutputStream(link.output))

        fun write(bytes: ByteArray) {
            output.writeInt(bytes.size)
            output.write(bytes)
            output.flush()
        }

        fun read(max: Int = MAX_FRAME): ByteArray {
            val size = input.readInt()
            if (size < 0 || size > max) throw IOException("frame size $size")
            return ByteArray(size).also(input::readFully)
        }
    }

    private class Channel(private val io: FrameIO, private val key: ByteArray) {
        fun send(msg: Msg) = io.write(SyncCrypto.seal(key, SyncJson.encodeToString(Msg.serializer(), msg).toByteArray()))
        fun receive(): Msg = SyncJson.decodeFromString(Msg.serializer(), String(SyncCrypto.open(key, io.read())))
    }

    companion object {
        const val VERSION = 1
        /** 主人有这么久来点「同意」。 */
        const val APPROVAL_TIMEOUT_MS = 60_000L
        private const val PURPOSE_SYNC = "sync"
        private const val PURPOSE_JOIN = "join"
        private const val PURPOSE_KNOCK = "knock"
        private const val REJECT_WRONG_CODE = "wrong_code"
        private const val REJECT_NO_INVITE = "no_invite"
        private const val REJECT_DECLINED = "declined"
        private const val MAX_ATTEMPTS = 5
        private const val MAX_PHOTOS = 30
        private const val MAX_HELLO = 4 * 1024
        private const val MAX_FRAME = 48 * 1024 * 1024
        private const val SESSION_TIMEOUT_MS = 90_000L
        private val JOIN_SALT = "xianji-join".toByteArray()

        private fun newCode(): String = (SecureRandom().nextInt(900_000) + 100_000).toString()
        private fun nonce(): String = SyncCrypto.encode(SyncCrypto.randomBytes(16))

        private fun encodePlain(msg: Msg): ByteArray = SyncJson.encodeToString(Msg.serializer(), msg).toByteArray()
        private fun decodePlain(bytes: ByteArray): Msg? = runCatching { SyncJson.decodeFromString(Msg.serializer(), String(bytes)) }.getOrNull()

        /** 双方的公钥和随机数都参与派生密钥，任何一方被篡改都会导致解密失败。 */
        private fun transcript(client: Hello, server: Hello): ByteArray =
            listOf("xianji/$VERSION", client.purpose, client.pub, server.pub, client.nonce, server.nonce, client.member, server.member)
                .joinToString("|").toByteArray()

        private fun proof(code: String, transcript: ByteArray): String =
            SyncCrypto.encode(SyncCrypto.hmac(code.toByteArray(), "join|".toByteArray() + transcript))
    }
}
