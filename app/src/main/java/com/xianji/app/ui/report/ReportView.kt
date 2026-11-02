package com.xianji.app.ui.report

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xianji.app.R
import com.xianji.app.report.MonthlyReport
import com.xianji.app.report.NutrientLine
import com.xianji.app.report.ReportTexts
import com.xianji.app.ui.components.XDivider
import com.xianji.app.ui.res
import com.xianji.app.ui.theme.Xj

/**
 * 月度汇报的内容：吃完了多少钱、营养够不够（按全家合计）、扔掉了什么浪费多少钱。
 * 家庭群里的汇报消息和「我的」页的预览都用它。[showAmounts] 为真时每种营养素下面写出吃了多少、需要多少。
 */
@Composable
fun ReportBody(report: MonthlyReport, showAmounts: Boolean = false) {
    val c = Xj.colors
    val res = res()
    val texts = remember(res) { ReportTexts(res) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Text(texts.title(report), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.text)
            Text(texts.scope(report), fontSize = 13.sp, color = c.textMuted)
        }
        Text(texts.usedLine(report), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.text)
        if (report.used > 0) {
            if (report.hasNutrition) {
                Text(stringResource(R.string.report_nutrition_title), fontSize = 13.sp, color = c.textMuted)
                NutrientGroup(stringResource(R.string.report_enough), c.freshFg, report.enough, texts, showAmounts)
                NutrientGroup(stringResource(R.string.report_short), c.soonFg, report.short, texts, showAmounts)
            } else {
                Text(stringResource(R.string.report_no_nutrition), fontSize = 13.sp, color = c.textMuted)
            }
            texts.unknownNote(report)?.let { Text(it, fontSize = 12.sp, color = c.textMuted) }
        }
        XDivider()
        Text(texts.wastedLine(report), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (report.wastedCount > 0) c.expiredFg else c.text)
        if (report.wasted.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                report.wasted.take(SHOWN_WASTED).forEach { Text("· " + texts.wastedItem(it), fontSize = 14.sp, color = c.text) }
                val more = report.wastedCount - minOf(SHOWN_WASTED, report.wasted.size)
                if (more > 0) Text(pluralStringResource(R.plurals.report_wasted_more, more, more), fontSize = 13.sp, color = c.textMuted)
            }
        }
        texts.unpricedNote(report)?.let { Text(it, fontSize = 12.sp, color = c.textMuted) }
        Text(stringResource(R.string.report_footnote), fontSize = 11.sp, lineHeight = 15.sp, color = c.textSoft)
    }
}

private const val SHOWN_WASTED = 8

@Composable
private fun NutrientGroup(label: String, color: Color, lines: List<NutrientLine>, texts: ReportTexts, showAmounts: Boolean) {
    if (lines.isEmpty()) return
    val c = Xj.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color)
        lines.forEach { line ->
            val kind = line.kind
            val name = kind?.let(texts::nutrientName) ?: line.nutrient
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name, Modifier.width(84.dp), fontSize = 14.sp, color = c.text)
                    Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(c.control)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth((line.percent / 100f).coerceIn(0.02f, 1f)).background(color))
                    }
                    Text("${line.percent}%", Modifier.width(48.dp), fontSize = 13.sp, color = color, textAlign = TextAlign.End)
                }
                if (showAmounts && kind != null) {
                    Text(
                        stringResource(R.string.report_of_need, texts.amount(kind, line.intake), texts.amount(kind, line.need)),
                        Modifier.padding(start = 92.dp),
                        fontSize = 12.sp,
                        color = c.textMuted,
                    )
                }
            }
        }
    }
}
