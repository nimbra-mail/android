package com.riangle.nimbra.model

import com.riangle.nimbra.core.AnswerKind
import com.riangle.nimbra.core.DraftStart
import com.riangle.nimbra.core.EncryptionState
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MessageProtection
import com.riangle.nimbra.core.MessageSecurity
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ProtectionProblem
import com.riangle.nimbra.core.ReplyRef
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.message
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One row per message (Group messages into conversations, off): a row is one email, and what is
 * done from it is done to that email. The conversation here is t1, its older message `m:t1:0`
 * and its newer one `m:t1:1`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MessageRowsTest {
    private val inbox = ListingKey("g1", Mailbox.Inbox)
    private val older = ThreadKey("g1", "m:t1:0")
    private val newer = ThreadKey("g1", "m:t1:1")
    private val olderRow = row("m:t1:0", seconds = 1_700_000_000)
    private val newerRow = row("m:t1:1", unread = true, seconds = 1_700_000_900)

    private fun base(vararg accounts: com.riangle.nimbra.core.Account = arrayOf(gmail)) = FakeEngine(accounts.toList()).apply {
        prefs = standardPreferences.copy(conversations = false)
        messagePages[inbox to null] = ThreadPage(listOf(newerRow, olderRow), null)
        readMessages["m:t1:0"] = MailThread("m:t1:0", listOf(message("first")))
        readMessages["m:t1:1"] = MailThread("m:t1:1", listOf(message("second")))
    }

    private fun TestScope.started(engine: MailEngine): AppModel = FakeEngine.model(engine, this).also { it.start(); advanceUntilIdle() }

    private fun AppModel.ids(key: ListingKey = inbox) = state.value.listings[key]?.threads.orEmpty().map { it.id }

    /** With what labels and blocking ask, the base having neither. */
    private class Labelling(val base: FakeEngine) : MailEngine by base {
        override fun relabel(accountId: String, threadId: String, add: List<String>, remove: List<String>) {
            base.calls += "relabel $threadId +$add -$remove"
        }

        override fun moveToLabel(accountId: String, threadId: String, labelId: String, from: Mailbox) {
            base.calls += "moveToLabel $threadId $labelId"
        }
    }

    // Listing

    @Test fun conversationsStayAsTheyWereUntilTheSettingIsTurnedOff() = runTest {
        val engine = base().apply { prefs = standardPreferences; cached[inbox] = listOf(row("t1")) }
        val model = started(engine)
        assertEquals(listOf("t1"), model.ids())
        assertFalse(engine.calls.any { it.startsWith("messagesPage") })
    }

    @Test fun theInboxListsOneRowPerMessage() = runTest {
        val engine = base().apply { cached[inbox] = listOf(row("t1")) }
        val model = started(engine)
        assertEquals(listOf("m:t1:1", "m:t1:0"), model.ids())
    }

    @Test fun turningTheSettingOffListsMessagesAndOnAgainConversations() = runTest {
        val engine = base().apply { prefs = standardPreferences; cached[inbox] = listOf(row("t1")) }
        val model = started(engine)
        model.updatePreference { it.copy(conversations = false) }
        advanceUntilIdle()
        assertEquals(listOf("m:t1:1", "m:t1:0"), model.ids())
        model.updatePreference { it.copy(conversations = true) }
        advanceUntilIdle()
        assertEquals(listOf("t1"), model.ids())
    }

    @Test fun snoozedRemindersAndDraftsStayConversations() = runTest {
        val state = started(base()).state.value
        for (mailbox in listOf(Mailbox.Snoozed, Mailbox.Reminders, Mailbox.Drafts)) assertFalse(state.listsMessages(mailbox))
        for (mailbox in listOf(Mailbox.Inbox, Mailbox.Sent, Mailbox.Trash, Mailbox.Label("L1"))) assertTrue(state.listsMessages(mailbox))
    }

    @Test fun anEmptyPageWithMoreBehindItIsPassedOver() = runTest {
        val engine = base()
        engine.messagePages[inbox to null] = ThreadPage(emptyList(), "p2")
        engine.messagePages[inbox to "p2"] = ThreadPage(listOf(newerRow), null)
        assertEquals(listOf("m:t1:1"), started(engine).ids())
    }

    @Test fun theNextPageFollowsAndARefreshKeepsIt() = runTest {
        val engine = base()
        engine.messagePages[inbox to null] = ThreadPage(listOf(newerRow), "p2")
        engine.messagePages[inbox to "p2"] = ThreadPage(listOf(newerRow, olderRow), null)
        val model = started(engine)
        model.loadMoreMessages(inbox)
        assertEquals(listOf("m:t1:1", "m:t1:0"), model.ids())
        val latest = row("m:t2:0", seconds = 1_700_001_000)
        engine.messagePages[inbox to null] = ThreadPage(listOf(latest, newerRow), "p2")
        model.refreshMessages(inbox)
        assertEquals(listOf("m:t2:0", "m:t1:1", "m:t1:0"), model.ids())
    }

    @Test fun everyAccountsMessagesAreMergedEachWithItsAccount() = runTest {
        val engine = base(gmail, imap)
        engine.messagePages[ListingKey("i1", Mailbox.Inbox) to null] = ThreadPage(listOf(row("m:x:0", seconds = 1_700_000_500)), null)
        val model = started(engine)
        model.refreshEveryMessages(Mailbox.Inbox)
        val rows = model.state.value.listings[ListingKey.allInboxes]!!.threads
        assertEquals(listOf("g1" to "m:t1:1", "i1" to "m:x:0", "g1" to "m:t1:0"), rows.map { it.accountId to it.id })
    }

    // Offline

    @Test fun offlineSaysTheMessagesCannotBeShownRatherThanWait() = runTest {
        val engine = base().apply { cached[inbox] = listOf(row("t1")); failing["messagesPage"] = NimbraException.Offline() }
        val model = started(engine)
        val listing = model.state.value.listings[inbox]!!
        assertTrue(listing.isUnavailable)
        // Never the kept conversations in their place.
        assertTrue(listing.threads.isEmpty())
        engine.failing.clear()
        model.refreshMessages(inbox)
        assertFalse(model.state.value.listings[inbox]!!.isUnavailable)
        assertEquals(2, model.ids().size)
    }

    @Test fun goingOfflineKeepsWhatIsListed() = runTest {
        val engine = base()
        val model = started(engine)
        engine.failing["messagesPage"] = NimbraException.Offline()
        model.refreshMessages(inbox)
        assertEquals(listOf("m:t1:1", "m:t1:0"), model.ids())
        assertFalse(model.state.value.listings[inbox]!!.isUnavailable)
    }

    // Reading and answering

    @Test fun aRowOpensItsMessageAndNeverItsConversation() = runTest {
        val engine = base()
        val model = started(engine)
        model.loadMessages(older)
        assertEquals(listOf("first"), model.state.value.opened[older]!!.messages!!.map { it.messageId })
        assertTrue("readMessage m:t1:0" in engine.calls)
        assertFalse(engine.calls.any { it.startsWith("read m:") || it.startsWith("cachedThread m:") })
    }

    @Test fun answeringAnOlderMessagesRowAnswersThatMessage() = runTest {
        val base = base()
        val engine = ComposeEngine(base) { 0L }
        engine.start = DraftStart("Re: Hi", listOf("ana@example.com"), emptyList(), emptyList(), null, emptyList(), ReplyRef("t1", "first"), null, "ana@gmail.com")
        val model = started(engine)
        model.startAnswer(Answer.Reply, older)
        advanceUntilIdle()
        // The older row's own id reaches the engine, whole: not its conversation's, nor the newer one's.
        assertEquals(listOf("startAnswer m:t1:0 ${AnswerKind.REPLY}"), base.calls.filter { it.startsWith("startAnswer") })
        assertEquals("first", model.state.value.composer?.reply?.messageId)
        assertFalse("readMessage m:t1:1" in base.calls)
    }

    @Test fun anAnswerFromARowIsProtectedAsThatMessageWas() = runTest {
        val encrypted = MessageProtection(sign = false, encrypt = true, scheme = SecurityScheme.OPEN_PGP)
        val base = base()
        base.securities["g1"] = SecurityFixture.openpgp()
        base.readMessages["m:t1:0"] = MailThread(
            "m:t1:0", listOf(message("first").copy(security = MessageSecurity(SecurityScheme.OPEN_PGP, null, EncryptionState.DECRYPTED, false))),
        )
        base.problem = { if (it.protection?.encrypt == true) ProtectionProblem.MissingKeys(SecurityScheme.OPEN_PGP, listOf("ana@example.com")) else null }
        val engine = ComposeEngine(base) { 0L }
        engine.start = DraftStart("Re: Hi", listOf("ana@example.com"), emptyList(), emptyList(), null, emptyList(), null, null, "ana@gmail.com")
        val model = started(engine)
        model.startAnswer(Answer.Reply, older)
        advanceUntilIdle()
        val composer = model.state.value.composer!!
        assertEquals(encrypted, composer.protection)
        model.send(composer)
        advanceUntilIdle()
        // No key for them: it waits for the person, and does not go without.
        assertTrue(engine.queued.isEmpty())
        assertNotNull(composer.block)
    }

    @Test fun anAnswerDoesNotStartWhenItsMessageCannotBeRead() = runTest {
        val base = base().apply { readMessages -= "m:t1:0" }
        val engine = ComposeEngine(base) { 0L }
        engine.start = DraftStart("Re: Hi", listOf("ana@example.com"), emptyList(), emptyList(), null, emptyList(), null, null, "ana@gmail.com")
        val model = started(engine)
        model.startAnswer(Answer.Reply, older)
        advanceUntilIdle()
        assertNull(model.state.value.composer)
        assertNotNull(model.state.value.alert)
    }

    // Acting on that message alone

    @Test fun doneTrashAndReadActOnThatMessageAlone() = runTest {
        for (action in listOf(ThreadAction.DONE, ThreadAction.TRASH)) {
            val engine = base()
            val model = started(engine)
            if (action == ThreadAction.DONE) model.markDoneFromThread(older) else model.trash(older)
            assertEquals(listOf("apply m:t1:0 $action"), engine.calls.filter { it.startsWith("apply") })
            assertEquals("the other message stays", listOf("m:t1:1"), model.ids())
        }
        val engine = base()
        val model = started(engine)
        model.markRead(newer)
        assertEquals(listOf("apply m:t1:1 MARK_READ"), engine.calls.filter { it.startsWith("apply") })
        model.markUnread(older)
        assertEquals(listOf(false, true), model.state.value.listings[inbox]!!.threads.map { it.unread })
    }

    @Test fun labellingAndMovingActOnThatMessageAlone() = runTest {
        val base = base()
        val model = started(Labelling(base))
        model.toggleLabel(MailLabel("L1", "Travel", 0), older)
        assertEquals(listOf("relabel m:t1:0 +[L1] -[]"), base.calls.filter { it.startsWith("relabel") })
        assertEquals(listOf(false, true), model.state.value.listings[inbox]!!.threads.map { "L1" in it.labels })
        model.move(older, MailLabel("L1", "Travel", 0))
        assertEquals(listOf("moveToLabel m:t1:0 L1"), base.calls.filter { it.startsWith("moveToLabel") })
        assertEquals(listOf("m:t1:1"), model.ids())
    }

    @Test fun deletingForeverDeletesThatMessageAlone() = runTest {
        val trash = ListingKey("g1", Mailbox.Trash)
        val engine = base()
        engine.messagePages[trash to null] = ThreadPage(listOf(newerRow, olderRow), null)
        val model = started(engine)
        model.refreshMessages(trash)
        model.deleteForever(older)
        advanceUntilIdle()
        assertEquals(listOf("delete m:t1:0"), engine.calls.filter { it.startsWith("delete") })
        assertEquals(listOf("m:t1:1"), model.ids(trash))
    }

    @Test fun snoozeAndRemindTakeTheWholeConversation() = runTest {
        for (reminder in listOf(false, true)) {
            val engine = base()
            val model = started(engine)
            // The server has put both of its messages away.
            engine.messagePages[inbox to null] = ThreadPage(emptyList(), null)
            model.snooze(older, 1_900_000_000_000, onlyIfNoReply = reminder)
            assertTrue("snooze m:t1:0 $reminder" in engine.calls)
            assertTrue("its other message goes too", model.ids().isEmpty())
        }
    }

    // Searching

    @Test fun aSearchFindsMessages() = runTest {
        val engine = base().apply { foundMessages = ThreadPage(listOf(olderRow.copy(hasAttachments = null)), null); facts["m:t1:0"] = true }
        val model = started(engine)
        model.find("lunch")
        advanceUntilIdle()
        assertEquals(listOf("m:t1:0"), model.state.value.search.results.map { it.id })
        assertTrue("searchAttachmentFacts m:t1:0" in engine.calls)
    }

    // The demo's mail

    @Test fun theSampleMailListsMessagesAndActsOnOne() {
        val engine = SampleEngine()
        val account = engine.accounts().first { it.kind == com.riangle.nimbra.core.AccountKind.GMAIL }.id
        engine.refreshMailbox(account, Mailbox.Inbox)
        val rows: List<ThreadRow> = engine.messagesPage(account, Mailbox.Inbox, null, 30u).threads
        assertTrue(rows.all { isMessageRow(it.id) })
        val first = rows.first()
        assertEquals(1, engine.readMessage(account, first.id).messages.size)
        engine.apply(account, first.id, ThreadAction.TRASH)
        val after = engine.messagesPage(account, Mailbox.Inbox, null, 30u).threads.map { it.id }
        assertEquals(rows.drop(1).map { it.id }, after)
        assertTrue(first.id in engine.messagesPage(account, Mailbox.Trash, null, 30u).threads.map { it.id })
    }
}
