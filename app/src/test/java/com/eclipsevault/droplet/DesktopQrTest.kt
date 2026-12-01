package com.eclipsevault.droplet

import com.eclipsevault.droplet.core.desktop.parseManualDesktopCredential
import com.eclipsevault.droplet.core.qr.QrFrameDecoder
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class DesktopQrTest {
    private val pin = "p".repeat(43)
    private val ticket = "t".repeat(43)
    private val payload = "droplet://desktop?v=2&url=https%3A%2F%2F192.168.1.20%3A46327%2F&ticket=$ticket&pin=$pin"

    @Test fun decodesCurrentAndPreviousWindowsCodesInAWideRotatedFrame() {
        for (level in listOf(ErrorCorrectionLevel.L, ErrorCorrectionLevel.M)) {
            val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 360, 360,
                mapOf(EncodeHintType.ERROR_CORRECTION to level, EncodeHintType.MARGIN to 5))
            val width = 800
            val height = 520
            val image = ByteArray(width * height) { 224.toByte() }
            for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
                val dark = matrix[y, matrix.width - x - 1]
                image[(y + 72) * width + (x + 208)] = (if (dark) 30 else 248).toByte()
            }
            assertEquals(payload, QrFrameDecoder().decode(image, width, height))
        }
    }

    @Test fun separatesWindowsTokenFromItsPinAndPreservesManualServerCompatibility() {
        assertEquals(ticket to pin, parseManualDesktopCredential(" droplet-pc.$pin.$ticket "))
        assertEquals("existing-compatible-token" to null, parseManualDesktopCredential(" existing-compatible-token "))
        assertThrows(IllegalArgumentException::class.java) { parseManualDesktopCredential("droplet-pc.$pin.partial") }
        assertNull(QrFrameDecoder().decode(ByteArray(20), 24, 24))
    }
}
