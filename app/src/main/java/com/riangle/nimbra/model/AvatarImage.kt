package com.riangle.nimbra.model

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * What the app does with pictures' bytes (iOS: `AvatarImage`, `AccountPicture`,
 * `ContactThumbnail`): the phone's decoders in the app ([AvatarImage.Live]), none in the
 * tests on the JVM, which have no Android graphics, and a fake there. Every call decodes:
 * make it off the main thread.
 */
interface Images {
    /** The picture decoded for an avatar: its shorter side [pixels] (or less), its frame trimmed. Null when it is not an image. */
    fun avatar(bytes: ByteArray, pixels: Int): ImageBitmap?

    /** A picture chosen for an account as the engine takes it ([AccountPicture]); null when it cannot be. */
    fun accountPicture(bytes: ByteArray): ByteArray?

    /** A card's photo as the engine keeps it ([ContactThumbnail]); null when it never fits. */
    fun contactThumbnail(bytes: ByteArray): ByteArray?

    /** Nothing decodes (previews, and tests that show no pictures). */
    object None : Images {
        override fun avatar(bytes: ByteArray, pixels: Int): ImageBitmap? = null
        override fun accountPicture(bytes: ByteArray): ByteArray? = null
        override fun contactThumbnail(bytes: ByteArray): ByteArray? = null
    }
}

/**
 * A picture's bytes as an image ready to draw at an avatar's size: decoded a power of two
 * smaller first, so a large picture is never decoded whole, then scaled to the size. A logo
 * drawn as a circle inside a square of one color loses the square ([trimmedFrame]).
 */
object AvatarImage {
    /** The most of a side a frame may take: past it, what is inside is a mark on a background, not a round logo in a square. */
    const val MAX_FRAME = 0.15
    /** How far a channel may stray (of 255) and still be the frame's color (JPEG noise). */
    const val TOLERANCE = 24

    /** The phone's decoders. */
    val Live: Images = object : Images {
        override fun avatar(bytes: ByteArray, pixels: Int): ImageBitmap? = decoded(bytes, pixels)?.asImageBitmap()
        override fun accountPicture(bytes: ByteArray): ByteArray? = AccountPicture.prepared(bytes)
        override fun contactThumbnail(bytes: ByteArray): ByteArray? = ContactThumbnail.prepared(bytes)
    }

    /**
     * The longest side that makes the shorter one [pixels], never past the picture's own: a
     * small picture is never made larger.
     */
    fun longestSide(width: Int, height: Int, pixels: Int): Int {
        val shortest = min(width, height)
        val longest = max(width, height)
        return min(longest, ceil(pixels.toDouble() * longest / shortest).toInt()).coerceAtLeast(1)
    }

    /** The bitmap whose shorter side is [pixels] (or less), upright, its frame trimmed. Null for bytes that are not an image. */
    fun decoded(bytes: ByteArray, pixels: Int): Bitmap? {
        val bitmap = scaled(bytes, longestSide = null, pixels = pixels) ?: return null
        val crop = trimmedFrame(bitmap.width, bitmap.height) { x, y -> bitmap.getPixel(x, y) } ?: return bitmap
        return Bitmap.createBitmap(bitmap, crop.x, crop.y, crop.side, crop.side)
    }

