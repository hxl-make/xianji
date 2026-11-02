package com.xianji.app.domain

import com.xianji.app.data.Category
import com.xianji.app.data.Item
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.Location
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class MoneyTest {
    @Test fun parsesYuanToCents() {
        assertEquals(1250L, Money.parse("12.5"))
        assertEquals(1205L, Money.parse("12.05"))
        assertEquals(1200L, Money.parse("12"))
        assertEquals(1200L, Money.parse("12."))
        assertEquals(50L, Money.parse(".5"))
        assertEquals(1299L, Money.parse("¥12.999"))
        assertNull(Money.parse(""))
        assertNull(Money.parse("."))
        assertNull(Money.parse("0"))
        assertNull(Money.parse("abc"))
    }

    @Test fun cleansInput() {
        assertEquals("12.34", Money.cleanInput("12.345"))
        assertEquals("12.34", Money.cleanInput("1a2.3.4"))
        assertEquals("999999", Money.cleanInput("99999999"))
    }

    @Test fun formats() {
        assertEquals("12", Money.format(1200))
        assertEquals("12.50", Money.format(1250))
        assertEquals("0.05", Money.format(5))
        assertEquals("12.5", Money.inputText(1250))
        assertEquals("12.05", Money.inputText(1205))
        assertEquals("12", Money.inputText(1200))
        assertEquals("", Money.inputText(null))
        // 输入框回填的文字再解析回来是同一个金额
        listOf(1L, 10L, 99L, 100L, 1250L, 123456L).forEach { assertEquals(it, Money.parse(Money.inputText(it))) }
    }

    private val from = 1_000_000L
    private val to = 2_000_000L

    private fun item(status: ItemStatus, price: Long?, at: Long?, deleted: Boolean = false) = Item(
        name = "牛奶", category = Category.FOOD, location = Location.FRIDGE, expiryDate = LocalDate.of(2026, 11, 1), remindDays = 3,
        status = status, handledAt = at, priceCents = price, deleted = deleted,
    )

    @Test fun sumsUsedAndTossedForMonthAndAllTime() {
        val items = listOf(
            item(ItemStatus.USED, 1250, from),            // 本月第一刻
            item(ItemStatus.USED, 800, to - 1),           // 本月最后一刻
            item(ItemStatus.USED, 300, from - 1),         // 上个月
            item(ItemStatus.DISCARDED, 599, from + 10),
            item(ItemStatus.DISCARDED, 1000, to),         // 下个月第一刻，不算本月
            item(ItemStatus.DISCARDED, null, from + 20),  // 没填价格
            item(ItemStatus.USED, 9999, from + 30, deleted = true),
            item(ItemStatus.ACTIVE, 7777, null),
        )
        val s = spendingOf(items, from, to)
        assertEquals(MoneyTotals(usedCents = 2050, tossedCents = 599, usedPriced = 2, tossedPriced = 1), s.month)
        assertEquals(MoneyTotals(usedCents = 2350, tossedCents = 1599, usedPriced = 3, tossedPriced = 2), s.total)
    }

    @Test fun emptyWhenNothingHandled() {
        assertEquals(Spending(), spendingOf(emptyList(), from, to))
    }
}
