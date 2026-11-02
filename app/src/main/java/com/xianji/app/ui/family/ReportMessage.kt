package com.xianji.app.ui.family

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xianji.app.R
import com.xianji.app.data.ChatMessage
import com.xianji.app.report.MonthlyReport
import com.xianji.app.ui.report.ReportBody
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons

/** 家庭群里的月度汇报：居中的一张卡片，按当前语言显示；内容解析不了时显示生成时写好的文字。 */
@Composable
fun ReportMessage(message: ChatMessage) {
    val c = Xj.colors
    val report = remember(message.content) { MonthlyReport.decode(message.content) }
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 360.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.ground).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(XjIcons.Chart, null, Modifier.size(16.dp), tint = c.accent)
                Text(stringResource(R.string.report_author), fontSize = 12.sp, color = c.textMuted)
            }
            if (report != null) ReportBody(report) else Text(message.text, fontSize = 15.sp, color = c.text)
        }
    }
}
