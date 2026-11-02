package com.xianji.app.domain

import androidx.annotation.PluralsRes
import com.xianji.app.R
import com.xianji.app.data.Category
import com.xianji.app.data.Item
import com.xianji.app.data.ItemStatus
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

/** 每次吃多少的单位。 */
enum class DoseUnit(@PluralsRes val label: Int) {
    TABLET(R.plurals.dose_unit_tablet),
    CAPSULE(R.plurals.dose_unit_capsule),
    SACHET(R.plurals.dose_unit_sachet),
    ML(R.plurals.dose_unit_ml),
    DROP(R.plurals.dose_unit_drop),
    PUFF(R.plurals.dose_unit_puff);

    companion object {
        fun of(name: String?): DoseUnit = entries.firstOrNull { it.name == name } ?: TABLET
    }
}

/** 某个时间点要吃的药。 */
data class DoseAlarm(val at: LocalDateTime, val items: List<Item>)

/** 吃药提醒：每天几点吃、每次吃多少；只有吃药的那个人的手机到点提醒。 */
object Dose {
    const val MAX_TIMES = 6
    private val TIME = Regex("(\\d{1,2}):(\\d{2})")

    /** "08:00,12:00" → 排好序、去掉重复的时间点；格式不对的跳过。 */
    fun parseTimes(text: String?): List<LocalTime> = text.orEmpty().split(",").mapNotNull { part ->
        val m = TIME.matchEntire(part.trim()) ?: return@mapNotNull null
        val (h, min) = m.destructured
        runCatching { LocalTime.of(h.toInt(), min.toInt()) }.getOrNull()
    }.distinct().sorted().take(MAX_TIMES)

    fun formatTimes(times: List<LocalTime>): String = times.distinct().sorted().joinToString(",") { label(it) }

    fun label(time: LocalTime): String = String.format(Locale.ROOT, "%02d:%02d", time.hour, time.minute)

    /** 选了每天几次时先填上常见的时间，用户可以再改。 */
    fun defaultTimes(count: Int): List<LocalTime> = when (count.coerceIn(1, MAX_TIMES)) {
        1 -> listOf(8)
        2 -> listOf(8, 20)
        3 -> listOf(8, 12, 18)
        4 -> listOf(8, 12, 18, 22)
        5 -> listOf(7, 10, 13, 16, 19)
        else -> listOf(6, 9, 12, 15, 18, 21)
    }.map { LocalTime.of(it, 0) }

    /** 改了次数：已有的时间尽量留着，多出来的去掉，不够的按常见时间补上。 */
    fun resize(times: List<LocalTime>, count: Int): List<LocalTime> {
        val n = count.coerceIn(1, MAX_TIMES)
        if (times.size >= n) return times.sorted().take(n)
        val extra = defaultTimes(n).filter { it !in times }
        return (times + extra).take(n).sorted()
    }

    /** 剂量输入框：只留数字和一个小数点，如「1」「0.5」。 */
    fun cleanAmount(input: String): String {
        val digits = input.filter { it.isDigit() || it == '.' }
        val dot = digits.indexOf('.')
        val one = if (dot < 0) digits else digits.substring(0, dot + 1) + digits.substring(dot + 1).replace(".", "")
        return one.take(5)
    }

    /** 这件东西要不要在本机提醒吃药：还没吃完扔掉的药品，开了提醒，而且是给 [myId] 吃的。 */
    fun remindsHere(item: Item, myId: String): Boolean =
        item.category == Category.MEDICINE && item.status == ItemStatus.ACTIVE && !item.deleted &&
            item.doseFor == myId && parseTimes(item.doseTimes).isNotEmpty()

    /** [after] 之后（不含）最近的一个吃药时间点，以及到时候要吃的药；本机没有要提醒的药时为空。 */
    fun next(items: List<Item>, myId: String, after: LocalDateTime): DoseAlarm? {
        val mine = items.filter { remindsHere(it, myId) }
        if (mine.isEmpty()) return null
        val candidates = mine.flatMap { item -> parseTimes(item.doseTimes).map { t -> nextAt(t, after) to item } }
        val at = candidates.minOf { it.first }
        return DoseAlarm(at, candidates.filter { it.first == at }.map { it.second }.distinctBy { it.uid })
    }

    /** [at] 这个时间点（到分钟）要吃的药。 */
    fun due(items: List<Item>, myId: String, at: LocalDateTime): List<Item> {
        val time = at.toLocalTime().withSecond(0).withNano(0)
        return items.filter { remindsHere(it, myId) && time in parseTimes(it.doseTimes) }
    }

    private fun nextAt(time: LocalTime, after: LocalDateTime): LocalDateTime {
        val today = after.toLocalDate().atTime(time)
        return if (today.isAfter(after)) today else today.plusDays(1)
    }
}
