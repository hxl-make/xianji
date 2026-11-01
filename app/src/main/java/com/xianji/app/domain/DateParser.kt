package com.xianji.app.domain

import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class ShelfUnit(val label: String) { DAY("天"), MONTH("个月"), YEAR("年") }

data class ShelfLife(val amount: Int, val unit: ShelfUnit) {
    val label: String get() = "$amount ${unit.label}"

    /** 到期日 = 生产日期 + 保质期 - 1 天（生产当天算第一天）。 */
    fun expiryFrom(production: LocalDate): LocalDate = when (unit) {
        ShelfUnit.DAY -> production.plusDays(amount - 1L)
        ShelfUnit.MONTH -> production.plusMonths(amount.toLong()).minusDays(1)
        ShelfUnit.YEAR -> production.plusYears(amount.toLong()).minusDays(1)
    }

    companion object {
        fun fromLabel(label: String?): ShelfLife? {
            val parts = label?.trim()?.split(" ") ?: return null
            val amount = parts.getOrNull(0)?.toIntOrNull() ?: return null
            val unit = ShelfUnit.entries.firstOrNull { it.label == parts.getOrNull(1) } ?: return null
            return ShelfLife(amount, unit)
        }
    }
}

enum class DateSource { LABELED, COMPUTED, GUESSED, PRODUCTION_ONLY, NONE }

data class ParsedDates(
    val expiry: LocalDate? = null,
    val production: LocalDate? = null,
    val shelfLife: ShelfLife? = null,
    val openedDays: Int? = null,
    val source: DateSource = DateSource.NONE,
    /** 识别时用到的原文片段，拍照页用来框出位置。 */
    val matched: List<String> = emptyList(),
) {
    val hasAnything: Boolean get() = expiry != null || production != null || shelfLife != null

    val explanation: String get() = when (source) {
        DateSource.LABELED -> "包装上写的到期日"
        DateSource.COMPUTED -> "生产日期 + 保质期 ${shelfLife?.label}"
        DateSource.GUESSED -> "按包装上的日期推测，请核对"
        DateSource.PRODUCTION_ONLY -> "找到生产日期，请补上保质期"
        DateSource.NONE -> "没有识别到日期"
    }
}

/**
 * 从包装上识别出的文字里找到期日。
 *
 * 规则：
 * - 有「有效期至 / 保质期至 / 到期日 / EXP / BB」等字样的日期，直接当到期日；
 * - 有「生产日期」+「保质期 N 天/个月/年」，自动推算；
 * - 没有字样时，两个日期取早的当生产日期、晚的当到期日；只有一个日期时，
 *   已经过去的当生产日期，还没到的当到期日。
 */
object DateParser {
    private enum class Role { EXPIRY, PRODUCTION, NONE }

    private class Hit(val date: LocalDate, val monthOnly: Boolean, val shortYear: Boolean, val start: Int, val raw: String) {
        var role = Role.NONE

        /** 只写到月的到期日（如「有效期至 2027.05」）按当月最后一天算。 */
        val asExpiry: LocalDate get() = if (monthOnly) date.with(TemporalAdjusters.lastDayOfMonth()) else date
    }

    private class Pattern(
        val regex: Regex,
        val monthOnly: Boolean = false,
        val shortYear: Boolean = false,
        val toDate: (List<String>) -> LocalDate?,
    )

    private const val WS = "[ \\t]"
    private const val CN_NUM = "[一二两三四五六七八九十百]{1,5}"

    private val PATTERNS = listOf(
        // 2026.05.08 / 2026-5-8 / 2026年5月8日 / 2026 05 08
        Pattern(Regex("(?<!\\d)(20\\d{2})(?:$WS*[年.\\-/]$WS*|$WS+)(\\d{1,2})(?:$WS*[月.\\-/]$WS*|$WS+)(\\d{1,2})(?:$WS*日)?(?!\\d)")) {
            date(it[1].toInt(), it[2].toInt(), it[3].toInt())
        },
        // 20260508
        Pattern(Regex("(?<!\\d)(20\\d{2})(\\d{2})(\\d{2})(?!\\d)")) {
            date(it[1].toInt(), it[2].toInt(), it[3].toInt())
        },
        // 08.05.2026（进口商品常见的日/月/年，不成立时再按月/日/年）
        Pattern(Regex("(?<!\\d)(\\d{1,2})[./\\-](\\d{1,2})[./\\-](20\\d{2})(?!\\d)")) {
            date(it[3].toInt(), it[2].toInt(), it[1].toInt()) ?: date(it[3].toInt(), it[1].toInt(), it[2].toInt())
        },
        // 26.05.08，两位年份容易误判，只在前面有字样时才用
        Pattern(Regex("(?<![\\d.])(\\d{2})[./\\-](\\d{2})[./\\-](\\d{2})(?![\\d.])"), shortYear = true) {
            date(2000 + it[1].toInt(), it[2].toInt(), it[3].toInt())
        },
        // 2027.05 / 2027年5月
        Pattern(Regex("(?<!\\d)(20\\d{2})$WS*[年.\\-/]$WS*(\\d{1,2})(?:$WS*月)?(?!\\d|[.\\-/]\\d)"), monthOnly = true) {
            date(it[1].toInt(), it[2].toInt(), 1)
        },
        // 05/2027
        Pattern(Regex("(?<!\\d)(\\d{1,2})$WS*/$WS*(20\\d{2})(?!\\d)"), monthOnly = true) {
            date(it[2].toInt(), it[1].toInt(), 1)
        },
    )

