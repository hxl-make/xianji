package com.xianji.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

object Fmt {
    fun date(d: LocalDate): String = "${d.year}年${d.monthValue}月${d.dayOfMonth}日"

    /** 今年的日期省掉年份。 */
    fun shortDate(d: LocalDate, today: LocalDate): String =
        if (d.year == today.year) "${d.monthValue}月${d.dayOfMonth}日" else date(d)

    fun time(hour: Int, minute: Int): String = String.format(Locale.ROOT, "%d:%02d", hour, minute)

    fun dateOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

    /** 「今天 9:00」「昨天 9:00」「10月30日 9:00」。 */
    fun stamp(millis: Long, today: LocalDate): String {
        val dt = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime()
        val day = dt.toLocalDate()
        val t = time(dt.hour, dt.minute)
        return when (day) {
            today -> "今天 $t"
            today.minusDays(1) -> "昨天 $t"
            else -> "${shortDate(day, today)} $t"
        }
    }
}
