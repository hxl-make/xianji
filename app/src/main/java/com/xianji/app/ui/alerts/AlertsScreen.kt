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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.xianji.app.data.ReminderDao
import com.xianji.app.data.ReminderKind
import com.xianji.app.data.ReminderLog
import com.xianji.app.domain.Fmt
import com.xianji.app.domain.todayFlow
import com.xianji.app.reminder.ReminderTexts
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

data class AlertSection(@StringRes val title: Int, val rows: List<ReminderLog>)

data class AlertsState(
    val loading: Boolean = true,
    val unreadOnly: Boolean = false,
    val unreadCount: Int = 0,
    val total: Int = 0,
    val sections: List<AlertSection> = emptyList(),
    val today: LocalDate = LocalDate.now(),
)

class AlertsViewModel(private val logs: ReminderDao) : ViewModel() {
    private val unreadOnly = MutableStateFlow(false)

    val state: StateFlow<AlertsState> = combine(logs.observeAll(), unreadOnly, todayFlow()) { all, only, today ->
        val visible = all.filter { !only || !it.read }
        val (todayRows, earlier) = visible.partition { Fmt.dateOf(it.createdAt) == today }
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
}

@Composable
fun AlertsScreen(onOpenSettings: () -> Unit, onOpenHome: () -> Unit) {
    val vm = appViewModel { c, _ -> AlertsViewModel(c.reminderLogs) }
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
                items(section.rows, key = { it.id }) { log ->
                    AlertItem(log, texts, Fmt.stamp(res(), log.createdAt, state.today)) {
                        vm.markRead(log.id)
                        onOpenHome()
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertItem(log: ReminderLog, texts: ReminderTexts, time: String, onClick: () -> Unit) {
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
        verticalAlignment = Alignment.CenterVertically,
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
        }
        if (!log.read) {
            val unread = stringResource(R.string.alerts_unread)
            Box(Modifier.size(12.dp).clip(CircleShape).background(c.primary).semantics { contentDescription = unread })
        }
    }
}
