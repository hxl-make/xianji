package com.xianji.app.data

import com.xianji.app.sync.ItemDto
import com.xianji.app.sync.SyncMerge
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 手机时间不准时，同步仍然以「后改的」为准（验收报告 F-05）。 */
class SyncClockTest {
    private val hour = 3_600_000L

    private fun item(updatedAt: Long, name: String) = ItemDto(
        uid = "u1", name = name, category = "FOOD", location = "FRIDGE", quantity = 1, expiry = 20_400, remindDays = 3,
        addedBy = "妈妈", createdAt = 1, status = "ACTIVE", updatedAt = updatedAt, fields = ItemDto.FIELDS,
    )

    @Test fun neverGoesBackwards() = runBlocking {
        var wall = 1_000L
        val clock = SyncClock(wall = { wall })
        val a = clock.next()
        wall = 500 // 系统时间被往回调
        val b = clock.next()
        assertTrue(b > a)
    }

    @Test fun laterEditWinsOverAPhoneWhoseClockIsFast() = runBlocking {
        val now = 1_800_000_000_000L
        // 爸爸的手机快了一小时，小雨的手机时间正常
        val dad = SyncClock(wall = { now + hour })
        val kid = SyncClock(wall = { now })
        val dadEdit = item(dad.next(), "爸爸改的")

        // 只用系统时间时，小雨看到爸爸的修改后再改，仍然输给爸爸
        assertTrue(!SyncMerge.remoteWins(dadEdit, item(now + 1, "小雨改的")))

        // 用同步时钟：小雨同步时记下爸爸的时间，之后的修改一定更大
        kid.observe(dadEdit.updatedAt)
        val kidEdit = item(kid.next(), "小雨改的")
        assertTrue(SyncMerge.remoteWins(dadEdit, kidEdit))
        assertTrue(!SyncMerge.remoteWins(kidEdit, dadEdit))
    }

    @Test fun continuesFromStoredDataAfterRestart() = runBlocking {
        val clock = SyncClock(wall = { 100L }, seed = { 5_000L })
        assertEquals(5_001L, clock.next())
    }
}
