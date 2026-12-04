package com.xianji.app.sync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch

class SyncCancellationTest {
    @Test fun cancellingSessionClosesAReadBlockedConnection() = runBlocking {
        val reading = CompletableDeferred<Unit>()
        val closed = CountDownLatch(1)
        val link = object : Link {
            override val input = object : InputStream() {
                override fun read(): Int {
                    reading.complete(Unit)
                    closed.await()
                    throw IOException("connection closed")
                }
            }
            override val output = ByteArrayOutputStream()
            override fun close() = closed.countDown()
        }
        val phone = FakePhone("妈妈").apply { createFamily("我们家") }
        val session = launch { phone.peer.serve(link) }
        try {
            withTimeout(5_000) { reading.await() }
            session.cancel()
            assertEquals(true, withTimeoutOrNull(2_000) { session.join(); true })
        } finally {
            link.close()
            session.join()
        }
    }
}
