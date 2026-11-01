package com.xianji.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.xianji.app.data.FamilyPrefs
import com.xianji.app.data.FamilyRepository
import com.xianji.app.data.Item
import com.xianji.app.data.ItemRepository
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.PhotoStore
import com.xianji.app.data.SettingsRepository
import com.xianji.app.domain.Fmt
import com.xianji.app.domain.Freshness
import com.xianji.app.domain.daysLeft
import com.xianji.app.domain.effectiveExpiry
import com.xianji.app.domain.freshnessOf
import com.xianji.app.domain.remindLabel
import com.xianji.app.domain.todayFlow
import com.xianji.app.ui.appViewModel
import com.xianji.app.ui.components.BackHeader
import com.xianji.app.ui.components.BottomActionBar
import com.xianji.app.ui.components.CircleIconButton
import com.xianji.app.ui.components.InfoRow
import com.xianji.app.ui.components.ItemThumb
import com.xianji.app.ui.components.PrimaryButton
import com.xianji.app.ui.components.SecondaryButton
import com.xianji.app.ui.components.XDivider
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class DetailState(
    val loaded: Boolean = false,
    val item: Item? = null,
    val today: LocalDate = LocalDate.now(),
    val timeLabel: String = "9:00",
    val gone: Boolean = false,
    val family: FamilyPrefs = FamilyPrefs(),
)

