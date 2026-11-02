package com.xianji.app.ui.me

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.xianji.app.R
import com.xianji.app.data.FamilyPrefs
import com.xianji.app.data.FamilyRepository
import com.xianji.app.data.Item
import com.xianji.app.data.ItemRepository
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.Like
import com.xianji.app.data.LikeRepository
import com.xianji.app.data.Member
import com.xianji.app.data.MemberDao
import com.xianji.app.domain.Fmt
import com.xianji.app.domain.Money
import com.xianji.app.ui.appViewModel
import com.xianji.app.ui.components.BackHeader
import com.xianji.app.ui.components.EmptyState
import com.xianji.app.ui.components.ItemThumb
import com.xianji.app.ui.family.AvatarPerson
import com.xianji.app.ui.family.MemberAvatar
import com.xianji.app.ui.family.toAvatarPerson
import com.xianji.app.ui.res
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HistoryViewModel(
    private val items: ItemRepository,
    family: FamilyRepository,
    members: MemberDao,
    private val likeRepo: LikeRepository,
) : ViewModel() {
    val handled: StateFlow<List<Item>?> = items.observeHandled().map<List<Item>, List<Item>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val family: StateFlow<FamilyPrefs> = family.prefs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FamilyPrefs())
    val members: StateFlow<List<Member>> = members.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 物品 uid → 给它点了赞的人。 */
    val likes: StateFlow<Map<String, List<Like>>> = likeRepo.observe().map { list -> list.groupBy { it.itemUid } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun restore(id: Long) = viewModelScope.launch { items.setStatus(id, ItemStatus.ACTIVE) }
    fun toggleLike(itemUid: String) = viewModelScope.launch { likeRepo.toggle(itemUid) }
}

/** 「小雨吃完了」：家人处理的写上称呼；自己处理的，有家庭时写「我」，单机时不写。 */
private fun handledText(res: Resources, item: Item, prefs: FamilyPrefs): String {
    val state = res.getString(if (item.status == ItemStatus.USED) item.category.usedState else R.string.state_tossed)
    val by = item.handledBy ?: return state
    return when {
        !prefs.isMe(by) -> res.getString(R.string.history_handled_by, by, state)
        prefs.family != null -> res.getString(R.string.history_handled_by_me, state)
        else -> state
    }
}

/**
 * 谁吃完的：有成员 id 的按 id 找（改过称呼也认得出），1.3 之前的记录按称呼找；
 * 家人已经不在成员列表里时，用记录上的称呼显示一个首字头像。没写处理人时为空。
 */
internal fun eaterOf(item: Item, members: List<Member>, prefs: FamilyPrefs): AvatarPerson? {
    val me = AvatarPerson(prefs.displayName, prefs.myId, true, prefs.myAvatar)
    item.handledById?.let { id ->
        if (id == prefs.myId) return me
        members.firstOrNull { it.id == id }?.let { return it.toAvatarPerson(prefs.myId) }
    }
    val by = item.handledBy ?: return null
    if (item.handledById == null && prefs.isMe(by)) return me
    members.firstOrNull { it.name == by }?.let { return it.toAvatarPerson(prefs.myId) }
    return AvatarPerson(by, item.handledById ?: "name:$by", false, null)
}

