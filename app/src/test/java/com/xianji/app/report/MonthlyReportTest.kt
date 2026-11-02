package com.xianji.app.report

import com.xianji.app.data.Category
import com.xianji.app.data.ChatMessage
import com.xianji.app.data.Item
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.Location
import com.xianji.app.domain.FoodKind
import com.xianji.app.domain.Nutrient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset

class MonthlyReportTest {
    private val zone = ZoneOffset.UTC
    private val october = YearMonth.of(2026, 10)

    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = LocalDateTime.of(y, m, d, h, 0).toInstant(zone).toEpochMilli()

    private fun item(
        name: String,
        status: ItemStatus,
        at: Long,
        price: Long? = null,
        quantity: Int = 1,
        category: Category = Category.FOOD,
        food: String? = null,
        grams: Int? = null,
    ) = Item(
        name = name, category = category, location = Location.FRIDGE, expiryDate = LocalDate.of(2026, 10, 1), remindDays = 3,
        quantity = quantity, status = status, handledAt = at, handledBy = "妈妈", priceCents = price, food = food, grams = grams,
    )

    private val handled = listOf(
        item("纯牛奶", ItemStatus.USED, at(2026, 10, 1, 0), price = 1250, quantity = 4),          // 10 月第一刻
        item("鸡蛋", ItemStatus.USED, at(2026, 10, 31, 23), price = 1500, quantity = 10),         // 10 月最后一小时
        item("橙子", ItemStatus.USED, at(2026, 10, 15), price = null, quantity = 3),
        item("一盒东西", ItemStatus.USED, at(2026, 10, 16), price = 500),
        item("感冒药", ItemStatus.USED, at(2026, 10, 17), price = 2000, category = Category.MEDICINE),
        item("酸奶", ItemStatus.DISCARDED, at(2026, 10, 20), price = 600, quantity = 2),
        item("面包", ItemStatus.DISCARDED, at(2026, 10, 21), price = 890),
        item("剩菜", ItemStatus.DISCARDED, at(2026, 10, 22)),
        item("香蕉", ItemStatus.USED, at(2026, 9, 30, 23), price = 999),                          // 9 月，不算
        item("西瓜", ItemStatus.DISCARDED, at(2026, 11, 1, 0), price = 3000),                     // 11 月，不算
        item("大米", ItemStatus.USED, at(2026, 10, 10), price = 4990).copy(deleted = true),       // 删掉的不算
    )

    @Test fun buildsWholeFamilyReport() {
        val r = MonthlyReports.build(handled, october, 31, partial = false, people = 3, zone = zone)
        assertEquals(2026, r.year)
        assertEquals(10, r.month)
        assertEquals(3, r.people)
        // 吃完／用完：牛奶、鸡蛋、橙子、一盒东西、感冒药；金额只算填了价格的
        assertEquals(5, r.used)
        assertEquals(1250L + 1500 + 500 + 2000, r.usedCents)
        // 扔掉：酸奶、面包、剩菜，贵的在前，没价格的在最后
        assertEquals(3, r.wastedCount)
        assertEquals(600L + 890, r.wastedCents)
        assertEquals(1, r.wastedUnpriced)
        assertEquals(listOf("面包", "酸奶", "剩菜"), r.wasted.map { it.name })
        assertEquals(WastedLine("酸奶", 2, 600), r.wasted[1])
        assertEquals(listOf("一盒东西"), r.unknownFoods)
    }

    @Test fun comparesNutrientsWithPeopleTimesDays() {
        val r = MonthlyReports.build(handled, october, 31, partial = false, people = 3, zone = zone)
        fun line(n: Nutrient) = r.nutrients.first { it.nutrient == n.name }
        // 4 盒牛奶 1000 毫升 + 10 个鸡蛋 500 克 + 3 个橙子 600 克
        val protein = 3.0 * 10 + 13.3 * 5 + 0.8 * 6
        assertEquals(protein, line(Nutrient.PROTEIN).intake, 0.05)
        assertEquals(60.0 * 3 * 31, line(Nutrient.PROTEIN).need, 0.05)
        val vitaminC = 1.0 * 10 + 33 * 6
        assertEquals(vitaminC, line(Nutrient.VITAMIN_C).intake, 0.05)
        assertEquals(Nutrient.entries.size, r.nutrients.size)
        // 只记了几样东西，一个月的推荐量肯定不够
        assertTrue(r.enough.isEmpty())
        assertEquals(Nutrient.entries.size, r.short.size)
        assertEquals(Math.round(protein * 100 / (60.0 * 3 * 31)).toInt(), line(Nutrient.PROTEIN).percent)
    }

