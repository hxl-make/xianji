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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.xianji.app.AppContainer
import com.xianji.app.R
import com.xianji.app.data.ChatMessage
import com.xianji.app.data.FamilyPrefs
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.Member
import com.xianji.app.data.ReminderLog
import com.xianji.app.domain.Fmt
import com.xianji.app.reminder.ReminderTexts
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
import com.xianji.app.ui.res
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FamilyUi(
    val loaded: Boolean = false,
    val prefs: FamilyPrefs = FamilyPrefs(),
    val members: List<Member> = emptyList(),
    val itemCount: Int = 0,
    val addedCounts: Map<String, Int> = emptyMap(),
    val feed: List<FeedEvent> = emptyList(),
    val online: List<String> = emptyList(),
    val lastSync: FamilySync.LastSync? = null,
    val syncing: Boolean = false,
    val banner: ReminderLog? = null,
    val latestMessage: ChatMessage? = null,
    val unreadChat: Int = 0,
)

class FamilyViewModel(private val c: AppContainer) : ViewModel() {
    val state: StateFlow<FamilyUi> = combine(
        combine(c.family.prefs, c.members.observeAll(), c.items.observeAllNonDeleted(), c.likes.observe()) { p, m, allItems, likes ->
            val activeCount = allItems.count { it.status == ItemStatus.ACTIVE }
            val counts = memberAddedCounts(m, allItems, p)
            val feed = buildFamilyFeed(m, allItems, likes, p)
            FamilyDataSlice(p, m, activeCount, counts, feed)
        },
        combine(c.sync.nearby, c.sync.lastSync, c.sync.syncing) { near, last, syncing -> Triple(near, last, syncing) },
        c.reminderLogs.observeFamilyBanner(),
        combine(c.chat.observeLatest(), c.chat.observeUnread()) { latest, unread -> latest to unread },
    ) { slice, (near, last, syncing), banner, (latest, unread) ->
        val online = near.values.filter { it.familyId == slice.prefs.family?.id }.map { it.memberName }.distinct()
        FamilyUi(true, slice.prefs, slice.members, slice.itemCount, slice.addedCounts, slice.feed, online, last, syncing, banner, latest, unread)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FamilyUi())

