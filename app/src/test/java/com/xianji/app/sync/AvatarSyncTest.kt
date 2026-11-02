package com.xianji.app.sync

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.ServerSocket

/** 头像随成员记录同步，照片走现有的照片补传；还要和 1.2 及以前的版本兼容。 */
class AvatarSyncTest {
    private val servers = mutableListOf<ServerSocket>()

    @After fun tearDown() = servers.forEach { it.close() }

    private fun FakePhone.open(): InetSocketAddress = listen(ServerSocket(0).also { servers += it })

    @Test fun avatarTravelsWithJoinAndLaterChanges() = runBlocking {
        val mom = FakePhone("妈妈").apply { createFamily("我们家") }
        val kid = FakePhone("小雨").apply { setAvatar("a_kid.jpg", byteArrayOf(7, 7)) }
        val address = mom.open()

        // 加入前就换好的头像，加入时一起带过去
        assertTrue(kid.peer.join({ connect(address) }, mom.peer.startInvite(), "小雨") is JoinResult.Joined)
        assertEquals("a_kid.jpg", mom.member(kid.memberId).avatar)
        assertArrayEquals(byteArrayOf(7, 7), mom.photos["a_kid.jpg"])

        // 妈妈后来换了头像，小雨下次同步时拿到新的
        mom.setAvatar("a_mom2.jpg", byteArrayOf(1, 2, 3))
        kid.peer.sync { connect(address) }
        assertEquals("a_mom2.jpg", kid.member(mom.memberId).avatar)
        assertArrayEquals(byteArrayOf(1, 2, 3), kid.photos["a_mom2.jpg"])
    }

    @Test fun relayedRecordWithoutAvatarDoesNotWin() {
        // 旧版本的手机转手过来的成员记录：时间戳一样，头像丢了
        val real = MemberDto("m1", "妈妈", joinedAt = 1, updatedAt = 50, avatar = "a_mom.jpg")
        val relayed = real.copy(avatar = null)
        assertFalse(SyncMerge.remoteWins(real, relayed))
        assertTrue(SyncMerge.remoteWins(relayed, real))
        // 真正更新的记录照常胜出，包括「用回默认头像」
        assertTrue(SyncMerge.remoteWins(real, relayed.copy(updatedAt = 60)))
        assertFalse(SyncMerge.remoteWins(real, real))
    }

    /** 1.2 的成员记录长这样，没有头像字段。 */
    @Serializable
    private data class MemberDtoV12(val id: String, val name: String, val joinedAt: Long, val updatedAt: Long)

    @Test fun oldVersionsUnderstandEachOther() {
        // 新版本发给旧版本：多出来的头像字段被忽略
        val sent = SyncJson.encodeToString(MemberDto.serializer(), MemberDto("m1", "妈妈", 1, 2, "a_mom.jpg"))
        assertEquals(MemberDtoV12("m1", "妈妈", 1, 2), SyncJson.decodeFromString(MemberDtoV12.serializer(), sent))
        // 旧版本发给新版本：没有头像
        val old = SyncJson.encodeToString(MemberDtoV12.serializer(), MemberDtoV12("m1", "妈妈", 1, 2))
        assertNull(SyncJson.decodeFromString(MemberDto.serializer(), old).avatar)
    }
}
