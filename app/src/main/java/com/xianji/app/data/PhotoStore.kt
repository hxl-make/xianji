package com.xianji.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.roundToInt

/** 物品照片存在应用私有目录里，卸载时一起删除。 */
class PhotoStore(private val context: Context) {
    private val dir: File get() = File(context.filesDir, "photos").apply { mkdirs() }

    suspend fun save(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val file = File(dir, "p_${UUID.randomUUID()}.jpg")
        FileOutputStream(file).use { bitmap.scaledDown(1280).compress(Bitmap.CompressFormat.JPEG, 85, it) }
        file.absolutePath
    }

    fun delete(path: String?) {
        if (path != null) runCatching { File(path).delete() }
    }

    /** 同步时照片按文件名传输，家人的手机上存成同名文件。 */
    fun fileFor(name: String): File = File(dir, name)
    fun read(name: String): ByteArray? = fileFor(name).takeIf { it.isFile }?.readBytes()
    fun write(name: String, bytes: ByteArray) = fileFor(name).writeBytes(bytes)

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
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 })
                }
            }
        }.getOrNull()
    }
}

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
