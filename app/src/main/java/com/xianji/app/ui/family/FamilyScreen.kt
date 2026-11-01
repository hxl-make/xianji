package com.xianji.app.ui.family

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.xianji.app.AppContainer
import com.xianji.app.data.ChatMessage
import com.xianji.app.data.FamilyPrefs
import com.xianji.app.data.Member
import com.xianji.app.data.ReminderLog
import com.xianji.app.domain.Fmt
import com.xianji.app.sync.FamilySync
import com.xianji.app.ui.appViewModel
import com.xianji.app.ui.components.CircleIconButton
import com.xianji.app.ui.components.IconBadge
import com.xianji.app.ui.components.PrimaryButton
import com.xianji.app.ui.components.SecondaryButton
import com.xianji.app.ui.components.SectionTitle
import com.xianji.app.ui.components.TitleHeader
import com.xianji.app.ui.components.XCard
import com.xianji.app.ui.components.XDivider
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class FamilyUi(
    val loaded: Boolean = false,
    val prefs: FamilyPrefs = FamilyPrefs(),
    val members: List<Member> = emptyList(),
    val itemCount: Int = 0,
    val online: List<String> = emptyList(),
    val lastSync: FamilySync.LastSync? = null,
    val syncing: Boolean = false,
    val banner: ReminderLog? = null,
    val latestMessage: ChatMessage? = null,
    val unreadChat: Int = 0,
)

class FamilyViewModel(private val c: AppContainer) : ViewModel() {
    val state: StateFlow<FamilyUi> = combine(
        combine(c.family.prefs, c.members.observeAll(), c.items.observeActive()) { p, m, items -> Triple(p, m, items.size) },
        combine(c.sync.nearby, c.sync.lastSync, c.sync.syncing) { near, last, syncing -> Triple(near, last, syncing) },
        c.reminderLogs.observeFamilyBanner(),
        combine(c.chat.observeLatest(), c.chat.observeUnread()) { latest, unread -> latest to unread },
    ) { (p, members, count), (near, last, syncing), banner, (latest, unread) ->
        val online = near.values.filter { it.familyId == p.family?.id }.map { it.memberName }.distinct()
        FamilyUi(true, p, members, count, online, last, syncing, banner, latest, unread)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FamilyUi())

    fun create(name: String, myName: String) = viewModelScope.launch { c.familyManager.create(name.trim(), myName.trim()) }
    fun leave() = viewModelScope.launch { c.familyManager.leave() }
    fun syncNow() = c.sync.syncNow()
    fun dismissBanner(id: Long) = viewModelScope.launch { c.reminderLogs.markRead(id) }
}

@Composable
fun FamilyScreen(onInvite: () -> Unit, onJoin: () -> Unit, onChat: () -> Unit) {
    val vm = appViewModel { c, _ -> FamilyViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val family = state.prefs.family
    val c = Xj.colors

    Column(Modifier.fillMaxSize().background(c.ground)) {
        TitleHeader("家庭") {
            if (family != null) {
                CircleIconButton(XjIcons.UserPlus, "邀请家人", onInvite)
                Box {
                    CircleIconButton(XjIcons.More, "更多", { menuOpen = true })
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("退出家庭") }, onClick = { menuOpen = false; leaving = true })
                    }
                }
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                !state.loaded -> Unit
                family == null -> NoFamily(onCreate = { creating = true }, onJoin = onJoin)
                else -> {
                    state.banner?.let { Banner(it) { vm.dismissBanner(it.id) } }
                    FamilyCard(state, onInvite, vm::syncNow)
                    ChatEntry(state, onChat)
                    SyncStatus(state)
                    Members(state)
                }
            }
        }
    }

    if (creating) CreateDialog(onDismiss = { creating = false }, onCreate = { name, me -> vm.create(name, me); creating = false })
    if (leaving && family != null) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text("退出「${family.name}」？") },
            text = { Text("退出后不再和家人同步，你手机上的物品会保留。") },
            confirmButton = { TextButton(onClick = { leaving = false; vm.leave() }) { Text("退出", color = c.danger) } },
            dismissButton = { TextButton(onClick = { leaving = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun NoFamily(onCreate: () -> Unit, onJoin: () -> Unit) {
    val c = Xj.colors
    XCard(spacing = 14.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            IconBadge(XjIcons.Users, background = c.tint, tint = c.accent, size = 64.dp)
            Text("和家人一起管理", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = c.text)
            Text(
                "邀请家人加入后，大家看到同一份物品清单，\n快过期时每个人都会收到提醒",
                fontSize = 14.sp,
                color = c.textMuted,
                textAlign = TextAlign.Center,
            )
        }
        Feature(XjIcons.Users, "同一个 Wi-Fi 自动同步", "家人打开鲜记时，互相同步物品和照片")
        Feature(XjIcons.Share, "没有 Wi-Fi 时用蓝牙", "在蓝牙列表里选家人的手机，也能同步")
        Feature(XjIcons.Bell, "有人加入，全家都收到通知", "例如「小雨 加入了“我们家”」")
        PrimaryButton("创建家庭", onCreate, Modifier.fillMaxWidth(), icon = XjIcons.Plus)
        SecondaryButton("加入家人的家庭", onJoin, Modifier.fillMaxWidth())
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, body: String) {
    val c = Xj.colors
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon, background = c.tint, tint = c.accent, size = 40.dp)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.text)
            Text(body, fontSize = 13.sp, color = c.textMuted)
        }
    }
}

