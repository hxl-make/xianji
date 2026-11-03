package com.xianji.app.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test fun previewKeepsItsPrintedDatesWhenPhotoDisagrees() {
        val preview = parse("生产日期 2026-10-01 有效期至 2027-03-31")
        val result = mergeScanDates(preview, parse("生产日期 2026-10-05 有效期至 2027-04-30"))
        assertEquals(made, result?.production)
        assertEquals(expires, result?.expiry)
    }

    @Test fun shelfLifeFromOtherPassUsesTheRetainedProductionDate() {
        val production = parse("生产日期 2026-10-01")
        for (photo in listOf(parse("保质期6个月"), parse("生产日期 2026-10-05 保质期6个月"))) {
            val result = mergeScanDates(production, photo)
            assertEquals(made, result?.production)
            assertEquals(expires, result?.expiry)
            assertEquals(DateSource.COMPUTED, result?.source)
        }
        assertEquals(expires, mergeScanDates(parse("保质期6个月"), production)?.expiry)
        val complete = parse("生产日期 2026-10-01 保质期6个月")
        assertEquals(expires, mergeScanDates(complete, parse("EXP 2027-04-30"))?.expiry)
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

    @Test fun conflictingChronologyKeepsThePreviewLabel() {
        val production = parse("生产日期 2026-10-01")
        val earlier = parse("EXP 2026-09-01")
        assertNull(mergeScanDates(production, earlier)?.expiry)
        assertNull(mergeScanDates(earlier, production)?.production)
        assertEquals(made, mergeScanDates(production, parse("EXP 2026-10-01"))?.expiry)
    }

    @Test fun failedPhotoKeepsPreviewAndGalleryUsesOnlyItsPhoto() {
        val result = parse("生产日期 2026-10-01")
        assertEquals(result, mergeScanDates(result, null))
        assertEquals(result, mergeScanDates(result, parse("无日期")))
        assertEquals(result, mergeScanDates(null, result))
        assertNull(mergeScanDates(null, null))
    }
}
