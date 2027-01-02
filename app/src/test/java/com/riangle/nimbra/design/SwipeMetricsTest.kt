package com.riangle.nimbra.design

import com.riangle.nimbra.features.inbox.ThreadSwipes
import com.riangle.nimbra.model.SwipeButtonKind
import com.riangle.nimbra.model.ThreadKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The swipe rows' sizes and decisions (iOS: SwipeActionsTests). */
class SwipeMetricsTest {
    private val inset = SwipeMetrics.EDGE_INSET

    @Test fun openRowShowsEveryButtonAtFullWidth() {
        // Two buttons: 72 + 6 + 72, 12 from the content, 8 from the edge.
        assertEquals(170f, SwipeMetrics.openDistance(2, inset))
        assertEquals(92f, SwipeMetrics.openDistance(1, inset))
        assertEquals(72f to 6f, SwipeMetrics.buttonSize(150f, 2))
    }

    @Test fun narrowButtonsKeepAGapOfAnEighth() {
        val (width, gap) = SwipeMetrics.buttonSize(34f, 2)
        assertTrue(width < 48)
        assertTrue(abs(gap - width / 8) < 0.001f)
        assertTrue(abs(2 * width + gap - 34) < 0.001f)
    }

    @Test fun fullSwipeThresholdIsSixtyPercentAndPastTheOpenRow() {
        assertEquals(402 * 0.6f, SwipeMetrics.fullThreshold(402f, 1, inset))
        // A narrow row: always well past the buttons.
        assertEquals(170f + 48, SwipeMetrics.fullThreshold(200f, 2, inset))
    }

    @Test fun followsTheFingerThenRubberBands() {
        assertEquals(-100f, SwipeMetrics.resisted(-100f, 402f, 2, false, inset))
        val past = SwipeMetrics.resisted(-300f, 402f, 2, false, inset)
        assertTrue(past < -170 && past > -300)
        // A full swipe follows to the row's width.
        assertEquals(350f, SwipeMetrics.resisted(350f, 402f, 1, true, inset))
        // With no actions that way, it only rubber-bands.
        val none = SwipeMetrics.resisted(60f, 402f, 0, false, inset)
        assertTrue(none > 0 && none < 60)
        assertTrue(SwipeMetrics.rubberBand(10_000f, 402f) < 402)
    }

    @Test fun releaseOpensPastHalfWayClosesUnderAndRunsPastTheThreshold() {
        val open = SwipeMetrics.openDistance(2, inset)
        assertEquals(SwipeMetrics.Release.Open(-open), SwipeMetrics.release(-100f, 0f, 2, false, inset))
        assertEquals(SwipeMetrics.Release.Close, SwipeMetrics.release(-40f, 0f, 2, false, inset))
        // A flick carries it open; one back the other way shuts it.
        assertEquals(SwipeMetrics.Release.Open(-open), SwipeMetrics.release(-40f, -800f, 2, false, inset))
        assertEquals(SwipeMetrics.Release.Close, SwipeMetrics.release(-100f, 1_000f, 2, false, inset))
        assertEquals(SwipeMetrics.Release.Open(92f), SwipeMetrics.release(60f, 0f, 1, false, inset))
        assertEquals(SwipeMetrics.Release.Run, SwipeMetrics.release(-300f, 0f, 2, true, inset))
    }

    @Test fun aLeavingRowsButtonEndsInsetFromBothEdges() {
        val out = SwipeMetrics.leaveDistance(402f, inset)
        // The button takes what is out, less the gap to the content and its own edge's inset.
        assertEquals(402 - 2 * inset, out - SwipeMetrics.CONTENT_GAP - inset)
    }

    @Test fun onlyWhatTakesTheThreadOutMakesTheRowLeave() {
        assertEquals(
            setOf(SwipeButtonKind.Done, SwipeButtonKind.MoveToInbox, SwipeButtonKind.Trash),
            SwipeButtonKind.entries.filter { it.leaves }.toSet(),
        )
    }

    @Test fun eachThreadHasItsOwnRowKey() {
        val a = ThreadKey("a", "1")
        val b = ThreadKey("a1", "")
        assertNotEquals(ThreadSwipes.key(a), ThreadSwipes.key(b))
        assertEquals(ThreadSwipes.key(a), ThreadSwipes.key(ThreadKey("a", "1")))
    }
}