    private val SHELF = Regex(
        "(?:保质期|保存期|有效期|质保期|保鲜期|赏味期)$WS*(?:为|是)?$WS*:?$WS*(?:常温|冷藏|冷冻|未开封|密封)?$WS*(?:下|保存)?$WS*(?:为|:)?$WS*" +
            "(\\d{1,4}|$CN_NUM)$WS*(个月|月|天|日|年)"
    )
    private val SHELF_EN = Regex("(?i)shelf$WS*life$WS*:?$WS*(\\d{1,4})$WS*(months?|days?|years?)")
    private val OPENED = Regex("开(?:封|启|瓶|袋)后[^\\d\\n]{0,8}?(\\d{1,3}|$CN_NUM)$WS*(天|日|周|星期|个月|月)")

    private val EXPIRY_KEYS = listOf(
        "有效期至", "有效期到", "有效日期", "有效期", "保质期至", "保质期到", "保质期", "到期日期", "到期日", "到期",
        "失效日期", "失效期", "截止日期", "限用日期", "此日期前", "最佳食用", "赏味期限",
        "EXP", "BBE", "BB", "BEST BEFORE", "USE BY",
    )
    private val PRODUCTION_KEYS = listOf(
        "生产日期", "生产日", "生产", "制造日期", "制造", "产日", "出厂日期", "出厂",
        "包装日期", "灌装日期", "加工日期", "MFG", "MFD", "PROD", "PD",
    )

    private val OCR_ZERO = Regex("(?<=\\d)[Oo]|[Oo](?=\\d)")
    private val OCR_ONE = Regex("(?<=\\d)[lI|](?=\\d)")

    fun parse(raw: String, today: LocalDate = LocalDate.now()): ParsedDates {
        val text = normalize(raw)
        val hits = findDates(text, today)
        hits.forEach { it.role = roleOf(contextBefore(text, it.start)) }
        val usable = hits.filter { !it.shortYear || it.role != Role.NONE }
        val shelf = findShelfLife(text)
        val opened = findOpenedDays(text)
        val matched = mutableListOf<String>()
        shelf?.let { matched += it.second }

        val labeledExpiry = usable.filter { it.role == Role.EXPIRY }.maxByOrNull { it.asExpiry }
        val labeledProduction = usable.filter { it.role == Role.PRODUCTION }.minByOrNull { it.date }
        val unlabeled = usable.filter { it.role == Role.NONE }.sortedBy { it.date }

        if (labeledExpiry != null) {
            val expiry = labeledExpiry.asExpiry
            val production = labeledProduction ?: unlabeled.firstOrNull { it.date.isBefore(expiry) }
            matched += labeledExpiry.raw
            production?.let { matched += it.raw }
            return ParsedDates(expiry, production?.date, shelf?.first, opened, DateSource.LABELED, matched)
        }

        val rest = unlabeled.toMutableList()
        var production = labeledProduction
        if (production == null) {
            if (rest.size >= 2 && rest.last().date.isAfter(rest.first().date)) {
                production = rest.removeAt(0)
            } else if (rest.size == 1 && !rest[0].date.isAfter(today)) {
                production = rest.removeAt(0)
            }
        }

        if (production != null) {
            matched += production.raw
            val made = production.date
            val later = rest.lastOrNull { it.date.isAfter(made) }
            return when {
                later != null -> {
                    matched += later.raw
                    ParsedDates(later.asExpiry, made, shelf?.first, opened, DateSource.GUESSED, matched)
                }
                shelf != null -> ParsedDates(shelf.first.expiryFrom(made), made, shelf.first, opened, DateSource.COMPUTED, matched)
                else -> ParsedDates(null, made, null, opened, DateSource.PRODUCTION_ONLY, matched)
            }
        }

        val guess = rest.lastOrNull()
        if (guess != null) {
            matched += guess.raw
            return ParsedDates(guess.asExpiry, null, shelf?.first, opened, DateSource.GUESSED, matched)
        }
        return ParsedDates(shelfLife = shelf?.first, openedDays = opened, matched = matched)
    }

