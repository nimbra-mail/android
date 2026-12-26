package com.riangle.nimbra.features.setup

import com.google.zxing.BinaryBitmap
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.nio.ByteBuffer

/**
 * Finds a QR code in the camera's frames (ZXing): only that kind of code, and only on the
 * phone. One per camera, used from its thread alone.
 */
class QrReader {
    private val reader = QRCodeReader()
    private var pixels = ByteArray(0)

    /**
     * The text of the QR code in a frame's brightness plane, whichever way up it is, or null
     * without one. A row takes [rowStride] bytes, its last ones padding the plane may leave
     * out at the end.
     */
    fun read(luminance: ByteBuffer, width: Int, height: Int, rowStride: Int): String? {
        val size = rowStride * height
        if (pixels.size != size) pixels = ByteArray(size)
        luminance.get(pixels, 0, minOf(luminance.remaining(), size))
        val source = PlanarYUVLuminanceSource(pixels, rowStride, height, 0, 0, width, height, false)
        return try {
            reader.decode(BinaryBitmap(HybridBinarizer(source))).text
        } catch (_: ReaderException) {
            null
        } finally {
            reader.reset()
        }
    }
}
