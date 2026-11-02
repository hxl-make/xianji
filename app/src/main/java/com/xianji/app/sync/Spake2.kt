package com.xianji.app.sync

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * 邀请码加入用的 SPAKE2（RFC 9382 的做法，P-256 曲线）。
 *
 * 双方各自把邀请码混进自己发出的点里，交换后算出同一个共享值；邀请码不同就算不出同一个值。
 * 和「用邀请码算一个 HMAC 发过去」不同，中间人截到的数据没法拿去离线试 100 万个邀请码，
 * 每连一次只能猜一个，猜错 5 次主人那边就换码。
 *
 * M、N 由固定的文字哈希到曲线上（逐个加一直到落在曲线上），没有人知道它们和 G 的离散对数关系。
 * 点运算用 BigInteger 自己算：Android 公开的加密接口没有点加法；标量乘法用 Montgomery 阶梯，
 * 每一位都做一次加法和一次倍点，耗时不随邀请码变化。
 */
internal object Spake2 {
    private val P = BigInteger("ffffffff00000001000000000000000000000000ffffffffffffffffffffffff", 16)
    private val A = P - BigInteger.valueOf(3)
    private val B = BigInteger("5ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b", 16)
    val ORDER = BigInteger("ffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632551", 16)
    val G = Point(
        BigInteger("6b17d1f2e12c4247f8bce6e563a440f277037d812deb33a0f4a13945d898c296", 16),
        BigInteger("4fe342e2fe1a7f9b8ee7eb4a7c0f9e162bce33576b315ececbb6406837bf51f5", 16),
    )
    val M: Point by lazy { hashToPoint("xianji/spake2/M") }
    val N: Point by lazy { hashToPoint("xianji/spake2/N") }

    private val random = SecureRandom()
    private val TWO = BigInteger.valueOf(2)
    private val THREE = BigInteger.valueOf(3)

    /** 曲线上的点；无穷远点用 null 表示。 */
    data class Point(val x: BigInteger, val y: BigInteger)

    /** 一次加入里的一方：[client] 为加入方（用 M），否则为主人（用 N）。 */
    class Party(code: String, private val client: Boolean) {
        private val w = passwordScalar(code)
        private val secret = BigInteger(ORDER.bitLength() + 64, random).mod(ORDER - BigInteger.ONE) + BigInteger.ONE
        private val own = if (client) M else N
        private val theirs = if (client) N else M

        /** 发给对方的点：secret·G + w·(M 或 N)。 */
        val share: String = encode(add(mul(G, secret), mul(own, w)) ?: error("infinity"))

        /** 用对方的点算出共享值（32 字节）；对方的点不合法时抛异常。 */
        fun shared(peerShare: String): ByteArray {
            val peer = decode(peerShare)
            val k = mul(add(peer, negate(mul(theirs, w))) ?: error("infinity"), secret) ?: error("infinity")
            return bytes32(k.x)
        }
    }

    /** 邀请码 → 标量。邀请码只有 100 万种，所以这一步不需要很慢：攻击者只能在线一次猜一个。 */
    fun passwordScalar(code: String): BigInteger =
        BigInteger(1, sha256("xianji/spake2/w|$code".toByteArray())).mod(ORDER)

    fun encode(p: Point): String = SyncCrypto.encode(byteArrayOf(4) + bytes32(p.x) + bytes32(p.y))

    fun decode(text: String): Point {
        val bytes = SyncCrypto.decode(text)
        require(bytes.size == 65 && bytes[0] == 4.toByte()) { "bad point" }
        val p = Point(BigInteger(1, bytes.copyOfRange(1, 33)), BigInteger(1, bytes.copyOfRange(33, 65)))
        require(onCurve(p)) { "point not on curve" }
        return p
    }

    fun onCurve(p: Point): Boolean =
        p.x < P && p.y < P && p.y.modPow(TWO, P) == (p.x.modPow(THREE, P) + A * p.x + B).mod(P)

    fun add(p: Point?, q: Point?): Point? {
        if (p == null) return q
        if (q == null) return p
        if (p.x == q.x) return if ((p.y + q.y).mod(P) == BigInteger.ZERO) null else double(p)
        val l = (q.y - p.y) * (q.x - p.x).modInverse(P) % P
        val x = (l * l - p.x - q.x).mod(P)
        return Point(x, (l * (p.x - x) - p.y).mod(P))
    }

    private fun double(p: Point): Point? {
        if (p.y.signum() == 0) return null
        val l = (THREE * p.x * p.x + A) * (TWO * p.y).modInverse(P) % P
        val x = (l * l - TWO * p.x).mod(P)
        return Point(x, (l * (p.x - x) - p.y).mod(P))
    }

    fun negate(p: Point?): Point? = p?.let { Point(it.x, (P - it.y).mod(P)) }

    /** Montgomery 阶梯：每一位都做一次加法和一次倍点。 */
    fun mul(p: Point, k: BigInteger): Point? {
        var r0: Point? = null
        var r1: Point? = p
        for (i in ORDER.bitLength() - 1 downTo 0) {
            if (k.testBit(i)) {
                r0 = add(r0, r1)
                r1 = add(r1, r1)
            } else {
                r1 = add(r0, r1)
                r0 = add(r0, r0)
            }
        }
        return r0
    }

    /** 把文字哈希成 x 坐标，不在曲线上就加一再试；P-256 的余因子是 1，曲线上的点都可用。 */
    private fun hashToPoint(label: String): Point {
        var counter = 0
        while (true) {
            val x = BigInteger(1, sha256("$label|$counter".toByteArray())).mod(P)
            val rhs = (x.modPow(THREE, P) + A * x + B).mod(P)
            val y = rhs.modPow((P + BigInteger.ONE).shiftRight(2), P)
            if (y.modPow(TWO, P) == rhs) return Point(x, if (y.testBit(0)) P - y else y)
            counter++
        }
    }

    fun bytes32(n: BigInteger): ByteArray {
        val raw = n.toByteArray().let { if (it.size > 32) it.copyOfRange(it.size - 32, it.size) else it }
        return ByteArray(32 - raw.size) + raw
    }

    private fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)
}
