package com.xianji.app.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket

class PhotoRetryTest {
    @Test fun nextSyncTransfersPhotosBeyondFirstBatchWithoutEditingItems() = runBlocking {
        val source = FakePhone("妈妈").apply {
            createFamily("我们家")
            repeat(31) { addItem("物品$it", photo = "p_$it.jpg", bytes = byteArrayOf(it.toByte())) }
        }
        val target = FakePhone("小雨")
        ServerSocket(0).use { server ->
            val address = source.listen(server)
            assertTrue(target.peer.join({ connect(address) }, source.peer.startInvite(), "小雨") is JoinResult.Joined)
            assertEquals(31, target.items.size)
            assertEquals(30, target.photos.size)
            target.peer.sync { connect(address) }
            assertEquals(31, target.photos.size)
        }
    }

    @Test fun missingPhotoIsRetriedWhenItemMetadataIsAlreadyEqual() = runBlocking {
        val source = FakePhone("妈妈").apply {
            createFamily("我们家")
            addItem("牛奶", photo = "p_milk.jpg", bytes = byteArrayOf(1, 2, 3))
        }
        val target = FakePhone("小雨")
        ServerSocket(0).use { server ->
            val address = source.listen(server)
            target.peer.join({ connect(address) }, source.peer.startInvite(), "小雨")
            // Same persisted metadata, but the separate photo transfer did not survive.
            target.photos.clear()
            target.peer.sync { connect(address) }
            assertArrayEquals(byteArrayOf(1, 2, 3), target.photos["p_milk.jpg"])
            assertEquals(source.item("牛奶"), target.item("牛奶"))
        }
    }
}
