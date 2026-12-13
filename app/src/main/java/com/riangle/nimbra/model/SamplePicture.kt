package com.riangle.nimbra.model

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A picture the sample engine makes for a demo sender: a color with a simple white mark, drawn
 * in code as a PNG (iOS: `SamplePicture.swift`). Never anyone's photo or a real company's logo.
 * Plain Kotlin, so the tests on the JVM draw the same bytes.
 */
data class SamplePicture(val color: Int, val mark: Mark) {
    enum class Mark {
        /** A dot: a company's logo. */
        Dot,
        /** A head and shoulders: a person's photo. */
        Person,
        /** A square: a website's icon. */
        Square,
    }

    /** The picture as PNG bytes, [pixels] square. */
    fun png(pixels: Int): ByteArray {
        val side = pixels.coerceIn(1, 1024)
        val background = intArrayOf((color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF)
        val markColor = IntArray(3) { (background[it] * 0.08 + 255 * 0.92).roundToInt() }
        // Each row: a filter byte (none), then RGB.
        val raw = ByteArray(side * (side * 3 + 1))
        var at = 0
        for (row in 0 until side) {
            raw[at++] = 0
            for (column in 0 until side) {
                val x = (column + 0.5) / side
                val y = (row + 0.5) / side
                val rgb = if (isMark(x, y)) markColor else background
                raw[at++] = rgb[0].toByte()
                raw[at++] = rgb[1].toByte()
                raw[at++] = rgb[2].toByte()
            }
        }
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val header = ByteArrayOutputStream().apply {
            write(int(side))
            write(int(side))
            // 8 bits a channel, RGB, deflate, no filter, no interlace.
            write(byteArrayOf(8, 2, 0, 0, 0))
        }.toByteArray()
        chunk(out, "IHDR", header)
        chunk(out, "IDAT", deflated(raw))
        chunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    /** Whether the point (0 to 1, from the top left) is on the mark. */
    private fun isMark(x: Double, y: Double): Boolean {
        fun inCircle(cx: Double, cy: Double, rx: Double, ry: Double): Boolean {
            val dx = (x - cx) / rx
            val dy = (y - cy) / ry
            return dx * dx + dy * dy <= 1
        }
        return when (mark) {
            Mark.Dot -> inCircle(0.5, 0.5, 0.2, 0.2)
            Mark.Person -> inCircle(0.5, 0.38, 0.16, 0.16) || inCircle(0.5, 0.92, 0.32, 0.28)
            Mark.Square -> abs(x - 0.5) <= 0.18 && abs(y - 0.5) <= 0.18
        }
    }

    private companion object {
        fun int(value: Int) = byteArrayOf((value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte())

        fun chunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
            val name = type.toByteArray(Charsets.US_ASCII)
            out.write(int(data.size))
            out.write(name)
            out.write(data)
            val crc = CRC32().apply {
                update(name)
                update(data)
            }
            out.write(int(crc.value.toInt()))
        }

        fun deflated(raw: ByteArray): ByteArray {
            val deflater = Deflater()
            deflater.setInput(raw)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
            deflater.end()
            return out.toByteArray()
        }
    }
}
