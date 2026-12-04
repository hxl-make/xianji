package com.xianji.app.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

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
    /** 主要日期是否只写到月份（如 2027.05）；精确到日的识别优先于只到月的识别。 */
    val monthOnly: Boolean = false,
) {
    val hasDate: Boolean get() = expiry != null || production != null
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
 * - 有「有效期至 / 保质期至 / 到期日 / EXP / BB」等字样的日期，直接当到期日；字样一般在日期前面，
 *   前面没有时也看紧跟在日期后面（或下一行开头）的字样；
 * - 有「生产日期」+「保质期 N 天/个月/年」，自动推算；
 * - 没有字样时，两个日期取早的当生产日期、晚的当到期日；只有一个日期时，
 *   已经过去的当生产日期，还没到的当到期日。
 */
object DateParser {
    private enum class Role { EXPIRY, PRODUCTION, NONE }

    /** 两位年份的读法：26.05.08 是年.月.日，24.04.18 是日.月.年。 */
    private enum class Order { YMD, DMY }

    /** [latin]：字样是英文等拼音文字（决定两位年份按哪种顺序读）。 */
    private class Label(val role: Role, val latin: Boolean)

    private val NO_LABEL = Label(Role.NONE, false)

    private class Hit(
        var date: LocalDate,
        val monthOnly: Boolean,
        val start: Int,
        val end: Int,
        val raw: String,
        /** 两位年份的日期有几种读得通的读法，等看过字样再定。 */
        val readings: Map<Order, LocalDate> = emptyMap(),
    ) {
        var label = NO_LABEL
        val role: Role get() = label.role
        val shortYear: Boolean get() = readings.isNotEmpty()

        /** 只写到月的到期日（如「有效期至 2027.05」）按当月最后一天算。 */
        val asExpiry: LocalDate get() = if (monthOnly) date.with(TemporalAdjusters.lastDayOfMonth()) else date
    }

    private class Pattern(
        val regex: Regex,
        val monthOnly: Boolean = false,
        val toDate: (List<String>) -> LocalDate?,
    )

    private const val WS = "[ \\t]"
    private const val CN_NUM = "[一二两三四五六七八九十百]{1,5}"
    // 日期到此为止：后面不是数字，或者是紧贴着的钟点（12时 / 12:30）
    private const val END = "(?:(?!\\d)|(?=\\d{1,2}(?:$WS*[时点]|:\\d{2})))"

    private val PATTERNS = listOf(
        // 2026.05.08 / 2026-5-8 / 2026年5月8日 / 2026 05 08；后面紧跟的钟点（「2017.09.1312时」）不算进日
        Pattern(Regex("(?<!\\d)(20\\d{2})(?:$WS*[年.\\-/]$WS*|$WS+)(\\d{1,2})(?:$WS*[月.\\-/]$WS*|$WS+)(\\d{1,2})(?:$WS*日)?$END")) {
            date(it[1].toInt(), it[2].toInt(), it[3].toInt())
        },
        // 20260508
        Pattern(Regex("(?<!\\d)(20\\d{2})(\\d{2})(\\d{2})(?!\\d)")) {
            date(it[1].toInt(), it[2].toInt(), it[3].toInt())
        },
        // 08.05.2026 / 13 / 12 / 2014（进口商品常见的日/月/年，不成立时再按月/日/年）
        Pattern(Regex("(?<!\\d)(\\d{1,2})$WS*[./\\-]$WS*(\\d{1,2})$WS*[./\\-]$WS*(20\\d{2})$END")) {
            date(it[3].toInt(), it[2].toInt(), it[1].toInt()) ?: date(it[3].toInt(), it[1].toInt(), it[2].toInt())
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

    // 26.05.08 / 24.04.18，两位年份容易误判，见 readShortYears
    private val SHORT_YEAR = Regex("(?<![\\d.])(\\d{1,2})$WS*([./\\-])$WS*(\\d{1,2})$WS*\\2$WS*(\\d{1,2})(?![\\d.])")

    private val SHELF = Regex(
        "(?:保质期|保存期|有效期|质保期|保鲜期|赏味期)(?:限)?$WS*(?:为|是)?$WS*:?$WS*(?:常温|冷藏|冷冻|未开封|密封)?$WS*(?:下|保存)?$WS*(?:为|:)?$WS*" +
            "(\\d{1,4}|$CN_NUM)$WS*(个月|月|天|日|年)"
    )
    private val SHELF_EN = Regex("(?i)shelf$WS*life$WS*:?$WS*(\\d{1,4})$WS*(months?|days?|years?)")
    private val OPENED = Regex("开(?:封|启|瓶|袋)后[^\\d\\n]{0,8}?(\\d{1,3}|$CN_NUM)$WS*(天|日|周|星期|个月|月)")

    private val EXPIRY_KEYS = listOf(
        "有效期至", "有效期到", "有效日期", "有效期限", "有效期", "保质期至", "保质期到", "保质期", "到期日期", "到期日", "到期",
        "失效日期", "失效期", "截止日期", "限用日期", "此日期前", "最佳食用", "赏味期限", "消费期限", "使用期限",
        "유통기한", "소비기한",
        "EXP", "EXPIRY DATE", "EXPIRATION DATE", "EXPIRY", "EXPIRES", "EXPIRATION",
        "BBE", "BB", "BEST BEFORE", "BEST BY", "BEST IF USED BY", "USE BY", "USE BEFORE",
        "MINDESTENS HALTBAR BIS", "HALTBAR BIS", "MHD", "VERBRAUCHEN BIS", "ENTRO", "ANTES DEL", "CADUCIDAD",
    )
    private val PRODUCTION_KEYS = listOf(
        "生产日期", "生产日", "生产", "制造日期", "制造", "产日", "出厂日期", "出厂",
        "包装日期", "灌装日期", "加工日期", "제조일자", "제조일", "제조",
        "MFG", "MFD", "PROD", "PD", "PRODUCTION", "PRODUCED", "MANUFACTURE", "MANUFACTURED", "PKD", "PACKED",
    )
    private val KEYS = EXPIRY_KEYS.map { it to Role.EXPIRY } + PRODUCTION_KEYS.map { it to Role.PRODUCTION }

    /** 繁体和大写数字换成规则里用的写法，一个字换一个字，拍照页靠这个对上每一行。 */
    private val CHAR_MAP: Map<Char, Char> = (
        "製制產产質质賞赏費费個个開开後后啟启凍冻兩两鮮鲜溫温週周効效為为內内廠厂裝装時时ヶ个ヵ个" +
            "壹一貳二贰二參三叁三肆四伍五陸六陆六柒七捌八玖九拾十佰百"
        ).chunked(2).associate { it[0] to it[1] }

    private val OCR_ZERO = Regex("(?<=\\d)[Oo]|[Oo](?=\\d)")
    private val OCR_ONE = Regex("(?<=\\d)[lI|](?=\\d)")
    // 13/12/2014 的细斜杠常被读成 | 或 l，要在把它们当成 1 之前换回斜杠
    private val SLASH_BAR = Regex(
        "(?<!\\d)\\d{1,2}$WS*[|lI]$WS*\\d{1,2}$WS*[|lI]$WS*20\\d{2}(?!\\d)|(?<!\\d)20\\d{2}$WS*[|lI]$WS*\\d{1,2}$WS*[|lI]$WS*\\d{1,2}(?!\\d)"
    )
    private val BAR = Regex("[|lI]")
    // 第二个斜杠被读成 1：13/1212014
    private val SLASH_ONE = Regex("(?<!\\d)(\\d{1,2})([/.])(\\d{2})1(20\\d{2})(?!\\d)")

    fun parse(raw: String, today: LocalDate = LocalDate.now()): ParsedDates {
        val text = normalize(raw)
        val hits = findDates(text, today)
        hits.forEach { hit ->
            val before = labelBefore(contextBefore(text, hit.start))
            hit.label = if (before.role != Role.NONE) before else labelAfter(contextAfter(text, hit.end))
        }
        val usable = readShortYears(hits, today)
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
            return ParsedDates(expiry, production?.date, shelf?.first, opened, DateSource.LABELED, matched, labeledExpiry.monthOnly)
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
                    ParsedDates(later.asExpiry, made, shelf?.first, opened, DateSource.GUESSED, matched, later.monthOnly)
                }
                shelf != null -> ParsedDates(shelf.first.expiryFrom(made), made, shelf.first, opened, DateSource.COMPUTED, matched, production.monthOnly)
                else -> ParsedDates(null, made, null, opened, DateSource.PRODUCTION_ONLY, matched, production.monthOnly)
            }
        }

        val guess = rest.lastOrNull()
        if (guess != null) {
            matched += guess.raw
            return ParsedDates(guess.asExpiry, null, shelf?.first, opened, DateSource.GUESSED, matched, guess.monthOnly)
        }
        return ParsedDates(shelfLife = shelf?.first, openedDays = opened, matched = matched)
    }

    /**
     * 在前一次结果 [previous] 和新识别结果 [fresh] 之间择优，必要时做互补合并：
     * - 都有用信息时按可靠度分档：有字样到期日 > 生产日期+保质期 > 推测双日期 > 推测单日期 > 仅生产日期 > 仅保质期/开封天数 > 空；
     * - 都没算出到期日，但合起来既有生产日期又有保质期时，自动合并推算到期日；
     * - 同档次时，精确到日优于只到月份；精度相同选较新的 [fresh]。
     */
    fun pickBest(previous: ParsedDates?, fresh: ParsedDates?): ParsedDates? {
        if (previous == null) return fresh
        if (fresh == null) return previous

        if (previous.expiry == null && fresh.expiry == null) {
            val prod = fresh.production ?: previous.production
            val shelf = fresh.shelfLife ?: previous.shelfLife
            if (prod != null && shelf != null) {
                val monthOnly = if (fresh.production != null) fresh.monthOnly else previous.monthOnly
                return ParsedDates(
                    expiry = shelf.expiryFrom(prod),
                    production = prod,
                    shelfLife = shelf,
                    openedDays = fresh.openedDays ?: previous.openedDays,
                    source = DateSource.COMPUTED,
                    matched = (previous.matched + fresh.matched).distinct(),
                    monthOnly = monthOnly,
                )
            }
        }

        val prevTier = previous.tier()
        val freshTier = fresh.tier()
        val winner = when {
            freshTier > prevTier -> fresh
            prevTier > freshTier -> previous
            prevTier >= 1 -> when {
                previous.monthOnly && !fresh.monthOnly -> fresh
                !previous.monthOnly && fresh.monthOnly -> previous
                else -> fresh
            }
            prevTier == 0 -> when {
                fresh.shelfLife != null && previous.shelfLife == null -> fresh
                previous.shelfLife != null && fresh.shelfLife == null -> previous
                else -> fresh
            }
            else -> fresh
        }
        val other = if (winner === fresh) previous else fresh
        return if (winner.openedDays == null && other.openedDays != null) {
            winner.copy(openedDays = other.openedDays)
        } else {
            winner
        }
    }

    private fun ParsedDates.tier(): Int = when {
        source == DateSource.LABELED && expiry != null -> 5
        source == DateSource.COMPUTED && expiry != null -> 4
        source == DateSource.GUESSED && expiry != null && production != null -> 3
        source == DateSource.GUESSED && expiry != null -> 2
        source == DateSource.PRODUCTION_ONLY && production != null -> 1
        shelfLife != null || openedDays != null -> 0
        else -> -1
    }

    /** 全角转半角、繁体转简体，并修正识别里常见的 O→0、l→1、斜杠读成竖线或 1 的混淆。长度不变。 */
    fun normalize(raw: String): String {
        val sb = StringBuilder(raw.length)
        for ((index, ch) in raw.withIndex()) {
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
                    '\r' -> if (raw.getOrNull(index + 1) == '\n') ' ' else '\n'
                    else -> CHAR_MAP[ch] ?: ch
                }
            )
        }
        val bars = SLASH_BAR.replace(OCR_ZERO.replace(sb.toString(), "0")) { BAR.replace(it.value, "/") }
        val slashes = SLASH_ONE.replace(bars) { m -> m.groupValues.let { "${it[1]}${it[2]}${it[3]}${it[2]}${it[4]}" } }
        return OCR_ONE.replace(slashes, "1")
    }

    private fun date(year: Int, month: Int, day: Int): LocalDate? = runCatching { LocalDate.of(year, month, day) }.getOrNull()

    private fun findDates(text: String, today: LocalDate): List<Hit> {
        val inRange = { d: LocalDate -> d.year in today.year - 15..today.year + 15 }
        val taken = BooleanArray(text.length)
        val hits = mutableListOf<Hit>()
        for (pattern in PATTERNS) {
            for (match in pattern.regex.findAll(text)) {
                val range = match.range
                if (range.any { taken[it] }) continue
                // 完整日期即使无效也占住原文，不能再把其中的年月当成有效日期。
                range.forEach { taken[it] = true }
                val date = pattern.toDate(match.groupValues)?.takeIf(inRange) ?: continue
                hits += Hit(date, pattern.monthOnly, range.first, range.last + 1, match.value.trim())
            }
        }
        for (match in SHORT_YEAR.findAll(text)) {
            val range = match.range
            if (range.any { taken[it] }) continue
            val (a, _, b, c) = match.destructured.toList().map { it.toIntOrNull() ?: 0 }
            val readings = buildMap {
                date(2000 + a, b, c)?.takeIf(inRange)?.let { put(Order.YMD, it) }
                date(2000 + c, b, a)?.takeIf(inRange)?.let { put(Order.DMY, it) }
            }
            if (readings.isEmpty()) continue
            range.forEach { taken[it] = true }
            hits += Hit(readings.values.first(), false, range.first, range.last + 1, match.value.trim(), readings)
        }
        return hits.sortedBy { it.start }
    }

    /**
     * 两位年份的日期：有字样时，中日韩字样按年.月.日读，英文等字样按日.月.年读，读不通再换另一种；
     * 没有字样的，至少两个能按同一种读法读通才用（取离今天近的那种），只有一个就不用，免得把别的数字当成日期。
     */
    private fun readShortYears(hits: List<Hit>, today: LocalDate): List<Hit> {
        val bare = hits.filter { it.shortYear && it.role == Role.NONE }
        val bareOrder = Order.entries
            .filter { order -> bare.size >= 2 && bare.all { order in it.readings } }
            .minByOrNull { order -> abs(ChronoUnit.DAYS.between(today, bare.maxOf { it.readings.getValue(order) })) }
        for (hit in hits) {
            if (!hit.shortYear) continue
            hit.date = when {
                hit.role != Role.NONE -> hit.readings[if (hit.label.latin) Order.DMY else Order.YMD] ?: hit.readings.values.first()
                bareOrder != null -> hit.readings.getValue(bareOrder)
                else -> continue
            }
        }
        return hits.filter { !it.shortYear || it.role != Role.NONE || bareOrder != null }
    }

    /** 日期前面的文字；日期单独占一行时，看上一行（标签常在上一行）。 */
    private fun contextBefore(text: String, start: Int): String {
        val lineStart = text.lastIndexOf('\n', start - 1) + 1
        val sameLine = text.substring(lineStart, start)
        if (lineStart == 0 || sameLine.any { it.isLetter() }) return sameLine.takeLast(24)
        val previousStart = text.lastIndexOf('\n', lineStart - 2) + 1
        return text.substring(previousStart, lineStart - 1).takeLast(24)
    }

    /** 日期后面的文字；同一行后面没有字时，看下一行（有的包装把「此日期前最佳」印在日期下面）。 */
    private fun contextAfter(text: String, end: Int): String {
        val lineEnd = text.indexOf('\n', end).takeIf { it >= 0 } ?: text.length
        val sameLine = text.substring(end, lineEnd)
        if (lineEnd == text.length || sameLine.any { it.isLetter() }) return sameLine.take(32)
        val nextEnd = text.indexOf('\n', lineEnd + 1).takeIf { it >= 0 } ?: text.length
        return text.substring(lineEnd + 1, nextEnd).take(32)
    }

    private fun labelBefore(context: String): Label {
        val ctx = SHELF.replace(context, " ").uppercase()
        var bestEnd = -1
        var best: Pair<String, Role>? = null
        for ((key, role) in KEYS) {
            val index = ctx.lastIndexOf(key)
            if (index < 0) continue
            val end = index + key.length
            if (key.isLatin() && (ctx.getOrNull(index - 1)?.isLatinLetter() == true || ctx.getOrNull(end)?.isLatinLetter() == true)) continue
            if (end > bestEnd || (end == bestEnd && key.length > best!!.first.length)) {
                bestEnd = end
                best = key to role
            }
        }
        val (key, role) = best ?: return NO_LABEL
        // 字样和日期之间隔着别的数字或太多字，说明不是在说这个日期
        val gap = ctx.substring(bestEnd)
        return if (gap.length > 12 || gap.any { it.isDigit() }) NO_LABEL else Label(role, key.isLatin())
    }

    /** 日期后面要紧跟着字样，而且后面不能再有数字（那是在说下一个日期）；字样要是完整的词，免得 Exported 被当成 EXP。 */
    private fun labelAfter(context: String): Label {
        val ctx = SHELF.replace(context, " ").uppercase()
        if (ctx.any { it.isDigit() }) return NO_LABEL
        var bestIndex = Int.MAX_VALUE
        var best: Pair<String, Role>? = null
        for ((key, role) in KEYS) {
            val index = wordIndex(ctx, key) ?: continue
            if (index < bestIndex || (index == bestIndex && key.length > best!!.first.length)) {
                bestIndex = index
                best = key to role
            }
        }
        val (key, role) = best ?: return NO_LABEL
        return if (bestIndex > 6) NO_LABEL else Label(role, key.isLatin())
    }

    private fun wordIndex(ctx: String, key: String): Int? {
        var from = 0
        while (true) {
            val index = ctx.indexOf(key, from)
            if (index < 0) return null
            val before = ctx.getOrNull(index - 1)
            val after = ctx.getOrNull(index + key.length)
            val boundaryOk = if (key.isLatin()) before?.isLatinLetter() != true && after?.isLatinLetter() != true else after?.isLetter() != true
            if (boundaryOk) return index
            from = index + 1
        }
    }

    private fun String.isLatin(): Boolean = all { it.code < 0x2E80 }
    private fun Char.isLatinLetter(): Boolean = isLetter() && code < 0x2E80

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
