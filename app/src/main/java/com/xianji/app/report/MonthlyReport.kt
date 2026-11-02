package com.xianji.app.report

import com.xianji.app.data.ChatMessage
import com.xianji.app.data.Item
import com.xianji.app.data.ItemStatus
import com.xianji.app.domain.Nutrient
import com.xianji.app.domain.Nutrition
import com.xianji.app.sync.SyncJson
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * 一个月的家庭汇报（不含文字），按全家合计，不分个人。存在家庭群消息的 content 里，
 * 显示时按当前语言生成文字；旧版本的手机看不懂 content，只显示生成时写好的文字。
 */
@Serializable
data class MonthlyReport(
    val year: Int,
    val month: Int,
    /** 统计到这个月的第几天（含）；整月的汇报就是最后一天。推荐量按这么多天算。 */
    val lastDay: Int,
    /** 月中手动发的「截至今天」小结。 */
    val partial: Boolean = false,
    val people: Int,
    /** 吃完了几样（条），以及其中填了价格的合计金额（分）。 */
    val used: Int,
    val usedCents: Long,
    /** 每种营养素：吃了多少、[people] 个人 [lastDay] 天该吃多少。 */
    val nutrients: List<NutrientLine>,
    /** 吃完了但不知道是什么食物、没算进营养的。 */
    val unknownFoods: List<String> = emptyList(),
    /** 扔掉的东西（最多 [MonthlyReports.MAX_WASTED] 条，贵的在前）；[wastedCount] 是总条数。 */
    val wasted: List<WastedLine>,
    val wastedCount: Int,
    val wastedCents: Long,
    /** 扔掉的东西里没填价格的条数。 */
    val wastedUnpriced: Int,
) {
    val isEmpty: Boolean get() = used == 0 && wastedCount == 0
    val enough: List<NutrientLine> get() = nutrients.filter { it.enough }
    val short: List<NutrientLine> get() = nutrients.filterNot { it.enough }
    /** 吃完的东西里有能算出营养的。 */
    val hasNutrition: Boolean get() = nutrients.any { it.intake > 0 }

    fun encode(): String = SyncJson.encodeToString(serializer(), this)

    companion object {
        fun decode(text: String?): MonthlyReport? =
            text?.let { runCatching { SyncJson.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

@Serializable
data class NutrientLine(val nutrient: String, val intake: Double, val need: Double) {
    val kind: Nutrient? get() = Nutrient.entries.firstOrNull { it.name == nutrient }
    val percent: Int get() = if (need <= 0) 0 else (intake * 100 / need).roundToInt()
    val enough: Boolean get() = need > 0 && intake >= need
}

@Serializable
data class WastedLine(val name: String, val quantity: Int, val cents: Long? = null)

object MonthlyReports {
    const val MAX_WASTED = 50

    /** 整月汇报的消息 id 按家庭和月份固定，哪台手机先生成都一样，同步时不会重复。 */
    fun uid(familyId: String, month: YearMonth): String = "report:$familyId:$month"

    /** 月中手动发的小结，每次都是新的一条。 */
    fun partialUid(familyId: String, month: YearMonth, now: Long): String = "report:$familyId:$month:$now"

    /**
     * 用 [handled]（吃完／扔掉的物品，可以多给，会按时间筛）生成 [month] 1 号到 [lastDay] 号的汇报。
     * 营养只算吃的（食品、饮品）；金额和浪费算所有类别。
     */
    fun build(
        handled: List<Item>,
        month: YearMonth,
        lastDay: Int,
        partial: Boolean,
        people: Int,
        zone: ZoneId = ZoneId.systemDefault(),
    ): MonthlyReport {
        val (from, to) = range(month, lastDay, zone)
        val inRange = handled.filter { !it.deleted && it.handledAt != null && it.handledAt >= from && it.handledAt < to }
        val used = inRange.filter { it.status == ItemStatus.USED }
        val tossed = inRange.filter { it.status == ItemStatus.DISCARDED }
        val intake = Nutrition.intake(used)
        val days = lastDay
        return MonthlyReport(
            year = month.year,
            month = month.monthValue,
            lastDay = lastDay,
            partial = partial,
            people = people,
            used = used.size,
            usedCents = used.sumOf { it.priceCents ?: 0 },
            nutrients = Nutrient.entries.map { n ->
                NutrientLine(n.name, round1(intake.amounts.getValue(n)), round1(Nutrition.need(n, people, days)))
            },
            unknownFoods = intake.unknown.distinct(),
            wasted = tossed.sortedWith(compareByDescending<Item> { it.priceCents ?: -1L }.thenBy { it.handledAt })
                .take(MAX_WASTED)
                .map { WastedLine(it.name, it.quantity, it.priceCents) },
            wastedCount = tossed.size,
            wastedCents = tossed.sumOf { it.priceCents ?: 0 },
            wastedUnpriced = tossed.count { it.priceCents == null },
        )
    }

    /** [month] 1 号零点到 [lastDay] 号第二天零点（毫秒）。 */
    fun range(month: YearMonth, lastDay: Int, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> {
        val from = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = month.atDay(lastDay).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return from to to
    }

    private fun round1(v: Double): Double = Math.round(v * 10) / 10.0
}

/** 月度汇报写成文字：消息的 text（给旧版本看）用生成那台手机的语言。 */
interface ReportWriter {
    val author: String
    fun text(report: MonthlyReport): String
}

/**
 * 生成月度汇报并发到家庭群。数据都从参数传进来，方便单元测试。
 * [household] 返回本机所在的家庭 id（没加入家庭为空）和按几个人算。
 */
class MonthlyReporter(
    private val handledBetween: suspend (from: Long, to: Long) -> List<Item>,
    private val household: suspend () -> Household,
    private val has: suspend (uid: String) -> Boolean,
    private val post: suspend (ChatMessage) -> Boolean,
    private val writer: ReportWriter,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    data class Household(val familyId: String?, val people: Int)

    /**
     * 每天检查一次：上个月的汇报还没有，就生成并发到家庭群。
     * 没加入家庭、已经有了（自己或家人发的）、上个月没有吃完也没有扔掉东西时不发，返回 null。
     */
    suspend fun postPreviousMonth(today: LocalDate, now: Long = System.currentTimeMillis()): MonthlyReport? {
        val h = household()
        val familyId = h.familyId ?: return null
        val month = YearMonth.from(today).minusMonths(1)
        val uid = MonthlyReports.uid(familyId, month)
        if (has(uid)) return null
        val report = build(month, month.lengthOfMonth(), partial = false, h.people)
        if (report.isEmpty) return null
        return report.takeIf { post(message(uid, report, now)) }
    }

    /** 本月 1 号到今天的小结，「我的」页预览用。 */
    suspend fun preview(today: LocalDate): MonthlyReport =
        build(YearMonth.from(today), today.dayOfMonth, partial = true, household().people)

    /** 手动把本月到今天的小结发到家庭群。没加入家庭时返回 null。 */
    suspend fun postPartial(today: LocalDate, now: Long = System.currentTimeMillis()): MonthlyReport? {
        val h = household()
        val familyId = h.familyId ?: return null
        val month = YearMonth.from(today)
        val report = build(month, today.dayOfMonth, partial = true, h.people)
        return report.takeIf { post(message(MonthlyReports.partialUid(familyId, month, now), report, now)) }
    }

    private suspend fun build(month: YearMonth, lastDay: Int, partial: Boolean, people: Int): MonthlyReport {
        val (from, to) = MonthlyReports.range(month, lastDay, zone)
        return MonthlyReports.build(handledBetween(from, to), month, lastDay, partial, people, zone)
    }

    private fun message(uid: String, report: MonthlyReport, now: Long) = ChatMessage(
        uid = uid,
        authorId = ChatMessage.SYSTEM,
        authorName = writer.author,
        text = writer.text(report).take(MAX_TEXT),
        // 整月的汇报 @所有人，家人同步收到时会有通知
        mentions = if (report.partial) "" else ChatMessage.ALL,
        createdAt = now,
        content = report.encode(),
    )

    companion object {
        /** 和同步时收消息的上限一致。 */
        private const val MAX_TEXT = 2_000
    }
}
