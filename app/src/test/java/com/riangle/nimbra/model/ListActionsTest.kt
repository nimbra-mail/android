package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a mailbox's list does beside reading: Report spam, and pull to refresh's count (iOS: MailboxesTests). */
class ListActionsTest {
    private val inbox = ListingKey("i1", Mailbox.Inbox)

    @Test fun reportSpamTakesTheThreadOut() = runTest {
        val engine = FakeEngine(listOf(imap))
        engine.cached[inbox] = listOf(row("a"), row("b"))
        val model = model(engine, this).also { it.start() }
        model.reportSpam(ThreadKey("i1", "a"))
        assertEquals("apply a SPAM", engine.calls.last { it.startsWith("apply") })
        assertEquals(listOf("b"), model.state.value.inboxListing?.threads?.map { it.id })
        // Kept out of a refresh the server has not caught up with.
        model.refreshListing(inbox)
        assertEquals(listOf("b"), model.state.value.inboxListing?.threads?.map { it.id })
    }

    @Test fun reportsSpamWithUndo() = runTest {
        val engine = FakeEngine(listOf(imap))
        engine.cached[inbox] = listOf(row("t1"), row("t2"))
        val model = model(engine, this).also { it.start() }
        val key = ThreadKey("i1", "t1")
        assertTrue(model.state.value.canReportSpam(key))

        val removal = model.reportSpam(key)
        assertEquals("apply t1 SPAM", engine.calls.last { it.startsWith("apply") })
        assertEquals(listOf("t2"), model.state.value.inboxListing?.threads?.map { it.id })
        assertEquals(Toast.What.ReportedSpam, model.state.value.toast?.what)
        assertTrue(model.state.value.toast?.hasUndo == true)

        // Undo: Not spam, back where it was.
        model.undo(removal!!)
        assertEquals("apply t1 NOT_SPAM", engine.calls.last { it.startsWith("apply") })
        assertEquals(listOf("t1", "t2"), model.state.value.inboxListing?.threads?.map { it.id })
    }

    @Test fun spamAndTrashOfferNoReportSpam() = runTest {
        val model = model(FakeEngine(listOf(imap)), this).also { it.start() }
        model._state.value = model.state.value.copy(
            listings = model.state.value.listings +
                (ListingKey("i1", Mailbox.Spam) to Listing(listOf(row("s")))) +
                (ListingKey("i1", Mailbox.Trash) to Listing(listOf(row("t")))),
        )
        assertFalse(model.state.value.canReportSpam(ThreadKey("i1", "s")))
        assertFalse(model.state.value.canReportSpam(ThreadKey("i1", "t")))
    }

    @Test fun pullToRefreshSaysHowManyThreadsCameIn() = runTest {
        val engine = FakeEngine(listOf(imap))
        engine.cached[inbox] = listOf(row("a"))
        val model = model(engine, this).also { it.start() }
        assertEquals(0, model.refreshInboxCountingNew())
        engine.cached[inbox] = listOf(row("c"), row("b"), row("a"))
        assertEquals(2, model.refreshInboxCountingNew())
        val sent = ListingKey("i1", Mailbox.Sent)
        engine.cached[sent] = listOf(row("s"))
        assertEquals(1, model.refreshCountingNew(sent))
    }

    @Test fun doneSpamAndTrashGoBackToTheInbox() {
        assertEquals(ThreadAction.MOVE_TO_INBOX, Mailbox.Done.restoringAction)
        assertEquals(ThreadAction.NOT_SPAM, Mailbox.Spam.restoringAction)
        assertEquals(ThreadAction.UNTRASH, Mailbox.Trash.restoringAction)
        assertNull(Mailbox.Sent.restoringAction)
    }
}
