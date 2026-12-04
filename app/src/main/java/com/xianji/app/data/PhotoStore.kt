package com.xianji.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** 物品照片和头像存在应用私有目录里，卸载时一起删除。 */
class PhotoStore(private val context: Context) {
    private val dir: File get() = File(context.filesDir, "photos").apply { mkdirs() }

    private val _changes = MutableStateFlow(0)
    /** 每写入一张照片加一。家人的头像先同步成员记录、照片随后才到，界面靠它刷新。 */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    suspend fun save(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val file = File(dir, "p_${UUID.randomUUID()}.jpg")
        try {
            FileOutputStream(file).use {
                if (!bitmap.scaledDown(1280).compress(Bitmap.CompressFormat.JPEG, 85, it)) {
                    throw IOException("Could not encode photo")
                }
            }
        } catch (error: Exception) {
            runCatching { file.delete() }
            throw error
        }
        file.absolutePath
    }

    /** 头像裁成正方形存，显示时再切成圆形；返回文件名（同步时按文件名传）。 */
    suspend fun saveAvatar(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val name = "a_${UUID.randomUUID()}.jpg"
        FileOutputStream(fileFor(name)).use { bitmap.scaledDown(AVATAR_SIZE).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        _changes.update { it + 1 }
        name
    }

    fun delete(path: String?) {
        if (path != null) runCatching { File(path).delete() }
    }

    /** 清空本机数据时用：删掉所有照片，[keep] 里的文件名保留。 */
    suspend fun deleteAllExcept(keep: Set<String>) = withContext(Dispatchers.IO) {
        dir.listFiles()?.filter { it.name !in keep }?.forEach { runCatching { it.delete() } }
    }

    /** 同步时照片按文件名传输，家人的手机上存成同名文件。 */
    fun fileFor(name: String): File = File(dir, name)
    fun read(name: String): ByteArray? = fileFor(name).takeIf { it.isFile }?.readBytes()
    fun write(name: String, bytes: ByteArray) {
        writeFileAtomically(fileFor(name)) { it.write(bytes) }
        _changes.update { it + 1 }
    }

    /** 读取相册里选的图片，已按拍摄方向转正。 */
    suspend fun load(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val longest = maxOf(info.size.width, info.size.height)
                    if (longest > 3000) decoder.setTargetSampleSize(longest / 2000)
                }
            } else {
                val orientation = runCatching {
                    context.contentResolver.openInputStream(uri)?.use {
                        ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                    }
                }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 })
                }?.oriented(orientation)
            }
        }.getOrNull()
    }
}

/** Android 8 的 BitmapFactory 不会像 ImageDecoder 那样应用 EXIF 方向。 */
private fun Bitmap.oriented(orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.setRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.setRotate(270f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
        else -> return this
    }
    return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
}

/** 头像的边长（像素）。320 在大屏上也够清楚，一张二三十 KB，同步不费事。 */
const val AVATAR_SIZE = 320

fun Bitmap.scaledDown(maxSide: Int): Bitmap {
    val longest = maxOf(width, height)
    if (longest <= maxSide) return this
    val scale = maxSide.toFloat() / longest
    return Bitmap.createScaledBitmap(this, (width * scale).roundToInt(), (height * scale).roundToInt(), true)
}

fun Bitmap.rotated(degrees: Int): Bitmap {
    if (degrees % 360 == 0) return this
    val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
    return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
}