class DetailViewModel(
    private val items: ItemRepository,
    settings: SettingsRepository,
    family: FamilyRepository,
    private val photos: PhotoStore,
    private val id: Long,
) : ViewModel() {
    private val closing = MutableStateFlow(false)

    val state: StateFlow<DetailState> = combine(items.observe(id), settings.settings, todayFlow(), closing, family.prefs) { item, s, today, closing, prefs ->
        DetailState(true, item, today, s.timeLabel, gone = closing || item == null || item.status != ItemStatus.ACTIVE, family = prefs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailState())

    fun handle(status: ItemStatus) = viewModelScope.launch { items.setStatus(id, status) }

    fun markOpened() = viewModelScope.launch {
        items.get(id)?.let { items.save(it.copy(openedDate = LocalDate.now(), notifiedStage = 0)) }
    }

    fun delete() = viewModelScope.launch {
        val item = items.get(id) ?: return@launch
        closing.value = true
        items.delete(item)
        photos.delete(item.photoPath)
    }
}

@Composable
fun DetailScreen(itemId: Long, onBack: () -> Unit, onEdit: (Long) -> Unit) {
    val vm = appViewModel { c, _ -> DetailViewModel(c.items, c.settings, c.family, c.photos, itemId) }
    val state by vm.state.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val c = Xj.colors

    LaunchedEffect(state.gone) { if (state.gone) onBack() }
    val item = state.item
    if (item == null) {
        Box(Modifier.fillMaxSize().background(c.ground))
        return
    }

    Column(Modifier.fillMaxSize().background(c.ground)) {
        BackHeader("", onBack, divider = false) {
            CircleIconButton(XjIcons.Edit, "编辑", { onEdit(item.id) }, background = Color.Transparent)
            Box {
                CircleIconButton(XjIcons.More, "更多", { menuOpen = true }, background = Color.Transparent)
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("删除") }, onClick = { menuOpen = false; confirmDelete = true })
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Hero(item, state.today)
            Details(item, state.today, state.timeLabel, if (state.family.isMe(item.addedBy)) "我" else item.addedBy, onOpened = vm::markOpened)
        }
        BottomActionBar {
            SecondaryButton("扔掉了", { vm.handle(ItemStatus.DISCARDED) }, Modifier.weight(1f), icon = XjIcons.Trash)
            PrimaryButton(item.category.useLabel, { vm.handle(ItemStatus.USED) }, Modifier.weight(1f), icon = XjIcons.Check)
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除「${item.name}」？") },
            text = { Text("删除后不会出现在已处理的记录里。吃完或扔掉请用下面的按钮。") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete() }) { Text("删除", color = c.danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun Hero(item: Item, today: LocalDate) {
    val c = Xj.colors
    val left = item.daysLeft(today)
    val freshness = freshnessOf(left, item.remindDays)
    val color = when (freshness) {
        Freshness.EXPIRED -> c.expiredFg
        Freshness.SOON -> c.soonFg
        Freshness.FRESH -> c.freshFg
    }
    val bar = when (freshness) {
        Freshness.EXPIRED -> c.danger
        Freshness.SOON -> c.warn
        Freshness.FRESH -> c.success
    }
    val expiry = item.effectiveExpiry()
    val start = item.productionDate ?: Fmt.dateOf(item.createdAt)
    val total = ChronoUnit.DAYS.between(start, expiry).coerceAtLeast(1)
    val progress = (ChronoUnit.DAYS.between(start, today).toFloat() / total).coerceIn(0f, 1f)

    Column(
        Modifier.fillMaxWidth().background(c.surface).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ItemThumb(item.photoPath, item.category, 112.dp, corner = 24.dp)
        Text(item.name, Modifier.padding(top = 8.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = c.text)
        Text("${item.location.label} · ${item.quantity} 件 · ${item.category.label}", fontSize = 14.sp, color = c.textMuted)
        Row(Modifier.padding(top = 4.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Bottom) {
            when {
                left > 0 -> {
                    Text("还剩 ", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = color)
                    Text("$left", fontSize = 52.sp, fontWeight = FontWeight.Bold, color = color)
                    Text(" 天", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = color)
                }
                left == 0L -> Text("今天到期", fontSize = 36.sp, fontWeight = FontWeight.Bold, color = color)
                else -> {
                    Text("已过期 ", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = color)
                    Text("${-left}", fontSize = 52.sp, fontWeight = FontWeight.Bold, color = color)
                    Text(" 天", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = color)
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(c.divider)
                    .semantics { contentDescription = "保质期已过去 ${(progress * 100).toInt()}%" },
            ) {
                Box(Modifier.fillMaxWidth(progress).height(8.dp).clip(RoundedCornerShape(4.dp)).background(bar))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${Fmt.shortDate(start, today)} ${if (item.productionDate != null) "生产" else "添加"}", fontSize = 12.sp, color = c.textMuted)
                Text("${Fmt.shortDate(expiry, today)} 到期", fontSize = 12.sp, color = c.textMuted)
            }
        }
    }
}

@Composable
private fun Details(item: Item, today: LocalDate, timeLabel: String, addedBy: String, onOpened: () -> Unit) {
    val c = Xj.colors
    Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface)) {
        val expiry = item.effectiveExpiry()
        InfoRow(XjIcons.Calendar, "到期日", value = Fmt.date(expiry), subtitle = if (expiry != item.expiryDate) "按开封时间提前了" else null)
        item.productionDate?.let {
            XDivider(Modifier.padding(start = 62.dp))
            InfoRow(XjIcons.Box, "生产日期", value = Fmt.date(it))
        }
        item.shelfLife?.let {
            XDivider(Modifier.padding(start = 62.dp))
            InfoRow(XjIcons.Clock, "保质期", value = it)
        }
        item.openedShelfDays?.let { days ->
            XDivider(Modifier.padding(start = 62.dp))
            val opened = item.openedDate
            if (opened == null) {
                InfoRow(XjIcons.Unlock, "开封后 $days 天内用完", subtitle = "还没开封") {
                    Text(
                        "我开封了",
                        Modifier.clip(RoundedCornerShape(18.dp)).background(c.tint).clickable(role = Role.Button, onClick = onOpened)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        color = c.link,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                InfoRow(XjIcons.Unlock, "已开封", value = "${Fmt.shortDate(opened, today)} · $days 天内用完")
            }
        }
        XDivider(Modifier.padding(start = 62.dp))
        val remind = if (item.remindDays == 0) "到期当天" else "提前 ${remindLabel(item.remindDays)}"
        InfoRow(XjIcons.Bell, "提醒", value = "$remind · $timeLabel")
        XDivider(Modifier.padding(start = 62.dp))
        InfoRow(XjIcons.User, "添加", value = "$addedBy · ${Fmt.shortDate(Fmt.dateOf(item.createdAt), today)}")
    }
}
