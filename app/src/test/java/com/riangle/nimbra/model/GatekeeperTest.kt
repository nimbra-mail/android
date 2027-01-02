package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Gatekeeper: who waits over an inbox, Accept, Block and Undo, and its switches (iOS: GatekeeperTests). */
class GatekeeperTest {
    private val inbox = ListingKey("i1", Mailbox.Inbox)

    private fun from(name: String, id: String, account: String = "i1", seconds: Long = 1_700_000_100): ThreadRow =
        row(id, account, unread = true, seconds = seconds).copy(sender = name, senderAddress = "$name@example.com")

    private fun engine(vararg waiting: ThreadRow) = GatekeeperEngine(FakeEngine(listOf(imap))).also {
        it.base.cached[inbox] = listOf(row("a"))
        it.waiting = waiting.toList()
    }

    private fun started(engine: GatekeeperEngine, scope: TestScope) = model(engine, scope).also { it.start() }

    private val AppModel.waits get() = state.value.waiting("i1").map { it.id }
    private val AppModel.inboxIds get() = state.value.inboxListing?.threads?.map { it.id }

    @Test fun countsPeopleAndNotTheirMail() = runTest {
        val model = started(engine(from("nora", "n1"), from("nora", "n2", seconds = 1_700_000_300), from("hotel", "h1", seconds = 1_700_000_200)), this)
        assertEquals(listOf("n2", "h1", "n1"), model.waits)
        assertEquals(listOf("n2", "h1"), model.state.value.waitingPeople(inbox).map { it.id })
        // Over a whole inbox only.
        assertTrue(model.state.value.waitingPeople(ListingKey("i1", InboxSplit.PRIMARY.mailbox)).isEmpty())
        assertTrue(model.state.value.waitingPeople(ListingKey("i1", Mailbox.Sent)).isEmpty())
        assertTrue(model.state.value.waitingPeople(null as ListingKey?).isEmpty())
    }

    @Test fun theSamePersonWaitsInEachAccount() = runTest {
        val engine = GatekeeperEngine(FakeEngine(listOf(gmail, imap)))
        engine.waiting = listOf(from("nora", "n1"), from("nora", "g", account = "g1"))
        val model = started(engine, this)
        assertEquals(2, model.state.value.waitingPeople(ListingKey.allInboxes).size)
        assertEquals(listOf("n1"), model.state.value.waitingPeople(inbox).map { it.id })
        // An answer is about one account.
        model.answerSender(ThreadKey("i1", "n1"), accept = true)
        assertEquals(listOf("g"), model.state.value.waiting(null as String?).map { it.id })
    }

    @Test fun aRefreshReadsWhoWaitsAgain() = runTest {
        val engine = engine()
        val model = started(engine, this)
        assertTrue(model.waits.isEmpty())
        engine.waiting = listOf(from("nora", "n1"))
        model.refreshListing(inbox)
        assertEquals(listOf("n1"), model.waits)
    }

    @Test fun acceptPutsAllTheirMailInTheInbox() = runTest {
        val engine = engine(from("nora", "n1"), from("nora", "n2"), from("hotel", "h1"))
        val model = started(engine, this)
        assertTrue(model.answerSender(ThreadKey("i1", "n1"), accept = true))
        assertEquals(listOf("letSenderIn i1 nora@example.com"), engine.calls)
        assertEquals(listOf("h1"), model.waits)
        assertEquals(setOf("n1", "n2", "a"), model.inboxIds?.toSet())
        assertEquals(Toast.What.SenderAccepted("nora"), model.state.value.toast?.what)

        model.undoToast()
        assertEquals("undoSenderAnswer i1 nora@example.com", engine.calls.last())
        assertEquals(setOf("n1", "n2", "h1"), model.waits.toSet())
        assertEquals(listOf("a"), model.inboxIds)
    }

    @Test fun blockLeavesTheInboxAsItIs() = runTest {
        val engine = engine(from("nora", "n1"))
        val model = started(engine, this)
        assertTrue(model.answerSender(ThreadKey("i1", "n1"), accept = false))
        assertEquals(listOf("blockWaitingSender i1 nora@example.com"), engine.calls)
        assertTrue(model.waits.isEmpty())
        assertEquals(listOf("a"), model.inboxIds)
        assertEquals(Toast.What.SenderRefused("nora"), model.state.value.toast?.what)
        assertTrue(model.state.value.toast?.hasUndo == true)

        model.undoToast()
        assertEquals(listOf("n1"), model.waits)
    }

