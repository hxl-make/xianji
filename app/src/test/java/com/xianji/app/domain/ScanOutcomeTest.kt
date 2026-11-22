package com.xianji.app.domain

import java.time.LocalDate
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanOutcomeTest {
    private val made = LocalDate.of(2026, 10, 1)
    private val expires = LocalDate.of(2027, 3, 31)
    private fun parse(text: String) = DateParser.parse(text, LocalDate.of(2026, 11, 1))

    @Test fun complementaryPrintedDatesAreKeptInEitherOrder() {
        val production = parse("生产日期 2026-10-01")
        val expiry = parse("有效期至 2027-03-31")
        for (result in listOf(mergeScanDates(production, expiry), mergeScanDates(expiry, production))) {
            assertEquals(made, result?.production)
            assertEquals(expires, result?.expiry)
            assertEquals(DateSource.LABELED, result?.source)
        }
    }

    @Test fun photoWinsWhenBothPassesHavePrintedDates() {
        val preview = parse("生产日期 2026-10-01 有效期至 2027-03-31")
        val result = mergeScanDates(preview, parse("生产日期 2026-10-05 有效期至 2027-04-30"))
        assertEquals(LocalDate.of(2026, 10, 5), result?.production)
        assertEquals(LocalDate.of(2027, 4, 30), result?.expiry)
    }

    @Test fun shelfLifeFromOtherPassUsesTheRetainedProductionDate() {
        val production = parse("生产日期 2026-10-01")
        for (result in listOf(
            mergeScanDates(production, parse("保质期6个月")),
            mergeScanDates(parse("保质期6个月"), production),
        )) {
            assertEquals(expires, result?.expiry)
            assertEquals(DateSource.COMPUTED, result?.source)
        }
        val correction = mergeScanDates(production, parse("生产日期 2026-10-05 保质期6个月"))
        assertEquals(LocalDate.of(2026, 10, 5), correction?.production)
        assertEquals(LocalDate.of(2027, 4, 4), correction?.expiry)
    }

    @Test fun printedExpiryWinsOverComputedAndGuessedDatesInEitherOrder() {
        val labeled = parse("EXP 2027-04-30")
        for (weaker in listOf(parse("生产日期 2026-10-01 保质期6个月"), parse("2027-03-31"))) {
            for (result in listOf(mergeScanDates(weaker, labeled), mergeScanDates(labeled, weaker))) {
                assertEquals(LocalDate.of(2027, 4, 30), result?.expiry)
                assertEquals(DateSource.LABELED, result?.source)
            }
        }
    }

    @Test fun computedDateWinsOverABareExpiryGuess() {
        val computed = parse("生产日期 2026-10-01 保质期6个月")
        for (result in listOf(
            mergeScanDates(computed, parse("2027-04-30")),
            mergeScanDates(parse("2027-04-30"), computed),
        )) {
            assertEquals(expires, result?.expiry)
            assertEquals(DateSource.COMPUTED, result?.source)
        }
    }

    @Test fun explicitRoleWinsOverASingleBareDate() {
        // 已过期的裸日期被猜成生产日，不能又作为另一个字段填回去。
        val bare = parse("2026-10-01")
        val labeled = parse("EXP 2026-10-01")
        for (result in listOf(mergeScanDates(bare, labeled), mergeScanDates(labeled, bare))) {
            assertNull(result?.production)
            assertEquals(made, result?.expiry)
            assertEquals(DateSource.LABELED, result?.source)
        }
    }

    @Test fun conflictingChronologyKeepsThePhotoLabel() {
        val production = parse("生产日期 2026-10-01")
        val earlier = parse("EXP 2026-09-01")
        assertNull(mergeScanDates(production, earlier)?.production)
        assertNull(mergeScanDates(earlier, production)?.expiry)
        assertEquals(made, mergeScanDates(production, parse("EXP 2026-10-01"))?.expiry)
    }

    @Test fun inconsistentDatesFromOnePhotoDoNotCreateAnImpossiblePair() {
        val result = mergeScanDates(null, parse("生产日期 2026-10-01 EXP 2026-09-01"))
        assertNull(result?.production)
        assertEquals(LocalDate.of(2026, 9, 1), result?.expiry)
    }

    @Test fun conflictingPhotoProductionFallsBackToValidPreviewProduction() {
        val preview = parse("生产日期 2026-10-01 有效期至 2026-12-01")
        val photo = parse("生产日期 2027-01-01 有效期至 2026-11-01")
        val result = mergeScanDates(preview, photo)
        assertEquals(made, result?.production)
        assertEquals(LocalDate.of(2026, 11, 1), result?.expiry)
        assertTrue(result?.productionLabeled == true)
        assertEquals(DateSource.LABELED, result?.source)
    }

    @Test fun conflictingPreviewExpiryFallsBackToValidPhotoExpiry() {
        val preview = parse("生产日期 2026-09-01 有效期至 2026-10-01")
        val photo = parse("生产日期 2026-11-01\n2026-12-01")
        val result = mergeScanDates(preview, photo)
        assertEquals(LocalDate.of(2026, 11, 1), result?.production)
        assertEquals(LocalDate.of(2026, 12, 1), result?.expiry)
        assertTrue(result?.productionLabeled == true)
        assertEquals(DateSource.GUESSED, result?.source)
    }

    @Test fun labeledProductionWinsOverTheOtherPassGuess() {
        val result = mergeScanDates(parse("生产日期 2026-10-01"), parse("2026-10-05"))
        assertEquals(made, result?.production)
        assertTrue(result?.productionLabeled == true)
    }

    @Test fun failedPhotoKeepsPreviewAndGalleryUsesOnlyItsPhoto() {
        val result = parse("生产日期 2026-10-01")
        assertEquals(result, mergeScanDates(result, null))
        assertEquals(result, mergeScanDates(result, parse("无日期")))
        assertEquals(result, mergeScanDates(null, result))
        assertNull(mergeScanDates(null, null))
    }

    @Test fun fullScanOutcomeSurvivesSavedStateSerialization() {
        val parsed = parse("生产日期 2026-10-01 有效期至 2027-03-31 保质期6个月 开封后7天内食用")
        val original = ScanOutcome("/data/user/0/com.xianji.app/files/photos/package.jpg", parsed)
        val bytes = ByteArrayOutputStream().also { output ->
            ObjectOutputStream(output).use { it.writeObject(original) }
        }.toByteArray()
        val restored = ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() }
        assertEquals(original, restored)
        assertTrue(parsed.productionLabeled)
        assertTrue(parsed.matched.isNotEmpty())
        assertEquals(ShelfLife(6, ShelfUnit.MONTH), parsed.shelfLife)
        assertEquals(7, parsed.openedDays)
    }
}
