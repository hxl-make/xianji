package com.xianji.app.ui.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xianji.app.R
import com.xianji.app.domain.FoodGroup
import com.xianji.app.domain.FoodKind
import com.xianji.app.domain.Nutrition
import com.xianji.app.report.ReportTexts
import com.xianji.app.ui.components.FieldLabel
import com.xianji.app.ui.components.SelectChip
import com.xianji.app.ui.components.XCard
import com.xianji.app.ui.components.XDivider
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons

/** 价格（选填）；吃的东西再选营养按哪种食物算、每件多重，月度汇报用。 */
@Composable
fun PriceCard(s: EditState, vm: EditViewModel) {
    val c = Xj.colors
    var picking by remember { mutableStateOf(false) }
    XCard(spacing = 10.dp) {
        FieldLabel(stringResource(R.string.price_label))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            InputBox(
                value = s.priceText,
                onChange = vm::setPrice,
                description = stringResource(R.string.price_label),
                hint = stringResource(R.string.price_hint),
                keyboard = KeyboardType.Decimal,
                prefix = "¥",
                width = 128.dp,
            )
            if (s.quantity > 1) {
                Text(pluralStringResource(R.plurals.price_total, s.quantity, s.quantity), Modifier.weight(1f), fontSize = 13.sp, color = c.textMuted)
            }
        }
        if (s.edible) {
            XDivider()
            val kind = s.foodKind
            val kindLabel = when {
                s.food == Nutrition.NONE -> stringResource(R.string.food_kind_none)
                kind == null -> stringResource(R.string.food_kind_unknown)
                s.food == null -> stringResource(R.string.food_kind_auto, stringResource(ReportTexts.foodName(kind)))
                else -> stringResource(ReportTexts.foodName(kind))
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FieldLabel(stringResource(R.string.food_kind_label))
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).background(c.field)
                        .clickable(role = Role.Button) { picking = true }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        kindLabel,
                        Modifier.weight(1f).padding(vertical = 10.dp),
                        fontSize = 15.sp,
                        color = if (kind == null && s.food != Nutrition.NONE) c.link else c.text,
                    )
                    Icon(XjIcons.Chevron, null, Modifier.size(18.dp), tint = c.textMuted)
                }
            }
            if (kind != null) {
                FieldLabel(stringResource(R.string.grams_label))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    InputBox(
                        value = s.gramsText,
                        onChange = vm::setGrams,
                        description = stringResource(R.string.grams_label),
                        hint = stringResource(R.string.grams_hint, kind.defaultGrams),
                        keyboard = KeyboardType.Number,
                        prefix = null,
                        width = 128.dp,
                    )
                    Text(stringResource(R.string.grams_unit), fontSize = 14.sp, color = c.textMuted)
                }
            }
            Text(stringResource(R.string.nutrition_tip), fontSize = 13.sp, color = c.textMuted)
        } else {
            Text(stringResource(R.string.price_tip), fontSize = 13.sp, color = c.textMuted)
        }
    }
    if (picking) {
        FoodKindDialog(s.food, onDismiss = { picking = false }) {
            vm.setFood(it)
            picking = false
        }
    }
}

@Composable
internal fun InputBox(value: String, onChange: (String) -> Unit, description: String, hint: String, keyboard: KeyboardType, prefix: String?, width: Dp) {
    val c = Xj.colors
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        textStyle = TextStyle(fontSize = 16.sp, color = c.text),
        cursorBrush = SolidColor(c.primary),
        modifier = Modifier.width(width).height(44.dp).clip(RoundedCornerShape(10.dp)).background(c.field)
            .semantics { contentDescription = description },
        decorationBox = { inner ->
            Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (prefix != null) Text(prefix, Modifier.padding(end = 4.dp), fontSize = 16.sp, color = c.textMuted)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(hint, color = c.textMuted, fontSize = 16.sp)
                    inner()
                }
            }
        },
    )
}

/** 选营养按哪种食物算：自动猜、不计，或者按分类挑一种。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodKindDialog(current: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val c = Xj.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.food_kind_pick_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SelectChip(stringResource(R.string.food_kind_pick_auto), current == null, { onPick(null) })
                    SelectChip(stringResource(R.string.food_kind_none), current == Nutrition.NONE, { onPick(Nutrition.NONE) })
                }
                FoodGroup.entries.forEach { group ->
                    Text(stringResource(ReportTexts.groupName(group)), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.textMuted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FoodKind.entries.filter { it.group == group }.forEach { kind ->
                            SelectChip(stringResource(ReportTexts.foodName(kind)), current == kind.name, { onPick(kind.name) })
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
