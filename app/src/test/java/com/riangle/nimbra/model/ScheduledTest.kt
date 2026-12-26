package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.DraftMessage
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MessageProtection
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.ReplyRef
import com.riangle.nimbra.core.ScheduledReport
import com.riangle.nimbra.core.ScheduledOutcome
import com.riangle.nimbra.core.ScheduledSend
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.gmail2
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Scheduled list: whatever is done to a message, it goes once, or stays scheduled or in Drafts. */
@OptIn(ExperimentalCoroutinesApi::class)
class ScheduledTest {
    private val now = 1_800_000_000_000
    private val later = now + 86_400_000
    /** How much later than [now] it is. */
    private var passed = 0L
    private val protection = MessageProtection(sign = true, encrypt = false, scheme = SecurityScheme.OPEN_PGP)
    private val draft = DraftMessage(
        "d1", "t1", "ana@example.com", "", "", "Lunch", "Friday?", "> When?", "<div>Friday?</div>",
        listOf(AttachmentInfo("m1", "p1", "a.pdf", "application/pdf", 9u)), ReplyRef("t0", "<m0@example.com>", emptyList()),
        Person("Sales", "sales@example.com"), protection,
    )

    private suspend fun TestScope.scheduled(atMs: Long = now + 60_000): Pair<AppModel, ComposeEngine> {
        val engine = ComposeEngine(FakeEngine(listOf(gmail))) { now + passed }
        engine.scheduled += ScheduledSend("d1", atMs, "Lunch")
        engine.draft = draft
        engine.sendsDue = true
        return run(engine) to engine
    }

