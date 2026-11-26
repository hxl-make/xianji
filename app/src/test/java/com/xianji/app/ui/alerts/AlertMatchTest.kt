package com.xianji.app.ui.alerts

import com.xianji.app.data.Category
import com.xianji.app.data.Item
import com.xianji.app.data.Location
import com.xianji.app.data.ReminderKind
import com.xianji.app.data.ReminderLog
import com.xianji.app.reminder.DueItem
import com.xianji.app.reminder.ReminderContent
import com.xianji.app.reminder.content
import com.xianji.app.reminder.encode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class AlertMatchTest {
    private val expiry = LocalDate.of(2026, 11, 20)

    private fun item(id: Long, uid: String, name: String, location: Location = Location.FRIDGE) = Item(
        id = id,
        uid = uid,
        name = name,
        category = Category.FOOD,
        location = location,
        expiryDate = expiry,
        remindDays = 3,
    )

    @Test
    fun matchesByUidEvenIfRenamedAndFallsBackForLegacyLogs() {
        val renamedMilk = item(1L, "uid-milk", "有机纯牛奶", Location.PANTRY)
        val yogurt = item(2L, "uid-yogurt", "酸奶", Location.FRIDGE)

        val logWithUid = ReminderLog(
            id = 10,
            createdAt = 1_000,
            kind = ReminderKind.SOON,
            title = "纯牛奶 明天到期",
            body = "放在冰箱",
            content = ReminderContent.Due(listOf(DueItem("纯牛奶", "FRIDGE", expiry.toEpochDay(), 1, "uid-milk"))).encode(),
        )
        assertEquals(renamedMilk, matchAlertItem(logWithUid, listOf(renamedMilk, yogurt)))

        // 1.3 及以前的 JSON 没有 uid 字段
        val legacyJson = """{"t":"due","items":[{"name":"酸奶","location":"FRIDGE","expiry":${expiry.toEpochDay()},"daysLeft":-1}]}"""
        val legacyLog = ReminderLog(id = 11, createdAt = 2_000, kind = ReminderKind.EXPIRED, title = "", body = "", content = legacyJson)
        assertEquals("", (legacyLog.content() as ReminderContent.Due).items.single().uid)
        assertEquals(yogurt, matchAlertItem(legacyLog, listOf(renamedMilk, yogurt)))

        // 多件合并提醒不在单行里直接操作某一件
        val multiLog = ReminderLog(
            id = 12,
            createdAt = 3_000,
            kind = ReminderKind.SOON,
            title = "",
            body = "",
            content = ReminderContent.Due(
                listOf(
                    DueItem("牛奶", "FRIDGE", expiry.toEpochDay(), 1, "uid-milk"),
                    DueItem("酸奶", "FRIDGE", expiry.toEpochDay(), 1, "uid-yogurt"),
                )
            ).encode(),
        )
        assertNull(matchAlertItem(multiLog, listOf(renamedMilk, yogurt)))
    }
}
