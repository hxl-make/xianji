package com.xianji.app.ui.edit

import com.xianji.app.domain.DateParser
import com.xianji.app.domain.ScanOutcome
import com.xianji.app.domain.mergeScanDates
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditStateTest {
    private val date = LocalDate.of(2026, 11, 3)
    private val blank = EditState(loaded = true)

    @Test fun photoWithoutDatesKeepsShelfLifeAndAsksForProduction() {
        val parsed = DateParser.parse("保质期 6 个月", date)
        val form = blank.withScan(ScanOutcome(null, parsed))
        assertEquals("6", form.shelfAmount)
        assertEquals(DateMode.PRODUCTION, form.dateMode)
        assertEquals(listOf(RequiredField.PRODUCTION, RequiredField.NAME), form.missingFields)
    }

    @Test fun complementaryDatesReachTheFormWithoutRequiringShelfLife() {
        val expiry = date.plusMonths(6)
        val parsed = mergeScanDates(DateParser.parse("生产日期 $date", date), DateParser.parse("EXP $expiry", date))
        val form = blank.withScan(ScanOutcome(null, parsed))
        assertEquals(date, form.productionDate)
        assertEquals(expiry, form.computedExpiry)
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

    @Test fun productionModeIgnoresDirectExpiryAndRequiresPositiveShelfLife() {
        val derived = blank.copy(dateMode = DateMode.PRODUCTION, name = "Milk", expiryDate = date)
        assertEquals(listOf(RequiredField.PRODUCTION, RequiredField.SHELF_AMOUNT), derived.missingFields)
        val made = derived.copy(productionDate = date, shelfAmount = "0")
        assertEquals(listOf(RequiredField.SHELF_AMOUNT), made.missingFields)
        assertFalse(made.canSave)
        assertEquals(listOf(RequiredField.PRODUCTION), derived.copy(shelfAmount = "1").missingFields)
        assertTrue(made.copy(shelfAmount = "1").canSave)
        assertTrue(made.copy(dateMode = DateMode.EXPIRY).canSave)
    }
}
