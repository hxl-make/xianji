package com.xianji.app.sync

import android.content.Context
import com.xianji.app.R
import com.xianji.app.data.AppDatabase
import com.xianji.app.data.ChatMessage
import com.xianji.app.data.FamilyRepository
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.Member
import com.xianji.app.data.PhotoStore
import com.xianji.app.data.ReminderKind
import com.xianji.app.data.ReminderLog
import com.xianji.app.data.SyncClock
import com.xianji.app.localized
import com.xianji.app.reminder.Notifier
import com.xianji.app.reminder.ReminderContent
import com.xianji.app.reminder.ReminderTexts
import com.xianji.app.reminder.encode
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/** 摇一摇加入时，等主人确认的一个申请。 */
class PendingJoin(val member: MemberDto, val familyName: String) {
    internal val answer = CompletableDeferred<Boolean>()
    fun approve() = answer.complete(true)
    fun decline() = answer.complete(false)
}

/**
 * 创建 / 退出家庭、改称呼和头像，以及同步时需要应用层做的事
 * （保存身份、提示新成员和 @ 消息、确认摇一摇申请）。
 */
class FamilyManager(
    private val context: Context,
    private val db: AppDatabase,
    private val family: FamilyRepository,
    private val photos: PhotoStore,
    private val clock: SyncClock,
) : SyncHost {
    private val members = db.memberDao()
    private val items = db.itemDao()
    private val logs = db.reminderDao()
    private val chat = db.chatDao()

    private val _pendingJoin = MutableStateFlow<PendingJoin?>(null)
    /** 界面上弹「XX 想加入，同意吗？」用。 */
    val pendingJoin: StateFlow<PendingJoin?> = _pendingJoin.asStateFlow()

    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** 自己的称呼或头像变了，要同步给家人。 */
    val localChanges: Flow<Unit> = changes

    override suspend fun identity(): Identity {
        val p = family.current()
        val me = members.get(p.myId)?.toDto() ?: MemberDto(p.myId, p.displayName, p.myJoinedAt, p.myJoinedAt, p.myAvatar)
        return Identity(me, p.family)
    }

    suspend fun create(name: String, myName: String) {
        val p = family.current()
        val now = System.currentTimeMillis()
        val info = FamilyInfo(UUID.randomUUID().toString(), name, SyncCrypto.encode(SyncCrypto.randomBytes(32)), p.myId)
        family.setFamily(info, myName, now)
        members.upsert(Member(p.myId, myName, now, now, p.myAvatar))
        renameMyItems(p.myName, myName, clock.next())
    }

    /** 改自己的称呼。已加入家庭时更新自己的成员记录，下次同步告诉家人。 */
    suspend fun rename(name: String) {
        val p = family.current()
        if (name.isBlank() || name == p.myName) return
        val now = clock.next()
        family.setMyName(name)
        members.get(p.myId)?.let { members.upsert(it.copy(name = name, updatedAt = now)) }
        renameMyItems(p.myName, name, now)
        changes.tryEmit(Unit)
    }

    /** 换头像（[avatar] 是 PhotoStore 里的文件名，为空表示用回默认头像），旧照片删掉。 */
    suspend fun setAvatar(avatar: String?) {
        val p = family.current()
        if (avatar == p.myAvatar) return
        family.setMyAvatar(avatar)
        members.get(p.myId)?.let { members.upsert(it.copy(avatar = avatar, updatedAt = clock.next())) }
        p.myAvatar?.let { photos.delete(photos.fileFor(it).path) }
        changes.tryEmit(Unit)
    }

    /** 月度汇报按几个人算（0 = 按已加入的成员数），同步给全家。 */
    suspend fun setHousehold(size: Int) {
        family.setHousehold(size, clock.next())
        changes.tryEmit(Unit)
    }

    /** 物品上记的是称呼：单机时期的「我」和之前的旧称呼都换成新称呼。 */
    private suspend fun renameMyItems(old: String, new: String, now: Long) {
        items.renameAdder(new, now)
        if (old.isNotBlank() && old != new) items.renamePerson(old, new)
    }

    /** 退出后不再和家人同步，本机的物品保留，家庭群消息清空，家人的头像删掉。 */
    suspend fun leave() {
        val myId = family.current().myId
        members.all().filter { it.id != myId }.mapNotNull { it.avatar }.forEach { photos.delete(photos.fileFor(it).path) }
        family.leave()
        members.clear()
        members.clearBtPeers()
        chat.clear()
        logs.markFamilyRead()
    }

    override suspend fun onJoinedFamily(family: FamilyInfo, me: MemberDto) {
        val oldName = this.family.current().myName
        this.family.setFamily(family, me.name, me.joinedAt)
        members.upsert(me.toEntity())
        renameMyItems(oldName, me.name, clock.next())
    }

    override suspend fun onMembersJoined(family: FamilyInfo, members: List<MemberDto>) {
        val total = this.members.all().size
        val texts = ReminderTexts(context.localized())
        for (m in members) {
            val content = ReminderContent.Joined(m.name, family.name, total)
            val title = texts.title(content)
            val body = texts.body(content, LocalDate.now())
            logs.insert(
                ReminderLog(
                    createdAt = System.currentTimeMillis(), kind = ReminderKind.FAMILY,
                    title = title, body = body, content = content.encode(),
                )
            )
            Notifier.post(context, Notifier.ID_FAMILY + (m.id.hashCode() and 0xff), title, body)
        }
    }

    /** 只有 @ 到自己（或 @所有人）的消息才弹通知，其他消息在家庭页显示未读数。 */
    override suspend fun onNewMessages(family: FamilyInfo, me: MemberDto, messages: List<MessageDto>) {
        val mentioned = messages.filter { m -> m.mentions.any { it == me.id || it == ChatMessage.ALL } }
        if (mentioned.isEmpty()) return
        val last = mentioned.last()
        val res = context.localized().resources
        val title = if (mentioned.size == 1) {
            res.getString(R.string.notify_mentioned_one, last.authorName, family.name)
        } else {
            res.getQuantityString(R.plurals.notify_mentioned_many, mentioned.size, mentioned.size)
        }
        Notifier.post(context, Notifier.ID_CHAT, title, res.getString(R.string.notify_message_line, last.authorName, last.text))
    }

    /** 家人给自己吃完／用完的东西点了赞才提醒；同一次同步收到好几个赞，合成一条通知。 */
    override suspend fun onNewLikes(me: MemberDto, likes: List<LikeDto>) {
        val mine = likes.mapNotNull { like ->
            val item = items.getByUid(like.itemUid) ?: return@mapNotNull null
            val byMe = item.handledById?.let { it == me.id } ?: (item.handledBy == me.name)
            if (byMe && !item.deleted && item.status == ItemStatus.USED) like to item else null
        }
        if (mine.isEmpty()) return
        val res = context.localized().resources
        val (like, item) = mine.last()
        val title = if (mine.size == 1) {
            res.getString(R.string.notify_liked_one, like.memberName)
        } else {
            res.getQuantityString(R.plurals.notify_liked_many, mine.size, mine.size)
        }
        Notifier.post(context, Notifier.ID_LIKE, title, res.getString(R.string.notify_liked_body, res.getString(item.category.usedState), item.name))
    }

    override suspend fun approveJoin(family: FamilyInfo, member: MemberDto): Boolean {
        val request = PendingJoin(member, family.name)
        _pendingJoin.value = request
        val res = context.localized().resources
        Notifier.post(
            context, Notifier.ID_SHAKE,
            res.getString(R.string.join_request_title, member.name, family.name), res.getString(R.string.notify_join_request_body),
        )
        return try {
            withTimeoutOrNull(SyncPeer.APPROVAL_TIMEOUT_MS) { request.answer.await() } ?: false
        } finally {
            _pendingJoin.compareAndSet(request, null)
            Notifier.cancel(context, Notifier.ID_SHAKE)
        }
    }

    override suspend fun onSynced(peer: MemberDto?, peerId: String) = Unit
}
