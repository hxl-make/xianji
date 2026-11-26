package com.xianji.app.ui.alerts

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.xianji.app.R
import com.xianji.app.data.Category
import com.xianji.app.data.Item
import com.xianji.app.data.ItemRepository
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.ReminderDao
import com.xianji.app.data.ReminderKind
import com.xianji.app.data.ReminderLog
import com.xianji.app.domain.Fmt
import com.xianji.app.domain.effectiveExpiry
import com.xianji.app.domain.todayFlow
import com.xianji.app.reminder.ReminderContent
import com.xianji.app.reminder.ReminderTexts
import com.xianji.app.reminder.content
import com.xianji.app.ui.appViewModel
import com.xianji.app.ui.components.CircleIconButton
import com.xianji.app.ui.components.EmptyState
import com.xianji.app.ui.components.IconBadge
import com.xianji.app.ui.components.SectionTitle
import com.xianji.app.ui.components.SelectChip
import com.xianji.app.ui.components.TitleHeader
import com.xianji.app.ui.res
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AlertRow(val log: ReminderLog, val item: Item?)
data class AlertSection(@StringRes val title: Int, val rows: List<AlertRow>)

data class AlertsState(
    val loading: Boolean = true,
    val unreadOnly: Boolean = false,
    val unreadCount: Int = 0,
    val total: Int = 0,
    val sections: List<AlertSection> = emptyList(),
    val today: LocalDate = LocalDate.now(),
)

/** 单件物品的到期提醒对应哪件物品；优先按 uid 找，旧记录按名称和位置匹配。 */
internal fun matchAlertItem(log: ReminderLog, allItems: List<Item>): Item? {
    val one = (log.content() as? ReminderContent.Due)?.items?.singleOrNull() ?: return null
    if (one.uid.isNotEmpty()) {
        allItems.firstOrNull { it.uid == one.uid }?.let { return it }
    }
    val candidates = allItems.filter { it.displayName == one.name && it.location.name == one.location }
    return candidates.firstOrNull { it.effectiveExpiry().toEpochDay() == one.expiry }
        ?: candidates.firstOrNull { it.status == ItemStatus.ACTIVE }
        ?: candidates.firstOrNull()
}

