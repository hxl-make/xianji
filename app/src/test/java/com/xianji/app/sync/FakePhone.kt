package com.xianji.app.sync

import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import kotlin.concurrent.thread

/** 测试用的一台「手机」：数据在内存里，用真实的同步协议和别的手机通信。 */
internal class FakePhone(name: String) : SyncStore, SyncHost {
    val memberId = UUID.randomUUID().toString()
    var me = MemberDto(memberId, name, joinedAt = 1_000, updatedAt = 1_000)
    var family: FamilyInfo? = null
    val items = linkedMapOf<String, ItemDto>()
    val members = linkedMapOf<String, MemberDto>()
    val photos = mutableMapOf<String, ByteArray>()
    val messages = linkedMapOf<String, MessageDto>()
    val joinedEvents = mutableListOf<String>()
    val mentionedMe = mutableListOf<String>()
    /** 点赞：(物品 uid, 成员 id) → 那一条；likedMe 记下收到的新赞是谁点的。 */
    val likes = linkedMapOf<Pair<String, String>, LikeDto>()
    val likedMe = mutableListOf<String>()
    /** 摇一摇申请来了怎么回答；记录谁申请过。 */
    var approve: (MemberDto) -> Boolean = { false }
    val knockedBy = mutableListOf<String>()
    val peer = SyncPeer(this, this)

    fun say(text: String, vararg mentions: String) {
        val uid = UUID.randomUUID().toString()
        messages[uid] = MessageDto(uid, me.id, me.name, text, mentions.toList(), System.currentTimeMillis())
    }

    fun createFamily(name: String) {
        family = FamilyInfo(UUID.randomUUID().toString(), name, SyncCrypto.encode(SyncCrypto.randomBytes(32)), memberId)
        members[memberId] = me
    }

    fun addItem(name: String, expiryEpochDay: Long = 20_400, photo: String? = null, bytes: ByteArray? = null) {
        val uid = UUID.randomUUID().toString()
        items[uid] = ItemDto(
            uid, name, "FOOD", "FRIDGE", 1, expiryEpochDay, remindDays = 3, photo = photo,
            addedBy = me.name, createdAt = System.currentTimeMillis(), status = "ACTIVE", updatedAt = System.currentTimeMillis(),
        )
        if (photo != null && bytes != null) photos[photo] = bytes
    }

    /** 换头像：照片放进本机，自己的成员记录记上文件名。 */
    fun setAvatar(name: String, bytes: ByteArray, at: Long = System.currentTimeMillis()) {
        photos[name] = bytes
        me = me.copy(avatar = name, updatedAt = at)
        if (family != null) members[memberId] = me
    }

    /** 点赞或取消（[liked] 为 false）。 */
    fun like(itemUid: String, liked: Boolean = true, at: Long = System.currentTimeMillis()) {
        likes[itemUid to memberId] = LikeDto(itemUid, memberId, me.name, liked, at)
    }

    fun likesOn(itemUid: String) = likes.values.filter { it.itemUid == itemUid && it.liked }.map { it.memberName }.toSet()

    fun member(id: String) = members.getValue(id)

    fun item(name: String) = items.values.first { it.name == name }
    fun liveNames() = items.values.filter { !it.deleted }.map { it.name }.toSet()

    fun update(name: String, at: Long = System.currentTimeMillis(), change: (ItemDto) -> ItemDto) {
        val old = item(name)
        items[old.uid] = change(old).copy(updatedAt = at)
    }

    /** 在本机开一个端口等别人连过来。 */
    fun listen(server: ServerSocket = ServerSocket(0)): InetSocketAddress {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                runBlocking { peer.serve(SocketLink(socket)) }
            }
        }
        return InetSocketAddress("127.0.0.1", server.localPort)
    }

    override suspend fun allItems() = items.values.toList()

    override suspend fun mergeItems(remote: List<ItemDto>): List<String> {
        val want = mutableListOf<String>()
        for (r in remote) {
            if (SyncMerge.remoteWins(items[r.uid], r)) items[r.uid] = r
            val photo = items[r.uid]?.takeUnless { it.deleted }?.photo
            if (photo != null && photo !in photos) want += photo
        }
        return want
    }

    override suspend fun allMembers() = members.values.toList()

    override suspend fun mergeMembers(remote: List<MemberDto>): List<MemberDto> {
        val added = mutableListOf<MemberDto>()
        for (r in remote) {
            val local = members[r.id]
            if (SyncMerge.remoteWins(local, r)) {
                members[r.id] = r
                if (local == null) added += r
            }
        }
        return added
    }

    override suspend fun missingAvatars() = members.values.mapNotNull { it.avatar }.filter { it !in photos }

    override suspend fun allMessages() = messages.values.toList()

    override suspend fun mergeMessages(remote: List<MessageDto>): List<MessageDto> =
        remote.filter { it.uid !in messages }.onEach { messages[it.uid] = it }

    override suspend fun allLikes() = likes.values.toList()

    override suspend fun mergeLikes(remote: List<LikeDto>): List<LikeDto> {
        val added = mutableListOf<LikeDto>()
        for (r in remote) {
            val local = likes[r.itemUid to r.memberId]
            if (!SyncMerge.remoteWins(local, r)) continue
            likes[r.itemUid to r.memberId] = r
            if (r.liked && local?.liked != true) added += r
        }
        return added
    }

    override fun readPhoto(name: String) = photos[name]
    override fun writePhoto(name: String, bytes: ByteArray) {
        photos[name] = bytes
    }

    override suspend fun identity() = Identity(me, family)

    override suspend fun onJoinedFamily(family: FamilyInfo, me: MemberDto) {
        this.family = family
        this.me = me
        members[me.id] = me
    }

    override suspend fun onMembersJoined(family: FamilyInfo, members: List<MemberDto>) {
        joinedEvents += members.map { it.name }
    }

    override suspend fun onNewMessages(family: FamilyInfo, me: MemberDto, messages: List<MessageDto>) {
        mentionedMe += messages.filter { m -> m.mentions.any { it == me.id || it == "*" } }.map { it.text }
    }

    override suspend fun onNewLikes(me: MemberDto, likes: List<LikeDto>) {
        likedMe += likes.map { it.memberName }
    }

    override suspend fun approveJoin(family: FamilyInfo, member: MemberDto): Boolean {
        knockedBy += member.name
        return approve(member)
    }

    override suspend fun onSynced(peer: MemberDto?, peerId: String) = Unit
}

internal fun connect(address: InetSocketAddress): Link = SocketLink(Socket().apply { connect(address, 3_000) })
