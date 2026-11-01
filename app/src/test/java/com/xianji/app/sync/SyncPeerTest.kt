package com.xianji.app.sync

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.ServerSocket

/** 两台「手机」在本机用 TCP 互连，验证加入、同步、删除、照片和安全检查。 */
class SyncPeerTest {
    private val servers = mutableListOf<ServerSocket>()

    @After fun tearDown() = servers.forEach { it.close() }

    private fun FakePhone.open(): InetSocketAddress = listen(ServerSocket(0).also { servers += it })

    @Test fun joinThenSyncBothWays() = runBlocking {
        val mom = FakePhone("妈妈").apply { createFamily("我们家"); addItem("鲜牛奶", photo = "p_milk.jpg", bytes = byteArrayOf(1, 2, 3)) }
        val kid = FakePhone("小雨").apply { addItem("苏打饼干") }
        val address = mom.open()

        val code = mom.peer.startInvite()
        val wrong = if (code == "123456") "654321" else "123456"
        assertEquals(JoinResult.WrongCode, kid.peer.join({ connect(address) }, wrong, "小雨"))

        val joined = kid.peer.join({ connect(address) }, code, "小雨")
        assertTrue(joined is JoinResult.Joined)
        assertEquals(mom.family, kid.family)

        // 双方都有对方的物品，照片也传过来了
        assertEquals(setOf("鲜牛奶", "苏打饼干"), mom.liveNames())
        assertEquals(setOf("鲜牛奶", "苏打饼干"), kid.liveNames())
        assertArrayEquals(byteArrayOf(1, 2, 3), kid.photos["p_milk.jpg"])

        // 妈妈收到「小雨加入」的提示，小雨不会收到「妈妈加入」
        assertEquals(listOf("小雨"), mom.joinedEvents)
        assertTrue(kid.joinedEvents.isEmpty())

        // 小雨标记吃完了，同步后妈妈那边也变了
        kid.update("鲜牛奶") { it.copy(status = "USED", handledBy = "小雨") }
        assertEquals(mom.memberId, kid.peer.sync { connect(address) })
        assertEquals("USED", mom.item("鲜牛奶").status)
        assertEquals("小雨", mom.item("鲜牛奶").handledBy)

        // 妈妈删除饼干，小雨下次同步时也删除
        mom.update("苏打饼干") { it.copy(deleted = true) }
        kid.peer.sync { connect(address) }
        assertTrue(kid.item("苏打饼干").deleted)
    }

    @Test fun newerEditWins() = runBlocking {
        val mom = FakePhone("妈妈").apply { createFamily("我们家"); addItem("酸奶") }
        val dad = FakePhone("爸爸")
        val address = mom.open()
        dad.peer.join({ connect(address) }, mom.peer.startInvite(), "爸爸")

        mom.update("酸奶", at = 2_000_000_000_000) { it.copy(quantity = 2) }
        dad.update("酸奶", at = 2_000_000_001_000) { it.copy(quantity = 5) }
        dad.peer.sync { connect(address) }
        assertEquals(5, mom.item("酸奶").quantity)
        assertEquals(5, dad.item("酸奶").quantity)
    }

    @Test fun strangerWithoutSecretGetsNothing() = runBlocking {
        val mom = FakePhone("妈妈").apply { createFamily("我们家"); addItem("药") }
        val address = mom.open()
        // 知道家庭 id（局域网里能看到），但不知道家庭密钥
        val stranger = FakePhone("陌生人").apply { family = mom.family!!.copy(secret = SyncCrypto.encode(SyncCrypto.randomBytes(32))) }
        assertNull(stranger.peer.sync { connect(address) })
        assertTrue(stranger.items.isEmpty())
        assertEquals(setOf("药"), mom.liveNames())
    }

    @Test fun joinNeedsOpenInvite() = runBlocking {
        val mom = FakePhone("妈妈").apply { createFamily("我们家") }
        val address = mom.open()
        assertEquals(JoinResult.NoInvite, FakePhone("小雨").peer.join({ connect(address) }, "123456", "小雨"))
    }

    @Test fun fiveWrongCodesChangeTheCode() = runBlocking {
        val mom = FakePhone("妈妈").apply { createFamily("我们家") }
        val address = mom.open()
        val code = mom.peer.startInvite("111111")
        repeat(5) { FakePhone("x").peer.join({ connect(address) }, "222222", "x") }
        assertNotEquals(code, mom.peer.inviteCode.value)
    }

    @Test fun shakeJoinNeedsOwnerApproval() = runBlocking {
        val mom = FakePhone("妈妈").apply { createFamily("我们家"); addItem("鸡蛋") }
        val address = mom.open()

        // 主人没打开摇一摇：直接拒绝，也不会打扰主人
        assertEquals(JoinResult.NoInvite, FakePhone("路人").peer.knock({ connect(address) }, "路人"))
        assertTrue(mom.knockedBy.isEmpty())

        // 打开后，主人拒绝
        mom.peer.setShakeOpen(true)
        mom.approve = { false }
        assertEquals(JoinResult.Declined, FakePhone("路人").peer.knock({ connect(address) }, "路人"))

        // 主人同意：加入成功，物品同步过来
        mom.approve = { it.name == "小雨" }
        val kid = FakePhone("小雨")
        assertTrue(kid.peer.knock({ connect(address) }, "小雨") is JoinResult.Joined)
        assertEquals(listOf("路人", "小雨"), mom.knockedBy)
        assertEquals(mom.family, kid.family)
        assertEquals(setOf("鸡蛋"), kid.liveNames())
        assertEquals(listOf("小雨"), mom.joinedEvents)
    }

    @Test fun chatSyncsAndMentionsNotify() = runBlocking {
        val mom = FakePhone("妈妈").apply { createFamily("我们家") }
        val dad = FakePhone("爸爸")
        val address = mom.open()
        dad.peer.join({ connect(address) }, mom.peer.startInvite(), "爸爸")

        mom.say("@爸爸 下班买牛奶", dad.memberId)
        mom.say("今晚吃饺子")
        dad.say("好的 @所有人", "*")
        dad.peer.sync { connect(address) }

        assertEquals(3, mom.messages.size)
        assertEquals(3, dad.messages.size)
        // 只有 @ 到自己的才提醒，自己发的不提醒自己
        assertEquals(listOf("@爸爸 下班买牛奶"), dad.mentionedMe)
        assertEquals(listOf("好的 @所有人"), mom.mentionedMe)

        // 再同步一次不会重复
        dad.peer.sync { connect(address) }
        assertEquals(3, mom.messages.size)
        assertEquals(1, dad.mentionedMe.size)
    }

    @Test fun maliciousPhotoNameIgnored() {
        assertNull(SyncMerge.safePhotoName("../../databases/xianji.db"))
        assertNull(SyncMerge.safePhotoName("a/b.jpg"))
        assertEquals("p_1a2b.jpg", SyncMerge.safePhotoName("p_1a2b.jpg"))
    }
}
