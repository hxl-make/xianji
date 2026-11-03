package com.xianji.app.ui.edit

import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xianji.app.R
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
import com.xianji.app.ui.explanation
import com.xianji.app.ui.res
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import com.xianji.app.ui.unitName
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

private enum class DateField { EXPIRY, PRODUCTION }

private val OPENED_OPTIONS = listOf(7, 14, 30, 90, 180)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EditScreen(itemId: Long?, photoResult: String?, onPhotoConsumed: () -> Unit, onBack: () -> Unit, onTakePhoto: () -> Unit) {
    val vm = appViewModel { c, _ -> EditViewModel(c.items, c.settings, c.family, c.photos, c.members, c.pendingScan.also { c.pendingScan = null }, itemId) }
    val s by vm.state.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf<DateField?>(null) }
    val missing = if (s.loaded) s.missingFields else emptyList()
    val resources = res()
    val names = missing.joinToString(stringResource(R.string.name_separator)) { resources.getString(it.label) }
    val summary = stringResource(R.string.edit_missing_fields, names)
    val locateLabel = stringResource(R.string.edit_locate_missing)
    val firstMissing = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val errorColor = Xj.colors.expiredFg
    val borderAlpha = if (missing.isEmpty()) null else {
        rememberInfiniteTransition(label = "Missing fields").animateFloat(
            initialValue = 0.4f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 1500, easing = EaseInOutSine), RepeatMode.Reverse),
            label = "Border opacity",
        )
    }
    fun missingOutline(radius: Dp): Modifier = Modifier.drawWithCache {
        val stroke = Stroke(1.5.dp.toPx())
        val halfStroke = stroke.width / 2
        val corner = CornerRadius(radius.toPx() - halfStroke)
        onDrawBehind {
            inset(halfStroke) {
                drawRoundRect(errorColor, cornerRadius = corner, alpha = borderAlpha?.value ?: 1f, style = stroke)
            }
        }
    }
    fun markMissing(field: RequiredField): Modifier {
        if (field !in missing) return Modifier
        val target = if (field == missing.first()) Modifier.bringIntoViewRequester(firstMissing) else Modifier
        val message = resources.getString(R.string.edit_missing_fields, resources.getString(field.label))
        val radius = if (field == RequiredField.EXPIRY) 12.dp else 10.dp
        return target.then(missingOutline(radius))
            .semantics { error(message) }
    }

    LaunchedEffect(photoResult) {
        if (photoResult != null) {
            vm.setPhoto(photoResult)
            onPhotoConsumed()
        }
    }
    LaunchedEffect(s.saved) { if (s.saved) onBack() }

    Column(Modifier.fillMaxSize().background(Xj.colors.ground).imePadding()) {
        BackHeader(stringResource(if (s.isNew) R.string.edit_title_new else R.string.edit_title_edit), onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (s.loaded) {
                DateCard(s, vm, ::markMissing) { picking = it }
                InfoCard(s, vm, markMissing(RequiredField.NAME), onTakePhoto)
                if (s.category == Category.MEDICINE) DoseCard(s, vm)
                PriceCard(s, vm)
                RemindCard(s, vm)
            }
        }
        BottomActionBar {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (missing.isEmpty()) {
                    PrimaryButton(stringResource(R.string.save), vm::save, Modifier.fillMaxWidth(), enabled = s.canSave)
                } else {
                    Row(
                        Modifier.fillMaxWidth().background(Xj.colors.field, RoundedCornerShape(10.dp))
                            .then(missingOutline(10.dp)).semantics { liveRegion = LiveRegionMode.Polite }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(XjIcons.Info, null, Modifier.size(16.dp), tint = errorColor)
                        Text(summary, color = Xj.colors.textSoft, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    PrimaryButton(
                        stringResource(R.string.save),
                        onClick = {
                            scope.launch { firstMissing.bringIntoView() }
                        },
                        modifier = Modifier.fillMaxWidth().semantics {
                            stateDescription = summary
                            onClick(label = locateLabel, action = null)
                        },
                        container = Xj.colors.control,
                        content = Xj.colors.textMuted,
                    )
                }
            }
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
private fun DateCard(s: EditState, vm: EditViewModel, markMissing: (RequiredField) -> Modifier, onPick: (DateField) -> Unit) {
    val c = Xj.colors
    val today = LocalDate.now()
    XCard {
        val scan = s.scanResult
        if (scan != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(XjIcons.Scan, null, Modifier.size(16.dp), tint = if (s.scanFound) c.textMuted else c.soonFg)
                Text(
                    if (s.scanFound) stringResource(R.string.edit_scan_found, scan.explanation(res())) else stringResource(R.string.edit_scan_none),
                    fontSize = 13.sp,
                    color = if (s.scanFound) c.textMuted else c.soonFg,
                )
            }
        }
        Segmented(
            options = listOf(stringResource(R.string.detail_expiry_date), stringResource(R.string.edit_mode_production)),
            selected = s.dateMode.ordinal,
            onSelect = { vm.setDateMode(DateMode.entries[it]) },
        )
        when (s.dateMode) {
            DateMode.EXPIRY -> {
                val expiry = s.expiryDate
                if (expiry == null) {
                    Row(
                        Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(12.dp)).background(c.tint)
                            .then(markMissing(RequiredField.EXPIRY))
                            .clickable(role = Role.Button) { onPick(DateField.EXPIRY) },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(XjIcons.Calendar, null, Modifier.size(20.dp), tint = c.link)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.edit_pick_expiry), color = c.link, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    ResultBox(expiry, today, s.remindDays, caption = null) { onPick(DateField.EXPIRY) }
                }
                if (s.productionDate != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FieldLabel(stringResource(R.string.production_date))
                        DateButton(s.productionDate) { onPick(DateField.PRODUCTION) }
                    }
                }
            }
            DateMode.PRODUCTION -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FieldLabel(stringResource(R.string.production_date))
                    DateButton(s.productionDate, markMissing(RequiredField.PRODUCTION)) { onPick(DateField.PRODUCTION) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    FieldLabel(stringResource(R.string.shelf_life))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NumberField(s.shelfAmount, vm::setShelfAmount, stringResource(R.string.edit_shelf_amount), markMissing(RequiredField.SHELF_AMOUNT))
                        ShelfUnit.entries.forEach { unit -> SelectChip(unit.unitName(res()), s.shelfUnit == unit, { vm.setShelfUnit(unit) }) }
                    }
                }
                s.computedExpiry?.let { ResultBox(it, today, s.remindDays, caption = stringResource(R.string.edit_computed_caption), onChange = null) }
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
            Text(stringResource(R.string.detail_expiry_date), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.link)
            Text(Fmt.date(res(), expiry), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = c.text)
            if (caption != null) Text(caption, fontSize = 12.sp, color = c.textSoft)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            StatusPill(daysBadge(res(), left), freshnessOf(left, remindDays))
            if (onChange != null) {
                Text(
                    stringResource(R.string.edit_change_date),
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
private fun DateButton(date: LocalDate?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = Xj.colors
    val text = date?.let { Fmt.date(res(), it) } ?: stringResource(R.string.edit_pick_date)
    val description = stringResource(R.string.production_date) + stringResource(R.string.colon_separator) + text
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).background(c.field).then(modifier)
            .semantics { contentDescription = description }
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(XjIcons.Calendar, null, Modifier.size(18.dp), tint = c.textMuted)
        Text(text, fontSize = 16.sp, color = if (date == null) c.textMuted else c.text)
    }
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, description: String, modifier: Modifier) {
    val c = Xj.colors
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = TextStyle(fontSize = 16.sp, color = c.text, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(c.primary),
        modifier = Modifier.width(72.dp).height(44.dp).clip(RoundedCornerShape(10.dp)).background(c.field).then(modifier)
            .semantics { contentDescription = description },
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (value.isEmpty()) Text(stringResource(R.string.edit_number_hint), color = c.textMuted, fontSize = 16.sp)
                inner()
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InfoCard(s: EditState, vm: EditViewModel, nameModifier: Modifier, onTakePhoto: () -> Unit) {
    val c = Xj.colors
    XCard(spacing = 10.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
            PhotoSlot(s.photoPath, s.category, onTakePhoto)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val nameLabel = stringResource(R.string.edit_name)
                FieldLabel(nameLabel)
                BasicTextField(
                    value = s.name,
                    onValueChange = vm::setName,
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 16.sp, color = c.text),
                    cursorBrush = SolidColor(c.primary),
                    modifier = Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).background(c.field).then(nameModifier)
                        .semantics { contentDescription = nameLabel },
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                            if (s.name.isEmpty()) Text(stringResource(R.string.edit_name_hint), color = c.textMuted, fontSize = 16.sp)
                            inner()
                        }
                    },
                )
            }
        }
        Column {
            FieldLabel(stringResource(R.string.edit_category))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Category.entries.forEach { cat -> SelectChip(stringResource(cat.label), s.category == cat, { vm.setCategory(cat) }) }
            }
        }
        Column {
            FieldLabel(stringResource(R.string.edit_location))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Location.entries.forEach { loc -> SelectChip(stringResource(loc.label), s.location == loc, { vm.setLocation(loc) }) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            FieldLabel(stringResource(R.string.edit_quantity), Modifier.weight(1f))
            CircleIconButton(XjIcons.Minus, stringResource(R.string.edit_decrease), { vm.changeQuantity(-1) }, background = c.field, enabled = s.quantity > 1)
            Text("${s.quantity}", Modifier.width(44.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.text, textAlign = TextAlign.Center)
            CircleIconButton(XjIcons.Plus, stringResource(R.string.edit_increase), { vm.changeQuantity(1) }, background = c.field)
        }
    }
}

