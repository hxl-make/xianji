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

    @Test fun printedBestBeforeKeepsItsRoleEvenAfterItHasPassed() {
        val r = parse("保质日期：2026-10-12")
        assertEquals(LocalDate.of(2026, 10, 12), r.expiry)
        assertEquals(DateSource.LABELED, r.source)
        assertNull(r.production)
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

    // 下面的例子来自 samples/ 里的真实包装照片

    @Test fun traditionalLabelsAndHourStuckToTheDay() {
        // 01 饭团的实际识别结果：「13」和钟点「12時」粘在一起
        val r = parse("製造日期 2017. 09.12 有效日期:2017.09. 1312時")
        assertEquals(LocalDate.of(2017, 9, 12), r.production)
        assertEquals(LocalDate.of(2017, 9, 13), r.expiry)
        assertEquals(DateSource.LABELED, r.source)
        assertEquals(LocalDate.of(2026, 5, 8), parse("生产日期 2026/05/0812:30").production)
        assertEquals(LocalDate.of(2026, 12, 13), parse("EXP 13/12/202608:15").expiry)
    }

    @Test fun labelPrintedBelowTheDate() {
        val r = parse("13/12/2014\nBest before: (D/M/Y): /此日期前最佳(日/月/年):")
        assertEquals(LocalDate.of(2014, 12, 13), r.expiry)
        assertEquals(DateSource.LABELED, r.source)
    }

    @Test fun secondSlashReadAsOne() {
        // 02 巧克力的实际识别结果
        val r = parse("Store ina cool and dry place\n13/1212014\nBest before: (DMY):/此日期前最住日/月/年):")
        assertEquals(LocalDate.of(2014, 12, 13), r.expiry)
        assertEquals(DateSource.LABELED, r.source)
    }

    @Test fun labelOnTheNextLineBelongsToTheNextDate() {
        val r = parse("2026.05.08\n有效期至2027.05.07")
        assertEquals(LocalDate.of(2026, 5, 8), r.production)
        assertEquals(LocalDate.of(2027, 5, 7), r.expiry)
    }

    @Test fun wordAfterTheDateMustBeAWholeWord() {
        val r = parse("2026.05.08\nExported by ABC")
        assertEquals(LocalDate.of(2026, 5, 8), r.production)
        assertNull(r.expiry)
    }

    @Test fun spacedSlashesAndSlashesReadAsBars() {
        assertEquals(LocalDate.of(2026, 12, 13), parse("Best before 13 / 12 / 2026").expiry)
        assertEquals(LocalDate.of(2026, 12, 13), parse("EXP 13|12|2026").expiry)
        assertEquals(LocalDate.of(2026, 12, 13), parse("EXP 13l12l2026").expiry)
    }

    @Test fun germanTwoDigitYearIsDayMonthYear() {
        val r = parse("Mindestens haltbar bis:\n24.04.18")
        assertEquals(LocalDate.of(2018, 4, 24), r.expiry)
        assertEquals(DateSource.LABELED, r.source)
    }

    @Test fun chineseTwoDigitYearIsYearMonthDay() {
        val r = parse("生产日期 26.05.08 保质期12个月")
        assertEquals(LocalDate.of(2026, 5, 8), r.production)
        assertEquals(LocalDate.of(2027, 5, 7), r.expiry)
    }

    @Test fun japaneseBestBefore() {
        val r = parse("賞味期限 26.03.14")
        assertEquals(LocalDate.of(2026, 3, 14), r.expiry)
        assertEquals(DateSource.LABELED, r.source)
    }

    @Test fun pairOfBareTwoDigitYears() {
        val r = parse("01.12.25 A\n01.06.27")
        assertEquals(LocalDate.of(2025, 12, 1), r.production)
        assertEquals(LocalDate.of(2027, 6, 1), r.expiry)
    }

    @Test fun singleBareTwoDigitYearIsIgnored() {
        assertEquals(DateSource.NONE, parse("12.05.30").source)
    }

    @Test fun traditionalShelfLife() {
        assertEquals(LocalDate.of(2026, 12, 14), parse("保存期限：9個月\n製造日期：2026/03/15").expiry)
        assertEquals(LocalDate.of(2027, 1, 9), parse("保存期限：未開封壹年\n製造日期 2026.01.10").expiry)
    }

    @Test fun koreanExpiry() {
        val r = parse("유통기한 2027.03.01")
        assertEquals(LocalDate.of(2027, 3, 1), r.expiry)
        assertEquals(DateSource.LABELED, r.source)
    }

    @Test fun normalizeKeepsLength() {
        val raw = "製造日期：２０２６．０５．０８ 13|12|2O26 賞味期限 壹年"
        assertEquals(raw.length, DateParser.normalize(raw).length)
    }
}
