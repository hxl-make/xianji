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
        try {
            recognizer.process(InputImage.fromMediaImage(media, rotation))
                .addOnSuccessListener { onText(it, width, height) }
                .addOnCompleteListener {
                    busy = false
                    image.close()
                }
        } catch (_: Exception) {
            busy = false
            image.close()
        }
    }
}

/** 识别到日期就更新；在多帧之间按 [DateParser.pickBest] 择优或合并，短暂没识别到时保留 2.5 秒内的有效结果避免闪烁。 */
fun nextLiveScan(
    previous: LiveScan?,
    text: Text,
    width: Int,
    height: Int,
    now: Long = SystemClock.elapsedRealtime(),
): LiveScan? {
    val parsed = DateParser.parse(text.text, LocalDate.now())
    val freshPrevious = previous?.takeIf { now - it.at < 2_500 }
    if (!parsed.hasAnything && parsed.openedDays == null) {
        return freshPrevious
    }
    val best = DateParser.pickBest(freshPrevious?.parsed, parsed) ?: return freshPrevious
    if (freshPrevious != null && best == freshPrevious.parsed && best != parsed) {
        return freshPrevious
    }
    val keys = best.matched.map { it.replace(" ", "") }.filter { it.isNotEmpty() }
    val boxes = text.textBlocks.flatMap { it.lines }.filter { line ->
        val t = DateParser.normalize(line.text).replace(" ", "")
        keys.any { t.contains(it) }
    }.mapNotNull { it.boundingBox }
    return LiveScan(best, boxes.ifEmpty { freshPrevious?.boxes ?: emptyList() }, width, height, now)
}
