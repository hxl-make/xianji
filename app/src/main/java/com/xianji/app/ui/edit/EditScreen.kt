package com.xianji.app.ui.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xianji.app.data.Category
import com.xianji.app.data.Location
import com.xianji.app.domain.Fmt
import com.xianji.app.domain.REMIND_OPTIONS
import com.xianji.app.domain.ShelfUnit
import com.xianji.app.domain.daysBadge
import com.xianji.app.domain.freshnessOf
import com.xianji.app.domain.remindLabel
import com.xianji.app.ui.appViewModel
import com.xianji.app.ui.components.BackHeader
import com.xianji.app.ui.components.BottomActionBar
import com.xianji.app.ui.components.CircleIconButton
import com.xianji.app.ui.components.FieldLabel
import com.xianji.app.ui.components.ItemThumb
import com.xianji.app.ui.components.PrimaryButton
import com.xianji.app.ui.components.SelectChip
import com.xianji.app.ui.components.StatusPill
import com.xianji.app.ui.components.XCard
import com.xianji.app.ui.components.XDivider
import com.xianji.app.ui.components.XSwitch
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

private enum class DateField { EXPIRY, PRODUCTION }

private val OPENED_OPTIONS = listOf(7, 14, 30, 90, 180)

@Composable
fun EditScreen(itemId: Long?, photoResult: String?, onPhotoConsumed: () -> Unit, onBack: () -> Unit, onTakePhoto: () -> Unit) {
    val vm = appViewModel { c, _ -> EditViewModel(c.items, c.settings, c.family, c.photos, c.pendingScan.also { c.pendingScan = null }, itemId) }
    val s by vm.state.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf<DateField?>(null) }

    LaunchedEffect(photoResult) {
        if (photoResult != null) {
            vm.setPhoto(photoResult)
            onPhotoConsumed()
        }
    }
    LaunchedEffect(s.saved) { if (s.saved) onBack() }

    Column(Modifier.fillMaxSize().background(Xj.colors.ground).imePadding()) {
        BackHeader(if (s.isNew) "确认信息" else "编辑物品", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (s.loaded) {
                DateCard(s, vm) { picking = it }
                InfoCard(s, vm, onTakePhoto)
                RemindCard(s, vm)
            }
        }
        BottomActionBar {
            PrimaryButton("保存", vm::save, Modifier.weight(1f), enabled = s.canSave)
        }
    }

    picking?.let { field ->
        DatePickDialog(
            initial = if (field == DateField.EXPIRY) s.expiryDate else s.productionDate,
            onDismiss = { picking = null },
            onPick = { if (field == DateField.EXPIRY) vm.setExpiry(it) else vm.setProduction(it) },
        )
    }
}

@Composable
private fun DateCard(s: EditState, vm: EditViewModel, onPick: (DateField) -> Unit) {
    val c = Xj.colors
    val today = LocalDate.now()
    XCard {
        if (s.scanNote != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(XjIcons.Scan, null, Modifier.size(16.dp), tint = if (s.scanFound) c.textMuted else c.soonFg)
                Text(
                    if (s.scanFound) "从照片识别到 · ${s.scanNote}" else "没有识别到日期，请手动填写",
                    fontSize = 13.sp,
                    color = if (s.scanFound) c.textMuted else c.soonFg,
                )
            }
        }
        Segmented(
            options = listOf("到期日", "生产日期 + 保质期"),
            selected = s.dateMode.ordinal,
            onSelect = { vm.setDateMode(DateMode.entries[it]) },
        )
        when (s.dateMode) {
            DateMode.EXPIRY -> {
                val expiry = s.expiryDate
                if (expiry == null) {
                    Row(
                        Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(12.dp)).background(c.tint)
                            .clickable(role = Role.Button) { onPick(DateField.EXPIRY) },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(XjIcons.Calendar, null, Modifier.size(20.dp), tint = c.link)
                        Spacer(Modifier.width(8.dp))
                        Text("选择到期日", color = c.link, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    ResultBox(expiry, today, s.remindDays, caption = null) { onPick(DateField.EXPIRY) }
                }
            }
            DateMode.PRODUCTION -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FieldLabel("生产日期")
                    DateButton(s.productionDate) { onPick(DateField.PRODUCTION) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    FieldLabel("保质期")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NumberField(s.shelfAmount, vm::setShelfAmount, "保质期数字")
                        ShelfUnit.entries.forEach { unit -> SelectChip(unit.label, s.shelfUnit == unit, { vm.setShelfUnit(unit) }) }
                    }
                }
                s.computedExpiry?.let { ResultBox(it, today, s.remindDays, caption = "按生产日期 + 保质期自动推算", onChange = null) }
            }
        }
    }
}

@Composable
private fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = Xj.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(c.field).padding(3.dp)) {
        options.forEachIndexed { index, label ->
            val on = index == selected
            Box(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(8.dp)).background(if (on) c.surface else c.field)
                    .selectable(selected = on, role = Role.Tab) { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = if (on) c.text else c.textMuted)
            }
        }
    }
}

