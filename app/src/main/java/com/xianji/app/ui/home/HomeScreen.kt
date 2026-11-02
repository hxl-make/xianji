package com.xianji.app.ui.home

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xianji.app.R
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.Location
import com.xianji.app.ui.appViewModel
import com.xianji.app.ui.components.CircleIconButton
import com.xianji.app.ui.components.EmptyState
import com.xianji.app.ui.components.ItemThumb
import com.xianji.app.ui.components.PrimaryButton
import com.xianji.app.ui.components.SectionTitle
import com.xianji.app.ui.components.SelectChip
import com.xianji.app.ui.components.StatusPill
import com.xianji.app.ui.components.XDivider
import com.xianji.app.ui.res
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons

@Composable
fun HomeScreen(onOpenItem: (Long) -> Unit, onOpenAlerts: () -> Unit, onScan: () -> Unit) {
    val vm = appViewModel { c, _ -> HomeViewModel(c.items, c.reminderLogs, c.settings) }
    val state by vm.state.collectAsStateWithLifecycle()
    val toast by vm.toast.collectAsStateWithLifecycle()
    var searching by rememberSaveable { mutableStateOf(false) }
    val gutter = Modifier.padding(horizontal = 12.dp)

    AskNotificationPermission(ready = state.totalCount > 0, consume = vm::consumeNotificationAsk)

    Box(Modifier.fillMaxSize().background(Xj.colors.ground)) {
        Column(Modifier.fillMaxSize()) {
            HomeHeader(
                searching = searching,
                query = state.query,
                onQuery = vm::setQuery,
                onSearch = { searching = true },
                onCloseSearch = { searching = false; vm.setQuery("") },
                unread = state.unread,
                onOpenAlerts = onOpenAlerts,
            )
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    state.loading -> Unit
                    state.isEmpty -> item {
                        EmptyState(
                            XjIcons.Camera,
                            stringResource(R.string.home_empty_title),
                            stringResource(R.string.home_empty_text),
                            gutter,
                        ) {
                            PrimaryButton(stringResource(R.string.scan_add), onScan, Modifier.fillMaxWidth(), icon = XjIcons.Camera)
                        }
                    }
                    else -> {
                        item { Summary(state, gutter) }
                        item { LocationChips(state.location, vm::setLocation) }
                        if (state.urgent.isNotEmpty()) {
                            item { SectionTitle(stringResource(R.string.home_needs_attention), gutter.padding(top = 4.dp), state.urgent.size) }
                            items(state.urgent, key = { it.item.id }) { ui ->
                                UrgentCard(
                                    ui,
                                    onOpen = { onOpenItem(ui.item.id) },
                                    onUse = { vm.handle(ui, ItemStatus.USED) },
                                    onToss = { vm.handle(ui, ItemStatus.DISCARDED) },
                                    modifier = gutter.animateItem(),
                                )
                            }
                        }
                        if (state.fresh.isNotEmpty()) {
                            item { SectionTitle(stringResource(R.string.home_fresh), gutter.padding(top = 4.dp), state.fresh.size) }
                            item { FreshGroup(state.fresh, onOpenItem, gutter) }
                        }
                        if (state.filteredEmpty) item {
                            EmptyState(XjIcons.Search, stringResource(R.string.home_no_match_title), stringResource(R.string.home_no_match_text), gutter)
                        }
                    }
                }
            }
        }
        toast?.let { UndoBar(stringResource(it.message, it.name), vm::undo, Modifier.align(Alignment.BottomCenter).padding(12.dp)) }
    }
}