    /** 全角转半角，并修正识别里常见的 O→0、l→1 混淆。 */
    fun normalize(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            sb.append(
                when (ch) {
                    in '０'..'９' -> '0' + (ch - '０')
                    in 'Ａ'..'Ｚ' -> 'A' + (ch - 'Ａ')
                    in 'ａ'..'ｚ' -> 'a' + (ch - 'ａ')
                    '：' -> ':'
                    '．', '。', '·' -> '.'
                    '／' -> '/'
                    '－', '—', '–', '―' -> '-'
                    '　' -> ' '
                    '\r' -> '\n'
                    else -> ch
                }
            )
        }
        return OCR_ONE.replace(OCR_ZERO.replace(sb.toString(), "0"), "1")
    }

    private fun date(year: Int, month: Int, day: Int): LocalDate? = runCatching { LocalDate.of(year, month, day) }.getOrNull()

    private fun findDates(text: String, today: LocalDate): List<Hit> {
        val taken = BooleanArray(text.length)
        val hits = mutableListOf<Hit>()
        for (pattern in PATTERNS) {
            for (match in pattern.regex.findAll(text)) {
                val range = match.range
                if (range.any { taken[it] }) continue
                val date = pattern.toDate(match.groupValues) ?: continue
                if (date.year < today.year - 15 || date.year > today.year + 15) continue
                range.forEach { taken[it] = true }
                hits += Hit(date, pattern.monthOnly, pattern.shortYear, range.first, match.value.trim())
            }
        }
        return hits.sortedBy { it.start }
    }

    /** 日期前面的文字；日期单独占一行时，看上一行（标签常在上一行）。 */
    private fun contextBefore(text: String, start: Int): String {
        val lineStart = text.lastIndexOf('\n', start - 1) + 1
        val sameLine = text.substring(lineStart, start)
        if (lineStart == 0 || sameLine.any { it.isLetter() }) return sameLine.takeLast(24)
        val previousStart = text.lastIndexOf('\n', lineStart - 2) + 1
        return text.substring(previousStart, lineStart - 1).takeLast(24)
    }

    private fun roleOf(context: String): Role {
        val ctx = SHELF.replace(context, " ").uppercase()
        var bestEnd = -1
        var bestLength = 0
        var role = Role.NONE
        for ((keys, keyRole) in listOf(EXPIRY_KEYS to Role.EXPIRY, PRODUCTION_KEYS to Role.PRODUCTION)) {
            for (key in keys) {
                val index = ctx.lastIndexOf(key)
                if (index < 0) continue
                val end = index + key.length
                if (end > bestEnd || (end == bestEnd && key.length > bestLength)) {
                    bestEnd = end
                    bestLength = key.length
                    role = keyRole
                }
            }
        }
        if (role == Role.NONE) return role
        // 字样和日期之间隔着别的数字或太多字，说明不是在说这个日期
        val gap = ctx.substring(bestEnd)
        return if (gap.length > 12 || gap.any { it.isDigit() }) Role.NONE else role
    }

    private fun findShelfLife(text: String): Pair<ShelfLife, String>? {
        for (match in SHELF.findAll(text)) {
            val amount = chineseNumber(match.groupValues[1]) ?: continue
            val unit = when (match.groupValues[2]) {
                "天", "日" -> ShelfUnit.DAY
                "年" -> ShelfUnit.YEAR
                else -> ShelfUnit.MONTH
            }
            if (plausible(amount, unit)) return ShelfLife(amount, unit) to match.value
        }
        for (match in SHELF_EN.findAll(text)) {
            val amount = match.groupValues[1].toInt()
            val word = match.groupValues[2].lowercase()
            val unit = when {
                word.startsWith("day") -> ShelfUnit.DAY
                word.startsWith("year") -> ShelfUnit.YEAR
                else -> ShelfUnit.MONTH
            }
            if (plausible(amount, unit)) return ShelfLife(amount, unit) to match.value
        }
        return null
    }

    private fun plausible(amount: Int, unit: ShelfUnit): Boolean = amount > 0 && when (unit) {
        ShelfUnit.DAY -> amount <= 3650
        ShelfUnit.MONTH -> amount <= 120
        ShelfUnit.YEAR -> amount <= 20
    }

    private fun findOpenedDays(text: String): Int? {
        val match = OPENED.find(text) ?: return null
        val n = chineseNumber(match.groupValues[1]) ?: return null
        val days = when (match.groupValues[2]) {
            "周", "星期" -> n * 7
            "个月", "月" -> n * 30
            else -> n
        }
        return days.takeIf { it in 1..1095 }
    }

    /** 「12」「十二」「二十四」「一百八十」都能读。 */
    private fun chineseNumber(s: String): Int? {
        s.toIntOrNull()?.let { return it }
        val digits = mapOf('一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9)
        var total = 0
        var current = 0
        for (ch in s) {
            when (ch) {
                '百' -> { total += (if (current == 0) 1 else current) * 100; current = 0 }
                '十' -> { total += (if (current == 0) 1 else current) * 10; current = 0 }
                else -> current = digits[ch] ?: return null
            }
        }
        return (total + current).takeIf { it > 0 }
    }
}
