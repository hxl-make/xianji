package com.xianji.app.reminder

import com.xianji.app.data.ItemRepository
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.ReminderDao
import com.xianji.app.data.ReminderKind
import com.xianji.app.data.ReminderLog
import com.xianji.app.data.Settings
import com.xianji.app.data.SettingsRepository
import com.xianji.app.domain.daysLeft
import com.xianji.app.domain.effectiveExpiry
import com.xianji.app.domain.reminderStage
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * 每天跑一次：把这次新进入「快过期 / 今天到期 / 已过期」的物品合并成一条通知，
 * 同时写进「提醒」页。每月第一次运行时再写一条上个月的小结。
 */
class ReminderEngine(
    private val items: ItemRepository,
    private val logs: ReminderDao,
    private val settings: SettingsRepository,
    private val texts: ReminderTexts,
    private val notify: (id: Int, title: String, body: String) -> Unit,
) {
    suspend fun run(today: LocalDate, now: Long = System.currentTimeMillis()) {
        val s = settings.current()
        checkItems(today, s, now)
        monthlySummary(today, s, now)
    }

    private suspend fun checkItems(today: LocalDate, s: Settings, now: Long) {
        data class Due(val item: DueItem, val id: Long, val stage: Int)

        val due = items.activeItems().mapNotNull { item ->
            val left = item.daysLeft(today)
            val stage = reminderStage(left, item.remindDays, s.dayOfReminder)
            if (stage > item.notifiedStage) {
                Due(DueItem(item.displayName, item.location.name, item.effectiveExpiry().toEpochDay(), left, item.uid), item.id, stage)
            } else {
                null
            }
        }.sortedBy { it.item.daysLeft }
        if (due.isEmpty()) return

        val content = ReminderContent.Due(due.map { it.item })
        val title = texts.title(content)
        val body = texts.body(content, today)
        val expiredOnly = due.all { it.item.daysLeft < 0 }
        logs.insert(
            ReminderLog(
                createdAt = now,
                kind = if (expiredOnly) ReminderKind.EXPIRED else ReminderKind.SOON,
                title = title,
                body = body,
                content = content.encode(),
            )
        )
        notify(Notifier.ID_ITEMS, title, body)
        due.forEach { items.setNotifiedStage(it.id, it.stage) }
    }

    private suspend fun monthlySummary(today: LocalDate, s: Settings, now: Long) {
        val month = YearMonth.from(today)
        val key = month.toString()
        if (s.lastSummaryMonth == key) return
        settings.setLastSummaryMonth(key)
        if (s.lastSummaryMonth.isEmpty()) return // 第一次用，没有上个月的数据

        val previous = month.minusMonths(1)
        val zone = ZoneId.systemDefault()
        val from = previous.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val used = items.countHandled(ItemStatus.USED, from, to)
        val tossed = items.countHandled(ItemStatus.DISCARDED, from, to)
        if (used + tossed == 0) return
        val content = ReminderContent.Summary(previous.monthValue, used, tossed)
        logs.insert(
            ReminderLog(
                createdAt = now,
                kind = ReminderKind.SUMMARY,
                title = texts.title(content),
                body = texts.body(content, today),
                content = content.encode(),
            )
        )
    }
}
