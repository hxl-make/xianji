package com.xianji.app.ui.me

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.xianji.app.data.FamilyPrefs
import com.xianji.app.data.FamilyRepository
import com.xianji.app.data.Item
import com.xianji.app.data.ItemRepository
import com.xianji.app.data.ItemStatus
import com.xianji.app.domain.Fmt
import com.xianji.app.ui.appViewModel
import com.xianji.app.ui.components.BackHeader
import com.xianji.app.ui.components.EmptyState
import com.xianji.app.ui.components.ItemThumb
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class HistoryViewModel(private val items: ItemRepository, family: FamilyRepository) : ViewModel() {
    val handled: StateFlow<List<Item>?> = items.observeHandled().map<List<Item>, List<Item>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val family: StateFlow<FamilyPrefs> = family.prefs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FamilyPrefs())

    fun restore(id: Long) = viewModelScope.launch { items.setStatus(id, ItemStatus.ACTIVE) }
}

/** 「小雨吃完了」：家人处理的写上称呼；自己处理的，有家庭时写「我」，单机时不写。 */
private fun handler(item: Item, prefs: FamilyPrefs): String {
    val by = item.handledBy ?: return ""
    return when {
        !prefs.isMe(by) -> by
        prefs.family != null -> "我"
        else -> ""
    }
}

@Composable
fun HistoryScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, _ -> HistoryViewModel(c.items, c.family) }
    val handled by vm.handled.collectAsStateWithLifecycle()
    val prefs by vm.family.collectAsStateWithLifecycle()
    val c = Xj.colors
    val today = LocalDate.now()

    Column(Modifier.fillMaxSize().background(c.ground)) {
        BackHeader("已处理的物品", onBack)
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val list = handled
            if (list != null && list.isEmpty()) {
                item { EmptyState(XjIcons.Check, "还没有处理过的物品", "在首页点「吃完了」或「扔掉了」后会出现在这里") }
            }
            items(list.orEmpty(), key = { it.id }) { item ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface).padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ItemThumb(item.photoPath, item.category, 44.dp, corner = 10.dp)
                    Column(Modifier.weight(1f)) {
                        Text(item.displayName, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val verb = if (item.status == ItemStatus.USED) item.category.useLabel else "扔掉了"
                        val color = if (item.status == ItemStatus.USED) c.freshFg else c.expiredFg
                        val day = item.handledAt?.let { Fmt.shortDate(Fmt.dateOf(it), today) } ?: ""
                        Text("${handler(item, prefs)}$verb · $day", fontSize = 13.sp, color = color)
                    }
                    Text(
                        "恢复",
                        Modifier.clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button) { vm.restore(item.id) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        color = c.link,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
