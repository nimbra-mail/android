package com.riangle.nimbra.features.spaces

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The finger that brings the accounts up from the round button and picks one (iOS: BarAccountsTests, the column). */
class AccountsMenuTest {
    /** Three rows of 50 over a button at 700. */
    private fun menu() = AccountsMenuState().apply {
        for (index in 0..2) rows[index] = { Rect(200f, 540f + index * 50f, 360f, 590f + index * 50f) }
        open()
    }

    @Test fun aFingerPicksTheRowItLiftsOn() {
        val menu = menu()
        var ticks = 0
        menu.slide(Offset(300f, 715f)) { ticks++ }
        assertNull(menu.marked)
        menu.slide(Offset(300f, 660f)) { ticks++ }
        assertEquals(2, menu.marked)
        menu.slide(Offset(310f, 655f)) { ticks++ }
        menu.slide(Offset(300f, 600f)) { ticks++ }
        assertEquals("a tick for each row", 2, ticks)
        assertEquals(1, menu.lift())
        assertFalse(menu.isOpen)
    }

    @Test fun liftedWhereItStartedTheyStayToBeTapped() {
        val menu = menu()
        menu.slide(Offset(300f, 715f)) {}
        assertNull(menu.lift())
        assertTrue(menu.isOpen)
    }

    @Test fun aFingerThatWentAwayPicksNothing() {
        val menu = menu()
        menu.slide(Offset(300f, 660f)) {}
        menu.slide(Offset(20f, 660f)) {}
        assertNull(menu.marked)
        assertNull(menu.lift())
        assertFalse(menu.isOpen)
    }

    @Test fun theButtonHeldOrSlidUpFromBringsTheAccounts() {
        fun touch(hasAccounts: Boolean = true, wasOpen: Boolean = false) = BarTouch(wasOpen, canScroll = false, 290f, 30f, hasAccounts)
        assertEquals(BarGesture.Accounts, touch().held())
        assertEquals(BarGesture.Accounts, touch().moved(292f, 18f))
        // Along the bar it is the Spaces.
        assertEquals(BarGesture.Slide, touch().moved(278f, 25f))
        // Brought up, they stay whichever way the finger goes.
        touch().let {
            it.held()
            assertEquals(BarGesture.Accounts, it.moved(200f, 30f))
        }
        // With one account, up opens the Spaces and holding the Space's menu, as in the open row.
        assertEquals(BarGesture.Slide, touch(hasAccounts = false).moved(292f, 18f))
        assertEquals(BarGesture.Menu, touch(hasAccounts = false).held())
        assertEquals(BarGesture.Menu, touch(wasOpen = true).held())
    }
}