    @Test fun mailLetInIsFiltered() = runTest {
        val engine = engine(from("nora", "n1"), from("hotel", "h1"))
        val model = started(engine, this)
        engine.swept.clear()
        model.answerSender(ThreadKey("i1", "n1"), accept = false)
        assertTrue(engine.swept.isEmpty())
        model.answerSender(ThreadKey("i1", "h1"), accept = true)
        assertEquals(listOf("i1"), engine.swept)
    }

    @Test fun aRefusedBlockOrDeleteFromTheMenuLeavesItWaiting() = runTest {
        val engine = engine(from("nora", "n1"))
        val model = started(engine, this)
        val key = ThreadKey("i1", "n1")
        engine.base.fail("blockSender", NimbraException.Failed("No."))
        model.blockSender(key)
        assertEquals(listOf("n1"), model.waits)
        engine.base.fail("delete", NimbraException.Failed("No."))
        assertEquals(DeleteOutcome.Failed, model.deleteForever(key))
        assertEquals(listOf("n1"), model.waits)
    }

    @Test fun aRefusedBlockBringsThemBackAndSaysWhy() = runTest {
        val engine = engine(from("nora", "n1"), from("hotel", "h1", seconds = 1_700_000_000))
        val model = started(engine, this)
        engine.fail("blockWaitingSender", NimbraException.Failed("The server said no."))
        model.answerSender(ThreadKey("i1", "n1"), accept = false)
        assertEquals(listOf("n1", "h1"), model.waits)
        assertNull(model.state.value.toast)
        assertTrue(model.state.value.alert != null)
    }

    @Test fun offlineABlockSaysItNeedsAConnection() = runTest {
        val engine = engine(from("nora", "n1"))
        val model = started(engine, this)
        engine.fail("blockWaitingSender", NimbraException.Offline())
        model.answerSender(ThreadKey("i1", "n1"), accept = false)
        assertEquals(listOf("n1"), model.waits)
        assertEquals(Toast.What.BlockNeedsConnection, model.state.value.toast?.what)
        assertFalse(model.state.value.toast?.hasUndo == true)
        assertNull(model.state.value.alert)
    }

    @Test fun anAnswerIsGivenOnce() = runTest {
        val engine = engine(from("nora", "n1"))
        val model = started(engine, this)
        assertTrue(model.answerSender(ThreadKey("i1", "n1"), accept = true))
        assertFalse(model.answerSender(ThreadKey("i1", "n1"), accept = false))
        assertEquals(1, engine.calls.size)
    }

    @Test fun twoQuickAnswersDoNotMix() = runTest {
        val engine = engine(from("nora", "n1"), from("hotel", "h1"))
        val model = started(engine, this)
        // The second goes out while the first is on its way.
        engine.onAnswer = { model.answerSender(ThreadKey("i1", "h1"), accept = false) }
        model.answerSender(ThreadKey("i1", "n1"), accept = true)
        assertEquals(setOf("letSenderIn i1 nora@example.com", "blockWaitingSender i1 hotel@example.com"), engine.calls.toSet())
        assertTrue(model.waits.isEmpty())
        assertEquals(setOf("n1", "a"), model.inboxIds?.toSet())
    }

    @Test fun aSecondTapDoesNotAnswerForTheNextPerson() = runTest {
        val model = started(engine(), this)
        var now = 1_000L
        model.now = { now }
        assertTrue(model.takesAnswerTap())
        now += 300
        assertFalse(model.takesAnswerTap())
        // Ignored, it does not hold the buttons longer.
        now += 150
        assertTrue(model.takesAnswerTap())
    }

    @Test fun answersInARowShareANoticeWhoseUndoTakesAllBack() = runTest {
        val engine = engine(from("nora", "n1"), from("hotel", "h1"))
        val model = started(engine, this)
        model.answerSender(ThreadKey("i1", "n1"), accept = true)
        model.answerSender(ThreadKey("i1", "h1"), accept = false)
        assertEquals(Toast.What.SendersAnswered(2, anyAccepted = true), model.state.value.toast?.what)
        model.undoToast()
        assertEquals(setOf("n1", "h1"), model.waits.toSet())
        assertEquals(listOf("a"), model.inboxIds)
        assertNull(model.state.value.toast)
        // Taken back, they are not counted with the next.
        model.answerSender(ThreadKey("i1", "h1"), accept = false)
        assertEquals(Toast.What.SenderRefused("hotel"), model.state.value.toast?.what)
    }

    @Test fun anAnswerAfterTheNoticeIsGoneHasItsOwn() = runTest {
        val model = started(engine(from("nora", "n1"), from("hotel", "h1")), this)
        model.answerSender(ThreadKey("i1", "n1"), accept = true)
        model.dismissToast()
        model.answerSender(ThreadKey("i1", "h1"), accept = false)
        assertEquals(Toast.What.SenderRefused("hotel"), model.state.value.toast?.what)
    }

