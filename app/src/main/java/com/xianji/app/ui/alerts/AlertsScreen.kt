package com.xianji.app.ui.alerts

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.xianji.app.data.ReminderDao
import com.xianji.app.data.ReminderKind
import com.xianji.app.data.ReminderLog
import com.xianji.app.domain.Fmt
import com.xianji.app.domain.todayFlow
import com.xianji.app.ui.appViewModel
import com.xianji.app.ui.components.CircleIconButton
import com.xianji.app.ui.components.EmptyState
import com.xianji.app.ui.components.IconBadge
import com.xianji.app.ui.components.SectionTitle
import com.xianji.app.ui.components.SelectChip
import com.xianji.app.ui.components.TitleHeader
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AlertRow(val log: ReminderLog, val time: String)
data class AlertSection(val title: String, val rows: List<AlertRow>)

data class AlertsState(
    val loading: Boolean = true,
    val unreadOnly: Boolean = false,
    val unreadCount: Int = 0,
    val total: Int = 0,
    val sections: List<AlertSection> = emptyList(),
)

class AlertsViewModel(private val logs: ReminderDao) : ViewModel() {
    private val unreadOnly = MutableStateFlow(false)

    val state: StateFlow<AlertsState> = combine(logs.observeAll(), unreadOnly, todayFlow()) { all, only, today ->
        val visible = all.filter { !only || !it.read }
        val rows = visible.map { AlertRow(it, Fmt.stamp(it.createdAt, today)) }
        val (todayRows, earlier) = rows.partition { Fmt.dateOf(it.log.createdAt) == today }
        AlertsState(
            loading = false,
            unreadOnly = only,
            unreadCount = all.count { !it.read },
            total = all.size,
            sections = listOf(AlertSection("今天", todayRows), AlertSection("更早", earlier)).filter { it.rows.isNotEmpty() },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AlertsState())

    fun setUnreadOnly(value: Boolean) { unreadOnly.value = value }
    fun markRead(id: Long) = viewModelScope.launch { logs.markRead(id) }
    fun markAllRead() = viewModelScope.launch { logs.markAllRead() }
}

@Composable
fun AlertsScreen(onOpenSettings: () -> Unit, onOpenHome: () -> Unit) {
    val vm = appViewModel { c, _ -> AlertsViewModel(c.reminderLogs) }
    val state by vm.state.collectAsStateWithLifecycle()
    val c = Xj.colors

    Column(Modifier.fillMaxSize().background(c.surface)) {
        TitleHeader("提醒") {
            if (state.unreadCount > 0) {
                Text(
                    "全部已读",
                    Modifier.clickable(role = Role.Button) { vm.markAllRead() }.padding(horizontal = 8.dp, vertical = 12.dp),
                    color = c.link,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            CircleIconButton(XjIcons.Sliders, "提醒设置", onOpenSettings)
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SelectChip("全部", !state.unreadOnly, { vm.setUnreadOnly(false) })
            SelectChip(if (state.unreadCount > 0) "未读 ${state.unreadCount}" else "未读", state.unreadOnly, { vm.setUnreadOnly(true) })
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (!state.loading && state.sections.isEmpty()) {
                item {
                    Box(Modifier.background(c.ground).padding(12.dp)) {
                        EmptyState(
                            XjIcons.Bell,
                            if (state.unreadOnly && state.total > 0) "没有未读提醒" else "还没有提醒",
                            "快过期的物品会在每天固定时间合并成一条提醒",
                        )
                    }
                }
            }
            state.sections.forEach { section ->
                item(key = section.title) { SectionTitle(section.title, Modifier.padding(start = 12.dp, top = 12.dp, bottom = 6.dp)) }
                items(section.rows, key = { it.log.id }) { row ->
                    AlertItem(row) {
                        vm.markRead(row.log.id)
                        onOpenHome()
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertItem(row: AlertRow, onClick: () -> Unit) {
    val c = Xj.colors
    val log = row.log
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
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, background = color, tint = c.onPrimary, size = 52.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(log.title) }
                    append("：")
                    append(log.body)
                },
                fontSize = 15.sp,
                color = c.text,
            )
            Text(
                row.time,
                fontSize = 13.sp,
                fontWeight = if (log.read) FontWeight.Normal else FontWeight.Bold,
                color = if (log.read) c.textMuted else c.link,
            )
        }
        if (!log.read) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(c.primary).semantics { contentDescription = "未读" })
        }
    }
}
