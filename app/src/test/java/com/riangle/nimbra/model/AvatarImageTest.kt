package com.riangle.nimbra.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pictures are decoded to the size an avatar draws, never larger than they are, and a round
 * logo loses the square it was drawn in (iOS: AvatarImageTests, ContactThumbnailTests). The
 * decoding itself is Android's; what it is asked for is tested here.
 */
class AvatarImageTest {
    @Test fun theShorterSideComesAtTheSizeAskedAndASmallPictureIsNeverMadeLarger() {
        assertEquals(128, AvatarImage.longestSide(1024, 512, 64))
        assertEquals(40, AvatarImage.longestSide(40, 40, 128))
        assertEquals(120, AvatarImage.longestSide(120, 120, 120))
    }

    /** A white circle inset by [inset] in a black square, as GitHub's icon is drawn. */
    private fun circleInSquare(side: Int, inset: Int): (Int, Int) -> Int {
        val center = side / 2.0
        val radius = side / 2.0 - inset
        return { x, y ->
            val dx = x + 0.5 - center
            val dy = y + 0.5 - center
            if (dx * dx + dy * dy <= radius * radius) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        }
    }

    @Test fun aRoundLogoLosesTheSquareItWasDrawnIn() {
        val square = AvatarImage.trimmedFrame(120, 120, circleInSquare(120, 6))
        assertNotNull(square)
        // Cut to the circle: 108 across, give or take its edge.
        assertTrue(abs(square!!.side - 108) <= 2)
        assertEquals(6, square.x, 1.0)
    }

    @Test fun aMarkOnAWideBackgroundIsLeftWhole() {
        // A small mark on black, as a wordmark is: the black is the picture, not a frame.
        assertNull(AvatarImage.trimmedFrame(120, 120, circleInSquare(120, 40)))
    }

    @Test fun aPictureWithNoFrameIsLeftWhole() {
        // A photo: its edge is not one color.
        assertNull(AvatarImage.trimmedFrame(100, 100) { x, _ -> 0xFF000000.toInt() or (x * 2 shl 16) })
        // A transparent logo: its edge is not opaque.
        assertNull(AvatarImage.trimmedFrame(100, 100) { _, _ -> 0x00FFFFFF })
        // Too small to tell.
        assertNull(AvatarImage.trimmedFrame(6, 6, circleInSquare(6, 1)))
    }

    /** A name along the bottom of a 120 square, from edge to edge, on [ground]. */
    private fun wordmark(ground: Int): (Int, Int) -> Int = { x, y -> if (x in 4 until 116 && y in 90 until 106) 0xFF34C759.toInt() else ground }

    @Test fun aWordmarkTheCircleWouldCutIsShownWhole() {
        for (ground in listOf(0xFFFFFFFF.toInt(), 0)) {
            val fit = AvatarImage.fittingCircle(120, 120, wordmark(ground))!!
            assertEquals(ground, fit.ground)
            assertTrue(fit.side <= 240)
            // Each corner of the name is inside the circle, whatever side the picture now has.
            for (x in listOf(4, 116)) for (y in listOf(90, 106)) {
                assertTrue(hypot(fit.x + x - fit.side / 2.0, fit.y + y - fit.side / 2.0) <= fit.side / 2.0)
            }
        }
    }

    @Test fun whatTheCircleDoesNotCutOrIsMadeToCutKeepsItsSize() {
        // An app icon with clear corners fills the circle.
        assertNull(AvatarImage.fittingCircle(120, 120) { x, y -> if (x in 2 until 118 && y in 2 until 118) 0xFF34C759.toInt() else 0 })
        // A small mark in the middle is whole already.
        assertNull(AvatarImage.fittingCircle(120, 120, circleInSquare(120, 40)))
        // A photo: its edge is not one color.
        assertNull(AvatarImage.fittingCircle(100, 100) { x, _ -> 0xFF000000.toInt() or (x * 2 shl 16) })
        // A long wordmark would be too small to read.
        assertNull(AvatarImage.fittingCircle(300, 60) { x, y -> if (x in 4 until 296 && y in 20 until 40) 0xFF34C759.toInt() else -1 })
    }

    @Test fun aSmallPngOrJpegGoesAsItIsAndNothingElseDoes() {
        val png = SamplePicture(0x336699, SamplePicture.Mark.Dot).png(120)
        assertTrue(png.size <= ContactThumbnail.MAX_BYTES)
        assertTrue(ContactThumbnail.goesAsItIs(png))
        assertTrue(ContactThumbnail.goesAsItIs(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0)))
        assertFalse(ContactThumbnail.goesAsItIs(ByteArray(0)))
        assertFalse(ContactThumbnail.goesAsItIs("not a picture".toByteArray()))
        // A JPEG's start, past what the engine keeps.
        assertFalse(ContactThumbnail.goesAsItIs(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()) + ByteArray(ContactThumbnail.MAX_BYTES)))
    }

    private fun assertEquals(expected: Int, actual: Int, delta: Double) = assertEquals(expected.toDouble(), actual.toDouble(), delta)
}
