package com.xianji.app.ui.home

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xianji.app.R
import com.xianji.app.data.Item
import com.xianji.app.data.ItemRepository
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.Location
import com.xianji.app.data.ReminderDao
import com.xianji.app.data.SettingsRepository
import com.xianji.app.domain.Fmt
import com.xianji.app.domain.Freshness
import com.xianji.app.domain.daysBadge
import com.xianji.app.domain.daysLeft
import com.xianji.app.domain.effectiveExpiry
import com.xianji.app.domain.freshnessOf
import com.xianji.app.domain.todayFlow
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class UiItem(val item: Item, val daysLeft: Long, val freshness: Freshness, val today: LocalDate)

fun Item.toUi(today: LocalDate): UiItem {
    val left = daysLeft(today)
    return UiItem(this, left, freshnessOf(left, remindDays), today)
}

/** 「冰箱 · 已开封 · 11月3日到期」。 */
fun UiItem.subtitle(res: Resources): String = buildList {
    add(res.getString(item.location.label))
    if (item.openedDate != null) add(res.getString(R.string.item_opened))
    add(res.getString(R.string.item_expires_on, Fmt.shortDate(res, item.effectiveExpiry(), today)))
}.joinToString(" · ")

fun UiItem.badge(res: Resources): String = daysBadge(res, daysLeft)

data class HomeState(
    val loading: Boolean = true,
    val totalCount: Int = 0,
    val expiredCount: Int = 0,
    val soonCount: Int = 0,
    val location: Location? = null,
    val query: String = "",
    val urgent: List<UiItem> = emptyList(),
    val fresh: List<UiItem> = emptyList(),
    val unread: Int = 0,
) {
    val isEmpty: Boolean get() = !loading && totalCount == 0
    val filteredEmpty: Boolean get() = totalCount > 0 && urgent.isEmpty() && fresh.isEmpty()
}

data class UndoToast(val itemId: Long, val name: String, @StringRes val message: Int)

class HomeViewModel(
    private val items: ItemRepository,
    logs: ReminderDao,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val location = MutableStateFlow<Location?>(null)
    private val query = MutableStateFlow("")
    private val _toast = MutableStateFlow<UndoToast?>(null)
    val toast: StateFlow<UndoToast?> = _toast.asStateFlow()
    private var toastJob: Job? = null

    val state: StateFlow<HomeState> = combine(
        items.observeActive(), location, query, todayFlow(), logs.observeUnread(),
    ) { all, loc, q, today, unread ->
        val ui = all.map { it.toUi(today) }.sortedBy { it.daysLeft }
        val keyword = q.trim()
        val visible = ui.filter {
            (loc == null || it.item.location == loc) && (keyword.isEmpty() || it.item.name.contains(keyword, ignoreCase = true))
        }
        HomeState(
            loading = false,
            totalCount = ui.size,
            expiredCount = ui.count { it.freshness == Freshness.EXPIRED },
            soonCount = ui.count { it.freshness == Freshness.SOON },
            location = loc,
            query = q,
            urgent = visible.filter { it.freshness != Freshness.FRESH },
            fresh = visible.filter { it.freshness == Freshness.FRESH },
            unread = unread,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    fun setLocation(value: Location?) { location.value = value }
    fun setQuery(value: String) { query.value = value }

    fun handle(ui: UiItem, status: ItemStatus) {
        viewModelScope.launch { items.setStatus(ui.item.id, status) }
        val message = if (status == ItemStatus.USED) ui.item.category.usedMessage else R.string.marked_tossed
        _toast.value = UndoToast(ui.item.id, ui.item.name, message)
        toastJob?.cancel()
        toastJob = viewModelScope.launch {
            delay(4_000)
            _toast.value = null
        }
    }

    fun undo() {
        val t = _toast.value ?: return
        toastJob?.cancel()
        _toast.value = null
        viewModelScope.launch { items.setStatus(t.itemId, ItemStatus.ACTIVE) }
    }

    /** 第一次有物品时请求通知权限，只问一次。 */
    suspend fun consumeNotificationAsk(): Boolean {
        if (settings.current().askedNotification) return false
        settings.setAskedNotification()
        return true
    }
}