@Composable
private fun Banner(log: ReminderLog, onClose: () -> Unit) {
    val c = Xj.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.tint).padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconBadge(XjIcons.Users, background = c.primary, tint = c.onPrimary, size = 40.dp)
        Column(Modifier.weight(1f)) {
            Text(log.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.text)
            Text(log.body, fontSize = 13.sp, color = c.textSoft)
        }
        CircleIconButton(XjIcons.Close, "关闭", onClose, background = Color.Transparent, tint = c.textSoft, iconSize = 18.dp)
    }
}

@Composable
private fun FamilyCard(state: FamilyUi, onInvite: () -> Unit, onSync: () -> Unit) {
    val c = Xj.colors
    val family = state.prefs.family ?: return
    XCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(family.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = c.text)
                Text("${state.members.size} 位成员 · ${state.itemCount} 件物品", fontSize = 14.sp, color = c.textMuted)
            }
            AvatarStack(state.members.map { Triple(it.name, it.id, it.id == state.prefs.myId) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("邀请家人", onInvite, Modifier.weight(1f), icon = XjIcons.Plus)
            SecondaryButton(if (state.syncing) "同步中…" else "立即同步", onSync, Modifier.weight(1f), enabled = !state.syncing)
        }
    }
}

@Composable
private fun ChatEntry(state: FamilyUi, onChat: () -> Unit) {
    val c = Xj.colors
    val latest = state.latestMessage
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface).clickable(onClick = onChat).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconBadge(XjIcons.Chat, background = c.primary, tint = c.onPrimary, size = 44.dp)
        Column(Modifier.weight(1f)) {
            Text("家庭群", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
            Text(
                latest?.let { "${if (it.authorId == state.prefs.myId) "我" else it.authorName}：${it.text}" } ?: "还没有消息，和家人打个招呼吧",
                fontSize = 14.sp,
                color = if (state.unreadChat > 0) c.text else c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (state.unreadChat > 0) {
            Text(
                if (state.unreadChat > 99) "99+" else "${state.unreadChat}",
                Modifier.clip(RoundedCornerShape(10.dp)).background(c.danger).padding(horizontal = 7.dp, vertical = 1.dp),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Icon(XjIcons.Chevron, null, Modifier.size(18.dp), tint = c.textMuted)
    }
}

@Composable
private fun SyncStatus(state: FamilyUi) {
    val c = Xj.colors
    val today = LocalDate.now()
    XCard(spacing = 4.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(XjIcons.Share, background = if (state.online.isEmpty()) c.control else c.freshBg, tint = if (state.online.isEmpty()) c.textMuted else c.freshFg)
            Column(Modifier.weight(1f)) {
                Text(
                    if (state.online.isEmpty()) "附近没有家人在线" else "在线：${state.online.joinToString("、")}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = c.text,
                )
                val last = state.lastSync
                Text(
                    if (last != null) {
                        "${Fmt.stamp(last.at, today)} 和${last.peerName}同步了（${if (last.bluetooth) "蓝牙" else "Wi-Fi"}）"
                    } else {
                        "家人打开鲜记、连同一个 Wi-Fi 或开着蓝牙时会自动同步"
                    },
                    fontSize = 13.sp,
                    color = c.textMuted,
                )
            }
            if (state.syncing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = c.accent)
        }
    }
}

@Composable
private fun Members(state: FamilyUi) {
    val c = Xj.colors
    val today = LocalDate.now()
    val ownerId = state.prefs.family?.ownerId
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface).padding(horizontal = 14.dp, vertical = 6.dp)) {
        SectionTitle("成员", Modifier.padding(top = 8.dp, bottom = 4.dp).padding(horizontal = 0.dp), state.members.size)
        state.members.forEachIndexed { index, m ->
            if (index > 0) XDivider(Modifier.padding(start = 56.dp))
            val isMe = m.id == state.prefs.myId
            val isNew = today.toEpochDay() - Fmt.dateOf(m.joinedAt).toEpochDay() <= 3 && m.id != ownerId
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MemberAvatar(m.name, m.id, isMe)
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (isMe) "${m.name}（我）" else m.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.text)
                    when {
                        m.id == ownerId -> Tag("创建者")
                        isNew -> Tag("新成员")
                    }
                }
                Text("${Fmt.shortDate(Fmt.dateOf(m.joinedAt), today)}加入", fontSize = 13.sp, color = c.textMuted)
            }
        }
    }
}

@Composable
private fun Tag(text: String) {
    val c = Xj.colors
    Text(
        text,
        Modifier.clip(RoundedCornerShape(10.dp)).background(c.tint).padding(horizontal = 8.dp, vertical = 2.dp),
        color = c.link,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun CreateDialog(onDismiss: () -> Unit, onCreate: (String, String) -> Unit) {
    var name by remember { mutableStateOf("我们家") }
    var me by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("创建家庭") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(12) }, label = { Text("家庭名称") }, singleLine = true)
                OutlinedTextField(
                    value = me,
                    onValueChange = { me = it.take(8) },
                    label = { Text("你在家里的称呼") },
                    placeholder = { Text("比如：爸爸、妈妈") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name.ifBlank { "我们家" }, me) }, enabled = me.isNotBlank()) { Text("创建") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
