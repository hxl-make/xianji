package com.xianji.app.domain

import com.xianji.app.data.Category
import com.xianji.app.data.Item
import com.xianji.app.data.Location
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ExpiryTest {
    private val today = LocalDate.of(2026, 11, 1)
    private fun item(expiry: LocalDate, openedDays: Int? = null, opened: LocalDate? = null) = Item(
        name = "番茄酱", category = Category.FOOD, location = Location.FRIDGE,
        expiryDate = expiry, remindDays = 3, openedShelfDays = openedDays, openedDate = opened,
    )

    @Test fun openedShortensExpiry() {
        val i = item(LocalDate.of(2027, 6, 1), openedDays = 30, opened = today)
        assertEquals(LocalDate.of(2026, 11, 30), i.effectiveExpiry())
        assertEquals(29L, i.daysLeft(today))
    }

    @Test fun openedNeverExtendsExpiry() {
        val i = item(LocalDate.of(2026, 11, 5), openedDays = 30, opened = today)
        assertEquals(LocalDate.of(2026, 11, 5), i.effectiveExpiry())
    }

    @Test fun stages() {
        assertEquals(0, reminderStage(10, 3, true))
        assertEquals(1, reminderStage(3, 3, true))
        assertEquals(2, reminderStage(0, 3, true))
        assertEquals(1, reminderStage(0, 3, false))
        assertEquals(3, reminderStage(-1, 3, true))
    }

    // 「还剩几天」的文字在字符串资源里，中英文是否齐全见 StringResourcesTest
    @Test fun freshness() {
        assertEquals(Freshness.EXPIRED, freshnessOf(-1, 3))
        assertEquals(Freshness.SOON, freshnessOf(0, 3))
        assertEquals(Freshness.SOON, freshnessOf(3, 3))
        assertEquals(Freshness.FRESH, freshnessOf(4, 3))
    }
}
