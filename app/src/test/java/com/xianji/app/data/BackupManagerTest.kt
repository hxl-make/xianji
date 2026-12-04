package com.xianji.app.data

import com.xianji.app.sync.FakePhone
import com.xianji.app.sync.SyncStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupManagerTest {

    @Test
    fun backupRestoresChatBeyondTheSyncWindow() = runBlocking {
        val source = FakePhone("小雨")
        repeat(1_001) { source.say("留言 $it") }
        val store = object : SyncStore by source {
            override suspend fun allMessages() = source.allMessages().takeLast(1_000)
        }
        val out = ByteArrayOutputStream()
        BackupManager(store).exportTo(out)
        val target = FakePhone("新手机")
        BackupManager(target).importFrom(out.toByteArray().inputStream())
        assertEquals(source.messages, target.messages)
    }

    @Test
    fun incompletePhotoBackupLeavesLivePhotosAndCacheUntouched() = runBlocking {
        val source = FakePhone("小雨").apply {
            addItem("牛奶", photo = "p_milk.jpg", bytes = byteArrayOf(1))
            addItem("果汁", photo = "p_juice.jpg", bytes = byteArrayOf(2))
        }
        val failingStore = object : SyncStore by source {
            override fun readPhoto(name: String): ByteArray? {
                if (name == "p_juice.jpg") throw java.io.IOException("read failed")
                return source.readPhoto(name)
            }
        }
        val out = ByteArrayOutputStream()
        assertTrue(runCatching { BackupManager(failingStore).exportTo(out) }.isFailure)
        val cache = Files.createTempDirectory("backup-test-").toFile()
        try {
            val target = FakePhone("新手机")
            assertTrue(runCatching { BackupManager(target).importFrom(out.toByteArray().inputStream(), cache) }.isFailure)
            assertTrue(target.photos.isEmpty())
            assertTrue(target.items.isEmpty())
            assertTrue(cache.listFiles()!!.isEmpty())
        } finally {
            cache.deleteRecursively()
        }
    }

    @Test
    fun restorePassesOnePhotoAtATimeToTheStore() = runBlocking {
        val source = FakePhone("旧手机")
        val photo = ByteArray(1024 * 1024) { 42 }
        repeat(72) { source.addItem("物品 $it", photo = "p_$it.jpg", bytes = photo) }
        val archive = ByteArrayOutputStream()
        BackupManager(source).exportTo(archive)
        val target = FakePhone("新手机")
        val restored = mutableSetOf<String>()
        val store = object : SyncStore by target {
            override fun writePhoto(name: String, bytes: ByteArray) {
                assertArrayEquals(photo, bytes)
                restored += name
            }
        }
        val counts = BackupManager(store).importFrom(archive.toByteArray().inputStream())
        assertEquals(72, counts.photos)
        assertEquals(source.photos.keys, restored)
        assertEquals(source.liveNames(), target.liveNames())
    }

    @Test
    fun exportAndImportRoundTripsItemsPhotosLikesMessagesAndSettings() = runBlocking {
        val source = FakePhone("小雨").apply { createFamily("我们家") }
        val photoBytes = byteArrayOf(1, 2, 3, 4, 5, 99)
        source.addItem("牛奶", expiryEpochDay = 20_800, photo = "p_milk123.jpg", bytes = photoBytes)
        source.addItem("感冒药", expiryEpochDay = 21_000)
        source.update("感冒药", at = 5_000) { it.copy(status = "USED", handledAt = 4_900, handledBy = "小雨", handledById = source.memberId) }
        source.addItem("已删掉的面包", expiryEpochDay = 20_700)
        source.update("已删掉的面包", at = 6_000) { it.copy(deleted = true) }

        val usedUid = source.item("感冒药").uid
        source.like(usedUid, liked = true, at = 5_500)
        source.say("记得喝牛奶")

        val exportedSettings = Settings(
            hour = 8,
            minute = 30,
            dayOfReminder = false,
            remindDays = mapOf(Category.FOOD to 5, Category.MEDICINE to 60),
        )
        val zipBytes = ByteArrayOutputStream()
        val exporter = BackupManager(store = source, getSettings = { exportedSettings })
        val exported = exporter.exportTo(zipBytes)

        assertEquals(2, exported.items)
        assertEquals(1, exported.photos)
        val rawZipText = zipBytes.toByteArray().toString(Charsets.ISO_8859_1)
        assertFalse("家庭密钥绝不能出现在备份包里", rawZipText.contains(source.family!!.secret))

        val target = FakePhone("新手机")
        var restoredSettings: BackupSettings? = null
        var importedCallbackCount = 0
        val importer = BackupManager(
            store = target,
            restoreSettings = { restoredSettings = it },
            onImported = { importedCallbackCount++ },
        )
        val imported = importer.importFrom(ByteArrayInputStream(zipBytes.toByteArray()))

        assertEquals(2, imported.items)
        assertEquals(1, imported.photos)
        assertEquals(1, importedCallbackCount)
        assertEquals(setOf("牛奶", "感冒药"), target.liveNames())
        assertArrayEquals(photoBytes, target.readPhoto("p_milk123.jpg"))
        assertEquals(setOf("小雨"), target.likesOn(usedUid))
        assertEquals(listOf("记得喝牛奶"), target.messages.values.map { it.text })
        assertEquals(8, restoredSettings?.hour)
        assertEquals(30, restoredSettings?.minute)
        assertEquals(false, restoredSettings?.dayOfReminder)
        assertEquals(5, restoredSettings?.remindDays?.get("FOOD"))
        assertNull("恢复备份不自动带入旧家庭身份", target.family)
    }

    @Test
    fun importKeepsNewerLocalEditsAndIgnoresUnsafeZipPaths() = runBlocking {
        val source = FakePhone("小雨")
        source.addItem("酸奶", expiryEpochDay = 20_800, photo = "p_good.jpg", bytes = byteArrayOf(7, 8, 9))
        source.update("酸奶", at = 1_000) { it.copy(quantity = 1) }
        val uid = source.item("酸奶").uid

        val zipOut = ByteArrayOutputStream()
        BackupManager(store = source).exportTo(zipOut)

        // 目标手机上同一件物品已经有更新的修改（updatedAt = 9_000）
        val target = FakePhone("小雨")
        target.items[uid] = source.item("酸奶").copy(quantity = 4, updatedAt = 9_000)
        BackupManager(store = target).importFrom(ByteArrayInputStream(zipOut.toByteArray()))
        assertEquals(4, target.items.getValue(uid).quantity)

        // 构造包含路径穿越条目的压缩包，验证危险文件名不会写入
        val crafted = ByteArrayOutputStream()
        ZipOutputStream(crafted).use { z ->
            z.putNextEntry(ZipEntry("backup.json"))
            z.write("""{"version":1,"exportedAt":100,"items":[]}""".toByteArray())
            z.closeEntry()
            z.putNextEntry(ZipEntry("photos/../../evil.jpg"))
            z.write(byteArrayOf(1, 2))
            z.closeEntry()
            z.putNextEntry(ZipEntry("photos/not_jpg.png"))
            z.write(byteArrayOf(3, 4))
            z.closeEntry()
        }
        val cleanTarget = FakePhone("测试")
        val counts = BackupManager(store = cleanTarget).importFrom(ByteArrayInputStream(crafted.toByteArray()))
        assertEquals(0, counts.photos)
        assertTrue(cleanTarget.photos.isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun importRejectsZipWithoutManifest() = runBlocking {
        val badZip = ByteArrayOutputStream()
        ZipOutputStream(badZip).use { z ->
            z.putNextEntry(ZipEntry("other.txt"))
            z.write("hello".toByteArray())
            z.closeEntry()
        }
        BackupManager(store = FakePhone("测试")).importFrom(ByteArrayInputStream(badZip.toByteArray()))
        Unit
    }
}