    /**
     * The picture decoded so its longest side is [longestSide] (or, given [pixels], so its
     * shorter side is that), upright as its EXIF says. Null for bytes that are not an image.
     */
    internal fun scaled(bytes: ByteArray, longestSide: Int?, pixels: Int? = null): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null
        val rotation = rotation(bytes)
        val longest = longestSide ?: longestSide(width, height, pixels ?: max(width, height))
        val target = min(longest, max(width, height))
        var sample = 1
        while (max(width, height) / (sample * 2) >= target) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val scale = target.toFloat() / max(decoded.width, decoded.height)
        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotation != 0) postRotate(rotation.toFloat())
        }
        if (matrix.isIdentity) return decoded
        val made = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (made !== decoded) decoded.recycle()
        return made
    }

    private fun rotation(bytes: ByteArray): Int = try {
        when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (_: Exception) {
        0
    }

    /**
     * A logo drawn as a circle inside a slightly larger square of one color (GitHub's white
     * circle on black) shows that color as an uneven rim once cut round: the square inside the
     * frame, around its middle. Null when there is no such frame: an edge that is not one
     * opaque color (a photo, a transparent logo), nothing inside it, a frame wider than
     * [MAX_FRAME], or an inside far from square. [pixel] gives a pixel as ARGB.
     */
    fun trimmedFrame(width: Int, height: Int, pixel: (x: Int, y: Int) -> Int): Square? {
        if (width < 8 || height < 8) return null
        val frame = pixel(0, 0)
        if (frame ushr 24 != 255) return null
        fun channels(color: Int) = intArrayOf(color ushr 24, (color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF)
        val expected = channels(frame)
        fun isFrame(x: Int, y: Int): Boolean {
            val found = channels(pixel(x, y))
            return (0..3).all { abs(found[it] - expected[it]) <= TOLERANCE }
        }
        for (x in 0 until width) if (!isFrame(x, 0) || !isFrame(x, height - 1)) return null
        for (y in 0 until height) if (!isFrame(0, y) || !isFrame(width - 1, y)) return null
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (isFrame(x, y)) continue
                minX = min(minX, x)
                maxX = max(maxX, x)
                minY = min(minY, y)
                maxY = max(maxY, y)
            }
        }
        if (maxX < minX || maxY < minY) return null
        val insideWidth = maxX - minX + 1
        val insideHeight = maxY - minY + 1
        if (insideWidth < width * (1 - 2 * MAX_FRAME) || insideHeight < height * (1 - 2 * MAX_FRAME) ||
            abs(insideWidth - insideHeight) > max(insideWidth, insideHeight) / 10
        ) {
            return null
        }
        val side = max(insideWidth, insideHeight)
        val x = (minX + (insideWidth - side) / 2).coerceIn(0, width - side)
        val y = (minY + (insideHeight - side) / 2).coerceIn(0, height - side)
        return Square(x, y, side)
    }

    /** A square of a picture: its top left corner and its side, in pixels. */
    data class Square(val x: Int, val y: Int, val side: Int)

    /** [bitmap] as a JPEG at [quality] (0 to 1): no metadata goes with it, only the pixels. Transparent parts on white. */
    internal fun jpeg(bitmap: Bitmap, quality: Double): ByteArray {
        val opaque = if (bitmap.hasAlpha()) {
            Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).also { white ->
                Canvas(white).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(bitmap, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                }
            }
        } else {
            bitmap
        }
        return ByteArrayOutputStream().use { out ->
            opaque.compress(Bitmap.CompressFormat.JPEG, (quality * 100).toInt(), out)
            out.toByteArray()
        }
    }
}

/**
 * A picture the user chose for an account, made into what the engine keeps: a JPEG of at most
 * [MAX_BYTES], [MAX_SIDE] pixels a side at most and [MIN_SIDE] at least, decoded smaller
 * first so a large photo is never decoded whole.
 */
object AccountPicture {
    /** The engine refuses a picture past this. */
    const val MAX_BYTES = 1_000_000
    /** Past what any avatar draws (64 dp at 3x), and well under the engine's 2048. */
    const val MAX_SIDE = 1024
    /** The engine refuses a picture smaller than this. */
    const val MIN_SIDE = 32
    /** The sides tried, largest first, until the JPEG fits. */
    val sides = listOf(1024, 768, 512, 384, 256)
    const val QUALITY = 0.85

    /** The picture as a JPEG the engine takes; null when it is not an image, is smaller than [MIN_SIDE], or never fits. */
    fun prepared(bytes: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || min(bounds.outWidth, bounds.outHeight) < MIN_SIDE) return null
        val longest = max(bounds.outWidth, bounds.outHeight)
        for (side in sides.map { min(it, longest) }.distinct()) {
            val image = AvatarImage.scaled(bytes, side) ?: return null
            if (min(image.width, image.height) < MIN_SIDE) return null
            val jpeg = AvatarImage.jpeg(image, QUALITY)
            if (jpeg.size <= MAX_BYTES) return jpeg
        }
        return null
    }
}

/**
 * A card's photo as the engine keeps it: a PNG or JPEG of at most [MAX_BYTES]. One that
 * already is goes as it is; anything else is drawn smaller as a JPEG until it fits.
 */
object ContactThumbnail {
    /** The engine leaves out a thumbnail past this. */
    const val MAX_BYTES = 128 * 1024
    /** The longest sides tried, largest first, never above the picture's own. */
    val sides = listOf(512, 384, 256, 192, 128, 96, 64)
    const val QUALITY = 0.8

    /** Null for bytes that are not an image, or one that never fits. */
    fun prepared(bytes: ByteArray): ByteArray? {
        if (goesAsItIs(bytes)) return bytes
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val longest = max(bounds.outWidth, bounds.outHeight)
        for (side in sides.map { min(it, longest) }.distinct()) {
            val image = AvatarImage.scaled(bytes, side) ?: return null
            val jpeg = AvatarImage.jpeg(image, QUALITY)
            if (jpeg.size <= MAX_BYTES) return jpeg
        }
        return null
    }

    /** A PNG or JPEG small enough to keep as it is. */
    fun goesAsItIs(bytes: ByteArray): Boolean = bytes.size <= MAX_BYTES && isPngOrJpeg(bytes)

    fun isPngOrJpeg(bytes: ByteArray): Boolean {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        fun startsWith(prefix: ByteArray) = bytes.size >= prefix.size && prefix.indices.all { bytes[it] == prefix[it] }
        return startsWith(png) || startsWith(jpeg)
    }
}