@Composable
private fun PhotoSlot(photoPath: String?, category: Category, onTakePhoto: () -> Unit) {
    val c = Xj.colors
    val description = stringResource(if (photoPath == null) R.string.edit_take_photo else R.string.edit_replace_photo_description)
    Box(
        Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onTakePhoto)
            .semantics { contentDescription = description },
    ) {
        if (photoPath != null) {
            ItemThumb(photoPath, category, 72.dp)
            Text(
                stringResource(R.string.edit_replace_photo),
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
                Text(stringResource(R.string.edit_take_photo), fontSize = 11.sp, color = c.textMuted)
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
            FieldLabel(stringResource(R.string.edit_remind_label))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (REMIND_OPTIONS + s.remindDays).distinct().sorted().forEach { d ->
                    SelectChip(remindLabel(res(), d), s.remindDays == d, { vm.setRemind(d) })
                }
            }
            val category = stringResource(s.category.label)
            val summary = when {
                s.remindDays != s.remindDefault && s.remindDays == 0 -> stringResource(R.string.edit_remind_custom_same_day, s.timeLabel)
                s.remindDays != s.remindDefault -> pluralStringResource(R.plurals.edit_remind_custom_days, s.remindDays, s.remindDays, s.timeLabel)
                s.remindDays == 0 -> stringResource(R.string.edit_remind_default_same_day, category, s.timeLabel)
                else -> pluralStringResource(R.plurals.edit_remind_default_days, s.remindDays, category, s.remindDays, s.timeLabel)
            }
            Text(summary, fontSize = 13.sp, color = c.textMuted)
        }
        XDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                FieldLabel(stringResource(R.string.edit_opened_label))
                Text(stringResource(R.string.edit_opened_hint), fontSize = 13.sp, color = c.textMuted)
            }
            val openedLabel = stringResource(R.string.edit_opened_label)
            XSwitch(s.openedEnabled, vm::setOpenedEnabled, Modifier.semantics { contentDescription = openedLabel })
        }
        if (s.openedEnabled) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (OPENED_OPTIONS + s.openedDays).distinct().sorted().forEach { d ->
                    SelectChip(pluralStringResource(R.plurals.edit_use_within, d, d), s.openedDays == d, { vm.setOpenedDays(d) })
                }
            }
            Text(stringResource(R.string.edit_opened_tip), fontSize = 13.sp, color = c.textMuted)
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
            }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        DatePicker(state = state)
    }
}
