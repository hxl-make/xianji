package com.xianji.app.data

import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AtomicFileWriteTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun interruptedReplacementPreservesOldPhotoAndCanRetry() {
        val target = temporary.newFile("p_item.jpg")
        val original = byteArrayOf(1, 2, 3)
        val replacement = byteArrayOf(4, 5, 6, 7)
        target.writeBytes(original)

        assertThrows(IOException::class.java) {
            writeFileAtomically(target) {
                it.write(replacement, 0, 2)
                assertArrayEquals(original, target.readBytes())
                throw IOException("Disk full during write")
            }
        }
        assertArrayEquals(original, target.readBytes())
        assertEquals(listOf(target.name), temporary.root.list()!!.toList())

        writeFileAtomically(target) { it.write(replacement) }
        assertArrayEquals(replacement, target.readBytes())
        assertEquals(listOf(target.name), temporary.root.list()!!.toList())
    }

    @Test fun interruptedNewPhotoIsStillMissingAndCanRetry() {
        val target = File(temporary.root, "p_new.jpg")
        val bytes = byteArrayOf(1, 2, 3)

        assertThrows(IOException::class.java) {
            writeFileAtomically(target) {
                it.write(bytes, 0, 1)
                assertFalse(target.isFile)
                throw IOException("Write interrupted")
            }
        }
        assertFalse(target.isFile)
        assertEquals(0, temporary.root.list()!!.size)

        writeFileAtomically(target) { it.write(bytes) }
        assertArrayEquals(bytes, target.readBytes())
        assertEquals(listOf(target.name), temporary.root.list()!!.toList())
    }
}
