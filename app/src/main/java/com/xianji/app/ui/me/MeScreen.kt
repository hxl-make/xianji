package com.xianji.app.ui.me

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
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
import com.xianji.app.AppLanguage
import com.xianji.app.AppLocale
import com.xianji.app.BuildConfig
import com.xianji.app.MainActivity
import com.xianji.app.R
import com.xianji.app.data.BackupCounts
import com.xianji.app.data.Category
import com.xianji.app.data.FamilyPrefs
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.Settings as AppSettings
import com.xianji.app.domain.Fmt
import com.xianji.app.domain.REMIND_OPTIONS
import com.xianji.app.domain.remindLabel
import com.xianji.app.reminder.Notifier
import com.xianji.app.reminder.ReminderScheduler
import com.xianji.app.ui.appViewModel
import com.xianji.app.ui.components.FieldLabel
import com.xianji.app.ui.components.InfoRow
import com.xianji.app.ui.components.PrimaryButton
import com.xianji.app.ui.components.SecondaryButton
import com.xianji.app.ui.components.SectionTitle
import com.xianji.app.ui.components.SelectChip
import com.xianji.app.ui.components.TitleHeader
import com.xianji.app.ui.components.XCard
import com.xianji.app.ui.components.XSwitch
import com.xianji.app.ui.family.MemberAvatar
import com.xianji.app.ui.res
import com.xianji.app.ui.shownName
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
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

    /** 存好语言再 [then]（重开界面），通知类别的名称也换成新语言。 */
    fun setLanguage(language: AppLanguage, then: () -> Unit) = viewModelScope.launch {
        c.settings.setLanguage(language)
        AppLocale.set(language)
        Notifier.createChannel(c.context)
        then()
    }

    fun rename(name: String) = viewModelScope.launch { c.familyManager.rename(name.trim()) }

    /** 读出相册里选的照片交给裁剪页，读出来了才 [then]。 */
    fun loadPhoto(uri: Uri, then: (Boolean) -> Unit) = viewModelScope.launch {
        val bitmap = c.photos.load(uri)
        c.pendingAvatar = bitmap
        then(bitmap != null)
    }

    fun resetAvatar() = viewModelScope.launch { c.familyManager.setAvatar(null) }
    fun clearData(then: () -> Unit) = viewModelScope.launch {
        c.clearLocalData()
        then()
    }

    fun exportBackup(uri: Uri, onDone: (Result<BackupCounts>) -> Unit) = viewModelScope.launch {
        onDone(c.backup.exportUri(c.context, uri))
    }

    fun importBackup(uri: Uri, onDone: (Result<BackupCounts>) -> Unit) = viewModelScope.launch {
        onDone(c.backup.importUri(c.context, uri))
    }
}

