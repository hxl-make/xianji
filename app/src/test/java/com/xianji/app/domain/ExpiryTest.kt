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

    @Test fun badges() {
        assertEquals("过期 2 天", daysBadge(-2))
        assertEquals("今天到期", daysBadge(0))
        assertEquals("明天到期", daysBadge(1))
        assertEquals("还剩 5 天", daysBadge(5))
        assertEquals(Freshness.SOON, freshnessOf(3, 3))
        assertEquals(Freshness.FRESH, freshnessOf(4, 3))
    }
}
