package com.xianji.app.ui.edit

import com.xianji.app.data.Category
import com.xianji.app.data.Item
import com.xianji.app.data.Location
import com.xianji.app.domain.DateParser
import com.xianji.app.domain.DateSource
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
        val corrected = form.withProduction(date.minusDays(1))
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

    @Test fun newPhotoCorrectsScannedDatesAndPreservesOtherFormInputs() {
        val first = DateParser.parse("生产日期 2026-10-01 EXP 2027-04-01", date)
        val form = blank.withScan(ScanOutcome("old.jpg", first)).copy(
            name = "Milk", quantity = 2, priceText = "12.5", openedEnabled = true, openedDays = 14,
        )
        val newer = DateParser.parse("生产日期 2026-10-05 EXP 2027-04-05", date)
        val result = form.withScan(ScanOutcome("new.jpg", newer))
        assertEquals(newer.production, result.productionDate)
        assertEquals(newer.expiry, result.expiryDate)
        assertEquals(DateSource.LABELED, result.scanResult?.source)
        assertEquals(EditDateOrigin.SCANNED, result.expiryOrigin)
        assertEquals("new.jpg", result.photoPath)
        assertEquals("Milk", result.name)
        assertEquals(2, result.quantity)
        assertEquals("12.5", result.priceText)
        assertTrue(result.openedEnabled)
        assertEquals(14, result.openedDays)
    }

    @Test fun manualCorrectionsAndClearedProductionSurviveFurtherPhotos() {
        val first = DateParser.parse("生产日期 2026-10-01 EXP 2027-04-01", date)
        val manual = blank.withScan(ScanOutcome("old.jpg", first))
            .withExpiry(date.plusYears(1)).withProduction(null)
        val newer = DateParser.parse("生产日期 2026-10-05 EXP 2027-04-05", date)
        val result = manual.withScan(ScanOutcome("new.jpg", newer))
        assertEquals(manual.expiryDate, result.expiryDate)
        assertNull(result.productionDate)
        assertEquals(EditDateOrigin.MANUAL, result.expiryOrigin)
        assertEquals(EditDateOrigin.MANUAL, result.productionOrigin)
        assertNull(result.scanResult)
        assertFalse(result.scanFound)
        assertEquals("new.jpg", result.photoPath)
    }

    @Test fun failedOcrKeepsDatesAndNullPhotoKeepsCurrentImage() {
        val first = DateParser.parse("生产日期 2026-10-01 保质期 6 个月", date)
        val form = blank.withScan(ScanOutcome("old.jpg", first))
        for (parsed in listOf(null, DateParser.parse("没有日期", date))) {
            val result = form.withScan(ScanOutcome("new.jpg", parsed))
            assertEquals(form.expiryDate, result.expiryDate)
            assertEquals(form.productionDate, result.productionDate)
            assertEquals(first, result.scanResult)
            assertFalse(result.scanFound)
            assertEquals("new.jpg", result.photoPath)
        }
        assertEquals(form, form.withScan(ScanOutcome(null, null)))
    }

    @Test fun savedDatesRequireExplicitLabelsAndMissingProductionCanBeFilled() {
        val item = Item(
            name = "Milk", category = Category.DRINK, location = Location.FRIDGE, remindDays = 3,
            expiryDate = date.plusMonths(6),
        )
        val original = item.toEditState(3, "9:00")
        val guess = DateParser.parse("2027-01-10", date)
        val unchanged = original.withScan(ScanOutcome("guess.jpg", guess))
            .withScan(ScanOutcome("guess2.jpg", DateParser.parse("2027-02-10", date)))
        assertEquals(item.expiryDate, unchanged.expiryDate)
        assertEquals(EditDateOrigin.UNKNOWN, unchanged.expiryOrigin)
        val labeled = DateParser.parse("生产日期 2026-10-05 EXP 2027-04-05", date)
        val corrected = unchanged.withScan(ScanOutcome("labeled.jpg", labeled))
        assertEquals(labeled.expiry, corrected.expiryDate)
        assertEquals(labeled.production, corrected.productionDate)
        assertEquals(EditDateOrigin.SCANNED, corrected.expiryOrigin)
        assertEquals(EditDateOrigin.SCANNED, corrected.productionOrigin)
        assertEquals(DateSource.LABELED, corrected.scanResult?.source)
        val knownProduction = item.copy(productionDate = date.minusDays(5)).toEditState(3, "9:00")
        val derived = DateParser.parse("2026-10-05 保质期 6 个月", date)
        val kept = knownProduction.withScan(ScanOutcome("derived.jpg", derived))
        assertEquals(knownProduction.productionDate, kept.productionDate)
        assertEquals(knownProduction.expiryDate, kept.expiryDate)
        val explicit = kept.withScan(ScanOutcome("labeled.jpg", labeled))
        assertEquals(labeled.production, explicit.productionDate)
        assertEquals(labeled.expiry, explicit.expiryDate)
    }

    @Test fun complementaryOcrCannotSilentlyDiscardAManualDateToResolveAConflict() {
        val form = blank.copy(name = "Milk").withProduction(date)
        val earlier = DateParser.parse("EXP 2026-10-01", date)
        val result = form.withScan(ScanOutcome("new.jpg", earlier))
        assertEquals(date, result.productionDate)
        assertEquals(earlier.expiry, result.expiryDate)
        assertTrue(result.invalidDateOrder)
        assertFalse(result.canSave)
    }

    @Test fun staleOcrCannotBlockAComplementaryFieldAfterManualCorrection() {
        val original = DateParser.parse("EXP 2026-10-01", date)
        val form = blank.withScan(ScanOutcome("old.jpg", original)).withExpiry(date.plusMonths(6))
        val made = DateParser.parse("生产日期 2026-11-01", date)
        val result = form.withScan(ScanOutcome("new.jpg", made))
        assertEquals(form.expiryDate, result.expiryDate)
        assertEquals(made.production, result.productionDate)
        assertNull(result.scanResult?.expiry)
        assertFalse(result.invalidDateOrder)
    }

    @Test fun weakerRetakeKeepsPrintedDatesAndTheirMetadata() {
        val printed = DateParser.parse("生产日期 2026-10-01 EXP 2027-04-01", date)
        val form = blank.withScan(ScanOutcome("old.jpg", printed))
        val result = form.withScan(ScanOutcome("new.jpg", DateParser.parse("2026-09-01 2027-05-01", date)))
        assertEquals(form.productionDate, result.productionDate)
        assertEquals(form.expiryDate, result.expiryDate)
        assertEquals(DateSource.LABELED, result.scanResult?.source)
        assertTrue(result.scanResult?.productionLabeled == true)
    }

    @Test fun calculatedExpiryUsesTheProductionDateActuallyKeptInTheForm() {
        val retainedProduction = date.minusDays(3)
        val forms = listOf(
            blank.withProduction(retainedProduction) to DateParser.parse("生产日期 2026-10-01 保质期 6 个月", date),
            blank.copy(productionDate = retainedProduction) to DateParser.parse("2026-10-01 保质期 6 个月", date),
        )
        for ((form, newScan) in forms) {
            val result = form.withScan(ScanOutcome("new.jpg", newScan))
            assertEquals(retainedProduction, result.productionDate)
            assertEquals(retainedProduction.plusMonths(6).minusDays(1), result.expiryDate)
            assertEquals(result.expiryDate, result.scanResult?.expiry)
            assertEquals(DateSource.COMPUTED, result.scanResult?.source)
            assertEquals("6 个月", result.shelfLifeForSave(null))
        }
    }

    @Test fun clearedProductionCannotBeUsedForAnOcrDerivedExpiry() {
        val form = blank.withProduction(null)
        val parsed = DateParser.parse("生产日期 2026-10-01 保质期 6 个月", date)
        val result = form.withScan(ScanOutcome("new.jpg", parsed))
        assertNull(result.productionDate)
        assertNull(result.expiryDate)
        assertNull(result.scanResult)
        assertFalse(result.scanFound)
        assertEquals("new.jpg", result.photoPath)
    }

    @Test fun aConflictingRetakePreservesAnAlreadyValidPair() {
        val parsed = DateParser.parse("生产日期 2026-10-01 EXP 2027-04-01", date)
        val original = blank.copy(name = "Milk").withScan(ScanOutcome("old.jpg", parsed))
        val expiryLocked = original.withExpiry(parsed.expiry!!)
        val productionLocked = original.withProduction(parsed.production)
        val cases = listOf(
            expiryLocked to DateParser.parse("生产日期 2028-01-01", date),
            productionLocked to DateParser.parse("EXP 2025-01-01", date),
        )
        for ((form, retake) in cases) {
            val result = form.withScan(ScanOutcome("new.jpg", retake))
            assertEquals(form.productionDate, result.productionDate)
            assertEquals(form.expiryDate, result.expiryDate)
            assertEquals(form.scanResult, result.scanResult)
            assertTrue(result.canSave)
            assertEquals("new.jpg", result.photoPath)
        }
    }

    @Test fun explicitExpiryRemovesAnEarlierProductionGuessForTheSameDate() {
        val guessed = blank.withScan(ScanOutcome("old.jpg", DateParser.parse("2026-10-01", date)))
        assertEquals(LocalDate.of(2026, 10, 1), guessed.productionDate)
        val result = guessed.withScan(ScanOutcome("new.jpg", DateParser.parse("EXP 2026-10-01", date)))
        assertNull(result.productionDate)
        assertEquals(LocalDate.of(2026, 10, 1), result.expiryDate)
        assertNull(result.scanResult?.production)
        assertEquals(DateSource.LABELED, result.scanResult?.source)
    }

    @Test fun explicitProductionRemovesAnEarlierExpiryGuessForTheSameDate() {
        val guessed = blank.withScan(ScanOutcome("old.jpg", DateParser.parse("2027-04-01", date)))
        assertEquals(LocalDate.of(2027, 4, 1), guessed.expiryDate)
        val result = guessed.withScan(ScanOutcome("new.jpg", DateParser.parse("生产日期 2027-04-01", date)))
        assertEquals(LocalDate.of(2027, 4, 1), result.productionDate)
        assertNull(result.expiryDate)
        assertNull(result.scanResult?.expiry)
        assertEquals(DateSource.PRODUCTION_ONLY, result.scanResult?.source)
        assertFalse(result.canSave)
    }
}