@Composable
fun MeScreen(tab: String, onOpenHistory: () -> Unit, onOpenAbout: () -> Unit, onCropAvatar: () -> Unit) {
    val vm = appViewModel { c, _ -> MeViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var notificationsOn by remember { mutableStateOf(Notifier.canPost(context)) }
    var editingTime by remember { mutableStateOf(false) }
    var editingDays by remember { mutableStateOf(false) }
    var editingName by remember { mutableStateOf(false) }
    var pickingLanguage by remember { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }
    var backupBusy by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val c = Xj.colors
    val s = state.settings
    val res = res()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { notificationsOn = Notifier.canPost(context) }
    fun openNotificationSettings() {
        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsOn = Notifier.canPost(context)
        if (!granted) openNotificationSettings()
    }
    // 系统的照片选择器，不用申请读取相册的权限
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            vm.loadPhoto(uri) { ok ->
                if (ok) onCropAvatar() else Toast.makeText(context, res.getString(R.string.avatar_load_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }
    val choosePhoto = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val exportBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            backupBusy = true
            vm.exportBackup(uri) { result ->
                backupBusy = false
                showBackup = false
                val msg = result.fold(
                    onSuccess = { res.getQuantityString(R.plurals.me_backup_exported, it.items, it.items) },
                    onFailure = { res.getString(R.string.me_backup_export_failed) },
                )
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val importBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            backupBusy = true
            vm.importBackup(uri) { result ->
                backupBusy = false
                showBackup = false
                val msg = result.fold(
                    onSuccess = { res.getQuantityString(R.plurals.me_backup_imported, it.items, it.items) },
                    onFailure = { res.getString(R.string.me_backup_import_failed) },
                )
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(Modifier.fillMaxSize().background(c.ground)) {
        TitleHeader(stringResource(R.string.tab_me))
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ProfileCard(
                state.family,
                onChoosePhoto = choosePhoto,
                onResetPhoto = vm::resetAvatar,
                onEditName = { editingName = true },
            )

            if (!notificationsOn) {
                XCard(spacing = 10.dp) {
                    Text(stringResource(R.string.me_notifications_off), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.soonFg)
                    PrimaryButton(stringResource(R.string.me_notifications_turn_on), {
                        if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else openNotificationSettings()
                    }, Modifier.fillMaxWidth())
                }
            }

            XCard {
                SectionTitle(stringResource(R.string.month_summary, Fmt.month(res, state.month)), Modifier.padding(horizontal = 0.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat(state.usedThisMonth, stringResource(R.string.me_stat_used), c.freshFg)
                    Stat(state.tossedThisMonth, stringResource(R.string.me_stat_wasted), c.expiredFg)
                    Stat(state.activeCount, stringResource(R.string.me_stat_active), c.text)
                }
            }

            MoneyAndReport()

            Section(stringResource(R.string.me_section_reminders)) {
                InfoRow(XjIcons.Clock, stringResource(R.string.me_daily_time), value = s.timeLabel, onClick = { editingTime = true })
                InfoRow(
                    XjIcons.Bell,
                    stringResource(R.string.me_remind_ahead),
                    subtitle = listOf(Category.FOOD, Category.MEDICINE, Category.COSMETIC)
                        .joinToString(" · ") { "${res.getString(it.label)} ${remindLabel(res, s.remindDaysFor(it))}" },
                    onClick = { editingDays = true },
                )
                InfoRow(XjIcons.Calendar, stringResource(R.string.me_day_of)) {
                    XSwitch(s.dayOfReminder, vm::setDayOf)
                }
                InfoRow(XjIcons.Check, stringResource(R.string.me_check_now), subtitle = stringResource(R.string.me_check_now_text), onClick = {
                    vm.checkNow()
                    Toast.makeText(context, res.getString(R.string.me_checked), Toast.LENGTH_SHORT).show()
                })
            }

            Section(stringResource(R.string.me_section_general)) {
                InfoRow(
                    XjIcons.Check,
                    stringResource(R.string.history_title),
                    value = pluralStringResource(R.plurals.me_item_count, state.handledTotal, state.handledTotal),
                    onClick = onOpenHistory,
                )
                InfoRow(
                    XjIcons.Download,
                    stringResource(R.string.me_backup),
                    subtitle = stringResource(R.string.me_backup_text),
                    onClick = { showBackup = true },
                )
                InfoRow(XjIcons.Globe, stringResource(R.string.me_language), value = languageName(s.language), onClick = { pickingLanguage = true })
                InfoRow(XjIcons.Battery, stringResource(R.string.me_battery), subtitle = stringResource(R.string.me_battery_text), onClick = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                })
            }

            Section(stringResource(R.string.me_section_about)) {
                InfoRow(XjIcons.Info, stringResource(R.string.me_about), value = BuildConfig.VERSION_NAME, onClick = onOpenAbout)
                InfoRow(XjIcons.Mail, stringResource(R.string.me_feedback), subtitle = stringResource(R.string.me_feedback_text), onClick = {
                    sendFeedback(context)
                })
                InfoRow(
                    XjIcons.Trash,
                    stringResource(R.string.me_clear),
                    subtitle = stringResource(R.string.me_clear_text),
                    danger = true,
                    onClick = { confirmClear = true },
                )
            }
        }
    }

    if (editingTime) TimeDialog(s.hour, s.minute, onDismiss = { editingTime = false }, onPick = vm::setTime)
    if (editingDays) RemindDaysDialog(s, onDismiss = { editingDays = false }, onSet = vm::setRemindDays)
    if (editingName) NameDialog(state.family.myName, onDismiss = { editingName = false }, onSave = vm::rename)
    if (pickingLanguage) {
        LanguageDialog(s.language, onDismiss = { pickingLanguage = false }) { language ->
            pickingLanguage = false
            if (language != s.language) vm.setLanguage(language) { context.findActivity()?.let { MainActivity.restart(it, tab) } }
        }
    }
    if (showBackup) {
        BackupDialog(
            busy = backupBusy,
            onDismiss = { if (!backupBusy) showBackup = false },
            onExport = { exportBackupLauncher.launch("xianji-backup-${LocalDate.now()}.zip") },
            onImport = { importBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
        )
    }
    if (confirmClear) {
        ClearDataDialog(state.family.family?.name, onDismiss = { confirmClear = false }) {
            confirmClear = false
            vm.clearData { Toast.makeText(context, res.getString(R.string.me_clear_done), Toast.LENGTH_SHORT).show() }
        }
    }
}

/** 头像 + 称呼。点头像换照片，点称呼改称呼。 */
@Composable
private fun ProfileCard(prefs: FamilyPrefs, onChoosePhoto: () -> Unit, onResetPhoto: () -> Unit, onEditName: () -> Unit) {
    val c = Xj.colors
    var menuOpen by remember { mutableStateOf(false) }
    val changePhoto = stringResource(R.string.avatar_change)
    XCard {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                Box(
                    Modifier.clip(CircleShape)
                        .clickable(role = Role.Button) { if (prefs.myAvatar == null) onChoosePhoto() else menuOpen = true }
                        .semantics { contentDescription = changePhoto },
                ) {
                    MemberAvatar(prefs.shownName(), prefs.myId, isMe = true, size = 64.dp, avatar = prefs.myAvatar)
                }
                Box(
                    Modifier.align(Alignment.BottomEnd).size(24.dp).clip(CircleShape).background(c.surface).padding(2.dp)
                        .clip(CircleShape).background(c.control),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(XjIcons.Camera, null, Modifier.size(14.dp), tint = c.text)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.avatar_pick)) }, onClick = { menuOpen = false; onChoosePhoto() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.avatar_reset)) }, onClick = { menuOpen = false; onResetPhoto() })
                }
            }
            Column(Modifier.weight(1f)) {
                val family = prefs.family
                Row(
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onEditName).padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(prefs.shownName(), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.text)
                    Icon(XjIcons.Edit, stringResource(R.string.me_edit_name), Modifier.size(16.dp), tint = c.textMuted)
                }
                Text(
                    if (family != null) stringResource(R.string.me_member_of, family.name) else stringResource(R.string.me_local_only),
                    fontSize = 13.sp,
                    color = c.textMuted,
                )
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Xj.colors.surface).padding(vertical = 6.dp)) {
        SectionTitle(title, Modifier.padding(start = 10.dp, top = 8.dp, bottom = 4.dp))
        content()
    }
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

