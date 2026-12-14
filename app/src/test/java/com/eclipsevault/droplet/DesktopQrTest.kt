package com.eclipsevault.droplet

import com.eclipsevault.droplet.core.desktop.parseManualDesktopCredential
import com.eclipsevault.droplet.core.desktop.decodeCompactDesktopPairing
import com.eclipsevault.droplet.core.qr.QrFrameDecoder
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.nio.ByteBuffer
import java.util.Base64

class DesktopQrTest {
    @Test fun tailnetQrDecodeKeepsTheFullCredentialAndRejectsLanCodes() {
        val encoder = java.util.Base64.getUrlEncoder().withoutPadding()
        val secret = ByteArray(32) { it.toByte() }
        val identity = ByteArray(32) { (it + 32).toByte() }
        val packed = java.nio.ByteBuffer.allocate(70).put(byteArrayOf(100, 64, 0, 20))
            .putShort(46328.toShort()).put(secret).put(identity).array()
        val value = encoder.encodeToString(packed)
        val pairing = decodeCompactDesktopPairing(value, tailnet = true)
        assertEquals("https://100.64.0.20:46328/", pairing.address)
        assertEquals(encoder.encodeToString(secret), pairing.ticket)
        assertEquals(encoder.encodeToString(identity), pairing.pin)
        assertThrows(IllegalArgumentException::class.java) { decodeCompactDesktopPairing(value) }
        packed[0] = 10
        assertThrows(IllegalArgumentException::class.java) {
            decodeCompactDesktopPairing(encoder.encodeToString(packed), tailnet = true)
        }
    }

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

    @Test fun decodesCompactWindowsCodeAndPreservesItsCryptographicFields() {
        val seed = ByteArray(32) { it.toByte() }
        val identity = ByteArray(32) { (127 + it).toByte() }
        val encode = Base64.getUrlEncoder().withoutPadding()
        val packed = ByteBuffer.allocate(70).put(byteArrayOf(192.toByte(), 168.toByte(), 31, 20))
            .putShort(46327.toShort()).put(seed).put(identity).array()
        val data = encode.encodeToString(packed)
        val qr = "droplet://desktop?v=3&data=$data"
        val matrix = QRCodeWriter().encode(qr, BarcodeFormat.QR_CODE, 236, 236,
            mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 5))
        val image = ByteArray(640 * 480) { 220.toByte() }
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            image[(y + 114) * 640 + x + 201] = if (matrix[y, 235 - x]) 32 else 245.toByte()
        }
        val decoded = QrFrameDecoder().decode(image, 640, 480)
        assertEquals(qr, decoded)
        val pairing = decodeCompactDesktopPairing(decoded!!.substringAfter("data="))
        assertEquals("https://192.168.31.20:46327/", pairing.address)
        assertEquals(encode.encodeToString(seed), pairing.ticket)
        assertEquals(encode.encodeToString(identity), pairing.pin)
        packed[0] = 8
        assertThrows(IllegalArgumentException::class.java) { decodeCompactDesktopPairing(encode.encodeToString(packed)) }
    }
}
