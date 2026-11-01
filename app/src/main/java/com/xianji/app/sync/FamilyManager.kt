package com.xianji.app.sync

import android.content.Context
import com.xianji.app.data.AppDatabase
import com.xianji.app.data.ChatMessage
import com.xianji.app.data.FamilyRepository
import com.xianji.app.data.Member
import com.xianji.app.data.ReminderKind
import com.xianji.app.data.ReminderLog
import com.xianji.app.reminder.Notifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** 摇一摇加入时，等主人确认的一个申请。 */
class PendingJoin(val member: MemberDto, val familyName: String) {
    internal val answer = CompletableDeferred<Boolean>()
    fun approve() = answer.complete(true)
    fun decline() = answer.complete(false)
}

/** 创建 / 退出家庭，以及同步时需要应用层做的事（保存身份、提示新成员和 @ 消息、确认摇一摇申请）。 */
class FamilyManager(
    private val context: Context,
    private val db: AppDatabase,
    private val family: FamilyRepository,
) : SyncHost {
    private val members = db.memberDao()
    private val items = db.itemDao()
    private val logs = db.reminderDao()
    private val chat = db.chatDao()

    private val _pendingJoin = MutableStateFlow<PendingJoin?>(null)
    /** 界面上弹「XX 想加入，同意吗？」用。 */
    val pendingJoin: StateFlow<PendingJoin?> = _pendingJoin.asStateFlow()

    override suspend fun identity(): Identity {
        val p = family.current()
        val me = members.get(p.myId)?.toDto() ?: MemberDto(p.myId, p.displayName, p.myJoinedAt, p.myJoinedAt)
        return Identity(me, p.family)
    }

    suspend fun create(name: String, myName: String) {
        val p = family.current()
        val now = System.currentTimeMillis()
        val info = FamilyInfo(UUID.randomUUID().toString(), name, SyncCrypto.encode(SyncCrypto.randomBytes(32)), p.myId)
        family.setFamily(info, myName, now)
        members.upsert(Member(p.myId, myName, now, now))
        items.renameAdder(myName, now)
    }

    /** 退出后不再和家人同步，本机的物品保留，家庭群消息清空。 */
    suspend fun leave() {
        family.leave()
        members.clear()
        members.clearBtPeers()
        chat.clear()
        logs.markFamilyRead()
    }

    override suspend fun onJoinedFamily(family: FamilyInfo, me: MemberDto) {
        this.family.setFamily(family, me.name, me.joinedAt)
        members.upsert(me.toEntity())
        items.renameAdder(me.name, System.currentTimeMillis())
    }

    override suspend fun onMembersJoined(family: FamilyInfo, members: List<MemberDto>) {
        val total = this.members.all().size
        for (m in members) {
            val title = "${m.name} 加入了「${family.name}」"
            val body = "现在一共 $total 位家庭成员，快过期提醒会发给每个人"
            logs.insert(ReminderLog(createdAt = System.currentTimeMillis(), kind = ReminderKind.FAMILY, title = title, body = body))
            Notifier.post(context, Notifier.ID_FAMILY + (m.id.hashCode() and 0xff), title, body)
        }
    }

    /** 只有 @ 到自己（或 @所有人）的消息才弹通知，其他消息在家庭页显示未读数。 */
    override suspend fun onNewMessages(family: FamilyInfo, me: MemberDto, messages: List<MessageDto>) {
        val mentioned = messages.filter { m -> m.mentions.any { it == me.id || it == ChatMessage.ALL } }
        if (mentioned.isEmpty()) return
        val last = mentioned.last()
        val title = if (mentioned.size == 1) "${last.authorName} 在「${family.name}」@了你" else "${mentioned.size} 条消息@了你"
        Notifier.post(context, Notifier.ID_CHAT, title, "${last.authorName}：${last.text}")
    }

    override suspend fun approveJoin(family: FamilyInfo, member: MemberDto): Boolean {
        val request = PendingJoin(member, family.name)
        _pendingJoin.value = request
        Notifier.post(context, Notifier.ID_SHAKE, "${member.name} 想加入「${family.name}」", "打开鲜记点「同意」")
        return try {
            withTimeoutOrNull(SyncPeer.APPROVAL_TIMEOUT_MS) { request.answer.await() } ?: false
        } finally {
            _pendingJoin.compareAndSet(request, null)
            Notifier.cancel(context, Notifier.ID_SHAKE)
        }
    }

    override suspend fun onSynced(peer: MemberDto?, peerId: String) = Unit
}
