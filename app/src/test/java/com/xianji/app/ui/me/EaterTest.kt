package com.xianji.app.ui.me

import com.xianji.app.data.Category
import com.xianji.app.data.FamilyPrefs
import com.xianji.app.data.Item
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.Location
import com.xianji.app.data.Member
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 「吃完了」旁边显示谁的头像。 */
class EaterTest {
    private val prefs = FamilyPrefs(myId = "me", myName = "小雨", myAvatar = "a_me.jpg")
    private val members = listOf(Member("me", "小雨", 1, 1, "a_me.jpg"), Member("mom", "妈妈", 2, 2, "a_mom.jpg"))

    private fun eaten(by: String?, byId: String?) = Item(
        name = "牛奶", category = Category.DRINK, location = Location.FRIDGE, expiryDate = LocalDate.of(2026, 11, 5), remindDays = 3,
        status = ItemStatus.USED, handledAt = 1, handledBy = by, handledById = byId,
    )

    @Test fun findsByIdEvenAfterARename() {
        val p = eaterOf(eaten("妈咪", "mom"), members, prefs)!!
        assertEquals("妈妈", p.name)
        assertEquals("a_mom.jpg", p.avatar)
    }

    @Test fun myOwnRecordShowsMe() {
        assertTrue(eaterOf(eaten("小雨", "me"), members, prefs)!!.isMe)
        // 单机时期记成「我」的旧记录
        assertTrue(eaterOf(eaten("我", null), members, prefs)!!.isMe)
    }

    @Test fun olderRecordsAreMatchedByName() {
        assertEquals("mom", eaterOf(eaten("妈妈", null), members, prefs)!!.id)
    }

    @Test fun someoneWhoLeftStillGetsAnInitialAvatar() {
        val p = eaterOf(eaten("爷爷", null), members, prefs)!!
        assertEquals("爷爷", p.name)
        assertNull(p.avatar)
    }

    @Test fun noHandlerNoAvatar() {
        assertNull(eaterOf(eaten(null, null), members, prefs))
    }
}
