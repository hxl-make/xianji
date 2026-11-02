package com.xianji.app.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xianji.app.R
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons

data class Tab(val route: String, @StringRes val label: Int, val icon: ImageVector)

/** 底部导航：首页 · 提醒 · [拍照] · 家庭 · 我的。中间的蓝色按钮是唯一的主要动作。 */
@Composable
fun BottomBar(tabs: List<Tab>, current: String?, onTab: (String) -> Unit, onScan: () -> Unit, badges: Map<String, Int> = emptyMap()) {
    val c = Xj.colors
    Column(Modifier.fillMaxWidth().background(c.surface).navigationBarsPadding()) {
        XDivider()
        Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
            tabs.take(2).forEach { TabItem(it, it.route == current, onTab, badges[it.route] ?: 0) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(c.primary).clickable(role = Role.Button, onClick = onScan),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(XjIcons.Camera, stringResource(R.string.scan_add), Modifier.size(26.dp), tint = c.onPrimary)
                }
            }
            tabs.drop(2).forEach { TabItem(it, it.route == current, onTab, badges[it.route] ?: 0) }
        }
    }
}

@Composable
private fun RowScope.TabItem(tab: Tab, selected: Boolean, onTab: (String) -> Unit, badge: Int) {
    val c = Xj.colors
    val color = if (selected) c.accent else c.textMuted
    val unread = pluralStringResource(R.plurals.unread_count, badge, badge)
    Column(
        Modifier.weight(1f).fillMaxHeight()
            .clickable(role = Role.Tab) { onTab(tab.route) }
            .semantics(mergeDescendants = true) {
                this.selected = selected
                if (badge > 0) stateDescription = unread
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box {
            Icon(tab.icon, null, Modifier.size(26.dp), tint = color)
            if (badge > 0) {
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-4).dp)
                        .clip(CircleShape).background(c.danger).padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(if (badge > 99) "99+" else "$badge", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text(stringResource(tab.label), color = color, fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}
