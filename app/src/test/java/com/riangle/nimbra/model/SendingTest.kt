package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.CatchUpResult
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.OutgoingMessage
import com.riangle.nimbra.core.SendOutcome
import com.riangle.nimbra.core.SendStage
import com.riangle.nimbra.core.UnsentReport
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sending: the undo time on the test's clock, what `deliver` says, waiting for the connection
 * and catching up, Send later (iOS: SendingTests). No network.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SendingTest {
    private val functions = FakeFunctions()

    @Test fun aSentMessageIsHeldForTheUndoTimeThenDelivered() = runTest {
        val (model, engine) = started()
        val composer = writing(model)
        model.work.launch { model.send(composer) }

        val state = model.state.value
        assertEquals(1, state.outbox.size)
        assertNull(state.composer)
        assertEquals(Toast.What.Sending, state.toast?.what)
        assertEquals(state.outbox[0].id, state.toast?.undoSend)
        val send = engine.sends.single()

        advanceTimeBy(9_000)
        assertEquals(0, send.deliveries)

        advanceTimeBy(1_001)
        assertEquals(1, send.deliveries)
        assertTrue(model.state.value.outbox.isEmpty())
        assertEquals(Toast.What.MessageSent(), model.state.value.toast?.what)
    }

    @Test fun undoBringsTheMessageBackAndNothingIsSent() = runTest {
        val (model, engine) = started()
        val composer = writing(model)
        model.work.launch { model.send(composer) }
        val send = engine.sends.single()

        advanceTimeBy(5_000)
        assertTrue(model.undoSend(model.state.value.outbox[0].id))
        assertSame(composer, model.state.value.composer)
        assertFalse(composer.isSending)
        assertTrue(model.state.value.outbox.isEmpty())
        assertNull(model.state.value.toast)

        advanceTimeBy(10_000)
        assertEquals(0, send.deliveries)
        assertEquals(SendStage.OVER, send.stage())
    }

    @Test fun undoFromTheToastTakesItBack() = runTest {
        val (model, engine) = started()
        val composer = writing(model)
        model.work.launch { model.send(composer) }
        model.undoToast()
        assertSame(composer, model.state.value.composer)
        advanceTimeBy(20_000)
        assertEquals(0, engine.sends.single().deliveries)
    }

    @Test fun undoIsTooLateOnceItIsDelivered() = runTest {
        val (model) = started()
        model.work.launch { model.send(writing(model)) }
        val id = model.state.value.outbox[0].id
        advanceTimeBy(10_001)
        assertFalse(model.undoSend(id))
    }

    @Test fun noUndoTimeSendsAtOnce() = runTest {
        val (model, engine) = started(undo = 0u)
        model.send(writing(model))
        assertEquals(1, engine.sends.single().deliveries)
        assertEquals(Toast.What.MessageSent(), model.state.value.toast?.what)
    }

    @Test fun whatTheEngineRefusesStaysInTheComposer() = runTest {
        val (model, engine) = started()
        val composer = Composer(Composer.Kind.New, "g1", functions)
        model.present(composer)
        model.send(composer)
        assertSame(composer, model.state.value.composer)
        assertEquals(Words.Verbatim("Add someone to send it to."), composer.notice)
        assertFalse(composer.isSending)
        assertTrue(engine.sends.isEmpty())
    }

    @Test fun offlineItWaitsAndGoesWithTheCatchUp() = runTest {
        val (model, engine) = started(undo = 0u)
        engine.outcomes += SendOutcome.WaitingForConnection
        model.send(writing(model))
        assertTrue(engine.base.calls.contains("wait Lunch"))
        assertTrue(model.state.value.isOffline)
        assertEquals(1, model.state.value.waitingMessages["g1"])
        assertEquals(1, model.state.value.waitingCount)
        assertEquals(Toast.What.WaitingForConnection(kept = true), model.state.value.toast?.what)

        engine.catchUp = CatchUpResult(0u, 1u, emptyList(), true)
        model.catchUpOutbox()
        assertTrue(engine.base.calls.contains("catchUp g1"))
        assertEquals(0, model.state.value.waitingMessages["g1"])
        assertFalse(model.state.value.isOffline)
        assertEquals(Toast.What.BackOnline(engine.catchUp), model.state.value.toast?.what)
    }

    @Test fun aMessageThatMayHaveGoneIsNeverSentAgainByItself() = runTest {
        val (model, engine) = started(undo = 0u)
        engine.outcomes += SendOutcome.MaybeSent(inDrafts = true)
        model.send(writing(model))
        assertEquals(Toast.What.MaybeSent("Lunch", inDrafts = true), model.state.value.toast?.what)
        assertNull(model.state.value.composer)
    }

    @Test fun aRefusedMessageComesBackToBeFixed() = runTest {
        val (model, engine) = started(undo = 0u)
        engine.outcomes += SendOutcome.Refused("Mailbox full.")
        val composer = writing(model)
        model.send(composer)
        assertSame(composer, model.state.value.composer)
        assertEquals(Words.Resource(R.string.not_sent_because, listOf("Mailbox full.")), composer.notice)
        assertFalse(composer.isSending)
    }

    @Test fun aSignedOutAccountKeepsItForLater() = runTest {
        val (model, engine) = started(undo = 0u)
        engine.outcomes += SendOutcome.SignedOut
        model.send(writing(model))
        assertTrue("g1" in model.state.value.signedOut)
        assertEquals(Toast.What.SignedOutNotSent("Lunch"), model.state.value.toast?.what)
    }

    @Test fun whatAnEarlierRunLeftIsPickedUpOnce() = runTest {
        val (model, engine) = started()
        val left = SampleSend("g1", message("Left"), 0) { SendOutcome.Sent }
        engine.unsent = UnsentReport(listOf(left), emptyList())
        model.catchUpOutbox()
        model.catchUpOutbox()
        assertEquals(1, left.deliveries)
        assertEquals(1, engine.base.calls.count { it == "unsent g1" })
        assertEquals(Toast.What.SentWaiting("Left"), model.state.value.toast?.what)
    }

    @Test fun sendLaterKeepsTheDraftForItsTime() = runTest {
        val (model, engine) = started()
        val composer = writing(model)
        val at = testScheduler.currentTime + 3_600_000
        assertTrue(model.scheduleSend(composer, at))
        assertTrue(engine.base.calls.contains("schedule $at"))
        assertNull(model.state.value.composer)
        assertEquals(listOf("Lunch"), model.state.value.scheduledSends["g1"]?.map { it.subject })
        assertEquals(Toast.What.Scheduled(at), model.state.value.toast?.what)

        model.cancelScheduled(model.state.value.scheduledSends["g1"]!![0], "g1")
        assertTrue(model.state.value.scheduledSends["g1"]!!.isEmpty())
        assertNull(model.outboxDeadline())
    }

    @Test fun theOutboxDeadlineIsTheSoonestRetry() = runTest {
        val (model, engine) = started()
        engine.waiting["g1"] = 1
        assertEquals(testScheduler.currentTime + 15_000, model.outboxDeadline())
    }

    @Test fun aSentReplyMarksItsConversationDoneWhenChosen() = runTest {
        for (chosen in listOf(true, false)) {
            val base = FakeEngine(listOf(imap))
            base.prefs = standardPreferences.copy(undoSendSeconds = 0u, doneAfterAnswer = chosen)
            base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("a"), row("b"))
            val engine = ComposeEngine(base) { testScheduler.currentTime }
            val model = model(engine, this, functions)
            model.now = { testScheduler.currentTime }
            model.start()
            val composer = Composer(Composer.Kind.Reply, "i1", functions)
            composer.answers = ThreadKey("i1", "a")
            composer.to = listOf("ana@example.com")
            composer.text = "Thanks!"
            model.present(composer)
            model.send(composer)
            assertEquals(Toast.What.MessageSent(), model.state.value.toast?.what)
            assertEquals(chosen, base.calls.contains("apply a DONE"))
            assertEquals(if (chosen) listOf("b") else listOf("a", "b"), model.state.value.inboxListing!!.threads.map { it.id })
        }
    }

    @Test fun anUndoneReplyLeavesItsConversationInTheInbox() = runTest {
        val (model, engine) = started()
        engine.base.prefs = engine.base.prefs.copy(doneAfterAnswer = true)
        val composer = writing(model)
        composer.answers = ThreadKey("g1", "a")
        model.work.launch { model.send(composer) }
        assertTrue(model.undoSend(model.state.value.outbox[0].id))
        advanceTimeBy(10_001)
        assertFalse(engine.base.calls.any { it.startsWith("apply") })
    }

    // The outbox and the background work (iOS: AppModel+Background)

    @Test fun aBackgroundRefreshCatchesTheOutboxUpWithoutStartingTheApp() = runTest {
        val base = FakeEngine(listOf(gmail))
        val engine = ComposeEngine(base) { testScheduler.currentTime }
        engine.waiting["g1"] = 1
        engine.catchUp = CatchUpResult(0u, 1u, emptyList(), true)
        val model = model(engine, this, functions)
        model.runBackgroundRefresh(5.seconds)
        assertTrue(base.calls.contains("unsent g1"))
        assertTrue(base.calls.contains("sendDue g1"))
        assertTrue(base.calls.contains("catchUp g1"))
        assertEquals(0, model.state.value.waitingMessages["g1"])
    }

    @Test fun whatTheOutboxSaysAwayIsShownOnComingBack() = runTest {
        val (model, engine) = started()
        engine.waiting["g1"] = 1
        engine.catchUp = CatchUpResult(0u, 1u, emptyList(), true)
        model.enteredBackground()
        model.catchUpOutbox()
        assertNull(model.state.value.toast)

        model.enteredForeground()
        assertEquals(Toast.What.BackOnline(engine.catchUp), model.state.value.toast?.what)
    }

    @Test fun comingToTheFrontCatchesTheOutboxUp() = runTest {
        val (model, engine) = started()
        engine.waiting["g1"] = 1
        val staying = model.work.launch { model.stayOnTime() }
        assertTrue(engine.base.calls.contains("catchUp g1"))
        staying.cancel()
    }

    private fun TestScope.started(undo: UInt = 10u): Pair<AppModel, ComposeEngine> {
        val base = FakeEngine(listOf(gmail))
        base.prefs = standardPreferences.copy(undoSendSeconds = undo)
        val engine = ComposeEngine(base) { testScheduler.currentTime }
        val model = model(engine, this, functions)
        model.now = { testScheduler.currentTime }
        model.start()
        return model to engine
    }

    private fun writing(model: AppModel): Composer {
        val composer = Composer(Composer.Kind.New, "g1", functions)
        composer.to = listOf("ana@example.com")
        composer.subject = "Lunch"
        composer.text = "Friday?"
        model.present(composer)
        return composer
    }

    private fun message(subject: String) = OutgoingMessage("a@b.co", "", "", subject, "", null, emptyList(), emptyList(), null)
}
