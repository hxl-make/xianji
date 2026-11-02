package com.xianji.app.sync

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.ServerSocket

/** 「吃完了」的点赞全家同步；吃药提醒和处理人 id 跟着物品走，旧版本转手时不丢。 */
class LikeSyncTest {
    private val servers = mutableListOf<ServerSocket>()

    @After fun tearDown() = servers.forEach { it.close() }

    private fun FakePhone.open(): InetSocketAddress = listen(ServerSocket(0).also { servers += it })

    private fun family(): Triple<FakePhone, FakePhone, InetSocketAddress> = runBlocking {
        val mom = FakePhone("妈妈").apply { createFamily("我们家") }
        val kid = FakePhone("小雨")
        val address = mom.open()
        assertTrue(kid.peer.join({ connect(address) }, mom.peer.startInvite(), "小雨") is JoinResult.Joined)
        Triple(mom, kid, address)
    }

    @Test fun likeReachesTheEaterAndCanBeTakenBack() = runBlocking {
        val (mom, kid, address) = family()
        kid.addItem("牛奶")
        kid.update("牛奶") { it.copy(status = "USED", handledBy = "小雨", handledById = kid.memberId, handledAt = 5) }
        kid.peer.sync { connect(address) }
        val milk = mom.item("牛奶").uid
        assertEquals(kid.memberId, mom.item("牛奶").handledById)

        mom.like(milk, at = 100)
        kid.peer.sync { connect(address) }
        assertEquals(setOf("妈妈"), kid.likesOn(milk))
        assertEquals(listOf("妈妈"), kid.likedMe)

        // 取消点赞也同步过去，不会再提醒一次
        mom.like(milk, liked = false, at = 200)
        kid.peer.sync { connect(address) }
        assertEquals(emptySet<String>(), kid.likesOn(milk))
        assertEquals(listOf("妈妈"), kid.likedMe)
    }

    @Test fun likesFromDifferentPeopleDoNotOverwriteEachOther() = runBlocking {
        val (mom, kid, address) = family()
        val dad = FakePhone("爸爸")
        assertTrue(dad.peer.join({ connect(address) }, mom.peer.startInvite(), "爸爸") is JoinResult.Joined)
        mom.addItem("苹果")
        val apple = mom.item("苹果").uid
        dad.peer.sync { connect(address) }
        kid.peer.sync { connect(address) }

        // 爸爸和小雨几乎同时点赞，各自在自己手机上
        dad.like(apple, at = 300)
        kid.like(apple, at = 300)
        dad.peer.sync { connect(address) }
        kid.peer.sync { connect(address) }
        dad.peer.sync { connect(address) }
        assertEquals(setOf("爸爸", "小雨"), mom.likesOn(apple))
        assertEquals(setOf("爸爸", "小雨"), dad.likesOn(apple))
        assertEquals(setOf("爸爸", "小雨"), kid.likesOn(apple))
    }

    @Test fun laterChangeWins() {
        val liked = LikeDto("i1", "m1", "妈妈", liked = true, updatedAt = 10)
        val undone = liked.copy(liked = false, updatedAt = 11)
        assertTrue(SyncMerge.remoteWins(liked, undone))
        assertTrue(!SyncMerge.remoteWins(undone, liked))
        assertTrue(SyncMerge.remoteWins(null, liked))
    }

    /** 1.2 的同步状态长这样，没有点赞。 */
    @Serializable
    private data class StateV12(val members: List<MemberDto>, val items: List<ItemDto>)

    @Test fun oldVersionsIgnoreLikes() {
        // 新版本发给旧版本：多出来的点赞被忽略
        val sent = SyncJson.encodeToString(State.serializer(), State(emptyList(), emptyList(), likes = listOf(LikeDto("i1", "m1", "妈妈", true, 1))))
        assertEquals(StateV12(emptyList(), emptyList()), SyncJson.decodeFromString(StateV12.serializer(), sent))
        // 旧版本发给新版本：没有点赞
        val old = SyncJson.encodeToString(StateV12.serializer(), StateV12(emptyList(), emptyList()))
        assertEquals(emptyList<LikeDto>(), SyncJson.decodeFromString(State.serializer(), old).likes)
    }

    private val local = ItemDto(
        uid = "u1", name = "降压药", category = "MEDICINE", location = "MEDICINE_BOX", quantity = 1, expiry = 20_500, remindDays = 30,
        addedBy = "妈妈", createdAt = 1, status = "USED", handledAt = 50, handledBy = "爸爸", updatedAt = 50,
        priceCents = 3_200, doseTimes = "08:00,20:00", doseAmount = "1", doseUnit = "TABLET", doseFor = "dad", handledById = "dad",
        fields = ItemDto.FIELDS,
    )

    @Test fun olderVersionKeepsDoseAndHandler() {
        // 1.3 前的版本改了名字发回来：没有吃药提醒和处理人 id，用本机的补上
        val fromV2 = local.copy(name = "降压药（新）", doseTimes = null, doseAmount = null, doseUnit = null, doseFor = null, handledById = null, updatedAt = 60, fields = 2)
        val merged = SyncMerge.keepNewFields(fromV2, local)
        assertEquals("降压药（新）", merged.name)
        assertEquals("08:00,20:00", merged.doseTimes)
        assertEquals("dad", merged.doseFor)
        assertEquals("dad", merged.handledById)
        assertEquals(3_200L, merged.priceCents)
    }

    @Test fun olderVersionMarkingSomeoneElseDropsTheOldHandlerId() {
        // 旧版本上妈妈把它重新标成「妈妈吃完的」：原来的处理人 id 不能再留着
        val fromV2 = local.copy(handledBy = "妈妈", handledAt = 70, doseTimes = null, handledById = null, updatedAt = 70, fields = 2)
        val merged = SyncMerge.keepNewFields(fromV2, local)
        assertNull(merged.handledById)
        assertEquals("08:00,20:00", merged.doseTimes)
    }

    @Test fun currentVersionIsTakenAsIs() {
        val turnedOff = local.copy(doseTimes = null, doseFor = null, updatedAt = 60)
        assertNull(SyncMerge.keepNewFields(turnedOff, local).doseTimes)
    }
}
