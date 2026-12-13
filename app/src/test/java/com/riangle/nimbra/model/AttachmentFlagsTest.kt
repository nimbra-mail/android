package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Paperclips on rows: Gmail's rows are asked about in the background, a run at a time, once
 * per thread and date; IMAP rows already say. No network (iOS: AttachmentFlagsTests).
 */
class AttachmentFlagsTest {
    /** [base], answering `attachmentFlags` from [withFiles] and keeping what it was asked. */
    private class FilesEngine(val base: FakeEngine, val withFiles: Set<String> = emptySet()) : MailEngine by base {
        val filesAsked = mutableListOf<List<String>>()

        override fun attachmentFlags(accountId: String, mailbox: Mailbox, threadIds: List<String>, newestMs: Long): List<Boolean?> {
            filesAsked += threadIds
            return threadIds.map { it in withFiles }
        }
    }

    private fun unsaid(id: String) = row(id).copy(hasAttachments = null)

    @Test fun gmailRowsThatDoNotSayAreAskedOnceAndGetTheirPaperclip() = runTest {
        val base = FakeEngine(listOf(gmail))
        val inbox = ListingKey("g1", Mailbox.Inbox)
        base.cached[inbox] = listOf(unsaid("a"), unsaid("b"), unsaid("c"))
        val engine = FilesEngine(base, withFiles = setOf("b"))
        val model = model(engine, this).also { it.start() }

        assertEquals(listOf(false, true, false), model.state.value.inboxListing?.threads?.map { it.hasAttachments })
        // Listed again from the device (no answer in the rows): the answers stay, unasked.
        model.refresh(inbox)
        assertEquals(listOf(false, true, false), model.state.value.inboxListing?.threads?.map { it.hasAttachments })
        assertTrue(model.filesAsking.isEmpty())
        assertEquals(listOf(listOf("a", "b", "c")), engine.filesAsked)
    }

    @Test fun rowsOfAnAccountWithItsOwnServersAreNotAsked() = runTest {
        val base = FakeEngine(listOf(imap))
        base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(unsaid("a"))
        val engine = FilesEngine(base)
        val model = model(engine, this).also { it.start() }
        assertTrue(engine.filesAsked.isEmpty())
        assertNull(model.state.value.inboxListing?.threads?.first()?.hasAttachments)
    }

    @Test fun theNextRunIsTheFirstWithARowNotAskedAboutAtItsDate() {
        val listing = ListingKey("g1", Mailbox.Inbox)
        val rows = (0 until 120).map { n ->
            row("t$n").copy(timestampMs = 1_000_000L - n, hasAttachments = if (n == 70 || n == 110) null else false)
        }
        fun asked(ids: Set<String>): (FilesAsked) -> Boolean = { it.threadId in ids }
        // Rows 70 and 110 do not say: the second run (50 to 99), then the third.
        var run = nextFilesRun(rows, "g1", listing, asked(emptySet()))
        assertEquals("t50", run?.first()?.id)
        assertEquals(50, run?.size)
        run = nextFilesRun(rows, "g1", listing, asked(setOf("t70")))
        assertEquals("t100", run?.first()?.id)
        assertEquals(20, run?.size)
        assertNull(nextFilesRun(rows, "g1", listing, asked(setOf("t70", "t110"))))
        // Another account's rows are not this one's.
        assertNull(nextFilesRun(rows, "g2", listing, asked(emptySet())))
    }
}
