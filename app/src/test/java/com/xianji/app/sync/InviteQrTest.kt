package com.xianji.app.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InviteQrTest {

    @Test
    fun uriBuildAndParseRoundTripsChineseNameAndAddresses() {
        val uri = InviteQr.buildUri("482917", listOf("192.168.1.23", "192.168.1.23:49152", "192.168.1.23"), "我们家 & 爸妈")
        val parsed = InviteQr.parseUri(uri)!!
        assertEquals("482917", parsed.code)
        assertEquals(listOf("192.168.1.23", "192.168.1.23:49152"), parsed.addresses)
        assertEquals("我们家 & 爸妈", parsed.familyName)
    }

    @Test
    fun bareSixDigitCodeAlsoParsesAndInvalidOnesAreRejected() {
        assertEquals(InvitePayload("039184"), InviteQr.parseUri(" 039184 "))
        assertNull(InviteQr.parseUri("12345"))
        assertNull(InviteQr.parseUri("https://example.com/join?code=482917"))
        assertNull(InviteQr.parseUri("xianji://join?code=abcdef"))
        val filtered = InviteQr.parseUri("xianji://join?code=482917&addr=192.168.1.5:99999&addr=10.0.2.15:47391")!!
        assertEquals(listOf("10.0.2.15:47391"), filtered.addresses)
    }

    @Test
    fun qrMatrixDecodesFromRgbRotatedAndYuvFrames() {
        val uri = InviteQr.buildUri("730519", listOf("192.168.31.88:47391"), "幸福一家")
        val matrix = InviteQr.encodeMatrix(uri)
        val scale = 6
        val h = matrix.size * scale
        val w = matrix[0].size * scale

        val rgb = IntArray(w * h)
        val yuv = ByteArray(w * h)
        val invertedRgb = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dark = matrix[y / scale][x / scale]
                rgb[y * w + x] = if (dark) 0xFF1C1E21.toInt() else 0xFFFFFFFF.toInt()
                invertedRgb[y * w + x] = if (dark) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
                yuv[y * w + x] = (if (dark) 24 else 245).toByte()
            }
        }

        // 旋转 90 度（模拟竖屏相机传感器未旋转的帧）
        val rotatedYuv = ByteArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                rotatedYuv[x * h + (h - 1 - y)] = yuv[y * w + x]
            }
        }

        val expected = InvitePayload("730519", listOf("192.168.31.88:47391"), "幸福一家")
        assertEquals(expected, InviteQr.decodeRgb(rgb, w, h))
        assertEquals(expected, InviteQr.decodeRgb(invertedRgb, w, h))
        assertEquals(expected, InviteQr.decodeYuv(yuv, w, h))
        assertEquals(expected, InviteQr.decodeYuv(rotatedYuv, h, w))
    }
}