@Composable
fun HistoryScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, _ -> HistoryViewModel(c.items, c.family, c.members, c.likes) }
    val handled by vm.handled.collectAsStateWithLifecycle()
    val prefs by vm.family.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val likes by vm.likes.collectAsStateWithLifecycle()
    var showingLikes by remember { mutableStateOf<List<Like>?>(null) }
    val c = Xj.colors
    val today = LocalDate.now()

    Column(Modifier.fillMaxSize().background(c.ground)) {
        BackHeader(stringResource(R.string.history_title), onBack)
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val list = handled
            if (list != null && list.isEmpty()) {
                item { EmptyState(XjIcons.Check, stringResource(R.string.history_empty_title), stringResource(R.string.history_empty_text)) }
            }
            items(list.orEmpty(), key = { it.id }) { item ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface).padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ItemThumb(item.photoPath, item.category, 44.dp, corner = 10.dp)
                    Column(Modifier.weight(1f)) {
                        Text(item.displayName, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            // 有家庭时，吃完／用完的记录旁边显示是谁，家人点头像点赞
                            val eater = if (prefs.family != null && item.status == ItemStatus.USED) eaterOf(item, members, prefs) else null
                            if (eater != null) {
                                val itemLikes = likes[item.uid].orEmpty()
                                LikeAvatar(eater, itemLikes, likedByMe = itemLikes.any { it.memberId == prefs.myId }) {
                                    if (eater.isMe) showingLikes = itemLikes else vm.toggleLike(item.uid)
                                }
                            }
                            val color = if (item.status == ItemStatus.USED) c.freshFg else c.expiredFg
                            val day = item.handledAt?.let { Fmt.shortDate(res(), Fmt.dateOf(it), today) } ?: ""
                            val price = item.priceCents?.let { " · " + stringResource(R.string.money_yuan, Money.format(it)) } ?: ""
                            Text("${handledText(res(), item, prefs)} · $day$price", fontSize = 13.sp, color = color)
                        }
                    }
                    Text(
                        stringResource(R.string.history_restore),
                        Modifier.clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button) { vm.restore(item.id) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        color = c.link,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }

    showingLikes?.let { shown ->
        LikersDialog(shown, members, prefs) { showingLikes = null }
    }
}

/** 吃完的人的头像 + 小红心和赞数。家人点了是点赞／取消，自己点了看谁赞了。 */
@Composable
private fun LikeAvatar(eater: AvatarPerson, likes: List<Like>, likedByMe: Boolean, onClick: () -> Unit) {
    val c = Xj.colors
    val description = when {
        eater.isMe -> stringResource(R.string.likes_mine)
        likedByMe -> stringResource(R.string.like_undo, eater.name)
        else -> stringResource(R.string.like_action, eater.name)
    }
    val count = if (likes.isNotEmpty()) pluralStringResource(R.plurals.like_count, likes.size, likes.size) else ""
    Row(
        Modifier.minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .background(if (likedByMe) c.tint else c.field)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOf(description, count).filter { it.isNotEmpty() }.joinToString(", ") }
            .padding(start = 2.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MemberAvatar(eater.name, eater.id, eater.isMe, 22.dp, avatar = eater.avatar)
        Icon(
            if (likedByMe || (eater.isMe && likes.isNotEmpty())) XjIcons.HeartFilled else XjIcons.Heart,
            null,
            Modifier.size(14.dp),
            tint = if (likedByMe || (eater.isMe && likes.isNotEmpty())) c.danger else c.textMuted,
        )
        if (likes.isNotEmpty()) Text(likes.size.toString(), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.text)
    }
}

/** 自己吃完的东西，看看谁点了赞。 */
@Composable
private fun LikersDialog(likes: List<Like>, members: List<Member>, prefs: FamilyPrefs, onDismiss: () -> Unit) {
    val c = Xj.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.likes_title)) },
        text = {
            if (likes.isEmpty()) {
                Text(stringResource(R.string.likes_none), fontSize = 15.sp, color = c.textMuted)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    likes.sortedBy { it.updatedAt }.forEach { like ->
                        val member = members.firstOrNull { it.id == like.memberId }
                        val person = member?.toAvatarPerson(prefs.myId) ?: AvatarPerson(like.memberName, like.memberId, false, null)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MemberAvatar(person.name, person.id, person.isMe, 32.dp, avatar = person.avatar)
                            Text(person.name, fontSize = 15.sp, color = c.text, modifier = Modifier.weight(1f))
                            Icon(XjIcons.HeartFilled, null, Modifier.size(16.dp), tint = c.danger)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}