/** 语言选项的名字：「中文」「English」总是用它自己的语言写，换错了也认得回来。 */
@Composable
private fun languageName(language: AppLanguage): String = when (language) {
    AppLanguage.SYSTEM -> stringResource(R.string.language_system)
    AppLanguage.CHINESE -> "简体中文"
    AppLanguage.ENGLISH -> "English"
}

@Composable
private fun LanguageDialog(current: AppLanguage, onDismiss: () -> Unit, onPick: (AppLanguage) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.me_language)) },
        text = {
            Column {
                AppLanguage.entries.forEach { language ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .selectable(selected = language == current, role = Role.RadioButton) { onPick(language) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = language == current, onClick = null)
                        Text(languageName(language), Modifier.padding(start = 8.dp), fontSize = 16.sp, color = Xj.colors.text)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun NameDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(current) }
    var tried by remember { mutableStateOf(false) }
    val nameError = tried && name.isBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.me_edit_name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.me_name_dialog_text), fontSize = 13.sp, color = Xj.colors.textMuted)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(8) },
                    label = { Text("${stringResource(R.string.my_name_label)} *") },
                    placeholder = { Text(stringResource(R.string.my_name_hint)) },
                    isError = nameError,
                    supportingText = if (nameError) { { Text(stringResource(R.string.error_need_my_name)) } } else null,
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    name.isBlank() -> tried = true
                    name.trim() == current -> onDismiss()
                    else -> { onSave(name); onDismiss() }
                }
            }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun BackupDialog(busy: Boolean, onDismiss: () -> Unit, onExport: () -> Unit, onImport: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.me_backup)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.me_backup_body), fontSize = 14.sp, color = Xj.colors.textSoft)
                PrimaryButton(
                    stringResource(if (busy) R.string.me_backup_busy else R.string.me_backup_export),
                    onExport,
                    Modifier.fillMaxWidth(),
                    enabled = !busy,
                    icon = XjIcons.Download,
                )
                SecondaryButton(
                    stringResource(R.string.me_backup_import),
                    onImport,
                    Modifier.fillMaxWidth(),
                    enabled = !busy,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ClearDataDialog(familyName: String?, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val c = Xj.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(XjIcons.Alert, null, tint = c.danger) },
        title = { Text(stringResource(R.string.me_clear_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.me_clear_body))
                if (familyName != null) Text(stringResource(R.string.me_clear_family, familyName), fontWeight = FontWeight.Bold)
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.me_clear_confirm), color = c.danger) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(hour: Int, minute: Int, onDismiss: () -> Unit, onPick: (Int, Int) -> Unit) {
    val state = rememberTimePickerState(initialHour = hour, initialMinute = minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.me_daily_time)) },
        text = { TimePicker(state) },
        confirmButton = { TextButton(onClick = { onPick(state.hour, state.minute); onDismiss() }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemindDaysDialog(s: AppSettings, onDismiss: () -> Unit, onSet: (Category, Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.me_remind_ahead)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.me_remind_ahead_hint), fontSize = 13.sp, color = Xj.colors.textMuted)
                Category.entries.forEach { cat ->
                    Column {
                        FieldLabel(stringResource(cat.label))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            REMIND_OPTIONS.forEach { d -> SelectChip(remindLabel(res(), d), s.remindDaysFor(cat) == d, { onSet(cat, d) }) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } },
    )
}

/** 打开邮件 App 写反馈，正文里带上版本和机型，方便查问题。 */
private fun sendFeedback(context: Context) {
    val res = context.resources
    val subject = res.getString(R.string.feedback_subject, BuildConfig.VERSION_NAME)
    val body = res.getString(R.string.feedback_body, BuildConfig.VERSION_NAME, "${Build.MANUFACTURER} ${Build.MODEL}", Build.VERSION.RELEASE)
    val uri = Uri.parse("mailto:${BuildConfig.FEEDBACK_EMAIL}?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}")
    val intent = Intent(Intent.ACTION_SENDTO, uri)
        .putExtra(Intent.EXTRA_SUBJECT, subject)
        .putExtra(Intent.EXTRA_TEXT, body)
    if (BuildConfig.FEEDBACK_EMAIL.isNotEmpty()) intent.putExtra(Intent.EXTRA_EMAIL, arrayOf(BuildConfig.FEEDBACK_EMAIL))
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, res.getString(R.string.me_no_email_app), Toast.LENGTH_SHORT).show()
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