    @Test fun undoOfSeveralOfflineTakesBackWhatItCanAndOffersTheRestAgain() = runTest {
        val engine = engine(from("nora", "n1"), from("hotel", "h1"))
        val model = started(engine, this)
        model.answerSender(ThreadKey("i1", "h1"), accept = false)
        model.answerSender(ThreadKey("i1", "n1"), accept = true)
        // The block's Undo fails; the other goes through.
        engine.fail("undoSenderAnswer", NimbraException.Offline())
        model.undoToast()
        assertEquals(listOf("n1"), model.waits)
        assertEquals(Toast.What.UnblockNeedsConnection, model.state.value.toast?.what)
        model.undoToast()
        assertEquals(setOf("n1", "h1"), model.waits.toSet())
    }

    @Test fun whatWasReadBeforeAnAnswerDoesNotBringThemBack() = runTest {
        val engine = engine(from("nora", "n1"), from("hotel", "h1"))
        val model = started(engine, this)
        // Answered as a read, already made, comes back.
        engine.onRead = { model.answerSender(ThreadKey("i1", "n1"), accept = false) }
        model.loadWaiting()
        assertEquals(listOf("h1"), model.waits)
    }

    @Test fun whatWasReadForAnotherSpaceIsReadAgain() = runTest {
        val engine = engine(from("nora", "n1"))
        val model = started(engine, this)
        // Another Space is shown as the read comes back: its people, not the first one's.
        engine.onRead = {
            model.spaceGeneration++
            engine.waiting = listOf(from("hotel", "h1"))
        }
        model.loadWaiting()
        assertEquals(listOf("h1"), model.waits)
    }

    @Test fun aRefreshDoesNotDropWhoWasAcceptedMeanwhile() = runTest {
        val engine = engine(from("nora", "n1"))
        val model = started(engine, this)
        val answers = model.gatekeeperGeneration
        model.answerSender(ThreadKey("i1", "n1"), accept = true)
        // The page of a refresh begun before the answer lands without them.
        model._state.value = model.state.value.let { it.copy(listings = it.listings + (inbox to it.listings.getValue(inbox).copy(threads = listOf(row("a"))))) }
        model.inboxRefreshed(inbox, answers)
        assertEquals(setOf("n1", "a"), model.inboxIds?.toSet())
    }

    @Test fun openingTheListLooksAgainForWhoWaits() = runTest {
        val engine = engine(from("nora", "n1"))
        val model = started(engine, this)
        engine.found = listOf(from("hotel", "h1"))
        model.showGatekeeper("i1")
        assertEquals(listOf("checkScreener i1"), engine.calls)
        assertEquals(setOf("n1", "h1"), model.waits.toSet())
        // Offline, it stays as it was.
        engine.fail("checkScreener", NimbraException.Offline())
        assertEquals(0, model.checkWaiting("i1"))
        assertEquals(setOf("n1", "h1"), model.waits.toSet())
    }

    @Test fun aWaitingMailOpensAndLeavesOnDone() = runTest {
        val engine = engine(from("nora", "n1"))
        val model = started(engine, this)
        val key = ThreadKey("i1", "n1")
        assertEquals("nora", model.state.value.row(key)?.sender)
        // Opening it is no answer.
        model.markRead(key)
        assertEquals(listOf("n1"), model.waits)
        assertFalse(model.state.value.waitingRow(key)!!.unread)
        model.act(key, ThreadAction.DONE, removes = true)
        assertTrue(model.waits.isEmpty())
        assertTrue(engine.calls.isEmpty())
    }

    @Test fun movingAWaitingMailToALabelTakesItOutOfTheInbox() = runTest {
        val engine = engine(from("nora", "n1"), from("hotel", "h1"))
        val model = started(engine, this)
        val key = ThreadKey("i1", "n1")
        assertEquals(Mailbox.Inbox, model.state.value.source(key))
        model.move(key, MailLabel("L1", "Travel", 0))
        assertEquals(listOf("moveToLabel n1 L1 inbox"), engine.calls)
        assertEquals(listOf("h1"), model.waits)
        assertEquals(Toast.What.MovedToLabel("Travel"), model.state.value.toast?.what)
        // Read again, it does not come back.
        model.loadWaiting()
        assertEquals(listOf("h1"), model.waits)
    }

