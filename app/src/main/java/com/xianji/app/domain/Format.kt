package com.xianji.app.domain

import android.content.res.Resources
import androidx.annotation.StringRes
import com.xianji.app.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 日期时间的显示格式按当前语言来，格式本身写在字符串资源里。 */
object Fmt {
    private fun pattern(res: Resources, @StringRes id: Int): DateTimeFormatter =
        DateTimeFormatter.ofPattern(res.getString(id), res.configuration.locales[0])

    /** 「2026年11月1日」「Nov 1, 2026」。 */
    fun date(res: Resources, d: LocalDate): String = d.format(pattern(res, R.string.pattern_date))

    /** 今年的日期省掉年份。 */
    fun shortDate(res: Resources, d: LocalDate, today: LocalDate): String =
        if (d.year == today.year) d.format(pattern(res, R.string.pattern_short_date)) else date(res, d)

    /** 「11 月」「November」。 */
    fun month(res: Resources, month: Int): String = pattern(res, R.string.pattern_month).format(java.time.Month.of(month))

    fun time(hour: Int, minute: Int): String = String.format(Locale.ROOT, "%d:%02d", hour, minute)

    fun dateOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

    /** 「今天 9:00」「昨天 9:00」「10月30日 9:00」。 */
    fun stamp(res: Resources, millis: Long, today: LocalDate): String {
        val dt = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime()
        val day = dt.toLocalDate()
        val t = time(dt.hour, dt.minute)
        return when (day) {
            today -> res.getString(R.string.stamp_today, t)
            today.minusDays(1) -> res.getString(R.string.stamp_yesterday, t)
            else -> res.getString(R.string.stamp_other, shortDate(res, day, today), t)
        }
    }
}
