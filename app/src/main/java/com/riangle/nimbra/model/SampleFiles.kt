package com.riangle.nimbra.model

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.toArgb
import com.riangle.nimbra.design.NimbraColors
import java.io.ByteArrayOutputStream

/** Files the sample engine hands out in place of downloads: drawn here, never fetched (iOS: SampleFiles.swift). */
object SampleFiles {
    /** A one-page PDF with the file's name on it. */
    fun pdf(title: String): ByteArray {
        // Plain ASCII in a PDF string: anything else, and the string's own delimiters, left out.
        val text = title.filter { it in ' '..'~' && it != '(' && it != ')' && it != '\\' }
        val stream = "BT /F1 28 Tf 56 700 Td ($text) Tj ET"
        val objects = listOf(
            "<< /Type /Catalog /Pages 2 0 R >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>",
            "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>",
            "<< /Length ${stream.length} >>\nstream\n$stream\nendstream",
        )
        val out = StringBuilder("%PDF-1.4\n")
        val offsets = objects.mapIndexed { index, body ->
            val at = out.length
            out.append("${index + 1} 0 obj\n$body\nendobj\n")
            at
        }
        val xref = out.length
        out.append("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { out.append("%010d 00000 n \n".format(it)) }
        out.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        return out.toString().toByteArray(Charsets.US_ASCII)
    }

    /** A wide picture in the brand's colours, as a PNG. */
    fun picture(): ByteArray {
        val width = 520
        val height = 120
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                NimbraColors.Light.accentRose.toArgb(), NimbraColors.Light.accentSky.toArgb(), Shader.TileMode.CLAMP,
            )
        }
        Canvas(bitmap).drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }
}