    @Test fun aRefusedMoveLeavesItWaitingAsItWas() = runTest {
        val engine = engine(from("nora", "n1"))
        val model = started(engine, this)
        val key = ThreadKey("i1", "n1")
        engine.fail("moveToLabel", NimbraException.Failed("No."))
        model.move(key, MailLabel("L1", "Travel", 0))
        assertEquals(listOf("n1"), model.waits)
        assertFalse("L1" in model.state.value.waitingRow(key)!!.labels)
        assertNull(model.state.value.toast)
    }

    @Test fun aSnoozedMailLeavesAndARefusedSnoozeBringsItBack() = runTest {
        val engine = engine(from("nora", "n1"))
        val model = started(engine, this)
        val key = ThreadKey("i1", "n1")
        engine.base.fail("snooze", NimbraException.Failed("No."))
        assertNull(model.snooze(key, 1_900_000_000_000))
        assertEquals(listOf("n1"), model.waits)
        assertNull(model.state.value.toast)

        model.snooze(key, 1_900_000_000_000)
        assertTrue(model.waits.isEmpty())
    }

    @Test fun aSwitchTurnsAnAccountOnAndOff() = runTest {
        val engine = engine()
        val model = started(engine, this)
        model.showGatekeeperSettings()
        assertEquals(mapOf("i1" to false), model.state.value.gatekeeperOn)
        model.setGatekeeper(true, "i1")
        assertEquals(true, engine.on["i1"])
        engine.waiting = listOf(from("nora", "n1"))
        model.loadWaiting()
        // Off: what waited is in the inbox again.
        model.setGatekeeper(false, "i1")
        assertEquals(listOf("setScreener i1 true", "setScreener i1 false"), engine.calls)
        assertTrue(model.waits.isEmpty())
        assertEquals(setOf("n1", "a"), model.inboxIds?.toSet())
    }

    @Test fun aSwitchThatCouldNotBeKeptGoesBack() = runTest {
        val engine = engine()
        val model = started(engine, this)
        model.showGatekeeperSettings()
        engine.fail("setScreener", NimbraException.Failed("The disk is full."))
        model.setGatekeeper(true, "i1")
        assertEquals(mapOf("i1" to false), model.state.value.gatekeeperOn)
        assertEquals(MailError.Worded(R.string.gatekeeper_not_saved), model.state.value.alert)
    }

    @Test fun onATabletItsListIsOneOfTheChoices() = runTest {
        val model = started(engine(from("nora", "n1"), from("hotel", "h1", seconds = 1_700_000_000)), this)
        val choice = ListChoice.Gatekeeper("i1")
        assertEquals(listOf("n1", "h1").map { ThreadKey("i1", it) }, model.state.value.threadKeys(choice))
        assertFalse(model.state.value.isInboxZero(choice))
    }

    @Test fun theSampleMovesAWaitingMailToALabel() {
        val engine = SampleEngine()
        val work = SampleData.work.id
        val travel = SampleData.labelId("Travel")
        engine.moveToLabel(work, "waiting-talk", travel, Mailbox.Inbox)
        assertTrue(engine.screenerWaiting(null).none { it.id == "waiting-talk" })
        assertTrue(engine.cachedThreads(work, Mailbox.Inbox).none { it.id == "waiting-talk" })
        assertTrue(engine.cachedThreads(work, Mailbox.Label(travel)).any { it.id == "waiting-talk" })
    }

    @Test fun theSampleHoldsFourPeople() {
        val engine = SampleEngine()
        val work = SampleData.work.id
        val inbox = engine.cachedAllInboxes().map { it.id }
        assertEquals(listOf("Nora Weiss", "Hotel Aurora", "Studio Delta", "BestPrice Leads"), engine.screenerWaiting(null).map { it.sender })
        assertTrue(inbox.none { it.startsWith("waiting") })

        engine.letSenderIn(work, "nora.weiss@example.com")
        assertTrue(engine.cachedThreads(work, Mailbox.Inbox).any { it.id == "waiting-talk" })
        engine.undoSenderAnswer(work, "nora.weiss@example.com")
        assertEquals(inbox, engine.cachedAllInboxes().map { it.id })

        engine.blockWaitingSender(work, "sales@leads.example.com")
        assertTrue("sales@leads.example.com" in engine.blockedSenders(work))
        assertEquals(inbox, engine.cachedAllInboxes().map { it.id })
        assertEquals(3, engine.screenerWaiting(null).size)

        engine.setScreener(work, false)
        assertEquals(listOf("Studio Delta"), engine.screenerWaiting(null).map { it.sender })
        assertTrue(engine.cachedThreads(work, Mailbox.Inbox).any { it.id == "waiting-booking" })
    }
}
