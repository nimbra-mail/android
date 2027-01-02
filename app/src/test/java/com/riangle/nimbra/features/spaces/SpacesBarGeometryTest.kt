package com.riangle.nimbra.features.spaces

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The folding Spaces bar's places, targets and gestures (iOS: SpacesBarGeometryTests). */
class SpacesBarGeometryTest {
    // A 368 dp phone: 328 across, 258 for the wide side, 210 for the row's window.
    private val bar = SpacesBarGeometry(328f)

    private fun row(count: Int, highlighted: Int = 0, named: Float = 100f) =
        SpacesRow(List(count) { named }, bar.view) { if (it == highlighted) 1f else 0f }

    private fun near(expected: Float, actual: Float) = assertEquals(expected, actual, 0.01f)

    @Test fun theTwoSidesTradePlaces() {
        assertEquals(BarPlace(0f, 258f), bar.capsule(0f))
        assertEquals(BarPlace(266f, 62f), bar.spaces(0f))
        assertEquals(BarPlace(0f, 62f), bar.capsule(1f))
        assertEquals(BarPlace(70f, 258f), bar.spaces(1f))
        // The gap and the bar's end hold all the way, past the ends of the spring too.
        for (progress in listOf(-0.04f, 0f, 0.3f, 0.7f, 1f, 1.04f)) {
            val spaces = bar.spaces(progress)
            near(bar.capsule(progress).width + 8f, spaces.start)
            near(328f, spaces.start + spaces.width)
        }
    }

    @Test fun namesLeaveBeforeOthersArrive() {
        assertEquals(1f, bar.leaving(0f))
        assertEquals(0f, bar.arriving(0f))
        assertEquals(0f, bar.leaving(1f))
        assertEquals(1f, bar.arriving(1f))
        for (step in 0..20) assertTrue(bar.leaving(step / 20f) == 0f || bar.arriving(step / 20f) < 0.1f)
    }

    @Test fun theNameHasWhatSearchAndComposeLeave() {
        val bar = SpacesBarGeometry(362f)
        assertEquals(BarPlace(4f, 180f), bar.folder(0f))
        assertEquals(BarPlace(184f, 52f, 1f), bar.action(0, 0f))
        near(288f, bar.action(1, 0f).let { it.start + it.width })
        assertEquals(BarPlace(0f, 62f), bar.folder(1f))
        assertEquals(0f, bar.action(1, 1f).alpha)
    }

    @Test fun withoutARoundButtonTheCapsuleIsTheBar() {
        val bar = SpacesBarGeometry(328f, hasButton = false)
        assertEquals(BarPlace(0f, 328f), bar.capsule(0f))
        near(324f, bar.action(1, 0f).let { it.start + it.width })
        assertEquals(false, bar.isOnSpaces(300f, 0f))
    }

    @Test fun theShownSpaceIsTheWholeButtonWhileClosed() {
        val row = row(5, highlighted = 2)
        assertEquals(BarPlace(0f, 62f, 1f), bar.item(2, row, 1f, scroll = 30f, progress = 0f))
        assertEquals(0f, bar.item(1, row, 0f, scroll = 30f, progress = 0f).alpha)
        // Open, each is at its place in the row, scrolled.
        assertEquals(BarPlace(row.start(2) - 30f, 100f, 1f), bar.item(2, row, 1f, scroll = 30f, progress = 1f))
        assertEquals(BarPlace(row.start(1) - 30f, 44f, 1f), bar.item(1, row, 0f, scroll = 30f, progress = 1f))
        assertEquals(BarPlace(4f, 54f), bar.highlight(row, { if (it == 2) 1f else 0f }, 30f, 0f))
        assertEquals(BarPlace(row.start(2) - 30f, 100f), bar.highlight(row, { if (it == 2) 1f else 0f }, 30f, 1f))
    }

    @Test fun theHighlightPassesBetweenTwoSpaces() {
        val weights = listOf(0.5f, 0.5f, 0f)
        val row = SpacesRow(List(3) { 100f }, bar.view, weight = weights::get)
        near(72f, row.width(0))
        near(44f, row.width(2))
        val wash = bar.highlight(row, weights::get, 0f, 1f)
        near((row.start(0) + row.start(1)) / 2, wash.start)
        near(72f, wash.width)
    }

    @Test fun theRowScrollsOnlyWhenItOverflows() {
        assertEquals(0f, row(3).maxScroll)
        // 4 + 100 + 4 × (4 + 44) + 4 = 300, less the window.
        val row = row(5)
        near(90f, row.maxScroll)
        assertEquals(0f, row.clamp(-20f))
        near(90f, row.clamp(500f))
        assertEquals(0f, row.centered(0))
        near(90f, row(5, highlighted = 4).centered(4))
        // One past the window's end comes in whole; one in view moves nothing.
        near(90f, row(5, highlighted = 4).showingEnd(4, 0f))
        assertEquals(20f, row.showingEnd(0, 20f))
        val middle = row(9, highlighted = 4)
        near(bar.view / 2, middle.start(4) + middle.width(4) / 2 - middle.centered(4))
    }

    @Test fun aNameIsCutAtWhatTheRowHas() {
        assertEquals(168f, bar.named)
        assertTrue(SpacesBarGeometry(288f).named <= SpacesBarGeometry(288f).view - 8f)
    }