    /** Nimbra started over [engine]; again, as after the system ended it. */
    private suspend fun TestScope.run(engine: ComposeEngine): AppModel {
        val model = AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, sleep = {}, functions = FakeFunctions()) },
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
            upkeep = Upkeep(now = { now + passed }),
        )
        model.start()
        model.loadScheduled("g1")
        return model
    }

    private val AppModel.first: ScheduledSend get() = state.value.scheduled().first().send

    @Test fun everyAccountsAreListedSoonestFirst() = runTest {
        val model = AreaEngine.model(FakeEngine(listOf(gmail, gmail2)), this)
        val sends = mapOf(
            "g1" to listOf(ScheduledSend("a", 10, ""), ScheduledSend("c", 30, "")),
            "g2" to listOf(ScheduledSend("b", 20, "")),
            "elsewhere" to listOf(ScheduledSend("d", 1, "")),
        )
        model._state.update { it.copy(scheduledSends = sends) }
        assertEquals(listOf("g1" to "a", "g2" to "b", "g1" to "c"), model.state.value.scheduled().map { it.accountId to it.send.draftId })
        assertEquals(listOf("b"), model.state.value.scheduled("g2").map { it.send.draftId })
    }

    @Test fun aNewTimeSavesTheDraftAsItIsAndListsItOnce() = runTest {
        for (moves in listOf(false, true)) {
            val (model, engine) = scheduled()
            engine.movesDrafts = moves
            assertEquals(ScheduledChange.Made, model.changeScheduled(model.first, "g1", later))
            assertEquals(listOf(later), engine.scheduled.map { it.atMs })
            assertEquals(engine.scheduled, model.state.value.scheduledSends["g1"])
            val kept = engine.queued.single().second
            assertEquals("Friday?\n\n> When?" to draft.html, kept.body to kept.html)
            assertEquals(listOf(draft.attachments, draft.reply, draft.from, protection), listOf(kept.kept, kept.reply, kept.from, kept.protection))
            assertTrue(engine.sentDue.isEmpty())
        }
    }

    @Test fun aNewTimeThatFailsLeavesTheOldOne() = runTest {
        for (failing in listOf("draft", "scheduleSend", "cancelScheduled")) {
            val (model, engine) = scheduled()
            engine.movesDrafts = true
            engine.fail(failing, NimbraException.Failed("No."))
            assertEquals(ScheduledChange.Failed, model.changeScheduled(model.first, "g1", later))
            assertEquals(failing, listOf(ScheduledSend("d1", now + 60_000, "Lunch")), engine.scheduled)
        }
        val (model, engine) = scheduled()
        assertEquals("a time gone by", ScheduledChange.Failed, model.changeScheduled(model.first, "g1", now))
        assertTrue(engine.queued.isEmpty())
    }

    @Test fun sendNowSendsItOnce() = runTest {
        for (moves in listOf(false, true)) {
            val (model, engine) = scheduled()
            engine.movesDrafts = moves
            val send = model.first
            assertEquals(ScheduledChange.Made, model.sendScheduledNow(send, "g1"))
            assertEquals("tapped twice", ScheduledChange.Gone, model.sendScheduledNow(send, "g1"))
            assertEquals(1, engine.sentDue.size)
            assertTrue(model.state.value.scheduled().isEmpty())
        }
    }

    @Test fun sendNowThatCannotGoYetStaysOnTheList() = runTest {
        val (model, engine) = scheduled()
        engine.sendsDue = false
        assertEquals(ScheduledChange.Waiting, model.sendScheduledNow(model.first, "g1"))
        assertEquals(listOf(now), engine.scheduled.map { it.atMs })
    }

    @Test fun aMessageAnEarlierRunWasSendingIsSettledByTheEngineBeforeItIsChanged() = runTest {
        // Past its time as Nimbra starts: it may have gone as the last run was closed.
        val (model, engine) = scheduled(atMs = now - 1)
        engine.base.calls.clear()
        assertEquals(ScheduledChange.Gone, model.changeScheduled(model.first, "g1", later))
        assertEquals(listOf("d1"), engine.sentDue)
        assertTrue(engine.queued.isEmpty())
        // Not to be asked: nothing is changed.
        val (offline, unasked) = scheduled(atMs = now - 1)
        unasked.fail("sendDue", NimbraException.Offline())
        assertEquals(ScheduledChange.Failed, offline.changeScheduled(offline.first, "g1", later))
        assertTrue(unasked.queued.isEmpty())
        assertEquals(1, unasked.scheduled.size)
    }

    @Test fun aChangeWhileItIsBeingSentIsRefused() = runTest {
        val (model, engine) = scheduled()
        val send = model.first
        engine.scheduled[0] = send.copy(atMs = now)
        var change: kotlinx.coroutines.Deferred<ScheduledChange>? = null
        engine.whileSendingDue = {
            Thread { change = model.work.async { model.cancelScheduled(send, "g1") } }.apply { start() }.join(10_000)
        }
        model.catchUpOutbox()
        advanceUntilIdle()
        assertEquals(ScheduledChange.Sending, change!!.await())
        assertEquals(listOf("d1"), engine.sentDue)
        assertTrue(engine.base.calls.none { it.startsWith("cancelScheduled") })
        assertTrue(model.state.value.sendingScheduled.isEmpty())
    }

    // Opened from Drafts, and sent or scheduled from Compose

    private fun AppModel.opened(): Composer = Composer.draft(draft, "g1", functions).also { it.protection = null; present(it) }

    @Test fun sentFromComposeItIsOffTheListFirst() = runTest {
        val (model, engine) = scheduled()
        engine.base.calls.clear()
        model.send(model.opened())
        assertTrue(engine.scheduled.isEmpty())
        val order = engine.base.calls.filter { it.startsWith("cancelScheduled") || it.startsWith("queueSend") }
        assertEquals(listOf("cancelScheduled d1", "queueSend g1 d1"), order)
    }

    @Test fun scheduledAgainFromComposeItIsListedOnce() = runTest {
        for (moves in listOf(false, true)) {
            val (model, engine) = scheduled()
            engine.movesDrafts = moves
            assertTrue(model.scheduleSend(model.opened(), later))
            assertEquals(listOf(later), engine.scheduled.map { it.atMs })
        }
    }

    @Test fun oneSentAtItsTimeWhileOpenIsNotSentAgain() = runTest {
        val (model, engine) = scheduled()
        val composer = model.opened()
        engine.scheduled.clear()
        model.send(composer)
        assertTrue(engine.queued.isEmpty())
        assertEquals(composer, model.state.value.composer)
        assertEquals(Words.Resource(R.string.draft_sent_elsewhere), composer.notice)
        assertNull(composer.draftId)
    }

    // Opened from Scheduled

    private suspend fun TestScope.open(model: AppModel): Composer {
        model.openScheduledDraft("g1", "d1")
        advanceUntilIdle()
        return model.state.value.composer!!.also { it.protection = null }
    }

    private suspend fun AppModel.edit(composer: Composer, text: String = "Saturday?") {
        composer.written = "<div>$text</div>"
        composer.text = text
        composer.changed()
        saveDraft(composer)
    }

    @Test fun openedItSaysWhenItGoesAndItsEditsKeepThatTime() = runTest {
        for (moves in listOf(false, true)) {
            val (model, engine) = scheduled()
            engine.movesDrafts = moves
            val composer = open(model)
            assertEquals(Words.At(R.string.scheduled_draft_opened, now + 60_000), composer.notice)
            model.edit(composer)
            model.edit(composer, "Sunday?")
            assertEquals(listOf(ScheduledSend(composer.draftId!!, now + 60_000, "Lunch")), engine.scheduled)
            assertEquals(engine.scheduled, model.state.value.scheduledSends["g1"])
            assertTrue(engine.savedDrafts.isEmpty())
            assertEquals("Sunday?", engine.queued.last().second.body.substringBefore("\n"))
        }
    }

    @Test fun itDoesNotGoWhileItIsBeingWrittenAndGoesOnceClosed() = runTest {
        val (model, engine) = scheduled(atMs = now)
        engine.sendsDue = true
        // Nothing of it was sent as Nimbra started: put back for the test.
        engine.scheduled.clear()
        engine.scheduled += ScheduledSend("d1", now, "Lunch")
        engine.sentDue.clear()
        model.loadScheduled("g1")
        val composer = open(model)
        model.catchUpOutbox()
        assertTrue(engine.sentDue.isEmpty())
        // Unsaved edits hold it in the background too.
        model.inBackground = true
        composer.changed()
        model.catchUpOutbox(inBackground = true)
        assertTrue(engine.sentDue.isEmpty())
        model.inBackground = false
        model.close(composer)
        advanceUntilIdle()
        model.catchUpOutbox()
        assertEquals(listOf("d1"), engine.sentDue)
    }

    @Test fun oneThatWentWhileItWasOpenIsNeverSentAgainByItself() = runTest {
        val (model, engine) = scheduled()
        val composer = open(model)
        engine.scheduled.clear()
        model.edit(composer)
        assertEquals("saveDraft g1 new", engine.base.calls.last { it.startsWith("saveDraft") })
        assertTrue(engine.scheduled.isEmpty() && engine.queued.isEmpty())
        assertEquals(Words.Resource(R.string.draft_sent_elsewhere), composer.notice)
        assertNull(composer.scheduledAt)
    }

    // Someone taken out

    /** The system ends Nimbra now, and its time comes. What went. */
    private suspend fun TestScope.killed(engine: ComposeEngine): List<String> {
        passed = 120_000
        run(engine).catchUpOutbox()
        return engine.sentDue
    }

    @Test fun withNoOneLeftItIsOffAtOnceAndNeverGoesAsItWas() = runTest {
        for (moves in listOf(false, true)) {
            passed = 0
            val (model, engine) = scheduled()
            engine.movesSchedule = moves
            // Typing pauses are never over here: this one does not wait for any.
            model.composeSleep = { awaitCancellation() }
            val composer = open(model)
            composer.to = emptyList()
            model.composerChanged(composer)
            assertTrue(engine.scheduled.isEmpty() && model.state.value.scheduled().isEmpty())
            // Saved without them, its time remembered.
            assertEquals(listOf(""), engine.savedDrafts.map { it.to })
            assertEquals(now + 60_000, composer.scheduledAt)
            assertEquals(Words.Resource(R.string.not_scheduled_as_it_is), composer.notice)
            assertTrue(engine.base.calls.indexOf("cancelScheduled d1") < engine.base.calls.indexOf("saveDraft g1 d1"))
            assertTrue(killed(engine).isEmpty())
        }
    }

    @Test fun oneOfTwoTakenOutIsNeverSentTo() = runTest {
        for (moves in listOf(false, true)) {
            passed = 0
            val (model, engine) = scheduled()
            engine.movesDrafts = moves
            engine.draft = draft.copy(cc = "ben@example.com")
            model.composeSleep = { awaitCancellation() }
            val composer = open(model)
            composer.cc = emptyList()
            var listedWhileSaving = -1
            engine.whileScheduling = { listedWhileSaving = engine.scheduled.size }
            model.composerChanged(composer)
            // Off while it was saved, so an end there leaves nothing to go; then back at its time.
            assertEquals(0, listedWhileSaving)
            assertEquals(listOf(now + 60_000), engine.scheduled.map { it.atMs })
            assertEquals(composer.draftId, engine.scheduled.single().draftId)
            assertEquals("ana@example.com" to "", engine.queued.last().second.let { it.to to it.cc })
            assertTrue(composer.isScheduled)
        }
    }

    @Test fun oneTakenOutAsTheServerCannotBeReachedLeavesItOff() = runTest {
        val (model, engine) = scheduled()
        engine.draft = draft.copy(cc = "ben@example.com")
        model.composeSleep = { awaitCancellation() }
        val composer = open(model)
        composer.cc = emptyList()
        engine.savesFail = NimbraException.Offline()
        model.composerChanged(composer)
        assertTrue(engine.scheduled.isEmpty() && composer.isDirty)
        assertTrue(killed(engine).isEmpty())
    }

    @Test fun oneTakenOutWhileItIsSavedIsOffOnceThatSaveIsDone() = runTest {
        val (model, engine) = scheduled()
        engine.draft = draft.copy(cc = "ben@example.com")
        val composer = open(model)
        composer.changed()
        // The version being saved still has Ben.
        engine.whileScheduling = { composer.cc = emptyList() }
        model.saveDraft(composer)
        assertTrue(engine.scheduled.isEmpty())
        assertTrue(composer.isOffSchedule)
        model.composerChanged(composer)
        assertEquals(1, engine.scheduled.size)
        assertEquals("", engine.queued.last().second.cc)
    }

    @Test fun movedToBccCountsAsTakenOutAndAddedDoesNot() = runTest {
        val (model, _) = scheduled()
        val composer = open(model)
        composer.cc = listOf("ben@example.com")
        assertTrue(!composer.hasLostRecipient)
        composer.to = emptyList()
        composer.bcc = listOf("ana@example.com")
        assertTrue(composer.hasLostRecipient)
    }

    @Test fun putBackBeforeItsTimeItGoesThen() = runTest {
        val (model, engine) = scheduled()
        model.composeSleep = { awaitCancellation() }
        val composer = open(model)
        composer.to = emptyList()
        model.composerChanged(composer)
        assertTrue(engine.scheduled.isEmpty())
        composer.to = listOf("ben@example.com")
        model.composerChanged(composer)
        assertEquals(listOf(ScheduledSend(composer.draftId!!, now + 60_000, "Lunch")), engine.scheduled)
        assertEquals("ben@example.com", engine.queued.last().second.to)
        assertEquals(Words.At(R.string.scheduled_draft_opened, now + 60_000), composer.notice)
        assertEquals(1, killed(engine).size)
    }

    @Test fun putBackAfterItsTimeItDoesNotGoByItself() = runTest {
        val (model, engine) = scheduled()
        model.composeSleep = { awaitCancellation() }
        val composer = open(model)
        composer.to = emptyList()
        model.composerChanged(composer)
        passed = 60_000
        composer.to = listOf("ben@example.com")
        model.composerChanged(composer)
        assertTrue(engine.scheduled.isEmpty() && engine.queued.isEmpty())
        assertEquals("ben@example.com", engine.savedDrafts.last().to)
        assertNull(composer.scheduledAt)
        assertEquals(Words.Resource(R.string.no_longer_scheduled), composer.notice)
        assertTrue(killed(engine).isEmpty())
    }

    @Test fun whatCannotBeTakenOffIsSaidAndTriedAgain() = runTest {
        val (model, engine) = scheduled()
        model.composeSleep = { awaitCancellation() }
        val composer = open(model)
        composer.subject = "Dinner"
        // Refused for what it is, not for who it is to.
        engine.fail("scheduleSend", NimbraException.Invalid("Too large."))
        engine.fail("cancelScheduled", NimbraException.Failed("Not saved."))
        composer.changed()
        model.saveDraft(composer)
        assertEquals(Words.Resource(R.string.schedule_not_cancelled), composer.notice)
        assertTrue(composer.isDirty && engine.savedDrafts.isEmpty())
        engine.fail("scheduleSend", NimbraException.Invalid("Too large."))
        model.saveDraft(composer)
        assertTrue(engine.scheduled.isEmpty())
        assertEquals(listOf("Dinner"), engine.savedDrafts.map { it.subject })
    }

    @Test fun closedWithNoOneToSendItToItIsADraftAgainAndSaysSo() = runTest {
        for (moves in listOf(false, true)) {
            passed = 0
            val (model, engine) = scheduled()
            engine.movesSchedule = moves
            model.toastSleep = { awaitCancellation() }
            val composer = open(model)
            composer.to = emptyList()
            composer.changed()
            model.close(composer)
            advanceUntilIdle()
            assertTrue(engine.scheduled.isEmpty() && model.state.value.scheduled().isEmpty())
            assertEquals(1, engine.savedDrafts.size)
            assertEquals(Toast.What.NotScheduled("Lunch"), model.state.value.toast?.what)
        }
    }

    @Test fun emptiedAndClosedItIsOffToo() = runTest {
        val (model, engine) = scheduled()
        engine.draft = draft.copy(attachments = emptyList(), quoted = null)
        val composer = open(model)
        composer.to = emptyList()
        composer.subject = ""
        composer.text = ""
        composer.changed()
        assertTrue(!composer.hasContent)
        model.close(composer)
        advanceUntilIdle()
        assertTrue(engine.scheduled.isEmpty())
    }

    @Test fun sendLaterAgainWithoutSomeoneTakesTheOldOneOffFirst() = runTest {
        val (model, engine) = scheduled()
        engine.draft = draft.copy(cc = "ben@example.com")
        val composer = open(model)
        composer.cc = emptyList()
        var listedWhileSaving = -1
        engine.whileScheduling = { listedWhileSaving = engine.scheduled.size }
        assertTrue(model.scheduleSend(composer, later))
        assertEquals(0, listedWhileSaving)
        assertEquals(listOf(later), engine.scheduled.map { it.atMs })
    }

    @Test fun aSaveThatFailsLeavesTheScheduleAsItWas() = runTest {
        val (model, engine) = scheduled()
        engine.movesDrafts = true
        val composer = open(model)
        engine.fail("scheduleSend", NimbraException.Offline())
        model.edit(composer)
        assertEquals(listOf(ScheduledSend("d1", now + 60_000, "Lunch")), engine.scheduled)
        assertTrue(composer.isDirty && composer.isScheduled)
    }

    @Test fun aSendTheEngineRefusesGoesBackOnTheSchedule() = runTest {
        val (model, engine) = scheduled()
        val composer = open(model)
        engine.fail("queueSend", NimbraException.Invalid("Too large."))
        model.send(composer)
        advanceUntilIdle()
        assertEquals(composer, model.state.value.composer)
        assertEquals(listOf(now + 60_000), engine.scheduled.map { it.atMs })
    }

    @Test fun sentOrDiscardedItIsOffTheSchedule() = runTest {
        val (sending, one) = scheduled()
        sending.send(open(sending))
        advanceUntilIdle()
        assertTrue(one.scheduled.isEmpty() && sending.state.value.scheduled().isEmpty())
        val (discarding, two) = scheduled()
        discarding.discard(open(discarding))
        advanceUntilIdle()
        assertTrue(two.scheduled.isEmpty() && discarding.state.value.scheduled().isEmpty())
        assertEquals(listOf("cancelScheduled d1", "deleteDraft g1 d1"), two.base.calls.filter { "d1" in it }.takeLast(2))
    }

    @Test fun pressingSendAsASaveFindsItGoneSendsNothing() = runTest {
        val (model, engine) = scheduled()
        val composer = open(model)
        // The save is out as Send is pressed, and finds that it went at its time.
        composer.isSaving = true
        model.composeSleep = {
            composer.isSaving = false
            model.sentAtItsTime(composer)
        }
        model.send(composer)
        assertTrue(engine.queued.isEmpty())
        assertEquals(composer, model.state.value.composer)
        assertTrue(!composer.isSending)
    }

    private suspend fun TestScope.two(): Pair<AppModel, ComposeEngine> {
        val engine = ComposeEngine(FakeEngine(listOf(gmail, gmail2))) { now }
        engine.scheduled += ScheduledSend("d1", later, "Lunch")
        engine.draft = draft
        val model = AreaEngine.model(engine, this)
        model.loadScheduled("g1")
        return model to engine
    }

    @Test fun anotherFromTakesItOffAndSaysSo() = runTest {
        val (model, engine) = two()
        val composer = open(model)
        model.setFrom("g2", null, composer)
        assertEquals("g2", composer.from)
        assertNull(composer.scheduledAt)
        assertEquals(Words.Resource(R.string.no_longer_scheduled), composer.notice)
        model.saveDraft(composer)
        advanceUntilIdle()
        assertTrue(engine.base.calls.containsAll(listOf("cancelScheduled d1", "deleteDraft g1 d1")))
        assertTrue(engine.scheduled.isEmpty() && engine.queued.isEmpty())
    }

    @Test fun anotherFromWhileItIsSavedTakesItOffToo() = runTest {
        for (moves in listOf(false, true)) {
            val (model, engine) = two()
            engine.movesDrafts = moves
            val composer = open(model)
            // From is changed just as the save is out.
            engine.whileScheduling = { composer.from = "g2" }
            model.edit(composer)
            advanceUntilIdle()
            assertTrue(engine.scheduled.isEmpty())
            assertNull(composer.scheduledAt)
            assertTrue(!composer.isScheduled && !composer.isOffSchedule)
            assertTrue(engine.base.calls.any { it.startsWith("deleteDraft g1") })
            // Saved again from the account picked, as a draft like any other.
            assertEquals(1, engine.savedDrafts.size)
            assertTrue("saveDraft g2 new" in engine.base.calls)
        }
    }

    @Test fun sendNowOfOneWhoseDraftIsGoneIsNotSaidToBeSent() = runTest {
        val (model, engine) = scheduled()
        engine.dueReports += ScheduledReport("d1", "Lunch", ScheduledOutcome.Gone)
        assertEquals(ScheduledChange.Gone, model.sendScheduledNow(model.first, "g1"))
        assertEquals(Toast.What.ScheduledGone("Lunch"), model.state.value.toast?.what)
        assertTrue(model.state.value.scheduled().isEmpty())
    }

    @Test fun anotherFromIsNotTakenWhenItStaysOnTheList() = runTest {
        val (model, engine) = two()
        val composer = open(model)
        engine.fail("cancelScheduled", NimbraException.Failed("Not saved."))
        model.setFrom("g2", null, composer)
        assertEquals("g1", composer.from)
        assertEquals(later, composer.scheduledAt)
        assertEquals(1, engine.scheduled.size)
        assertTrue(model.state.value.alert != null)
    }

    @Test fun whatCannotBeTakenOffIsNotSentToo() = runTest {
        val (model, engine) = scheduled()
        val composer = open(model)
        engine.fail("cancelScheduled", NimbraException.Failed("Not saved."))
        model.send(composer)
        assertTrue(engine.queued.isEmpty() && model.state.value.outbox.isEmpty())
        assertEquals(1, engine.scheduled.size)
        assertEquals(composer, model.state.value.composer)
        assertEquals(Words.Verbatim("Not saved."), composer.notice)
        assertTrue(!composer.isSending)
    }

    @Test fun anOldTimeThatStaysTakesTheNewOneBack() = runTest {
        val (model, engine) = scheduled()
        engine.movesDrafts = true
        val composer = open(model)
        engine.fail("cancelScheduled", NimbraException.Failed("Not saved."))
        model.edit(composer)
        assertEquals(listOf(ScheduledSend("d1", now + 60_000, "Lunch")), engine.scheduled)
        assertTrue(composer.isDirty)
    }

    @Test fun oneClosedAndNotSavedYetOpensAsItWasWritten() = runTest {
        val (model, engine) = scheduled()
        engine.savesFail = NimbraException.Offline()
        val composer = open(model)
        // It came back once already: it is held now.
        composer.hasComeBack = true
        composer.text = "Saturday?"
        composer.changed()
        model.close(composer)
        advanceUntilIdle()
        assertEquals(listOf(composer), model.heldDrafts)
        val again = open(model)
        assertEquals(composer, again)
        assertEquals("Saturday?", again.text)
        assertTrue(model.heldDrafts.isEmpty())
    }

    @Test fun oneDueWithinTheMinuteWaitsForComposeInTheBackgroundToo() = runTest {
        val (model, engine) = scheduled(atMs = now + 30_000)
        open(model)
        engine.scheduled += ScheduledSend("other", now, "Due")
        engine.sentDue.clear()
        model.inBackground = true
        model.catchUpOutbox(inBackground = true)
        assertTrue(engine.sentDue.isEmpty())
        assertEquals(2, engine.scheduled.size)
    }

    @Test fun oneDueLaterHoldsNothingBack() = runTest {
        val (model, engine) = scheduled(atMs = later)
        open(model)
        engine.scheduled += ScheduledSend("other", now, "Due")
        engine.sentDue.clear()
        model.catchUpOutbox()
        assertEquals(listOf("other"), engine.sentDue)
    }

    @Test fun oneBeingDeletedDoesNotGoMeanwhile() = runTest {
        val (model, engine) = scheduled()
        val composer = open(model)
        composer.scheduledAt = now
        composer.isSaving = true
        val gate = CompletableDeferred<Unit>()
        model.composeSleep = { gate.await(); composer.isSaving = false }
        model.discard(composer)
        engine.sentDue.clear()
        model.catchUpOutbox()
        assertTrue(engine.sentDue.isEmpty())
        gate.complete(Unit)
        advanceUntilIdle()
        assertTrue(engine.scheduled.isEmpty() && engine.sentDue.isEmpty())
        assertTrue(model.closingComposers.isEmpty())
    }

    @Test fun openedFromDraftsItIsTheSame() = runTest {
        val (model, _) = scheduled()
        model.openDraft(ThreadKey("g1", "t1"))
        advanceUntilIdle()
        assertEquals(now + 60_000, model.state.value.composer?.scheduledAt)
    }

    @Test fun oneThatLeftTheListIsNotOpened() = runTest {
        val (model, engine) = scheduled()
        model.toastSleep = { awaitCancellation() }
        engine.scheduled.clear()
        model.openScheduledDraft("g1", "d1")
        advanceUntilIdle()
        assertNull(model.state.value.composer)
        assertEquals(Toast.What.NoLongerScheduled, model.state.value.toast?.what)
        assertTrue(model.state.value.scheduled().isEmpty())
    }

    // What the list says

    @Test fun everyChangeIsSaid() = runTest {
        val (model, engine) = scheduled()
        val send = model.first
        model.changeScheduled(send, "g1", later)
        assertEquals(Toast.What.Rescheduled(later), model.state.value.toast?.what)
        engine.sendsDue = false
        model.sendScheduledNow(send, "g1")
        assertEquals(Toast.What.StaysScheduled("Lunch"), model.state.value.toast?.what)
        model.cancelScheduled(send, "g1")
        assertEquals(Toast.What.ScheduleCancelled, model.state.value.toast?.what)
        model.cancelScheduled(send, "g1")
        assertEquals(Toast.What.NoLongerScheduled, model.state.value.toast?.what)
    }

    @Test fun aRowReadsItsDraftOnceAndForgetsItWithIt() = runTest {
        val (model, engine) = scheduled()
        val key = model.state.value.scheduled().single().key
        engine.fail("draft", NimbraException.Offline())
        model.readScheduled(null)
        assertTrue("its row stays", model.state.value.scheduledDrafts.isEmpty() && model.state.value.scheduled().size == 1)
        model.readScheduled(null)
        assertEquals("Lunch" to "Friday?", model.state.value.scheduledDrafts.getValue(key).let { it.subject to it.snippet })
        val asked = engine.base.calls.count { it.startsWith("draftByID") }
        model.readScheduled(null)
        assertEquals(asked, engine.base.calls.count { it.startsWith("draftByID") })
        model.cancelScheduled(model.first, "g1")
        assertTrue(model.state.value.scheduledDrafts.isEmpty())
    }

    @Test fun aRowNamesWhoItIsToAndHowItStarts() {
        val read = ScheduledDraft.of(draft.copy(to = "\"Kov\u00e1\u010d, Mira\" <mira@example.com>, ben@example.com", cc = "Ana <ana@example.com>", body = "Hi,\n\n  there " + "x".repeat(200)))
        assertEquals(
            listOf(Person("Kov\u00e1\u010d, Mira", "mira@example.com"), Person("", "ben@example.com"), Person("Ana", "ana@example.com")),
            read.people,
        )
        assertTrue(read.snippet.startsWith("Hi, there x"))
        assertEquals(141, read.snippet.length)
        assertTrue(ScheduledDraft.of(draft.copy(to = "")).people.isEmpty())
    }

    @Test fun mailboxesHasScheduledAfterSnoozedOnlyWhileSomethingWaits() = runTest {
        val (model, engine) = scheduled()
        val mailboxes = listOf(Mailbox.Starred, Mailbox.Snoozed, Mailbox.Reminders)
        assertEquals(2, model.state.value.scheduledPlace("g1", mailboxes))
        assertEquals(2, model.state.value.scheduledPlace(null, mailboxes))
        assertEquals(1, model.state.value.scheduledPlace("g1", listOf(Mailbox.Starred)))
        engine.scheduled.clear()
        model.loadScheduled("g1")
        assertNull(model.state.value.scheduledPlace("g1", mailboxes))
    }
}
