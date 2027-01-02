package com.riangle.nimbra.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Going from an open conversation to the ones around it ([ReadingOrder]; iOS: ReadingOrderTests). */
class ReadingOrderTest {
    private fun key(id: String) = ThreadKey("a", id)

    private fun keys(vararg ids: String) = ids.map(::key)

    private fun order(vararg ids: String) = ReadingOrder().updated(keys(*ids))

    @Test fun theNeighboursAreThoseOfTheList() {
        val order = order("1", "2", "3")
        assertEquals(key("1") to key("3"), order.neighbours(key("2")) { true })
        assertEquals(null to key("2"), order.neighbours(key("1")) { true })
        assertEquals(key("2") to null, order.neighbours(key("3")) { true })
        // Opened from elsewhere (a link): nowhere to go.
        assertEquals(null to null, order.neighbours(key("9")) { true })
    }

    /** Reading the unread ones in turn: each leaves the filtered list as it is read. */
    @Test fun oneThatLeftTheListKeepsItsPlace() {
        val order = order("1", "2", "3").updated(keys("2", "3")).updated(keys("3"))
        assertEquals(key("1") to key("3"), order.neighbours(key("2")) { true })
        // Done or trashed, it is stepped over.
        assertEquals(key("1") to null, order.neighbours(key("3")) { it != key("2") })
    }

    @Test fun newMailGoesAboveAndTheNextPageBelow() {
        val order = order("2", "3").updated(keys("0", "1", "2", "3", "4"))
        assertEquals(keys("0", "1", "2", "3", "4"), order.keys)
        assertEquals(1, order.remaining(key("3")))
        assertEquals(order, order.updated(emptyList()))
        // Another list: its own.
        assertEquals(keys("8", "9"), order.updated(keys("8", "9")).keys)
    }

    @Test fun onlyThoseAroundAreKeptWhileTheAppIsClosed() {
        val order = order("0", "1", "2", "3", "4")
        assertEquals(keys("1", "2", "3"), order.around(key("2"), 1).keys)
        assertEquals(keys("0", "1"), order.around(key("0"), 1).keys)
        assertEquals(emptyList<ThreadKey>(), order.around(key("9"), 1).keys)
    }
}
