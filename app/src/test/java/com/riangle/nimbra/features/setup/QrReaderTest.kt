package com.riangle.nimbra.features.setup

import com.google.zxing.BarcodeFormat
import com.google.zxing.oned.Code128Writer
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The camera's frames read as the engine's codes are drawn: any way up, with the padding a camera adds to its rows. */
class QrReaderTest {
    private val code = "nimbra-setup:1:" + "Ab3_-".repeat(9).take(43) + ":54321:192.168.1.20,10.0.0.4"
    private val width = 640
    private val height = 480

    /** [matrix] in the middle of a frame, dark on light, turned a quarter [turns] times, each row padded to [stride] but the last. */
    private fun frame(matrix: BitMatrix, stride: Int, turns: Int = 0): ByteBuffer {
        val bytes = ByteArray(stride * (height - 1) + width) { 190.toByte() }
        val left = (width - matrix.width) / 2
        val top = (height - matrix.height) / 2
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            val dark = when (turns) {
                0 -> matrix[x, y]
                1 -> matrix[y, matrix.height - 1 - x]
                2 -> matrix[matrix.width - 1 - x, matrix.height - 1 - y]
                else -> matrix[matrix.width - 1 - y, x]
            }
            if (dark) bytes[(top + y) * stride + left + x] = 40
        }
        return ByteBuffer.wrap(bytes)
    }

    @Test fun readsACodeAnyWayUp() {
        val reader = QrReader()
        val matrix = QRCodeWriter().encode(code, BarcodeFormat.QR_CODE, 300, 300)
        for (turns in 0..3) assertEquals(code, reader.read(frame(matrix, stride = 704, turns = turns), width, height, 704))
    }

    @Test fun anEmptyFrameHasNone() {
        assertNull(QrReader().read(ByteBuffer.wrap(ByteArray(width * height) { 120 }), width, height, width))
    }

    @Test fun otherKindsOfCodeAreNotRead() {
        val bars = Code128Writer().encode("nimbra-setup", BarcodeFormat.CODE_128, 400, 120)
        assertNull(QrReader().read(frame(bars, stride = width), width, height, width))
    }
}
