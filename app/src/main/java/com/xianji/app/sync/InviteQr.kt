package com.xianji.app.sync

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

data class InvitePayload(
    val code: String,
    val addresses: List<String> = emptyList(),
    val familyName: String = "",
)

/**
 * 家庭邀请二维码的编解码（xianji://join?code=123456&addr=192.168.1.5:47391&family=...）。
 * 只用纯 Java 的 ZXing core，离线运行，不收集任何信息。
 */
object InviteQr {
    private val SIX_DIGITS = Regex("^\\d{6}$")
    private val SAFE_ADDR = Regex("^[A-Za-z0-9.\\-]{1,64}(:\\d{1,5})?$")

    private val ENCODE_HINTS = mapOf(
        EncodeHintType.CHARACTER_SET to "UTF-8",
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        EncodeHintType.MARGIN to 1,
    )

    private val DECODE_HINTS = mapOf(
        DecodeHintType.CHARACTER_SET to "UTF-8",
        DecodeHintType.TRY_HARDER to true,
    )

    fun buildUri(code: String, addresses: List<String> = emptyList(), familyName: String = ""): String {
        val params = mutableListOf("code=${enc(code)}")
        addresses.filter { isValidAddress(it) }.distinct().take(4).forEach { params += "addr=${enc(it)}" }
        if (familyName.isNotBlank()) params += "family=${enc(familyName.take(24))}"
        return "xianji://join?${params.joinToString("&")}"
    }

    fun parseUri(raw: String): InvitePayload? {
        val trimmed = raw.trim()
        if (SIX_DIGITS.matches(trimmed)) return InvitePayload(code = trimmed)
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        if (!uri.scheme.equals("xianji", ignoreCase = true) || !uri.host.equals("join", ignoreCase = true)) return null
        val query = uri.rawQuery ?: return null
        var code: String? = null
        val addrs = mutableListOf<String>()
        var family = ""
        for (pair in query.split("&")) {
            if (pair.isBlank()) continue
            val eq = pair.indexOf('=')
            val key = if (eq >= 0) dec(pair.substring(0, eq)) else dec(pair)
            val value = if (eq >= 0) dec(pair.substring(eq + 1)) else ""
            when (key) {
                "code" -> code = value
                "addr" -> if (isValidAddress(value)) addrs += value
                "family" -> family = value.take(24)
            }
        }
        val validCode = code?.takeIf { SIX_DIGITS.matches(it) } ?: return null
        return InvitePayload(validCode, addrs.distinct(), family)
    }

    /** 生成二维码黑白模块矩阵（true 表示深色模块）。 */
    fun encodeMatrix(content: String): Array<BooleanArray> {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 1, 1, ENCODE_HINTS)
        return Array(matrix.height) { y -> BooleanArray(matrix.width) { x -> matrix.get(x, y) } }
    }

    fun decodeRgb(pixels: IntArray, width: Int, height: Int): InvitePayload? {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return null
        return decodeSource(RGBLuminanceSource(width, height, pixels))
    }

    fun decodeYuv(yuv: ByteArray, dataWidth: Int, dataHeight: Int): InvitePayload? {
        if (dataWidth <= 0 || dataHeight <= 0 || yuv.size < dataWidth * dataHeight) return null
        return decodeSource(PlanarYUVLuminanceSource(yuv, dataWidth, dataHeight, 0, 0, dataWidth, dataHeight, false))
    }

    private fun decodeSource(source: LuminanceSource): InvitePayload? {
        val reader = QRCodeReader()
        val candidates = sequenceOf(
            BinaryBitmap(HybridBinarizer(source)),
            BinaryBitmap(GlobalHistogramBinarizer(source)),
            BinaryBitmap(HybridBinarizer(source.invert())),
        )
        for (bitmap in candidates) {
            val text = runCatching { reader.decode(bitmap, DECODE_HINTS).text }
                .also { reader.reset() }
                .getOrNull() ?: continue
            parseUri(text)?.let { return it }
        }
        return null
    }

    private fun isValidAddress(value: String): Boolean {
        if (!SAFE_ADDR.matches(value)) return false
        val port = value.substringAfter(':', missingDelimiterValue = "").takeIf { it.isNotEmpty() } ?: return true
        val n = port.toIntOrNull() ?: return false
        return n in 1..65535
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
    private fun dec(value: String): String = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault("")
}
