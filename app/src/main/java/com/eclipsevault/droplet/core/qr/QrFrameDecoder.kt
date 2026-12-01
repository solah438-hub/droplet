package com.eclipsevault.droplet.core.qr

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer

internal class QrFrameDecoder {
    private val reader = MultiFormatReader().apply {
        setHints(mapOf(
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.ALSO_INVERTED to true
        ))
    }

    fun decode(luma: ByteArray, width: Int, height: Int): String? {
        if (width < 21 || height < 21 || luma.size < width.toLong() * height) return null
        return decode(PlanarYUVLuminanceSource(luma, width, height, 0, 0, width, height, false))
    }

    fun decode(bitmap: Bitmap): String? {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 21 || height < 21) return null
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        return decode(RGBLuminanceSource(width, height, pixels))
    }

    private fun decode(source: LuminanceSource): String? =
        try { reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text }
        catch (_: ReaderException) { null }
        finally { reader.reset() }
}
