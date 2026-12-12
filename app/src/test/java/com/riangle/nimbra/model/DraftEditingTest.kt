package com.riangle.nimbra.model

import com.riangle.nimbra.core.DraftMessage
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Editing a saved draft again keeps its own quote exactly as it was, once; Drafts shows what was
 * last saved; a draft that is gone takes its row with it (iOS: DraftEditingTests). No network.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DraftEditingTest {
    private val functions = FakeFunctions()

    private companion object {
        /** A reply as Gmail's web app saves it: its own wrapper, then its quote block. */
        const val QUOTE = "<div class=\"gmail_quote gmail_quote_container\"><div dir=\"ltr\" class=\"gmail_attr\">On Fri, 27 Nov 2026 at 11:54, " +
            "Kristina &lt;kristina@example.com&gt; wrote:<br></div><blockquote class=\"gmail_quote\"><div>1x <b>C-01</b></div></blockquote></div>"
        const val GMAIL = "<div dir=\"ltr\"><div>1x PLA</div><div>16kg</div></div><br>$QUOTE"
        const val QUOTED_TEXT = "On Fri, 27 Nov 2026 at 11:54, Kristina <kristina@example.com> wrote:\n> 1x C-01"

        fun draft(html: String) = DraftMessage(
            id = "d1", threadId = "", to = "kristina@example.com", cc = "", bcc = "", subject = "Re: Order",
            body = "1x PLA\n16kg\n\n$QUOTED_TEXT", quoted = QUOTED_TEXT, html = html, attachments = emptyList(), reply = null, from = null,
        )
    }

    @Test fun aGmailDraftSavedThreeTimesKeepsOneQuoteByteForByte() {
        var html = GMAIL
        for (edit in listOf("test", "test 123", "again")) {
            val composer = Composer.draft(draft(html), "g1", functions)
            assertEquals(QUOTE, composer.quoteHtml)
            composer.written += "<div>$edit</div>"
            html = composer.outgoing.html!!
        }
        assertEquals(2, html.split(QUOTE).size)
        assertTrue(html.endsWith("<br>$QUOTE"))
        // One wrapper and no empty lines added by the saves.
        assertEquals("<div dir=\"ltr\"><div>1x PLA</div><div>16kg</div><div>test</div><div>test 123</div><div>again</div></div><br>$QUOTE", html)
        // The text part still has the quote as text, once.
        val composer = Composer.draft(draft(html), "g1", functions)
        assertEquals(2, composer.outgoing.body.split("wrote:").size)
    }

    @Test fun aDraftSavedUnchangedComesBackTheSame() {
        assertEquals(GMAIL, Composer.draft(draft(GMAIL), "g1", functions).outgoing.html)
    }

    @Test fun aNewMessageStillQuotesFromText() {
        val composer = Composer(Composer.Kind.Reply, "g1", functions)
        composer.written = "<div>Yes.</div>"
        composer.quoted = "Kristina wrote:\n> Lunch?"
        assertNull(composer.quoteHtml)
        assertEquals(functions.messageHtml("<div>Yes.</div>", null, "Kristina wrote:\n> Lunch?"), composer.outgoing.html)
    }

    // Drafts

    @Test fun closingAnEditedDraftListsDraftsAgain() = runTest {
        val (model, engine) = started()
        val drafts = ListingKey("g1", Mailbox.Drafts)
        model.showListing(drafts)
        engine.draft = draft(GMAIL)
        model.openDraft(ThreadKey("g1", "t1"))
        val composer = model.state.value.composer!!
        composer.written += "<div>more</div>"
        composer.text += "\nmore"
        composer.changed()
        val refreshes = engine.base.calls.count { it == "refreshMailbox g1 drafts" }

        model.close(composer)
        assertTrue(engine.base.calls.count { it == "refreshMailbox g1 drafts" } > refreshes)
        assertEquals(1, engine.savedDrafts.size)
    }

    @Test fun aDraftThatIsGoneTakesItsRowOutOfDrafts() = runTest {
        val (model, engine) = started()
        val drafts = ListingKey("g1", Mailbox.Drafts)
        model._state.update { it.copy(listings = it.listings + (drafts to Listing(threads = listOf(row("t9"))))) }
        engine.fail("draftForThread", NimbraException.Failed("That draft is no longer in Gmail."))

        model.openDraft(ThreadKey("g1", "t9"))

        assertNull(model.state.value.composer)
        assertNull(model.state.value.alert)
        assertFalse(model.state.value.listings[drafts]!!.threads.any { it.id == "t9" })
        assertEquals(Toast.What.DraftGone, model.state.value.toast?.what)
        assertTrue(engine.base.calls.contains("refreshMailbox g1 drafts"))
    }

    @Test fun aDraftSavedIntoANewThreadOpensByItsIdFromEitherRow() = runTest {
        val (model, engine) = started()
        engine.draft = draft(GMAIL)
        val listed = ThreadKey("g1", "t9")
        model.openDraft(listed)
        val composer = model.state.value.composer!!
        assertEquals(listed, composer.listedAs)
        composer.text += "\nmore"
        composer.changed()

        // Gmail answers the save with a new thread (`t1`), as for a draft that is not a reply.
        model.saveDraft(composer)
        val moved = ThreadKey("g1", "t1")
        assertEquals("d1", composer.draftId)
        assertEquals(moved, composer.listedAs)

        // The row still listed under the old thread, and the one listed again, open it by id.
        model.openDraft(listed)
        model.openDraft(moved)
        assertEquals(2, engine.base.calls.count { it == "draftByID d1" })
        assertEquals(1, engine.base.calls.count { it.startsWith("draft t") })
    }

    @Test fun aNewMessageSavedThenReopenedFromDraftsOpensByItsId() = runTest {
        val (model, engine) = started()
        engine.draft = draft(GMAIL)
        val composer = Composer(Composer.Kind.New, "g1", functions)
        composer.text = "Hello"
        composer.changed()
        model.saveDraft(composer)
        assertEquals("d1", composer.draftId)

        model.openDraft(ThreadKey("g1", "t1"))
        assertTrue(engine.base.calls.contains("draftByID d1"))
        assertFalse(engine.base.calls.any { it.startsWith("draft t") })
    }

    @Test fun aSavedDraftGoneByItsIdIsForgotten() = runTest {
        val (model, engine) = started()
        val composer = Composer(Composer.Kind.New, "g1", functions)
        composer.text = "Hello"
        composer.changed()
        model.saveDraft(composer)
        val thread = ThreadKey("g1", "t1")
        assertEquals("d1", model.savedDrafts[thread])
        engine.fail("draft", NimbraException.NotFound())

        model.openDraft(thread)

        assertNull(model.state.value.composer)
        assertNull(model.state.value.alert)
        assertTrue(model.savedDrafts.isEmpty())
    }

    @Test fun aDraftIsForgottenOnceSentDiscardedOrItsAccountRemoved() = runTest {
        val (model, engine) = started()
        engine.base.prefs = engine.base.prefs.copy(undoSendSeconds = 0u)
        val thread = ThreadKey("g1", "t1")
        suspend fun saved(): Composer {
            val composer = Composer(Composer.Kind.New, "g1", functions)
            composer.to = listOf("ana@example.com")
            composer.text = "Hello"
            composer.changed()
            model.saveDraft(composer)
            return composer
        }

        val sent = saved()
        assertNotNull(model.savedDrafts[thread])
        model.send(sent)
        assertTrue(model.savedDrafts.isEmpty())

        val discarded = saved()
        assertFalse(model.savedDrafts.isEmpty())
        model.discard(discarded)
        assertTrue(model.savedDrafts.isEmpty())

        saved()
        assertFalse(model.savedDrafts.isEmpty())
        model.removeAccount("g1")
        assertTrue(model.savedDrafts.isEmpty())
    }

    @Test fun whatCountsAsAGoneDraft() {
        assertTrue(isDraftGone(MailError.NotFound))
        assertTrue(isDraftGone(MailError.Failed("That draft is no longer in Gmail.")))
        assertFalse(isDraftGone(MailError.Failed("No.")))
        assertFalse(isDraftGone(MailError.Offline))
    }

    private fun TestScope.started(): Pair<AppModel, ComposeEngine> {
        val engine = ComposeEngine(FakeEngine(listOf(gmail))) { testScheduler.currentTime }
        val model = model(engine, this, functions)
        model.now = { testScheduler.currentTime }
        model.start()
        return model to engine
    }
}
