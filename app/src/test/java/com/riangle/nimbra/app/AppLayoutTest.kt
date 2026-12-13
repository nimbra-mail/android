package com.riangle.nimbra.app

import com.riangle.nimbra.app.duo.DuoPosture
import com.riangle.nimbra.app.duo.Hinge
import com.riangle.nimbra.app.regular.ComposeSheetSizing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which layout a window gets, a foldable's posture, and the tablet's compose sheet (iOS: AppLayout, DuoPosture, ComposeSheetSizing). */
class AppLayoutTest {
    @Test fun theWidthPicksTheLayout() {
        // A phone, a foldable's cover screen, a split-screen half.
        assertEquals(AppLayout.Compact, AppLayout.of(411f))
        assertEquals(AppLayout.Compact, AppLayout.of(599.9f))
        // A foldable's open screen, a tablet standing up.
        assertEquals(AppLayout.Duo, AppLayout.of(600f))
        assertEquals(AppLayout.Duo, AppLayout.of(841f))
        assertEquals(AppLayout.Duo, AppLayout.of(899f))
        // A tablet lying down.
        assertEquals(AppLayout.Regular, AppLayout.of(900f))
        assertEquals(AppLayout.Regular, AppLayout.of(1280f))
    }

    @Test fun theWindowShapeSaysTheLayoutAndPosture() {
        assertEquals(AppLayout.Regular, WindowShape(1280f, 800f).layout)
        assertEquals(DuoPosture.Landscape, WindowShape(841f, 701f).posture)
        assertNull(WindowShape(411f, 914f).posture)
    }

    @Test fun narrowerThanTwoColumnsIsNoPosture() {
        assertNull(DuoPosture.of(599f, 800f))
        assertNull(DuoPosture.of(599f, 800f, Hinge(isVertical = true, start = 299f, end = 300f)))
    }

    @Test fun theShapeSaysThePostureWithoutAHinge() {
        assertEquals(DuoPosture.Landscape, DuoPosture.of(890f, 626f))
        assertEquals(DuoPosture.Portrait, DuoPosture.of(626f, 890f))
        // Square is not wider than tall.
        assertEquals(DuoPosture.Portrait, DuoPosture.of(700f, 700f))
    }

    @Test fun aHingeSaysThePosture() {
        // Book: the hinge upright, the halves side by side, even on a window taller than wide.
        assertEquals(DuoPosture.Landscape, DuoPosture.of(673f, 841f, Hinge(isVertical = true, start = 336f, end = 337f)))
        // Tabletop: the hinge across, one half above the other, even on a wide window.
        assertEquals(DuoPosture.Portrait, DuoPosture.of(841f, 673f, Hinge(isVertical = false, start = 336f, end = 336f)))
    }

    @Test fun theListTakesTheHalfLeftOfTheCrease() {
        // Figma: the crease's left edge, 445 of 890.
        assertEquals(445f, DuoPosture.Landscape.listWidth(890f, null))
        assertEquals(421f, DuoPosture.Landscape.listWidth(841f, null))
        // An upright hinge is the crease, wherever it is.
        val hinge = Hinge(isVertical = true, start = 420f, end = 440f)
        assertEquals(420f, DuoPosture.Landscape.listWidth(841f, hinge))
        // The thread starts after the hinge, which hides what is under it.
        assertEquals(440f, DuoPosture.Landscape.threadStart(841f, hinge))
        // A fold with no width: after the line beside the list.
        assertEquals(421f, DuoPosture.Landscape.threadStart(841f, Hinge(isVertical = true, start = 420f, end = 420f)))
        // Portrait: 300 beside the thread.
        assertEquals(300f, DuoPosture.Portrait.listWidth(626f, null))
        assertEquals(300f, DuoPosture.Portrait.listWidth(841f, Hinge(isVertical = false, start = 330f, end = 330f)))
    }

    @Test fun theComposeSheetIsAPageAtMost720Wide() {
        // Lying down: 720 by 820.
        assertEquals(720f to 820f, ComposeSheetSizing.size(1280f, 900f))
        // A short window: the page's own height.
        assertEquals(720f to 752f, ComposeSheetSizing.size(1280f, 800f))
        // Standing up, taller than wide: up to 1040.
        assertEquals(720f to 1040f, ComposeSheetSizing.size(900f, 1280f))
        // Narrower than 720 with the page's margins, standing up.
        assertEquals(652f to 952f, ComposeSheetSizing.size(700f, 1000f))
    }
}