@Composable
private fun ResultBox(expiry: LocalDate, today: LocalDate, remindDays: Int, caption: String?, onChange: (() -> Unit)?) {
    val c = Xj.colors
    val left = ChronoUnit.DAYS.between(today, expiry)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.tint).padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("到期日", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.link)
            Text(Fmt.date(expiry), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = c.text)
            if (caption != null) Text(caption, fontSize = 12.sp, color = c.textSoft)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            StatusPill(daysBadge(left), freshnessOf(left, remindDays))
            if (onChange != null) {
                Text(
                    "修改日期",
                    Modifier.clickable(role = Role.Button, onClick = onChange).padding(horizontal = 4.dp, vertical = 12.dp),
                    color = c.link,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun DateButton(date: LocalDate?, onClick: () -> Unit) {
    val c = Xj.colors
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).background(c.field)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(XjIcons.Calendar, null, Modifier.size(18.dp), tint = c.textMuted)
        Text(date?.let(Fmt::date) ?: "选择日期", fontSize = 16.sp, color = if (date == null) c.textMuted else c.text)
    }
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, description: String) {
    val c = Xj.colors
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = TextStyle(fontSize = 16.sp, color = c.text, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(c.primary),
        modifier = Modifier.width(72.dp).height(44.dp).clip(RoundedCornerShape(10.dp)).background(c.field)
            .semantics { contentDescription = description },
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (value.isEmpty()) Text("数字", color = c.textMuted, fontSize = 16.sp)
                inner()
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InfoCard(s: EditState, vm: EditViewModel, onTakePhoto: () -> Unit) {
    val c = Xj.colors
    XCard(spacing = 10.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
            PhotoSlot(s.photoPath, s.category, onTakePhoto)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FieldLabel("名称")
                BasicTextField(
                    value = s.name,
                    onValueChange = vm::setName,
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 16.sp, color = c.text),
                    cursorBrush = SolidColor(c.primary),
                    modifier = Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).background(c.field)
                        .semantics { contentDescription = "名称" },
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                            if (s.name.isEmpty()) Text("比如：牛奶、面包", color = c.textMuted, fontSize = 16.sp)
                            inner()
                        }
                    },
                )
            }
        }
        Column {
            FieldLabel("分类")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Category.entries.forEach { cat -> SelectChip(cat.label, s.category == cat, { vm.setCategory(cat) }) }
            }
        }
        Column {
            FieldLabel("放在哪")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Location.entries.forEach { loc -> SelectChip(loc.label, s.location == loc, { vm.setLocation(loc) }) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            FieldLabel("数量", Modifier.weight(1f))
            CircleIconButton(XjIcons.Minus, "减少", { vm.changeQuantity(-1) }, background = c.field, enabled = s.quantity > 1)
            Text("${s.quantity}", Modifier.width(44.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.text, textAlign = TextAlign.Center)
            CircleIconButton(XjIcons.Plus, "增加", { vm.changeQuantity(1) }, background = c.field)
        }
    }
}

@Composable
private fun PhotoSlot(photoPath: String?, category: Category, onTakePhoto: () -> Unit) {
    val c = Xj.colors
    Box(
        Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onTakePhoto)
            .semantics { contentDescription = if (photoPath == null) "拍商品图" else "换一张商品图" },
    ) {
        if (photoPath != null) {
            ItemThumb(photoPath, category, 72.dp)
            Text(
                "换图",
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(c.toastBg.copy(alpha = 0.6f)).padding(vertical = 2.dp),
                color = c.toastFg,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
            )
        } else {
            Column(
                Modifier.fillMaxSize().border(1.5.dp, c.divider, RoundedCornerShape(12.dp)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(XjIcons.Camera, null, Modifier.size(22.dp), tint = c.accent)
                Text("拍商品图", fontSize = 11.sp, color = c.textMuted)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemindCard(s: EditState, vm: EditViewModel) {
    val c = Xj.colors
    XCard(spacing = 10.dp) {
        Column {
            FieldLabel("提前多久提醒")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (REMIND_OPTIONS + s.remindDays).distinct().sorted().forEach { d ->
                    SelectChip(remindLabel(d), s.remindDays == d, { vm.setRemind(d) })
                }
            }
            val prefix = if (s.remindDays == s.remindDefault) "${s.category.label}默认" else "已改为"
            val what = if (s.remindDays == 0) "到期当天提醒" else "提前 ${s.remindDays} 天提醒"
            Text("$prefix$what，每天 ${s.timeLabel}", fontSize = 13.sp, color = c.textMuted)
        }
        XDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                FieldLabel("开封后另算保质期")
                Text("酱料、牛奶、化妆品开封后会变短", fontSize = 13.sp, color = c.textMuted)
            }
            XSwitch(s.openedEnabled, vm::setOpenedEnabled, Modifier.semantics { contentDescription = "开封后另算保质期" })
        }
        if (s.openedEnabled) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (OPENED_OPTIONS + s.openedDays).distinct().sorted().forEach { d ->
                    SelectChip("$d 天内用完", s.openedDays == d, { vm.setOpenedDays(d) })
                }
            }
            Text("开封那天在详情页点「我开封了」，到期日会自动提前", fontSize = 13.sp, color = c.textMuted)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatePickDialog(initial: LocalDate?, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val start = (initial ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val state = rememberDatePickerState(initialSelectedDateMillis = start)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(java.time.Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onDismiss()
            }) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    ) {
        DatePicker(state = state)
    }
}