    private data class FamilyDataSlice(
        val prefs: FamilyPrefs,
        val members: List<Member>,
        val itemCount: Int,
        val addedCounts: Map<String, Int>,
        val feed: List<FeedEvent>,
    )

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
        TitleHeader(stringResource(R.string.tab_family)) {
            if (family != null) {
                CircleIconButton(XjIcons.UserPlus, stringResource(R.string.family_invite), onInvite)
                Box {
                    CircleIconButton(XjIcons.More, stringResource(R.string.more), { menuOpen = true })
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.family_leave)) }, onClick = { menuOpen = false; leaving = true })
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
                    if (state.feed.isNotEmpty()) FamilyFeedCard(state.feed)
                }
            }
        }
    }

    if (creating) CreateDialog(state.prefs.myName, onDismiss = { creating = false }, onCreate = { name, me -> vm.create(name, me); creating = false })
    if (leaving && family != null) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text(stringResource(R.string.family_leave_title, family.name)) },
            text = { Text(stringResource(R.string.family_leave_text)) },
            confirmButton = { TextButton(onClick = { leaving = false; vm.leave() }) { Text(stringResource(R.string.family_leave_confirm), color = c.danger) } },
            dismissButton = { TextButton(onClick = { leaving = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun NoFamily(onCreate: () -> Unit, onJoin: () -> Unit) {
    val c = Xj.colors
    XCard(spacing = 14.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            IconBadge(XjIcons.Users, background = c.tint, tint = c.accent, size = 64.dp)
            Text(stringResource(R.string.family_intro_title), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = c.text)
            Text(
                stringResource(R.string.family_intro_text),
                fontSize = 14.sp,
                color = c.textMuted,
                textAlign = TextAlign.Center,
            )
        }
        Feature(XjIcons.Users, stringResource(R.string.family_feature_wifi_title), stringResource(R.string.family_feature_wifi_text))
        Feature(XjIcons.Share, stringResource(R.string.family_feature_bt_title), stringResource(R.string.family_feature_bt_text))
        Feature(XjIcons.Bell, stringResource(R.string.family_feature_join_title), stringResource(R.string.family_feature_join_text))
        PrimaryButton(stringResource(R.string.family_create), onCreate, Modifier.fillMaxWidth(), icon = XjIcons.Plus)
        SecondaryButton(stringResource(R.string.family_join), onJoin, Modifier.fillMaxWidth())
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
    val context = LocalContext.current
    val texts = remember(context) { ReminderTexts(context) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.tint).padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconBadge(XjIcons.Users, background = c.primary, tint = c.onPrimary, size = 40.dp)
        Column(Modifier.weight(1f)) {
            Text(texts.title(log), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.text)
            Text(texts.body(log), fontSize = 13.sp, color = c.textSoft)
        }
        CircleIconButton(XjIcons.Close, stringResource(R.string.close), onClose, background = Color.Transparent, tint = c.textSoft, iconSize = 18.dp)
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
                Text(
                    pluralStringResource(R.plurals.family_member_count, state.members.size, state.members.size) + " · " +
                        pluralStringResource(R.plurals.family_item_count, state.itemCount, state.itemCount),
                    fontSize = 14.sp,
                    color = c.textMuted,
                )
            }
            AvatarStack(state.members.map { it.toAvatarPerson(state.prefs.myId) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(stringResource(R.string.family_invite), onInvite, Modifier.weight(1f), icon = XjIcons.Plus)
            SecondaryButton(stringResource(if (state.syncing) R.string.family_syncing else R.string.family_sync_now), onSync, Modifier.weight(1f), enabled = !state.syncing)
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
            Text(stringResource(R.string.family_chat), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
            Text(
                latest?.let {
                    val author = if (it.authorId == state.prefs.myId) stringResource(R.string.me) else it.authorName
                    stringResource(R.string.notify_message_line, author, it.text)
                } ?: stringResource(R.string.family_chat_empty),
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
                    if (state.online.isEmpty()) {
                        stringResource(R.string.family_nobody_online)
                    } else {
                        stringResource(R.string.family_online, state.online.joinToString(stringResource(R.string.name_separator)))
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = c.text,
                )
                val last = state.lastSync
                Text(
                    if (last != null) {
                        val via = stringResource(if (last.bluetooth) R.string.bluetooth else R.string.wifi)
                        val peer = last.peerName ?: stringResource(R.string.family_member_fallback)
                        stringResource(R.string.family_last_sync, Fmt.stamp(res(), last.at, today), peer, via)
                    } else {
                        stringResource(R.string.family_sync_hint)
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
        SectionTitle(stringResource(R.string.family_members), Modifier.padding(top = 8.dp, bottom = 4.dp).padding(horizontal = 0.dp), state.members.size)
        state.members.forEachIndexed { index, m ->
            if (index > 0) XDivider(Modifier.padding(start = 56.dp))
            val isMe = m.id == state.prefs.myId
            val isNew = today.toEpochDay() - Fmt.dateOf(m.joinedAt).toEpochDay() <= 3 && m.id != ownerId
            val addedCount = state.addedCounts[m.id] ?: 0
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MemberAvatar(m.name, m.id, isMe, avatar = m.avatar)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (isMe) stringResource(R.string.family_member_me, m.name) else m.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.text)
                        when {
                            m.id == ownerId -> Tag(stringResource(R.string.family_owner))
                            isNew -> Tag(stringResource(R.string.family_new_member))
                        }
                    }
                    Text(stringResource(R.string.family_joined_on, Fmt.shortDate(res(), Fmt.dateOf(m.joinedAt), today)), fontSize = 12.sp, color = c.textMuted)
                }
                Text(
                    pluralStringResource(R.plurals.family_added_count, addedCount, addedCount),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.textSoft,
                )
            }
        }
    }
}

@Composable
private fun FamilyFeedCard(feed: List<FeedEvent>) {
    val c = Xj.colors
    val today = LocalDate.now()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface).padding(horizontal = 14.dp, vertical = 6.dp)) {
        SectionTitle(stringResource(R.string.family_feed_title), Modifier.padding(top = 8.dp, bottom = 4.dp).padding(horizontal = 0.dp))
        feed.forEachIndexed { index, event ->
            if (index > 0) XDivider(Modifier.padding(start = 48.dp))
            val actor = if (event.person.isMe) stringResource(R.string.family_feed_you) else event.person.name
            val fullLine = when (event.kind) {
                FeedKind.ADDED -> stringResource(R.string.family_feed_added, actor, event.target)
                FeedKind.EATEN -> stringResource(R.string.family_feed_eaten, actor, event.target)
                FeedKind.USED -> stringResource(R.string.family_feed_used, actor, event.target)
                FeedKind.TOSSED -> stringResource(R.string.family_feed_tossed, actor, event.target)
                FeedKind.LIKED -> stringResource(R.string.family_feed_liked, actor, event.target)
                FeedKind.JOINED -> stringResource(R.string.family_feed_joined, actor)
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MemberAvatar(event.person.name, event.person.id, event.person.isMe, size = 36.dp, avatar = event.person.avatar)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        buildAnnotatedString {
                            val idx = fullLine.indexOf(actor)
                            if (idx >= 0) {
                                append(fullLine.substring(0, idx))
                                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(actor) }
                                append(fullLine.substring(idx + actor.length))
                            } else {
                                append(fullLine)
                            }
                        },
                        fontSize = 14.sp,
                        color = c.text,
                    )
                    Text(Fmt.stamp(res(), event.at, today), fontSize = 12.sp, color = c.textMuted)
                }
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
private fun CreateDialog(myName: String, onDismiss: () -> Unit, onCreate: (String, String) -> Unit) {
    val defaultName = stringResource(R.string.family_default_name)
    var name by remember { mutableStateOf(defaultName) }
    var me by remember { mutableStateOf(myName) }
    var tried by remember { mutableStateOf(false) }
    val meError = tried && me.isBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.family_create)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(12) }, label = { Text(stringResource(R.string.family_name_label)) }, singleLine = true)
                OutlinedTextField(
                    value = me,
                    onValueChange = { me = it.take(8) },
                    label = { Text("${stringResource(R.string.my_name_label)} *") },
                    placeholder = { Text(stringResource(R.string.my_name_hint)) },
                    isError = meError,
                    supportingText = if (meError) { { Text(stringResource(R.string.error_need_my_name)) } } else null,
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (me.isBlank()) tried = true else onCreate(name.ifBlank { defaultName }, me)
            }) { Text(stringResource(R.string.create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
