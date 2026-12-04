package com.xianji.app.sync

import kotlinx.coroutines.CoroutineStart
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
    /** 成员头像里本机还没有的照片文件名。 */
    suspend fun missingAvatars(): List<String>
    suspend fun allMessages(): List<MessageDto>
    suspend fun messagesForBackup(): List<MessageDto> = allMessages()
    /** 合并家庭群消息，返回这次新收到的消息。 */
    suspend fun mergeMessages(remote: List<MessageDto>): List<MessageDto>
    /** 手动设置的家庭人数；没设置过为空。 */
    suspend fun household(): HouseholdDto? = null
    /** 合并家人发来的家庭人数（旧版本不发，为空）。 */
    suspend fun mergeHousehold(remote: HouseholdDto?) {}
    suspend fun allLikes(): List<LikeDto> = emptyList()
    /** 合并家人点的赞，返回这次新点上的赞（取消的不算）。 */
    suspend fun mergeLikes(remote: List<LikeDto>): List<LikeDto> = emptyList()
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
    /** 收到家人新点的赞（给自己吃完的东西点的要提醒）。 */
    suspend fun onNewLikes(me: MemberDto, likes: List<LikeDto>) {}
    /** 有人摇一摇申请加入，问主人同不同意。 */
    suspend fun approveJoin(family: FamilyInfo, member: MemberDto): Boolean
    suspend fun onSynced(peer: MemberDto?, peerId: String)
}

sealed interface JoinResult {
    data class Joined(val family: FamilyInfo, val peerId: String) : JoinResult
    data object WrongCode : JoinResult
    data object NoInvite : JoinResult
    data object Declined : JoinResult
    /** 两边版本不一样（有一边是 1.3 之前的），邀请码加入用不了，要两边都升级。 */
    data object NeedsUpgrade : JoinResult
    data class Failed(val error: Throwable) : JoinResult
}

