package com.xianji.app.reminder

import android.content.Context
import com.xianji.app.R
import com.xianji.app.data.Location
import com.xianji.app.data.ReminderLog
import com.xianji.app.domain.Fmt
import com.xianji.app.domain.daysPhrase
import com.xianji.app.sync.SyncJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDate

/**
 * 一条提醒说的是什么（不含文字）。存进「提醒」页的记录里，
 * 显示时按当前语言生成标题和正文，切换语言后旧的提醒也跟着变。
 */
@Serializable
sealed interface ReminderContent {
    /** 快过期 / 今天到期 / 已过期的物品；daysLeft 是发提醒那天算的。 */
    @Serializable @SerialName("due")
    data class Due(val items: List<DueItem>) : ReminderContent

    @Serializable @SerialName("summary")
    data class Summary(val month: Int, val used: Int, val tossed: Int) : ReminderContent

    @Serializable @SerialName("joined")
    data class Joined(val member: String, val family: String, val total: Int) : ReminderContent
}

@Serializable
data class DueItem(
    val name: String,
    val location: String,
    val expiry: Long,
    val daysLeft: Long,
    /** 对应物品的 uid，提醒页直接点「吃完了／扔掉了」时按它找物品；旧版本记录为空。 */
    val uid: String = "",
)

fun ReminderContent.encode(): String = SyncJson.encodeToString(ReminderContent.serializer(), this)

/** 旧版本写的记录没有 content，只能显示当时存下的文字。 */
fun ReminderLog.content(): ReminderContent? =
    content?.let { runCatching { SyncJson.decodeFromString(ReminderContent.serializer(), it) }.getOrNull() }

/** 用 [context] 的语言把提醒内容写成文字。 */
class ReminderTexts(context: Context) {
    private val res = context.resources

    fun title(content: ReminderContent): String = when (content) {
        is ReminderContent.Due -> {
            val due = content.items
            when {
                due.size == 1 -> res.getString(R.string.reminder_one_title, due[0].name, daysPhrase(res, due[0].daysLeft))
                due.all { it.daysLeft < 0 } -> res.getQuantityString(R.plurals.reminder_expired_title, due.size, due.size)
                due.none { it.daysLeft < 0 } -> res.getQuantityString(R.plurals.reminder_soon_title, due.size, due.size)
                else -> res.getQuantityString(R.plurals.reminder_mixed_title, due.size, due.size)
            }
        }
        is ReminderContent.Summary -> res.getString(R.string.month_summary, Fmt.month(res, content.month))
        is ReminderContent.Joined -> res.getString(R.string.reminder_joined_title, content.member, content.family)
    }

    /** [day] 是发提醒的那天，用来决定到期日要不要写年份。 */
    fun body(content: ReminderContent, day: LocalDate): String = when (content) {
        is ReminderContent.Due -> {
            val due = content.items
            if (due.size == 1) {
                val one = due[0]
                val place = locationName(one.location)
                if (one.daysLeft < 0) {
                    res.getString(R.string.reminder_one_body_expired, place)
                } else {
                    res.getString(R.string.reminder_one_body, place, Fmt.shortDate(res, LocalDate.ofEpochDay(one.expiry), day))
                }
            } else {
                due.joinToString(res.getString(R.string.list_separator)) {
                    res.getString(R.string.reminder_list_item, it.name, daysPhrase(res, it.daysLeft))
                }
            }
        }
        is ReminderContent.Summary -> res.getString(R.string.reminder_summary_body, content.used, content.tossed)
        is ReminderContent.Joined -> res.getQuantityString(R.plurals.reminder_joined_body, content.total, content.total)
    }

    fun title(log: ReminderLog): String = log.content()?.let(::title) ?: log.title
    fun body(log: ReminderLog): String = log.content()?.let { body(it, Fmt.dateOf(log.createdAt)) } ?: log.body

    private fun locationName(name: String): String =
        res.getString(Location.entries.firstOrNull { it.name == name }?.label ?: Location.PANTRY.label)
}
