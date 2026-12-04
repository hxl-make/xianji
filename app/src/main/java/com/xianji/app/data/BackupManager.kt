package com.xianji.app.data

import android.content.Context
import android.net.Uri
import com.xianji.app.sync.ItemDto
import com.xianji.app.sync.LikeDto
import com.xianji.app.sync.MessageDto
import com.xianji.app.sync.SyncJson
import com.xianji.app.sync.SyncMerge
import com.xianji.app.sync.SyncStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data class BackupSettings(
    val hour: Int = 9,
    val minute: Int = 0,
    val dayOfReminder: Boolean = true,
    val remindDays: Map<String, Int> = emptyMap(),
)

@Serializable
data class BackupData(
    val version: Int = 1,
    val exportedAt: Long,
    val items: List<ItemDto>,
    val likes: List<LikeDto> = emptyList(),
    val messages: List<MessageDto> = emptyList(),
    val settings: BackupSettings? = null,
)

data class BackupCounts(val items: Int, val photos: Int)

/**
 * 本地备份与恢复：把物品（含已处理记录）、照片、点赞、家庭群消息和提醒设置打包成一个 .zip 文件。
 * 家庭身份（成员编号和家庭密钥）不导出，换机后由家人重新邀请加入，符合隐私政策与安全设计（F-04）。
 */
class BackupManager(
    private val store: SyncStore,
    private val getSettings: suspend () -> Settings? = { null },
    private val restoreSettings: suspend (BackupSettings) -> Unit = {},
    private val onImported: suspend () -> Unit = {},
) {
    suspend fun exportUri(context: Context, uri: Uri): Result<BackupCounts> = withContext(Dispatchers.IO) {
        runCatching {
            val out = context.contentResolver.openOutputStream(uri) ?: error("cannot open output stream")
            out.use { exportTo(it) }
        }
    }

    suspend fun importUri(context: Context, uri: Uri): Result<BackupCounts> = withContext(Dispatchers.IO) {
        runCatching {
            val input = context.contentResolver.openInputStream(uri) ?: error("cannot open input stream")
            input.use { importFrom(it, context.cacheDir) }
        }
    }

    suspend fun exportTo(out: OutputStream): BackupCounts = withContext(Dispatchers.IO) {
        val liveItems = store.allItems()
            .filter { !it.deleted }
            .map { it.copy(photo = SyncMerge.safePhotoName(it.photo), fields = ItemDto.FIELDS) }
        val itemUids = liveItems.map { it.uid }.toSet()
        val liveLikes = store.allLikes().filter { it.liked && it.itemUid in itemUids }
        val liveMessages = store.messagesForBackup()
        val backupSettings = getSettings()?.let { s ->
            BackupSettings(
                hour = s.hour,
                minute = s.minute,
                dayOfReminder = s.dayOfReminder,
                remindDays = s.remindDays.mapKeys { it.key.name },
            )
        }
        val payload = BackupData(
            version = 1,
            exportedAt = System.currentTimeMillis(),
            items = liveItems,
            likes = liveLikes,
            messages = liveMessages,
            settings = backupSettings,
        )
        val jsonBytes = SyncJson.encodeToString(BackupData.serializer(), payload).toByteArray(Charsets.UTF_8)
        require(jsonBytes.size <= MAX_JSON_BYTES) { "backup manifest too large" }
        var photoCount = 0
        var totalBytes = jsonBytes.size.toLong()
        ZipOutputStream(out.buffered()).use { zip ->
            for (name in liveItems.mapNotNull { it.photo }.distinct()) {
                val bytes = store.readPhoto(name) ?: continue
                totalBytes += bytes.size
                require(bytes.size <= MAX_PHOTO_BYTES && totalBytes <= MAX_TOTAL_BYTES && photoCount + 2 <= MAX_ENTRIES) {
                    "backup exceeds import limits"
                }
                zip.putNextEntry(ZipEntry("$PHOTOS_PREFIX$name"))
                zip.write(bytes)
                zip.closeEntry()
                photoCount++
            }
            // 只有照片全部写完才写清单，导出失败留下的半份文件无法被误当作完整备份导入。
            zip.putNextEntry(ZipEntry(MANIFEST_NAME))
            zip.write(jsonBytes)
            zip.closeEntry()
        }
        BackupCounts(items = liveItems.size, photos = photoCount)
    }

    suspend fun importFrom(input: InputStream, cacheDir: File? = null): BackupCounts = withContext(Dispatchers.IO) {
        val staging = if (cacheDir == null) Files.createTempDirectory("xianji-restore-").toFile()
            else Files.createTempDirectory(cacheDir.toPath(), "xianji-restore-").toFile()
        try {
            importStaged(input, staging)
        } finally {
            staging.deleteRecursively()
        }
    }

    private suspend fun importStaged(input: InputStream, staging: File): BackupCounts {
        var jsonBytes: ByteArray? = null
        val photos = linkedSetOf<String>()
        var entryCount = 0
        var totalBytes = 0L

        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++entryCount > MAX_ENTRIES) throw IllegalArgumentException("too many zip entries")
                when {
                    entry.isDirectory -> Unit
                    entry.name == MANIFEST_NAME -> {
                        val out = ByteArrayOutputStream()
                        totalBytes += copyBounded(zip, out, MAX_JSON_BYTES)
                        jsonBytes = out.toByteArray()
                    }
                    entry.name.startsWith(PHOTOS_PREFIX) -> {
                        val safe = SyncMerge.safePhotoName(entry.name.removePrefix(PHOTOS_PREFIX))
                        if (safe != null) {
                            totalBytes += File(staging, safe).outputStream().use { copyBounded(zip, it, MAX_PHOTO_BYTES) }
                            photos += safe
                        }
                    }
                }
                require(totalBytes <= MAX_TOTAL_BYTES) { "backup too large" }
                zip.closeEntry()
            }
        }

        val rawJson = jsonBytes?.toString(Charsets.UTF_8) ?: throw IllegalArgumentException("missing backup.json")
        val data = runCatching { SyncJson.decodeFromString(BackupData.serializer(), rawJson) }
            .getOrElse { throw IllegalArgumentException("invalid backup.json", it) }

        // 先落盘照片，mergeItems 时才能直接确认照片文件存在
        photos.forEach { name -> store.writePhoto(name, File(staging, name).readBytes()) }

        val cleanItems = data.items
            .filter { !it.deleted && it.uid.isNotBlank() && it.uid.length <= 64 }
            .map { dto ->
                val validPhoto = SyncMerge.safePhotoName(dto.photo)?.takeIf { it in photos || store.readPhoto(it) != null }
                dto.copy(photo = validPhoto)
            }
        store.mergeItems(cleanItems)
        store.mergeLikes(data.likes)
        store.mergeMessages(data.messages)
        data.settings?.let { restoreSettings(it) }
        onImported()
        return BackupCounts(items = cleanItems.size, photos = photos.size)
    }

    private fun copyBounded(stream: InputStream, out: OutputStream, maxBytes: Int): Int {
        val buf = ByteArray(8_192)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw IllegalArgumentException("zip entry exceeds limit")
            out.write(buf, 0, read)
        }
        return total
    }

    companion object {
        private const val MANIFEST_NAME = "backup.json"
        private const val PHOTOS_PREFIX = "photos/"
        private const val MAX_ENTRIES = 5_000
        private const val MAX_JSON_BYTES = 10 * 1024 * 1024
        private const val MAX_PHOTO_BYTES = 20 * 1024 * 1024
        private const val MAX_TOTAL_BYTES = 512L * 1024 * 1024
    }
}