/**
 * 家人手机之间的同步协议，不关心底层是 Wi-Fi 还是蓝牙。
 *
 * 加入有两种方式：
 * - 邀请码：主人手机显示 6 位码，双方用它做 SPAKE2（见 [Spake2]），截到数据也没法离线试码；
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
        // 邀请码加入：先占用一次尝试机会，再用当时的邀请码做 SPAKE2；没有邀请或机会用完时用一个随机码，对方必然对不上
        val invited = if (hello.purpose == PURPOSE_JOIN && hello.pake != null) reserveAttempt() else null
        val spake = if (hello.purpose == PURPOSE_JOIN && hello.pake != null) Spake2.Party(invited?.code ?: newCode(), client = false) else null
        val reply = Hello(VERSION, hello.purpose, SyncCrypto.publicKeyText(keys), nonce(), id.me.id, family.id, spake?.share)
        io.write(encodePlain(reply))
        val transcript = transcript(hello, reply)
        val ecdh = SyncCrypto.agree(keys.private, hello.pub)

        when (hello.purpose) {
            PURPOSE_JOIN -> {
                // 1.3 之前的加入方式（邀请码的 HMAC）能被中间人离线试出邀请码，不再接受，让对方升级
                if (spake == null) {
                    Channel(io, joinKey(ecdh, null, transcript)).send(Reject(REJECT_UPGRADE))
                    return@session null
                }
                val k = runCatching { spake.shared(hello.pake!!) }.getOrNull() ?: return@session null
                val channel = Channel(io, joinKey(ecdh, k, transcript))
                // 邀请码不对时双方密钥不同，这里解不开；用明文告诉对方，明文里没有任何和邀请码有关的东西
                val request = runCatching { channel.receive() }.getOrNull() as? JoinRequest
                if (request == null || invited == null || invite !== invited) {
                    failedAttempt(invited)
                    io.write(encodePlain(Reject(if (invited == null) REJECT_NO_INVITE else REJECT_WRONG_CODE)))
                    return@session null
                }
                reportJoined(family, id.me, store.mergeMembers(listOf(request.member)))
                channel.send(Welcome(family))
                serveState(channel, family, id.me, hello.member)
            }
            PURPOSE_KNOCK -> {
                val channel = Channel(io, joinKey(ecdh, null, transcript))
                val request = channel.receive() as? JoinRequest ?: return@session null
                val rejection = askOwner(family, request.member)
                if (rejection != null) {
                    channel.send(Reject(rejection))
                    return@session null
                }
                reportJoined(family, id.me, store.mergeMembers(listOf(request.member)))
                channel.send(Welcome(family))
                serveState(channel, family, id.me, hello.member)
            }
            else -> serveState(Channel(io, SyncCrypto.hkdf(ecdh, SyncCrypto.decode(family.secret), transcript)), family, id.me, hello.member)
        }
    }

    /** 加入或同步后，交换双方的数据（主人这一边）。 */
    private suspend fun serveState(channel: Channel, family: FamilyInfo, me: MemberDto, peerId: String): String? {
        val theirs = channel.receive() as? State ?: return null
        reportJoined(family, me, store.mergeMembers(theirs.members))
        val want = wanted(store.mergeItems(theirs.items))
        reportMessages(family, me, store.mergeMessages(theirs.messages))
        store.mergeHousehold(theirs.household)
        reportLikes(me, store.mergeLikes(theirs.likes))
        channel.send(State(store.allMembers(), store.allItems(), want.take(MAX_PHOTOS), store.allMessages(), store.household(), store.allLikes()))
        val photos = channel.receive() as? Photos ?: return null
        savePhotos(photos.files)
        channel.send(Photos(readPhotos(photos.want)))
        host.onSynced(store.allMembers().firstOrNull { it.id == peerId }, peerId)
        return peerId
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
            val spake = code?.let { Spake2.Party(it, client = true) }
            val hello = Hello(VERSION, purpose, SyncCrypto.publicKeyText(keys), nonce(), id.me.id, pake = spake?.share)
            io.write(encodePlain(hello))
            val reply = decodePlain(io.read(MAX_HELLO)) as? Hello ?: return@session null
            // 对方是 1.3 之前的版本，只认能被离线试码的旧做法：不把邀请码交出去，提示两边都升级
            if (spake != null && reply.pake == null) {
                result = JoinResult.NeedsUpgrade
                return@session null
            }
            val transcript = transcript(hello, reply)
            val k = spake?.shared(reply.pake!!)
            val channel = Channel(io, joinKey(SyncCrypto.agree(keys.private, reply.pub), k, transcript))
            val now = clock()
            val me = id.me.copy(name = myName, joinedAt = now, updatedAt = now)
            channel.send(JoinRequest(member = me))
            // 邀请码不对时主人解不开我们的请求，会用明文回一个拒绝；明文只认拒绝，别的一律不信
            val frame = io.read()
            when (val answer = runCatching { channel.open(frame) }.getOrNull() ?: decodePlain(frame) as? Reject) {
                is Reject -> result = when (answer.reason) {
                    REJECT_WRONG_CODE -> JoinResult.WrongCode
                    REJECT_DECLINED -> JoinResult.Declined
                    REJECT_UPGRADE -> JoinResult.NeedsUpgrade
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

    /**
     * 有人用邀请码来加入：先占用当前邀请码的一次机会，用完 5 次就不再给机会。
     * 在握手开始时就扣，同时开很多个连接一起猜也只能猜 5 次。
     */
    @Synchronized
    private fun reserveAttempt(): Invite? {
        val current = invite ?: return null
        if (current.attempts >= MAX_ATTEMPTS) return null
        current.attempts++
        return current
    }

    /** 猜错了：机会用完就换一个新邀请码，旧码之后即使猜对也不算。 */
    @Synchronized
    private fun failedAttempt(current: Invite?) {
        if (current != null && invite === current && current.attempts >= MAX_ATTEMPTS) startInvite()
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
        channel.send(State(store.allMembers(), store.allItems(), messages = store.allMessages(), household = store.household(), likes = store.allLikes()))
        val theirs = channel.receive() as? State ?: throw IOException("unexpected reply")
        reportJoined(family, me, store.mergeMembers(theirs.members))
        val want = wanted(store.mergeItems(theirs.items))
        reportMessages(family, me, store.mergeMessages(theirs.messages))
        store.mergeHousehold(theirs.household)
        reportLikes(me, store.mergeLikes(theirs.likes))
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

    private suspend fun reportLikes(me: MemberDto, added: List<LikeDto>) {
        val fromOthers = added.filter { it.memberId != me.id }
        if (fromOthers.isNotEmpty()) host.onNewLikes(me, fromOthers)
    }

    /** 要对方补传的照片：头像排在前面（小，而且每个页面都用得到），再是物品照片。 */
    private suspend fun wanted(itemPhotos: List<String>): List<String> = (store.missingAvatars() + itemPhotos).distinct()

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
            val watchdog = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    delay(SESSION_TIMEOUT_MS)
                } finally {
                    // 退到后台会取消会话，也要关闭连接来唤醒正在阻塞的蓝牙/TCP 读。
                    runCatching { link.close() }
                }
            }
            try {
                block(FrameIO(link))
            } catch (e: Exception) {
                null
            } finally {
                watchdog.cancel()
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
        fun receive(): Msg = open(io.read())
        fun open(frame: ByteArray): Msg = SyncJson.decodeFromString(Msg.serializer(), String(SyncCrypto.open(key, frame)))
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
        private const val REJECT_UPGRADE = "upgrade"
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

        /**
         * 双方的公钥和随机数都参与派生密钥，任何一方被篡改都会导致解密失败。
         * SPAKE2 的点只在邀请码加入时有，同步时的内容和旧版本完全一样。
         */
        internal fun transcript(client: Hello, server: Hello): ByteArray =
            (listOf("xianji/$VERSION", client.purpose, client.pub, server.pub, client.nonce, server.nonce, client.member, server.member) +
                listOfNotNull(client.pake?.let { "pakeA:$it" }, server.pake?.let { "pakeB:$it" }))
                .joinToString("|").toByteArray()

        /** 加入时的会话密钥：ECDH 再加上 SPAKE2 的共享值（摇一摇加入没有邀请码，只用 ECDH，和旧版本一样）。 */
        internal fun joinKey(ecdh: ByteArray, spake: ByteArray?, transcript: ByteArray): ByteArray =
            SyncCrypto.hkdf(if (spake == null) ecdh else ecdh + spake, JOIN_SALT, transcript)
    }
}
