package com.xianji.app.ui.family

import com.xianji.app.data.Category
import com.xianji.app.data.FamilyPrefs
import com.xianji.app.data.Item
import com.xianji.app.data.ItemStatus
import com.xianji.app.data.Like
import com.xianji.app.data.Location
import com.xianji.app.data.ME_PLACEHOLDER
import com.xianji.app.data.Member
import com.xianji.app.sync.FamilyInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FamilyFeedTest {
    private val family = FamilyInfo("fam1", "我们家", "secret", ownerId = "me")
    private val prefs = FamilyPrefs(myId = "me", myName = "小雨", family = family)
    private val members = listOf(
        Member("me", "小雨", joinedAt = 1_000, updatedAt = 1_000),
        Member("mom", "妈妈", joinedAt = 2_000, updatedAt = 2_000, avatar = "a_mom.jpg"),
    )

    private fun item(
        uid: String,
        name: String,
        cat: Category = Category.FOOD,
        addedBy: String = "小雨",
        createdAt: Long = 3_000,
        status: ItemStatus = ItemStatus.ACTIVE,
        handledAt: Long? = null,
        handledBy: String? = null,
        handledById: String? = null,
        deleted: Boolean = false,
    ) = Item(
        uid = uid,
        name = name,
        category = cat,
        location = Location.FRIDGE,
        expiryDate = LocalDate.of(2026, 12, 1),
        remindDays = 3,
        addedBy = addedBy,
        createdAt = createdAt,
        status = status,
        handledAt = handledAt,
        handledBy = handledBy,
        handledById = handledById,
        deleted = deleted,
    )

    @Test
    fun memberAddedCountsMatchesMyPlaceholderAndIgnoresDeleted() {
        val items = listOf(
            item("u1", "牛奶", addedBy = ME_PLACEHOLDER),
            item("u2", "鸡蛋", addedBy = "小雨"),
            item("u3", "苹果", addedBy = "妈妈"),
            item("u4", "已删面包", addedBy = "妈妈", deleted = true),
        )
        val counts = memberAddedCounts(members, items, prefs)
        assertEquals(2, counts["me"])
        assertEquals(1, counts["mom"])
    }

    @Test
    fun familyFeedOrdersJoinAddHandleAndLikeEventsNewestFirst() {
        val items = listOf(
            item("u1", "鲜牛奶", addedBy = "小雨", createdAt = 3_000, status = ItemStatus.USED, handledAt = 5_000, handledBy = "妈妈", handledById = "mom"),
            item("u2", "眼药水", cat = Category.MEDICINE, addedBy = "妈妈", createdAt = 4_000, status = ItemStatus.DISCARDED, handledAt = 6_000, handledBy = "小雨", handledById = "me"),
        )
        val likes = listOf(
            Like("u1", "me", "小雨", liked = true, updatedAt = 7_000),
            Like("u2", "mom", "妈妈", liked = false, updatedAt = 8_000), // 已取消的赞不显示
        )

        val feed = buildFamilyFeed(members, items, likes, prefs)
        assertEquals(
            listOf(FeedKind.LIKED, FeedKind.TOSSED, FeedKind.EATEN, FeedKind.ADDED, FeedKind.ADDED, FeedKind.JOINED),
            feed.map { it.kind },
        )
        assertTrue(feed[0].person.isMe)
        assertEquals("鲜牛奶", feed[0].target)
        assertEquals("mom", feed[2].person.id)
        // 创建者（ownerId = me）的初始记录不作为「加入了家庭」重复出现
        assertEquals(listOf("妈妈"), feed.filter { it.kind == FeedKind.JOINED }.map { it.person.name })
    }
}
