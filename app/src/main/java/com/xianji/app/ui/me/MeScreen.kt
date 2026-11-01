package com.xianji.app.ui.me

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.xianji.app.AppContainer
import com.xianji.app.data.Category
import com.xianji.app.data.FamilyPrefs
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.Settings as AppSettings
import com.xianji.app.domain.REMIND_OPTIONS
import com.xianji.app.domain.remindLabel
import com.xianji.app.reminder.Notifier
import com.xianji.app.reminder.ReminderScheduler
import com.xianji.app.ui.appViewModel
import com.xianji.app.ui.components.FieldLabel
import com.xianji.app.ui.components.IconBadge
import com.xianji.app.ui.components.InfoRow
import com.xianji.app.ui.components.PrimaryButton
import com.xianji.app.ui.components.SectionTitle
import com.xianji.app.ui.components.SelectChip
import com.xianji.app.ui.components.TitleHeader
import com.xianji.app.ui.components.XCard
import com.xianji.app.ui.components.XDivider
import com.xianji.app.ui.components.XSwitch
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth
import java.time.ZoneId

data class MeState(
    val settings: AppSettings = AppSettings(),
    val family: FamilyPrefs = FamilyPrefs(),
    val month: Int = YearMonth.now().monthValue,
    val activeCount: Int = 0,
    val usedThisMonth: Int = 0,
    val tossedThisMonth: Int = 0,
    val handledTotal: Int = 0,
)

class MeViewModel(private val c: AppContainer) : ViewModel() {
    private val month = YearMonth.now()
    private val zone = ZoneId.systemDefault()
    private val from = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    private val to = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()

    val state: StateFlow<MeState> = combine(
        combine(c.settings.settings, c.family.prefs) { s, f -> s to f },
        c.items.observeActive(),
        c.items.observeHandledCount(ItemStatus.USED, from, to),
        c.items.observeHandledCount(ItemStatus.DISCARDED, from, to),
        c.items.observeHandledTotal(),
    ) { (s, f), active, used, tossed, handled ->
        MeState(s, f, month.monthValue, active.size, used, tossed, handled)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MeState())

    fun setTime(hour: Int, minute: Int) = viewModelScope.launch {
        c.settings.setTime(hour, minute)
        ReminderScheduler.schedule(c.context, hour, minute, replace = true)
    }

    fun setDayOf(enabled: Boolean) = viewModelScope.launch { c.settings.setDayOfReminder(enabled) }
    fun setRemindDays(category: Category, days: Int) = viewModelScope.launch { c.settings.setRemindDays(category, days) }
    fun checkNow() = ReminderScheduler.runNow(c.context)
}

@Composable
fun MeScreen(onOpenHistory: () -> Unit) {
    val vm = appViewModel { c, _ -> MeViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var notificationsOn by remember { mutableStateOf(Notifier.canPost(context)) }
    var editingTime by remember { mutableStateOf(false) }
    var editingDays by remember { mutableStateOf(false) }
    val c = Xj.colors
    val s = state.settings

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { notificationsOn = Notifier.canPost(context) }
    fun openNotificationSettings() {
        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsOn = Notifier.canPost(context)
        if (!granted) openNotificationSettings()
    }

    Column(Modifier.fillMaxSize().background(c.ground)) {
        TitleHeader("我的")
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            XCard {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    IconBadge(XjIcons.User, size = 60.dp, tint = c.textMuted)
                    Column {
                        val family = state.family.family
                        Text(state.family.displayName, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text)
                        Text(
                            if (family != null) "「${family.name}」的成员 · 和家人自动同步" else "数据保存在这台手机上",
                            fontSize = 13.sp,
                            color = c.textMuted,
                        )
                    }
                }
            }

            if (!notificationsOn) {
                XCard(spacing = 10.dp) {
                    Text("通知没打开，快过期时收不到提醒", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.soonFg)
                    PrimaryButton("打开通知", {
                        if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else openNotificationSettings()
                    }, Modifier.fillMaxWidth())
                }
            }

            XCard {
                SectionTitle("${state.month} 月小结", Modifier.padding(horizontal = 0.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat(state.usedThisMonth, "按时用完", c.freshFg)
                    Stat(state.tossedThisMonth, "浪费", c.expiredFg)
                    Stat(state.activeCount, "正在保存", c.text)
                }
            }

            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface).padding(vertical = 6.dp)) {
                SectionTitle("提醒", Modifier.padding(start = 10.dp, top = 8.dp, bottom = 4.dp))
                InfoRow(XjIcons.Clock, "每天提醒时间", value = s.timeLabel, onClick = { editingTime = true })
                InfoRow(
                    XjIcons.Bell,
                    "提前几天提醒",
                    subtitle = "食品 ${remindLabel(s.remindDaysFor(Category.FOOD))} · 药品 ${remindLabel(s.remindDaysFor(Category.MEDICINE))} · 化妆品 ${remindLabel(s.remindDaysFor(Category.COSMETIC))}",
                    onClick = { editingDays = true },
                )
                InfoRow(XjIcons.Calendar, "到期当天再提醒一次") {
                    XSwitch(s.dayOfReminder, vm::setDayOf)
                }
                InfoRow(XjIcons.Check, "现在检查一次", subtitle = "有需要处理的物品会马上通知你", onClick = {
                    vm.checkNow()
                    Toast.makeText(context, "已检查", Toast.LENGTH_SHORT).show()
                })
            }

            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface).padding(vertical = 6.dp)) {
                SectionTitle("物品与设置", Modifier.padding(start = 10.dp, top = 8.dp, bottom = 4.dp))
                InfoRow(XjIcons.Check, "已处理的物品", value = "${state.handledTotal} 件", onClick = onOpenHistory)
                InfoRow(XjIcons.Battery, "提醒收不到？", subtitle = "在系统设置里允许鲜记后台运行", onClick = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                })
                InfoRow(XjIcons.Info, "关于鲜记", value = com.xianji.app.BuildConfig.VERSION_NAME)
            }
        }
    }

    if (editingTime) TimeDialog(s.hour, s.minute, onDismiss = { editingTime = false }, onPick = vm::setTime)
    if (editingDays) RemindDaysDialog(s, onDismiss = { editingDays = false }, onSet = vm::setRemindDays)
}

@Composable
private fun RowScope.Stat(count: Int, label: String, color: Color) {
    val c = Xj.colors
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(c.field).padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Text("$count", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 13.sp, color = c.textSoft)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(hour: Int, minute: Int, onDismiss: () -> Unit, onPick: (Int, Int) -> Unit) {
    val state = rememberTimePickerState(initialHour = hour, initialMinute = minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("每天提醒时间") },
        text = { TimePicker(state) },
        confirmButton = { TextButton(onClick = { onPick(state.hour, state.minute); onDismiss() }) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemindDaysDialog(s: AppSettings, onDismiss: () -> Unit, onSet: (Category, Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("提前几天提醒") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("新添加的物品按这里的天数提醒，每件物品也能单独改。", fontSize = 13.sp, color = Xj.colors.textMuted)
                Category.entries.forEach { cat ->
                    Column {
                        FieldLabel(cat.label)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            REMIND_OPTIONS.forEach { d -> SelectChip(remindLabel(d), s.remindDaysFor(cat) == d, { onSet(cat, d) }) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } },
    )
}