@Composable
private fun AskNotificationPermission(ready: Boolean, consume: suspend () -> Boolean) {
    if (Build.VERSION.SDK_INT < 33) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(ready) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (ready && !granted && consume()) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

@Composable
private fun HomeHeader(
    searching: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    unread: Int,
    onOpenAlerts: () -> Unit,
) {
    val c = Xj.colors
    Row(
        Modifier.fillMaxWidth().background(c.surface).statusBarsPadding().height(60.dp).padding(start = 16.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (searching) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = TextStyle(fontSize = 16.sp, color = c.text),
                cursorBrush = SolidColor(c.primary),
                modifier = Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(22.dp)).background(c.field).focusRequester(focus),
                decorationBox = { inner ->
                    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(XjIcons.Search, null, Modifier.size(20.dp), tint = c.textMuted)
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) Text(stringResource(R.string.home_search_hint), color = c.textMuted, fontSize = 16.sp)
                            inner()
                        }
                    }
                },
            )
            Text(
                stringResource(R.string.cancel),
                Modifier.clickable(role = Role.Button, onClick = onCloseSearch).padding(horizontal = 8.dp, vertical = 12.dp),
                color = c.link,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
        } else {
            Text(stringResource(R.string.app_name), Modifier.weight(1f), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = c.accent)
            CircleIconButton(XjIcons.Search, stringResource(R.string.search), onSearch)
            val alerts = stringResource(R.string.tab_alerts)
            val label = if (unread > 0) stringResource(R.string.label_with_unread, alerts, pluralStringResource(R.plurals.unread_count, unread, unread)) else alerts
            CircleIconButton(XjIcons.Bell, label, onOpenAlerts, badge = unread)
        }
    }
}

@Composable
private fun Summary(state: HomeState, modifier: Modifier) {
    val c = Xj.colors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatCard(state.expiredCount, stringResource(R.string.home_stat_expired), c.expiredFg)
        StatCard(state.soonCount, stringResource(R.string.home_stat_soon), c.soonFg)
        StatCard(state.totalCount, stringResource(R.string.home_stat_total), c.text)
    }
}

@Composable
private fun RowScope.StatCard(count: Int, label: String, color: Color) {
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Xj.colors.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp).semantics(mergeDescendants = true) {},
    ) {
        Text("$count", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 13.sp, color = Xj.colors.textMuted)
    }
}

@Composable
private fun LocationChips(selected: Location?, onSelect: (Location?) -> Unit) {
    val idle = Xj.colors.surface
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item { SelectChip(stringResource(R.string.filter_all), selected == null, { onSelect(null) }, idle = idle) }
        items(Location.entries) { loc -> SelectChip(stringResource(loc.label), selected == loc, { onSelect(loc) }, idle = idle) }
    }
}

@Composable
private fun UrgentCard(ui: UiItem, onOpen: () -> Unit, onUse: () -> Unit, onToss: () -> Unit, modifier: Modifier) {
    val c = Xj.colors
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ItemThumb(ui.item.photoPath, ui.item.category, 52.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(ui.item.displayName, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(ui.subtitle(res()), fontSize = 13.sp, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            StatusPill(ui.badge(res()), ui.freshness)
        }
        XDivider(Modifier.padding(horizontal = 12.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            CardAction(XjIcons.Check, stringResource(ui.item.category.useLabel), onUse)
            CardAction(XjIcons.Trash, stringResource(R.string.action_tossed), onToss)
        }
    }
}

@Composable
private fun RowScope.CardAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    val c = Xj.colors
    Row(
        Modifier.weight(1f).height(44.dp).clickable(role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = c.textMuted)
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.textMuted)
    }
}

@Composable
private fun FreshGroup(fresh: List<UiItem>, onOpen: (Long) -> Unit, modifier: Modifier) {
    val c = Xj.colors
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface)) {
        fresh.forEachIndexed { index, ui ->
            if (index > 0) XDivider(Modifier.padding(start = 68.dp))
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(ui.item.id) }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ItemThumb(ui.item.photoPath, ui.item.category, 44.dp, corner = 10.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(ui.item.displayName, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(ui.subtitle(res()), fontSize = 13.sp, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(ui.badge(res()), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.freshFg)
            }
        }
    }
}

@Composable
private fun UndoBar(message: String, onUndo: () -> Unit, modifier: Modifier) {
    val c = Xj.colors
    Row(
        modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(10.dp)).background(c.toastBg).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, Modifier.weight(1f), color = c.toastFg, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            stringResource(R.string.undo),
            Modifier.clickable(role = Role.Button, onClick = onUndo).padding(horizontal = 12.dp, vertical = 14.dp),
            color = c.toastAction,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
