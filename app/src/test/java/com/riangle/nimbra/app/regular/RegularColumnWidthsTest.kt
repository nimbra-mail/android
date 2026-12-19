package com.riangle.nimbra.app.regular

import com.riangle.nimbra.app.AppLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How the tablet's layout shares its width: the sidebar docks only where the thread keeps
 * room beside it (iOS: RegularColumnWidthsTests).
 */
class RegularColumnWidthsTest {
    private fun widths(available: Float, isLandscape: Boolean = true) = RegularColumnWidths(available, isLandscape)

    @Test fun aSmallTabletInLandscapeKeepsTheSidebar() {
        val widths = widths(1133f)
        assertTrue(widths.canDockSidebar)
        assertEquals(384f, widths.list)
        // The sidebar, its inset, the list and the line leave the thread 420 dp.
        assertEquals(420f, 1133f - 320f - 8f - widths.list - 1f)
    }

    @Test fun aFoldableOpenInLandscapeFloatsTheSidebar() {
        assertEquals(AppLayout.Regular, AppLayout.of(951f))
        val widths = widths(951f)
        assertFalse(widths.canDockSidebar)
        assertEquals(384f, widths.list)
        // The thread gets the rest: 566 dp, not the 238 dp beside a docked sidebar.
        assertEquals(566f, 951f - widths.list - 1f)
    }

    @Test fun aNarrowerWindowFavorsTheThread() {
        val widths = widths(879f)
        assertFalse(widths.canDockSidebar)
        assertEquals(369f, widths.list)
        assertTrue(879f - widths.list - 1f > widths.list)
    }

    @Test fun dockingNeedsTheWholeMinimumThread() {
        val threshold = RegularColumnWidths.SIDEBAR_WIDTH + RegularColumnWidths.SIDEBAR_INSET +
            RegularColumnWidths.LIST_WIDTH + RegularColumnWidths.SEPARATOR_WIDTH + RegularColumnWidths.MINIMUM_READER_WIDTH
        assertTrue(threshold in 951f..1133f)
        assertFalse(widths(threshold - 1f).canDockSidebar)
        assertTrue(widths(threshold).canDockSidebar)
    }

    @Test fun widerTabletsKeepTheDesignedColumns() {
        for (width in listOf(1180f, 1194f, 1210f, 1280f, 1366f)) {
            assertTrue(widths(width).canDockSidebar)
            assertEquals(384f, widths(width).list)
        }
    }

    @Test fun portraitNeverDocksTheSidebar() {
        val widths = widths(1032f, isLandscape = false)
        assertFalse(widths.canDockSidebar)
        assertEquals(384f, widths.list)
    }

    @Test fun theListNeverGetsNarrowerThanItsMinimum() {
        assertEquals(RegularColumnWidths.MINIMUM_LIST_WIDTH, widths(700f).list)
    }
}
