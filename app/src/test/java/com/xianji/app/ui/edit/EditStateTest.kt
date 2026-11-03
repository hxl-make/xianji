package com.xianji.app.ui.edit

import com.xianji.app.data.Category
import com.xianji.app.data.Item
import com.xianji.app.data.Location
import com.xianji.app.domain.DateParser
import com.xianji.app.domain.ScanOutcome
import com.xianji.app.domain.mergeScanDates
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditStateTest {
    private val date = LocalDate.of(2026, 11, 3)
    private val blank = EditState(loaded = true)

    @Test fun durationAloneStillNeedsBestBeforeDate() {
        val parsed = DateParser.parse("保质期 6 个月", date)
        val form = blank.withScan(ScanOutcome(null, parsed))
        assertFalse(form.scanFound)
        assertNull(form.expiryDate)
        assertEquals(listOf(RequiredField.EXPIRY, RequiredField.NAME), form.missingFields)
    }

    @Test fun complementaryDatesReachTheFormWithoutRequiringShelfLife() {
        val expiry = date.plusMonths(6)
        val parsed = mergeScanDates(DateParser.parse("生产日期 $date", date), DateParser.parse("EXP $expiry", date))
        val form = blank.withScan(ScanOutcome(null, parsed))
        assertEquals(date, form.productionDate)
        assertEquals(expiry, form.expiryDate)
        assertEquals(listOf(RequiredField.NAME), form.missingFields)
    }

    @Test fun directExpiryNeedsOnlyExpiryAndNonblankName() {
        assertEquals(listOf(RequiredField.EXPIRY, RequiredField.NAME), blank.missingFields)
        val dated = blank.copy(expiryDate = date, name = "   ")
        assertEquals(listOf(RequiredField.NAME), dated.missingFields)
        assertFalse(dated.canSave)
        val ready = dated.copy(name = "Milk")
        assertTrue(ready.canSave)
        assertFalse(ready.copy(loaded = false).canSave)
    }

    @Test fun productionAfterBestBeforeCannotBeSilentlyDropped() {
        val form = blank.copy(name = "Milk", expiryDate = date, productionDate = date.plusDays(1))
        assertTrue(form.missingFields.isEmpty())
        assertTrue(form.invalidDateOrder)
        assertFalse(form.canSave)
        assertTrue(form.copy(productionDate = date).canSave)
        assertTrue(form.copy(productionDate = null).canSave)
    }

    @Test fun derivedScanDateCanBeEditedWithoutRecalculatingTheForm() {
        val parsed = DateParser.parse("生产日期 $date 保质期 6 个月", date)
        val form = blank.withScan(ScanOutcome(null, parsed))
        assertEquals(date.plusMonths(6).minusDays(1), form.expiryDate)
        assertEquals("6 个月", form.shelfLifeForSave(null))
        val corrected = form.copy(productionDate = date.minusDays(1))
        assertEquals(form.expiryDate, corrected.expiryDate)
        assertNull(corrected.shelfLifeForSave(null))
    }

    @Test fun editingLegacyRecordsKeepsTheirActualDatesAndUntouchedShelfLabel() {
        val item = Item(
            name = "Milk", category = Category.DRINK, location = Location.FRIDGE, remindDays = 3,
            productionDate = date, expiryDate = date.plusMonths(6).minusDays(1), shelfLife = "6 个月",
        )
        val form = item.toEditState(3, "9:00")
        assertEquals(item.productionDate, form.productionDate)
        assertEquals(item.expiryDate, form.expiryDate)
        assertEquals(item.shelfLife, form.copy(name = "Tea").shelfLifeForSave(item))
        assertNull(form.copy(expiryDate = item.expiryDate.plusDays(1)).shelfLifeForSave(item))
        assertNull(form.copy(productionDate = null).shelfLifeForSave(item))

        val stale = item.copy(shelfLife = "12 个月")
        val unchanged = stale.toEditState(3, "9:00")
        assertEquals(item.expiryDate, unchanged.expiryDate)
        assertEquals(stale.shelfLife, unchanged.shelfLifeForSave(stale))
    }
}