class AlertsViewModel(
    private val logs: ReminderDao,
    private val items: ItemRepository,
) : ViewModel() {
    private val unreadOnly = MutableStateFlow(false)

    val state: StateFlow<AlertsState> = combine(logs.observeAll(), items.observeAllNonDeleted(), unreadOnly, todayFlow()) { all, allItems, only, today ->
        val visible = all.filter { !only || !it.read }.map { AlertRow(it, matchAlertItem(it, allItems)) }
        val (todayRows, earlier) = visible.partition { Fmt.dateOf(it.log.createdAt) == today }
        AlertsState(
            loading = false,
            unreadOnly = only,
            unreadCount = all.count { !it.read },
            total = all.size,
            sections = listOf(AlertSection(R.string.alerts_today, todayRows), AlertSection(R.string.alerts_earlier, earlier))
                .filter { it.rows.isNotEmpty() },
            today = today,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AlertsState())

    fun setUnreadOnly(value: Boolean) { unreadOnly.value = value }
    fun markRead(id: Long) = viewModelScope.launch { logs.markRead(id) }
    fun markAllRead() = viewModelScope.launch { logs.markAllRead() }
    fun handleItem(logId: Long, itemId: Long, status: ItemStatus) = viewModelScope.launch {
        items.setStatus(itemId, status)
        logs.markRead(logId)
    }
}

@Composable
fun AlertsScreen(
    onOpenSettings: () -> Unit,
    onOpenHome: () -> Unit,
    onOpenItem: (Long) -> Unit = {},
) {
    val vm = appViewModel { c, _ -> AlertsViewModel(c.reminderLogs, c.items) }
    val state by vm.state.collectAsStateWithLifecycle()
    val c = Xj.colors
    val context = LocalContext.current
    val texts = remember(context) { ReminderTexts(context) }

    Column(Modifier.fillMaxSize().background(c.surface)) {
        TitleHeader(stringResource(R.string.tab_alerts)) {
            if (state.unreadCount > 0) {
                Text(
                    stringResource(R.string.alerts_mark_all_read),
                    Modifier.clickable(role = Role.Button) { vm.markAllRead() }.padding(horizontal = 8.dp, vertical = 12.dp),
                    color = c.link,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            CircleIconButton(XjIcons.Sliders, stringResource(R.string.alerts_settings), onOpenSettings)
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SelectChip(stringResource(R.string.filter_all), !state.unreadOnly, { vm.setUnreadOnly(false) })
            SelectChip(
                if (state.unreadCount > 0) stringResource(R.string.alerts_unread_count, state.unreadCount) else stringResource(R.string.alerts_unread),
                state.unreadOnly,
                { vm.setUnreadOnly(true) },
            )
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (!state.loading && state.sections.isEmpty()) {
                item {
                    Box(Modifier.background(c.ground).padding(12.dp)) {
                        EmptyState(
                            XjIcons.Bell,
                            stringResource(if (state.unreadOnly && state.total > 0) R.string.alerts_no_unread else R.string.alerts_empty_title),
                            stringResource(R.string.alerts_empty_text),
                        )
                    }
                }
            }
            state.sections.forEach { section ->
                item(key = section.title) { SectionTitle(stringResource(section.title), Modifier.padding(start = 12.dp, top = 12.dp, bottom = 6.dp)) }
                items(section.rows, key = { it.log.id }) { row ->
                    val item = row.item
                    AlertItem(
                        log = row.log,
                        item = item,
                        texts = texts,
                        time = Fmt.stamp(res(), row.log.createdAt, state.today),
                        onClick = {
                            vm.markRead(row.log.id)
                            if (item != null && item.status == ItemStatus.ACTIVE) onOpenItem(item.id) else onOpenHome()
                        },
                        onHandle = { status ->
                            if (item != null) vm.handleItem(row.log.id, item.id, status)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AlertItem(
    log: ReminderLog,
    item: Item?,
    texts: ReminderTexts,
    time: String,
    onClick: () -> Unit,
    onHandle: (ItemStatus) -> Unit,
) {
    val c = Xj.colors
    val (icon, color) = when (log.kind) {
        ReminderKind.SOON -> XjIcons.Bell to c.primary
        ReminderKind.EXPIRED -> XjIcons.Alert to c.danger
        ReminderKind.SUMMARY -> XjIcons.Chart to c.success
        ReminderKind.FAMILY -> XjIcons.Users to c.primary
    }
    Row(
        Modifier.fillMaxWidth().background(if (log.read) c.surface else c.tint).clickable(onClick = onClick)
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        IconBadge(icon, background = color, tint = c.onPrimary, size = 52.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(texts.title(log)) }
                    append(stringResource(R.string.colon_separator))
                    append(texts.body(log))
                },
                fontSize = 15.sp,
                color = c.text,
            )
            Text(
                time,
                fontSize = 13.sp,
                fontWeight = if (log.read) FontWeight.Normal else FontWeight.Bold,
                color = if (log.read) c.textMuted else c.link,
            )
            if (item != null) {
                when (item.status) {
                    ItemStatus.ACTIVE -> {
                        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InlineActionPill(
                                label = stringResource(item.category.useLabel),
                                icon = XjIcons.Check,
                                background = c.freshBg,
                                contentColor = c.freshFg,
                                onClick = { onHandle(ItemStatus.USED) },
                            )
                            InlineActionPill(
                                label = stringResource(R.string.action_tossed),
                                icon = XjIcons.Trash,
                                background = c.control,
                                contentColor = c.textSoft,
                                onClick = { onHandle(ItemStatus.DISCARDED) },
                            )
                        }
                    }
                    ItemStatus.USED -> {
                        val doneRes = if (item.category == Category.FOOD || item.category == Category.DRINK) {
                            R.string.alerts_done_eaten
                        } else {
                            R.string.alerts_done_used
                        }
                        Text(stringResource(doneRes), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.freshFg)
                    }
                    ItemStatus.DISCARDED -> {
                        Text(stringResource(R.string.alerts_done_tossed), fontSize = 13.sp, color = c.textMuted)
                    }
                }
            }
        }
        if (!log.read) {
            val unread = stringResource(R.string.alerts_unread)
            Box(Modifier.padding(top = 6.dp).size(12.dp).clip(CircleShape).background(c.primary).semantics { contentDescription = unread })
        }
    }
}

@Composable
private fun InlineActionPill(
    label: String,
    icon: ImageVector,
    background: Color,
    contentColor: Color,
    onClick: () -> Unit,
) {
    Row(
        Modifier.clip(RoundedCornerShape(18.dp)).background(background)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = contentColor)
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = contentColor)
    }
}
