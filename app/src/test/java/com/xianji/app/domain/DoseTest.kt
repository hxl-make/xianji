package com.xianji.app.domain

import com.xianji.app.data.Category
import com.xianji.app.data.Item
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.Location
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class DoseTest {
    private val me = "me"
    private val mom = "mom"

    private fun medicine(name: String, times: String?, forId: String? = me, status: ItemStatus = ItemStatus.ACTIVE, category: Category = Category.MEDICINE) = Item(
        uid = name, name = name, category = category, location = Location.MEDICINE_BOX, expiryDate = LocalDate.of(2027, 1, 1),
        remindDays = 30, status = status, doseTimes = times, doseAmount = "1", doseUnit = DoseUnit.TABLET.name, doseFor = forId,
    )

    private fun at(text: String) = LocalDateTime.parse(text)

    @Test fun timesAreParsedSortedAndDeduplicated() {
        assertEquals(listOf(LocalTime.of(8, 0), LocalTime.of(12, 30), LocalTime.of(20, 0)), Dose.parseTimes("20:00, 08:00,12:30,8:00,bad,25:00"))
        assertEquals(emptyList<LocalTime>(), Dose.parseTimes(null))
        assertEquals("08:00,12:30", Dose.formatTimes(listOf(LocalTime.of(12, 30), LocalTime.of(8, 0))))
    }

    @Test fun changingHowOftenKeepsChosenTimes() {
        val custom = listOf(LocalTime.of(7, 30), LocalTime.of(19, 30))
        assertEquals(listOf(LocalTime.of(7, 30)), Dose.resize(custom, 1))
        assertEquals(listOf(LocalTime.of(7, 30), LocalTime.of(8, 0), LocalTime.of(19, 30)), Dose.resize(custom, 3))
        assertEquals(3, Dose.defaultTimes(3).size)
        assertEquals(Dose.MAX_TIMES, Dose.resize(custom, 99).size)
    }

    @Test fun amountKeepsOneDecimalPoint() {
        assertEquals("0.5", Dose.cleanAmount("0.5"))
        assertEquals("1.25", Dose.cleanAmount("1.2.5"))
        assertEquals("2", Dose.cleanAmount("2片"))
    }

    @Test fun nextDoseIsTheEarliestUpcomingTime() {
        val items = listOf(medicine("降压药", "08:00,20:00"), medicine("维生素", "12:00"))
        val next = Dose.next(items, me, at("2026-11-02T09:30"))!!
        assertEquals(at("2026-11-02T12:00"), next.at)
        assertEquals(listOf("维生素"), next.items.map { it.name })
    }

    @Test fun afterTheLastDoseOfTheDayComesTomorrowMorning() {
        val items = listOf(medicine("降压药", "08:00,20:00"), medicine("钙片", "08:00"))
        val next = Dose.next(items, me, at("2026-11-02T20:00"))!!
        assertEquals(at("2026-11-03T08:00"), next.at)
        assertEquals(setOf("降压药", "钙片"), next.items.map { it.name }.toSet())
    }

    @Test fun onlyRemindsThePersonWhoTakesIt() {
        val items = listOf(medicine("妈妈的药", "08:00", forId = mom))
        assertNull(Dose.next(items, me, at("2026-11-02T07:00")))
        assertEquals(at("2026-11-02T08:00"), Dose.next(items, mom, at("2026-11-02T07:00"))!!.at)
    }

    @Test fun finishedTurnedOffOrNotMedicineDoesNotRemind() {
        val items = listOf(
            medicine("吃完了", "08:00", status = ItemStatus.USED),
            medicine("没开提醒", null),
            medicine("牛奶", "08:00", category = Category.FOOD),
            medicine("删了", "08:00").copy(deleted = true),
        )
        assertNull(Dose.next(items, me, at("2026-11-02T07:00")))
    }

    @Test fun dueMatchesTheMinute() {
        val items = listOf(medicine("降压药", "08:00,20:00"), medicine("维生素", "12:00"))
        assertEquals(listOf("降压药"), Dose.due(items, me, at("2026-11-02T20:00:30")).map { it.name })
        assertEquals(emptyList<String>(), Dose.due(items, me, at("2026-11-02T20:01")).map { it.name })
    }
}
