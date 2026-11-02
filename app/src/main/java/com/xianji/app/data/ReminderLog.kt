package com.xianji.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ReminderKind { SOON, EXPIRED, SUMMARY, FAMILY }

/** 「提醒」页里的一条记录，每次发通知时同时写一条。 */
@Entity(tableName = "reminders")
data class ReminderLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val kind: ReminderKind,
    /** 生成时的文字；有 [content] 时界面按当前语言重新生成，见 ReminderTexts。 */
    val title: String,
    val body: String,
    val read: Boolean = false,
    /** 提醒内容（JSON），1.3 之前的记录没有。 */
    val content: String? = null,
)