    @Test fun enoughWhenIntakeReachesNeed() {
        // 一个人两天：10 升牛奶，钙 10400 毫克 > 1600，蛋白质 300 克 > 120
        val milk = listOf(item("牛奶", ItemStatus.USED, at(2026, 10, 1), quantity = 10, grams = 1000))
        val r = MonthlyReports.build(milk, october, 2, partial = true, people = 1, zone = zone)
        val enough = r.enough.map { it.nutrient }
        assertTrue(Nutrient.CALCIUM.name in enough)
        assertTrue(Nutrient.PROTEIN.name in enough)
        assertTrue(Nutrient.FIBER.name in r.short.map { it.nutrient })
        assertTrue(r.partial)
        assertEquals(2, r.lastDay)
    }

    @Test fun manualFoodKindAndWeightAreUsed() {
        val cheese = listOf(item("某某牌零食", ItemStatus.USED, at(2026, 10, 3), food = FoodKind.CHEESE.name, grams = 200))
        val r = MonthlyReports.build(cheese, october, 31, partial = false, people = 1, zone = zone)
        assertEquals(799.0 * 2, r.nutrients.first { it.nutrient == Nutrient.CALCIUM.name }.intake, 0.05)
        assertTrue(r.unknownFoods.isEmpty())
    }

    @Test fun contentSurvivesJson() {
        val r = MonthlyReports.build(handled, october, 31, partial = false, people = 3, zone = zone)
        assertEquals(r, MonthlyReport.decode(r.encode()))
        assertNull(MonthlyReport.decode("不是 JSON"))
        assertNull(MonthlyReport.decode(null))
    }

    private class FakeChat {
        val messages = mutableMapOf<String, ChatMessage>()
        suspend fun has(uid: String) = uid in messages
        suspend fun post(m: ChatMessage): Boolean = if (m.uid in messages) false else true.also { messages[m.uid] = m }
    }

    private object Writer : ReportWriter {
        override val author = "鲜记"
        override fun text(report: MonthlyReport) = "${report.month} 月家庭汇报"
    }

    private fun reporter(chat: FakeChat, familyId: String? = "fam1", people: Int = 3, items: List<Item> = handled) = MonthlyReporter(
        handledBetween = { from, to -> items.filter { it.handledAt!! in from until to } },
        household = { MonthlyReporter.Household(familyId, people) },
        has = chat::has,
        post = chat::post,
        writer = Writer,
        zone = zone,
    )

    @Test fun postsLastMonthOnceWithFixedId() = runBlocking {
        val chat = FakeChat()
        val now = at(2026, 11, 1, 9)
        val report = reporter(chat).postPreviousMonth(LocalDate.of(2026, 11, 1), now)
        assertNotNull(report)
        val m = chat.messages.getValue("report:fam1:2026-10")
        assertEquals(ChatMessage.SYSTEM, m.authorId)
        assertEquals("鲜记", m.authorName)
        assertEquals("10 月家庭汇报", m.text)
        assertEquals(now, m.createdAt)
        assertEquals(listOf(ChatMessage.ALL), m.mentionIds)
        assertEquals(report, MonthlyReport.decode(m.content))
        assertEquals(31, report!!.lastDay)
        assertFalse(report.partial)

        // 同一个月再跑（第二天，或家人已经发过）不会重复发
        assertNull(reporter(chat).postPreviousMonth(LocalDate.of(2026, 11, 2), now + 86_400_000))
        assertEquals(1, chat.messages.size)
    }

    @Test fun skipsWhenNotInFamilyOrNothingHappened() = runBlocking {
        val chat = FakeChat()
        assertNull(reporter(chat, familyId = null).postPreviousMonth(LocalDate.of(2026, 11, 1)))
        // 12 月 1 日汇报 11 月：只有一个扔掉的西瓜
        assertNotNull(reporter(chat).postPreviousMonth(LocalDate.of(2026, 12, 1)))
        // 9 月 → 8 月没有记录
        assertNull(reporter(chat).postPreviousMonth(LocalDate.of(2026, 9, 5)))
        assertEquals(setOf("report:fam1:2026-11"), chat.messages.keys)
    }

    @Test fun partialReportIsANewMessageEachTime() = runBlocking {
        val chat = FakeChat()
        val today = LocalDate.of(2026, 10, 21)
        val preview = reporter(chat).preview(today)
        assertTrue(preview.partial)
        assertEquals(21, preview.lastDay)
        // 截至 21 日（算到当天结束）：酸奶（20 日）、面包（21 日）算在内，剩菜（22 日）不算
        assertEquals(2, preview.wastedCount)
        assertTrue(chat.messages.isEmpty())

        val first = reporter(chat).postPartial(today, now = 1L)
        val second = reporter(chat).postPartial(today, now = 2L)
        assertEquals(first, second)
        assertEquals(setOf("report:fam1:2026-10:1", "report:fam1:2026-10:2"), chat.messages.keys)
        assertTrue(chat.messages.values.all { it.mentionIds.isEmpty() })
        assertNull(reporter(chat, familyId = null).postPartial(today))
    }
}
