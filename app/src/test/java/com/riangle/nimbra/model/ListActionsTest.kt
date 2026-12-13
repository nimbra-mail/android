package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
