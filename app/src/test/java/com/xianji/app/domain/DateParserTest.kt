package com.xianji.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class DateParserTest {
    private val today = LocalDate.of(2026, 11, 1)
    private fun parse(text: String) = DateParser.parse(text, today)

    @Test fun productionPlusMonths() {
        val r = parse("生产日期：2026.05.08\n保质期：9个月")
        assertEquals(LocalDate.of(2026, 5, 8), r.production)
        assertEquals(ShelfLife(9, ShelfUnit.MONTH), r.shelfLife)
        assertEquals(LocalDate.of(2027, 2, 7), r.expiry)
        assertEquals(DateSource.COMPUTED, r.source)
    }

    @Test fun labeledExpiry() {
        val r = parse("保质期至2027年02月07日")
        assertEquals(LocalDate.of(2027, 2, 7), r.expiry)
        assertEquals(DateSource.LABELED, r.source)
    }

    @Test fun compactDateWithDays() {
        val r = parse("生产日期20261020 保质期14天")
        assertEquals(LocalDate.of(2026, 11, 2), r.expiry)
        assertEquals(DateSource.COMPUTED, r.source)
    }

    @Test fun monthOnlyExpiryMeansEndOfMonth() {
        assertEquals(LocalDate.of(2027, 5, 31), parse("EXP 05/2027").expiry)
        assertEquals(LocalDate.of(2027, 8, 31), parse("有效期至 2027.08").expiry)
    }

    @Test fun fullWidthSingleFutureDateIsExpiry() {
        val r = parse("２０２６－１１－０５")
        assertEquals(LocalDate.of(2026, 11, 5), r.expiry)
        assertEquals(DateSource.GUESSED, r.source)
    }

    @Test fun twoUnlabeledDates() {
        val r = parse("20260301\n20270228")
        assertEquals(LocalDate.of(2026, 3, 1), r.production)
        assertEquals(LocalDate.of(2027, 2, 28), r.expiry)
    }

    @Test fun chineseNumeralShelfLife() {
        val r = parse("保质期：十八个月\n生产日期：2026/03/15")
        assertEquals(LocalDate.of(2027, 9, 14), r.expiry)
    }

    @Test fun labelOnPreviousLine() {
        val r = parse("生产日期\n2026.05.08\n保质期12个月")
        assertEquals(LocalDate.of(2027, 5, 7), r.expiry)
    }

    @Test fun shelfLifeLineAboveBareDate() {
        val r = parse("保质期12个月\n20260508")
        assertEquals(LocalDate.of(2026, 5, 8), r.production)
        assertEquals(LocalDate.of(2027, 5, 7), r.expiry)
    }

    @Test fun ocrLetterOConfusion() {
        val r = parse("生产日期：2O26.O5.08\n保质期：9个月")
        assertEquals(LocalDate.of(2026, 5, 8), r.production)
    }

    @Test fun bothLabelsOnOneLine() {
        val r = parse("生产日期:2026-05-08 有效期至:2027-05-07")
        assertEquals(LocalDate.of(2026, 5, 8), r.production)
        assertEquals(LocalDate.of(2027, 5, 7), r.expiry)
        assertEquals(DateSource.LABELED, r.source)
    }

    @Test fun europeanBestBefore() {
        assertEquals(LocalDate.of(2027, 3, 12), parse("Best before 12.03.2027").expiry)
    }

    @Test fun openedDays() {
        assertEquals(7, parse("开封后请于7天内食用完毕").openedDays)
        assertEquals(30, parse("开封后请在一个月内用完").openedDays)
    }

    @Test fun yearIsNotAShelfLife() {
        val r = parse("保质期：2027年")
        assertNull(r.shelfLife)
        assertNull(r.expiry)
    }

    @Test fun nothingToFind() {
        val r = parse("批号 A123 净含量 400g")
        assertEquals(DateSource.NONE, r.source)
        assertNull(r.expiry)
    }

    @Test fun productionOnlyWithoutShelfLife() {
        val r = parse("生产日期：2026-10-01")
        assertEquals(LocalDate.of(2026, 10, 1), r.production)
        assertNull(r.expiry)
        assertEquals(DateSource.PRODUCTION_ONLY, r.source)
    }
}
