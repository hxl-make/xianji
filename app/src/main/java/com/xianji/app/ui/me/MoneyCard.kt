package com.xianji.app.ui.me

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.xianji.app.AppContainer
import com.xianji.app.R
import com.xianji.app.data.FamilyRepository
import com.xianji.app.domain.MoneyTotals
import com.xianji.app.domain.Spending
import com.xianji.app.domain.spendingOf
import com.xianji.app.localized
import com.xianji.app.report.MonthlyReport
import com.xianji.app.report.ReportTexts
import com.xianji.app.report.monthlyReporter
import com.xianji.app.ui.appViewModel
import com.xianji.app.ui.components.CircleIconButton
import com.xianji.app.ui.components.InfoRow
import com.xianji.app.ui.components.SectionTitle
import com.xianji.app.ui.components.XCard
import com.xianji.app.ui.report.ReportBody
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class MoneyUi(
    val spending: Spending = Spending(),
    val inFamily: Boolean = false,
    val memberCount: Int = 0,
    /** 手动设置的人数，0 表示按成员数。 */
    val householdSize: Int = 0,
    val people: Int = 1,
)

class MoneyViewModel(private val c: AppContainer) : ViewModel() {
    private val month = YearMonth.now()
    private val zone = ZoneId.systemDefault()
    private val from = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    private val to = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()

    val state: StateFlow<MoneyUi> = combine(c.items.observeHandled(), c.family.prefs, c.members.observeAll()) { handled, prefs, members ->
        MoneyUi(spendingOf(handled, from, to), prefs.family != null, members.size, prefs.householdSize, prefs.people(members.size))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MoneyUi())

    private val _preview = MutableStateFlow<MonthlyReport?>(null)
    val preview: StateFlow<MonthlyReport?> = _preview.asStateFlow()

    private fun reporter() = c.monthlyReporter(ReportTexts(c.context.localized().resources))

    fun openPreview() = viewModelScope.launch { _preview.value = reporter().preview(LocalDate.now()) }
    fun closePreview() {
        _preview.value = null
    }

    fun postPreview(then: () -> Unit) = viewModelScope.launch {
        if (reporter().postPartial(LocalDate.now()) != null) then()
        _preview.value = null
    }

    fun setHousehold(size: Int) = viewModelScope.launch { c.familyManager.setHousehold(size) }
}

/** 「我的」页：全家吃完和扔掉了多少钱，以及家庭月报（人数设置、预览、发到家庭群）。 */
@Composable
fun MoneyAndReport() {
    val vm = appViewModel { c, _ -> MoneyViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val preview by vm.preview.collectAsStateWithLifecycle()
    var editingPeople by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val posted = stringResource(R.string.report_posted)

    MoneyCard(state.spending)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Xj.colors.surface).padding(vertical = 6.dp)) {
        SectionTitle(stringResource(R.string.report_section), Modifier.padding(start = 10.dp, top = 8.dp, bottom = 4.dp))
        InfoRow(
            XjIcons.Users,
            stringResource(R.string.household_people),
            subtitle = stringResource(if (state.householdSize > 0) R.string.household_manual else R.string.household_auto),
            value = pluralStringResource(R.plurals.household_people_value, state.people, state.people),
            onClick = { editingPeople = true },
        )
        InfoRow(
            XjIcons.Chart,
            stringResource(R.string.report_preview),
            subtitle = stringResource(if (state.inFamily) R.string.report_preview_sub_family else R.string.report_preview_sub_single),
            onClick = vm::openPreview,
        )
    }

    if (editingPeople) {
        HouseholdDialog(state.householdSize, state.memberCount.coerceAtLeast(1), onDismiss = { editingPeople = false }) {
            vm.setHousehold(it)
            editingPeople = false
        }
    }
    preview?.let { report ->
        AlertDialog(
            onDismissRequest = vm::closePreview,
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { ReportBody(report, showAmounts = true) } },
            confirmButton = {
                if (state.inFamily) {
                    TextButton(onClick = { vm.postPreview { Toast.makeText(context, posted, Toast.LENGTH_SHORT).show() } }) {
                        Text(stringResource(R.string.report_post))
                    }
                }
            },
            dismissButton = { TextButton(onClick = vm::closePreview) { Text(stringResource(R.string.close)) } },
        )
    }
}

@Composable
private fun MoneyCard(spending: Spending) {
    val c = Xj.colors
    XCard(spacing = 10.dp) {
        Column {
            SectionTitle(stringResource(R.string.money_title), Modifier.padding(horizontal = 0.dp))
            Text(stringResource(R.string.money_note), fontSize = 13.sp, color = c.textMuted)
        }
        if (spending.total.usedPriced + spending.total.tossedPriced == 0) {
            Text(stringResource(R.string.money_empty), fontSize = 14.sp, color = c.textSoft)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Period(stringResource(R.string.money_month), spending.month)
                Period(stringResource(R.string.money_total), spending.total)
            }
        }
    }
}

@Composable
private fun RowScope.Period(title: String, totals: MoneyTotals) {
    val c = Xj.colors
    val res = LocalContext.current.resources
    val texts = remember(res) { ReportTexts(res) }
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(c.field).padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.textSoft)
        Amount(stringResource(R.string.money_used), texts.money(totals.usedCents), c.freshFg)
        Amount(stringResource(R.string.money_tossed), texts.money(totals.tossedCents), c.expiredFg)
    }
}

@Composable
private fun Amount(label: String, value: String, color: Color) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(label, Modifier.weight(1f), fontSize = 13.sp, color = Xj.colors.textSoft)
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = color)
    }
}

/** 改家庭人数：加减按钮，或者按成员数。 */
@Composable
private fun HouseholdDialog(current: Int, members: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var size by remember { mutableIntStateOf(if (current > 0) current else members) }
    val c = Xj.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.household_people)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.household_dialog_text), fontSize = 14.sp, color = c.textMuted)
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    CircleIconButton(XjIcons.Minus, stringResource(R.string.edit_decrease), { size-- }, background = c.field, enabled = size > 1)
                    Text(
                        pluralStringResource(R.plurals.household_people_value, size, size),
                        Modifier.width(96.dp),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = c.text,
                        textAlign = TextAlign.Center,
                    )
                    CircleIconButton(XjIcons.Plus, stringResource(R.string.edit_increase), { size++ }, background = c.field, enabled = size < FamilyRepository.MAX_HOUSEHOLD)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(size) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = {
            TextButton(onClick = { onSave(0) }) {
                Text(stringResource(R.string.household_use_members, pluralStringResource(R.plurals.household_people_value, members, members)))
            }
        },
    )
}
