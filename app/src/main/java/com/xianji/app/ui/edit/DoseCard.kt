package com.xianji.app.ui.edit

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.xianji.app.R
import com.xianji.app.domain.Dose
import com.xianji.app.domain.DoseUnit
import com.xianji.app.reminder.MedicineAlarm
import com.xianji.app.reminder.Notifier
import com.xianji.app.ui.components.FieldLabel
import com.xianji.app.ui.components.SelectChip
import com.xianji.app.ui.components.XCard
import com.xianji.app.ui.components.XDivider
import com.xianji.app.ui.components.XSwitch
import com.xianji.app.ui.theme.Xj
import java.time.LocalTime

/** 药品的吃药提醒：每天几次、几点、每次多少、谁吃。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoseCard(s: EditState, vm: EditViewModel) {
    val c = Xj.colors
    val context = LocalContext.current
    var editing by remember { mutableStateOf<Int?>(null) }
    // 从系统设置回来时重新看一下权限
    var exact by remember { mutableStateOf(MedicineAlarm.canBeExact(context)) }
    var notifications by remember { mutableStateOf(Notifier.canPost(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        exact = MedicineAlarm.canBeExact(context)
        notifications = Notifier.canPost(context)
    }

    XCard(spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                FieldLabel(stringResource(R.string.dose_label))
                Text(stringResource(R.string.dose_hint), fontSize = 13.sp, color = c.textMuted)
            }
            val label = stringResource(R.string.dose_label)
            XSwitch(s.doseEnabled, vm::setDoseEnabled, Modifier.semantics { contentDescription = label })
        }
        if (!s.doseEnabled) return@XCard
        XDivider()
        Column {
            FieldLabel(stringResource(R.string.dose_times_label))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..Dose.MAX_TIMES).forEach { n ->
                    SelectChip(pluralStringResource(R.plurals.dose_count, n, n), s.doseTimes.size == n, { vm.setDoseCount(n) })
                }
            }
        }
        Column {
            FieldLabel(stringResource(R.string.dose_clock_label))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                s.doseTimes.forEachIndexed { index, time ->
                    SelectChip(Dose.label(time), true, { editing = index })
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FieldLabel(stringResource(R.string.dose_amount_label))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InputBox(
                    value = s.doseAmount,
                    onChange = vm::setDoseAmount,
                    description = stringResource(R.string.dose_amount_label),
                    hint = "1",
                    keyboard = KeyboardType.Decimal,
                    prefix = null,
                    width = 88.dp,
                )
                val count = if (s.doseAmount.toDoubleOrNull() == 1.0 || s.doseAmount.isEmpty()) 1 else 2
                Text(pluralStringResource(s.doseUnit.label, count), fontSize = 15.sp, color = c.text)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DoseUnit.entries.forEach { unit ->
                    SelectChip(pluralStringResource(unit.label, 2), s.doseUnit == unit, { vm.setDoseUnit(unit) })
                }
            }
        }
        if (s.people.size > 1) {
            Column {
                FieldLabel(stringResource(R.string.dose_for_label))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    s.people.forEach { p ->
                        SelectChip(if (p.isMe) stringResource(R.string.me) else p.name, s.doseFor == p.id, { vm.setDoseFor(p.id) })
                    }
                }
                Text(stringResource(R.string.dose_for_tip), fontSize = 13.sp, color = c.textMuted)
            }
        }
        if (!notifications) {
            Text(stringResource(R.string.dose_notify_off), fontSize = 13.sp, color = c.soonFg)
        } else if (!exact && Build.VERSION.SDK_INT >= 31) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.dose_exact_off), Modifier.weight(1f), fontSize = 13.sp, color = c.soonFg)
                Text(
                    stringResource(R.string.dose_exact_fix),
                    Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                            )
                        }
                    }.padding(horizontal = 12.dp, vertical = 10.dp),
                    color = c.link,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    editing?.let { index ->
        val time = s.doseTimes.getOrNull(index) ?: return@let
        DoseTimeDialog(time, onDismiss = { editing = null }) { vm.setDoseTime(index, it) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DoseTimeDialog(initial: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dose_pick_time)) },
        text = { TimePicker(state) },
        confirmButton = { TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)); onDismiss() }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
