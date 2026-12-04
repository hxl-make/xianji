package com.xianji.app.reminder

import com.xianji.app.data.Category
import com.xianji.app.data.Item
import com.xianji.app.data.Location
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ReminderSchedulingTest {
    @Test fun medicinesWithCollidingLegacyIdsHaveSeparateNotificationTags() {
        val first = Item(
            uid = "00000000-0000-0000-0000-000000000001",
            name = "A", category = Category.MEDICINE, location = Location.MEDICINE_BOX,
            expiryDate = LocalDate.of(2027, 1, 1), remindDays = 30,
        )
        val second = first.copy(uid = "00000000-0000-0000-0000-000000000122", name = "B")
        assertEquals(first.uid.hashCode() and 0x3ff, second.uid.hashCode() and 0x3ff)
        assertNotEquals(MedicineAlarm.notificationTag(first), MedicineAlarm.notificationTag(second))
        assertEquals(MedicineAlarm.notificationTag(first), MedicineAlarm.notificationTag(first.copy(name = "Renamed")))
    }

    @Test fun dailyReminderStaysAtTheChosenHourAcrossDaylightSavingChanges() {
        val spring = ZonedDateTime.parse("2026-03-28T09:00:00+01:00[Europe/Berlin]")
        val autumn = ZonedDateTime.parse("2026-10-24T09:00:00+02:00[Europe/Berlin]")
        assertEquals(Duration.ofHours(23), nextReminderDelay(spring, 9, 0))
        assertEquals(Duration.ofHours(25), nextReminderDelay(autumn, 9, 0))
    }

    @Test fun sameDayAndFollowingDayUseTheNextFutureReminder() {
        val now = ZonedDateTime.parse("2026-12-03T08:30:00+08:00[Asia/Shanghai]")
        assertEquals(Duration.ofMinutes(30), nextReminderDelay(now, 9, 0))
        assertEquals(Duration.ofHours(24), nextReminderDelay(now.plusMinutes(30), 9, 0))
    }

    @Test fun aSkippedHourDoesNotShiftTheFollowingDaysReminder() {
        val afterGap = ZonedDateTime.parse("2026-03-29T04:00:00+02:00[Europe/Berlin]")
        val next = afterGap.plus(nextReminderDelay(afterGap, 2, 30))
        assertEquals(ZonedDateTime.parse("2026-03-30T02:30:00+02:00[Europe/Berlin]"), next)
    }
}
