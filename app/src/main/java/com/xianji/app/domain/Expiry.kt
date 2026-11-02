package com.xianji.app.domain

import android.content.res.Resources
import com.xianji.app.R
import com.xianji.app.data.Item
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class Freshness { EXPIRED, SOON, FRESH }

/** 开封后另算保质期时，取「原到期日」和「开封日 + N 天」中更早的一个。 */
fun Item.effectiveExpiry(): LocalDate {
    val opened = openedDate
    val days = openedShelfDays
    if (opened == null || days == null) return expiryDate
    val openedLimit = opened.plusDays(days - 1L)
    return if (openedLimit.isBefore(expiryDate)) openedLimit else expiryDate
}

fun Item.daysLeft(today: LocalDate): Long = ChronoUnit.DAYS.between(today, effectiveExpiry())

fun freshnessOf(daysLeft: Long, remindDays: Int): Freshness = when {
    daysLeft < 0 -> Freshness.EXPIRED
    daysLeft <= remindDays -> Freshness.SOON
    else -> Freshness.FRESH
}

/** 列表里的状态标签：「过期 1 天」「今天到期」「还剩 2 天」。 */
fun daysBadge(res: Resources, daysLeft: Long): String = when {
    daysLeft < 0 -> res.getQuantityString(R.plurals.badge_overdue, (-daysLeft).toInt(), -daysLeft)
    daysLeft == 0L -> res.getString(R.string.badge_due_today)
    daysLeft == 1L -> res.getString(R.string.badge_due_tomorrow)
    else -> res.getQuantityString(R.plurals.badge_days_left, daysLeft.toInt(), daysLeft)
}

/** 通知里接在物品名后面的说法。 */
fun daysPhrase(res: Resources, daysLeft: Long): String = when {
    daysLeft < 0 -> res.getString(R.string.phrase_expired)
    daysLeft == 0L -> res.getString(R.string.phrase_due_today)
    daysLeft == 1L -> res.getString(R.string.phrase_due_tomorrow)
    else -> res.getQuantityString(R.plurals.phrase_days_left, daysLeft.toInt(), daysLeft)
}

/**
 * 提醒分三步，每步只提醒一次：
 * 1 = 进入「提前 N 天」范围，2 = 到期当天（可在设置里关掉），3 = 已过期。
 */
fun reminderStage(daysLeft: Long, remindDays: Int, dayOfReminder: Boolean): Int = when {
    daysLeft < 0 -> 3
    daysLeft == 0L && dayOfReminder -> 2
    daysLeft <= remindDays -> 1
    else -> 0
}

fun remindLabel(res: Resources, days: Int): String =
    if (days == 0) res.getString(R.string.remind_same_day) else res.getQuantityString(R.plurals.remind_days, days, days)

val REMIND_OPTIONS = listOf(0, 1, 3, 7, 30)

/** 每分钟检查一次日期，跨过零点时界面会自动刷新「还剩几天」。 */
fun todayFlow(): Flow<LocalDate> = flow {
    while (true) {
        emit(LocalDate.now())
        delay(60_000)
    }
}.distinctUntilChanged()