    @Test fun aFingerFindsWhatItIsOver() {
        val row = row(5, highlighted = 1)
        // The row's window starts at 70; items at 4, 52 (100 wide), 156…
        assertEquals(BarTarget.Space(0), bar.target(70f + 10f, 31f, row, 0f))
        assertEquals(BarTarget.Space(1), bar.target(70f + 53f, 31f, row, 0f))
        // The far end of a wide item is still that item.
        assertEquals(BarTarget.Space(1), bar.target(70f + 151f, 31f, row, 0f))
        assertEquals(BarTarget.Space(2), bar.target(70f + 157f, 31f, row, 0f))
        assertEquals(BarTarget.Space(3), bar.target(70f + 157f, 31f, row, 48f))
        assertEquals(BarTarget.Add, bar.target(300f, 31f, row, 0f))
        // "+" is right after the last Space, and past it is nothing.
        val two = row(2, highlighted = 1)
        near(156f, two.add)
        assertEquals(BarTarget.Space(1), bar.target(70f + 150f, 31f, two, 0f))
        assertEquals(BarTarget.Add, bar.target(70f + 170f, 31f, two, 0f))
        assertEquals(BarTarget.Away, bar.target(70f + 210f, 31f, two, 0f))
        assertEquals(BarTarget.Space(0), bar.target(80f, -60f, row, 0f))
        assertEquals(BarTarget.Away, bar.target(80f, -71f, row, 0f))
    }

    @Test fun rightToLeftIsMeasuredFromTheRight() {
        // The Space button is at the left there: its middle is 31 from that side.
        near(297f, logicalX(31f, 328f, isRtl = true))
        near(31f, logicalX(31f, 328f, isRtl = false))
        assertTrue(logicalX(31f, 328f, isRtl = true) >= bar.spaces(0f).start)
        assertEquals(BarTarget.Add, bar.target(logicalX(20f, 328f, isRtl = true), 31f, row(5), 0f))
        assertEquals(BarTarget.Space(0), bar.target(logicalX(250f, 328f, isRtl = true), 31f, row(5), 0f))
    }

    @Test fun theRowScrollsByItselfNearItsEnds() {
        assertTrue(bar.edgeSpeed(80f, scroll = 20f, maxScroll = 90f) < 0f)
        assertEquals(0f, bar.edgeSpeed(80f, scroll = 0f, maxScroll = 90f))
        assertTrue(bar.edgeSpeed(270f, scroll = 20f, maxScroll = 90f) > 0f)
        assertEquals(0f, bar.edgeSpeed(270f, scroll = 90f, maxScroll = 90f))
        assertEquals(0f, bar.edgeSpeed(170f, scroll = 20f, maxScroll = 90f))
        // A slide starts at that end, on the button.
        assertTrue(bar.isAtButton(297f))
        assertTrue(!bar.isAtButton(170f))
        // On "+" it stays put.
        assertEquals(0f, bar.edgeSpeed(300f, scroll = 20f, maxScroll = 90f))
    }

    @Test fun onTheLeftTheTwoSidesSwapAndTheRowReadsTheSame() {
        val left = SpacesBarGeometry(328f, leads = true)
        assertEquals(BarPlace(0f, 62f), left.spaces(0f))
        assertEquals(BarPlace(70f, 258f), left.capsule(0f))
        assertEquals(BarPlace(0f, 258f), left.spaces(1f))
        assertEquals(BarPlace(266f, 62f), left.capsule(1f))
        assertTrue(left.isOnSpaces(31f, 0f))
        assertTrue(!left.isOnSpaces(100f, 0f))
        val row = row(2)
        assertEquals(BarTarget.Space(0), left.target(20f, 31f, row, 0f))
        assertEquals(BarTarget.Space(1), left.target(120f, 31f, row, 0f))
        assertEquals(BarTarget.Add, left.target(170f, 31f, row, 0f))
        // The finger starts on the first Space.
        assertTrue(left.isAtButton(31f))
        assertTrue(!left.isAtButton(150f))
    }

    @Test fun fiveSpacesAreAllInView() {
        val phone = SpacesBarGeometry(362f)
        for (count in 2..5) {
            val widest = phone.named(count)
            val row = SpacesRow(List(count) { widest }, phone.view) { if (it == 1) 1f else 0f }
            assertEquals(0f, row.maxScroll)
            // The name, while there is room for it.
            assertEquals(count < 4, widest > SpacesBarMeasures.item)
        }
        // More of them scroll, with the name.
        assertTrue(phone.named(6) > SpacesBarMeasures.leastNamed)
    }

    @Test fun aTouchIsATapUntilItMoves() {
        val touch = BarTouch(wasOpen = false, canScroll = true, 290f, 30f)
        assertEquals(BarGesture.Tap, touch.moved(283f, 25f))
        assertEquals(BarGesture.Slide, touch.moved(281f, 25f))
        assertEquals(BarGesture.Slide, touch.held())
        assertEquals(BarGesture.Slide, touch.moved(290f, 30f))
    }

    @Test fun theOpenRowScrollsOrSlides() {
        assertEquals(BarGesture.Scroll, BarTouch(wasOpen = true, canScroll = true, 150f, 30f).moved(140f, 30f))
        assertEquals(BarGesture.Slide, BarTouch(wasOpen = true, canScroll = false, 150f, 30f).moved(140f, 30f))
        assertEquals(BarGesture.None, BarTouch(wasOpen = true, canScroll = true, 150f, 30f).moved(150f, 10f))
        assertEquals(BarGesture.Slide, BarTouch(wasOpen = false, canScroll = true, 290f, 30f).moved(290f, 10f))
    }

    @Test fun holdingOpensTheMenuAndMovingOnSlides() {
        val touch = BarTouch(wasOpen = true, canScroll = true, 150f, 30f)
        assertEquals(BarGesture.Menu, touch.held())
        assertEquals(BarGesture.Menu, touch.moved(162f, 30f))
        assertEquals(BarGesture.Menu, touch.moved(150f, -40f))
        assertEquals(BarGesture.Slide, touch.moved(166f, 30f))
    }
}
