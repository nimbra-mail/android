package com.riangle.nimbra.model

import com.riangle.nimbra.core.Person
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Who a list's row names, as the Mac's `row_people.rs` tests have it. */
class RowPeopleTest {
    private val ana = Person("Ana Lima", "ana@x.test")
    private val ben = Person("", "ben@x.test")
    private val dana = Person("Dana Ruiz", "Dana@x.test")
    private val own = listOf("dana@x.test")

    private fun senders(vararg people: Person) = RowPeople.of(FakeEngine.row("t").copy(senders = people.toList()), recipients = false, own = own)

    @Test fun onePersonIsNamedWholeAndTwoByFirstNamesWithTheRestCounted() {
        assertEquals("Ana Lima", senders(ana)?.names("Me"))
        assertEquals("ben@x.test", senders(ben)?.names("Me"))
        val many = senders(Person("Lima, Ana", "ana@x.test"), ben, Person("C", "c@x.test"), Person("D", "d@x.test"))
        assertEquals("Ana, ben", many?.names("Me"))
        assertEquals(2, many?.more)
    }

    @Test fun theUserComesLastOnceAndIsMe() {
        assertEquals("Me", senders(dana)?.names("Me"))
        val both = senders(dana, ana, Person("Dana", "dana@x.test"))
        assertEquals("Ana, Me", both?.names("Me"))
        assertEquals(0, both?.more)
        // The user's face shows only when no one else is named.
        assertEquals(listOf(ana), both?.faces?.map { it.person })
        assertEquals(listOf(dana), senders(dana)?.faces?.map { it.person })
    }

    @Test fun sentAndDraftsNameTheirRecipients() {
        val row = FakeEngine.row("t").copy(senders = listOf(dana), recipients = listOf(ana, ben))
        assertEquals("Ana, ben", RowPeople.of(row, recipients = true, own = own)?.names("Me"))
    }

    @Test fun aRowThatKnowsNoOneFallsBackToItsSender() {
        assertNull(senders())
        assertNull(senders(Person(" ", "")))
    }
}
