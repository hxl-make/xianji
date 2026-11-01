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
    val title: String,
    val body: String,
    val read: Boolean = false,
)
