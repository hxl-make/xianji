package com.xianji.app.ui.scan

import android.annotation.SuppressLint
import android.graphics.Rect
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognizer
import com.xianji.app.domain.DateParser
import com.xianji.app.domain.ParsedDates
import java.time.LocalDate

/** 取景时的实时识别结果；boxes 是图像坐标（已转正）。 */
data class LiveScan(val parsed: ParsedDates, val boxes: List<Rect>, val width: Int, val height: Int, val at: Long)

/** 每 0.35 秒识别一帧预览画面，上一帧没识别完就跳过。 */
class TextAnalyzer(
    private val recognizer: TextRecognizer,
    private val onText: (Text, Int, Int) -> Unit,
) : ImageAnalysis.Analyzer {
    @Volatile private var busy = false
    private var lastRun = 0L

    @SuppressLint("UnsafeOptInUsageError")
    override fun analyze(image: ImageProxy) {
        val media = image.image
        val now = SystemClock.elapsedRealtime()
        if (busy || media == null || now - lastRun < 350) {
            image.close()
            return
        }
        busy = true
        lastRun = now
        val rotation = image.imageInfo.rotationDegrees
        val upright = rotation % 180 == 0
        val width = if (upright) image.width else image.height
        val height = if (upright) image.height else image.width
        recognizer.process(InputImage.fromMediaImage(media, rotation))
            .addOnSuccessListener { onText(it, width, height) }
            .addOnCompleteListener {
                busy = false
                image.close()
            }
    }
}

/** 识别到日期就更新；短暂没识别到时保留上一次的结果，避免结果卡片闪烁。 */
fun nextLiveScan(previous: LiveScan?, text: Text, width: Int, height: Int): LiveScan? {
    val now = SystemClock.elapsedRealtime()
    val parsed = DateParser.parse(text.text, LocalDate.now())
    if (parsed.expiry == null && parsed.production == null) {
        if (previous != null && now - previous.at < 2_500) return previous
        if (parsed.shelfLife == null) return null
    }
    val keys = parsed.matched.map { it.replace(" ", "") }.filter { it.isNotEmpty() }
    val boxes = text.textBlocks.flatMap { it.lines }.filter { line ->
        val t = DateParser.normalize(line.text).replace(" ", "")
        keys.any { t.contains(it) }
    }.mapNotNull { it.boundingBox }
    return LiveScan(parsed, boxes, width, height, now)
}
