package com.riangle.nimbra.features.inbox

import com.riangle.nimbra.features.inbox.CategoryStripMetrics.Companion.folds
import com.riangle.nimbra.features.inbox.CategoryStripMetrics.Companion.reveal
import com.riangle.nimbra.features.inbox.CategoryStripMetrics.Companion.widths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The inbox's boxes share the screen's width while they fit, and scroll when they do not (iOS: CategoryStripTests). */
class CategoryStripTest {
    @Test fun boxesThatFitShareTheWidthEvenly() {
        assertEquals(listOf(55f, 95f, 115f, 105f), widths(listOf(40f, 80f, 100f, 90f), room = 370f, margin = 16f))
        assertEquals(emptyList<Float>(), widths(emptyList(), room = 370f, margin = 16f))
    }

    @Test fun whenTheyDoNotFitTheEdgeCutsThroughOne() {
        val cases = listOf(listOf(60f, 90f, 100f, 81f) to 370f, listOf(98f, 135f, 175f, 150f) to 370f, listOf(30f, 60f, 120f, 125f) to 330f)
        for ((contents, room) in cases) {
            val widths = widths(contents, room, margin = 16f)
            val air = widths[0] - contents[0]
            assertTrue(air >= CategoryStripMetrics.LOOSE && air <= CategoryStripMetrics.LOOSEST)
            assertTrue(widths.sum() > room)
            var x = 0f
            val cut = contents.zip(widths).any { (content, width) ->
                val start = x + air / 2
                x += width
                room + 16 > start && room + 16 < start + content
            }
            assertTrue("$contents", cut)
        }
    }

    @Test fun foldedItIsSmallerAndStillTallEnoughForAFinger() {
        for (line in listOf(20f, 28f, 40f)) {
            val metrics = CategoryStripMetrics(line)
            assertTrue(metrics.touch(1f) >= 48)
            assertTrue(metrics.touch(0f) >= 48)
            assertTrue(metrics.total(1f) < metrics.total(0f))
        }
    }

    @Test fun onlyTheBoxShownKeepsItsNameFolded() {
        assertEquals(20f, CategoryStripMetrics.foldedContent(name = 50f, count = 0f, isShown = false))
        assertEquals(20f + 5 + 10, CategoryStripMetrics.foldedContent(name = 50f, count = 10f, isShown = false))
        assertEquals(20f + 7 + 50 + 5 + 10, CategoryStripMetrics.foldedContent(name = 50f, count = 10f, isShown = true))
    }

    @Test fun itFoldsOnceWellUnderTheListAndNeverFlickers() {
        assertFalse(folds(0f, isFolded = true))
        assertTrue(folds(29f, isFolded = false))
        assertFalse(folds(16f, isFolded = false))
        assertTrue(folds(16f, isFolded = true))
    }

    @Test fun theBoxShownComesToTheMiddleOrAsNearAsItGoes() {
        val widths = listOf(100f, 100f, 100f, 100f)
        assertEquals(0f, reveal(0, widths, room = 200f))
        assertEquals(50f, reveal(1, widths, room = 200f))
        assertEquals(200f, reveal(3, widths, room = 200f))
        // All of them fit: it stays.
        assertEquals(0f, reveal(3, widths, room = 500f))
    }
}
