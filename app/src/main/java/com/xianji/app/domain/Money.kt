package com.xianji.app.domain

import com.xianji.app.data.Item
import com.xianji.app.data.ItemStatus

/** 金额都按「分」存，避免小数误差。价格是这一条物品一共多少钱（不是单价）。 */
object Money {
    /** 输入框里最多这么多位整数（99 万多）。 */
    private const val MAX_YUAN_DIGITS = 6

    /** 输入时只留数字和一个小数点，小数最多两位。 */
    fun cleanInput(text: String): String {
        val kept = text.filter { it.isDigit() || it == '.' }
        val dot = kept.indexOf('.')
        if (dot < 0) return kept.take(MAX_YUAN_DIGITS)
        val whole = kept.substring(0, dot).take(MAX_YUAN_DIGITS)
        val fraction = kept.substring(dot + 1).filter(Char::isDigit).take(2)
        return "$whole.$fraction"
    }

    /** 「12.5」→ 1250 分；空、0 或看不懂的返回 null（表示没填价格）。 */
    fun parse(text: String): Long? {
        val t = cleanInput(text.trim())
        if (t.isEmpty() || t == ".") return null
        val dot = t.indexOf('.')
        val yuan = (if (dot < 0) t else t.substring(0, dot)).ifEmpty { "0" }.toLong()
        val fen = if (dot < 0) 0L else t.substring(dot + 1).padEnd(2, '0').toLong()
        return (yuan * 100 + fen).takeIf { it > 0 }
    }

    /** 编辑时回填输入框：1250 → 「12.5」，1200 → 「12」。 */
    fun inputText(cents: Long?): String {
        if (cents == null) return ""
        val fen = cents % 100
        return when {
            fen == 0L -> "${cents / 100}"
            fen % 10 == 0L -> "${cents / 100}.${fen / 10}"
            else -> "${cents / 100}.${fen.toString().padStart(2, '0')}"
        }
    }

    /** 显示用：1250 → 「12.50」，1200 → 「12」。前面的「¥」在字符串资源里。 */
    fun format(cents: Long): String {
        val fen = cents % 100
        return if (fen == 0L) "${cents / 100}" else "${cents / 100}.${fen.toString().padStart(2, '0')}"
    }
}

/** 一段时间里「吃完了」和「扔掉了」的金额；priced 是填了价格的件数（条数）。 */
data class MoneyTotals(
    val usedCents: Long = 0,
    val tossedCents: Long = 0,
    val usedPriced: Int = 0,
    val tossedPriced: Int = 0,
)

/** 本月和累计。按全家算：同步过来的家人记录也在 [Item] 表里。 */
data class Spending(val month: MoneyTotals = MoneyTotals(), val total: MoneyTotals = MoneyTotals())

/** [handled] 是已处理（吃完／扔掉）的物品；[from]..[to) 是本月的时间范围（毫秒）。 */
fun spendingOf(handled: List<Item>, from: Long, to: Long): Spending {
    val live = handled.filter { !it.deleted && it.status != ItemStatus.ACTIVE }
    val inMonth = live.filter { it.handledAt != null && it.handledAt >= from && it.handledAt < to }
    return Spending(month = totalsOf(inMonth), total = totalsOf(live))
}

private fun totalsOf(items: List<Item>): MoneyTotals {
    val used = items.filter { it.status == ItemStatus.USED && it.priceCents != null }
    val tossed = items.filter { it.status == ItemStatus.DISCARDED && it.priceCents != null }
    return MoneyTotals(
        usedCents = used.sumOf { it.priceCents!! },
        tossedCents = tossed.sumOf { it.priceCents!! },
        usedPriced = used.size,
        tossedPriced = tossed.size,
    )
}
