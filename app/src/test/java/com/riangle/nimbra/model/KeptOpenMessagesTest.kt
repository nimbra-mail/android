package com.riangle.nimbra.model

import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ScheduledSend
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The message being written, kept on this phone while Android may close Nimbra: as last written,
 * offered once by the next launch, and gone as soon as it is saved, sent or deleted
 * (iOS: KeptOpenMessagesTests).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KeptOpenMessagesTest {
    @get:Rule val temporary = TemporaryFolder()
    private val secrets = MemorySecrets()
    private val folder: File get() = File(temporary.root, "held-drafts")

    private fun store() = HeldDraftStore({ folder }, { secrets }, Dispatchers.Unconfined)
    private fun kept() = store().load().drafts

    private fun TestScope.app(isOffline: Boolean = false): Pair<AppModel, ComposeEngine> {
        val engine = ComposeEngine(FakeEngine(listOf(gmail))) { testScheduler.currentTime }
        if (isOffline) engine.savesFail = NimbraException.Offline()
        val model = AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, sleep = {}, functions = FakeFunctions()) },
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
            heldDraftStore = store(),
        )
        model.now = { testScheduler.currentTime }
        model.start()
        return model to engine
    }

    private fun writing(model: AppModel): Composer {
        val composer = Composer(Composer.Kind.New, "g1", model.functions)
        composer.to = listOf("ana@example.com")
        composer.subject = "Lunch"
        composer.defaultsOf = "g1"
        model.present(composer)
        write("Friday?", composer)
        return composer
    }

    private fun write(text: String, composer: Composer) {
        composer.written = if (text.isEmpty()) "" else "<div>$text</div>"
        composer.text = text
        composer.changed()
    }

    private fun empty(composer: Composer) {
        composer.to = emptyList()
        composer.subject = ""
        write("", composer)
    }

    /** What is on disk once Android closed Nimbra over a message being written offline. */
    private suspend fun TestScope.closedByAndroid() {
        val (model, _) = app(isOffline = true)
        writing(model)
        model.keepOpenMessages()
        assertEquals(1, kept().size)
    }

    // Leaving the front

    @Test fun leavingNimbraKeepsWhatIsBeingWritten() = runTest {
        val (model, _) = app(isOffline = true)
        val composer = writing(model)
        model.enteredBackground()
        assertEquals(listOf("Friday?"), kept().map { it.text })
        assertSame(composer, model.state.value.composer)
        // Written on and left again: one copy, the last.
        model.enteredForeground()
        write("Friday at one?", composer)
        model.enteredBackground()
        assertEquals(listOf("Friday at one?"), kept().map { it.text })
    }

    @Test fun whatComesAfterLeavingIsKeptToo() = runTest {
        val (model, _) = app(isOffline = true)
        val composer = writing(model)
        model.enteredBackground()
        composer.text = "Friday at two?"
        model.composerChanged(composer)
        assertEquals(listOf("Friday at two?"), kept().map { it.text })
    }

    @Test fun leavingNimbraSavesItToDraftsToo() = runTest {
        val (model, engine) = app()
        writing(model)
        model.enteredBackground()
        assertEquals(listOf("Lunch"), engine.savedDrafts.map { it.subject })
        assertTrue(kept().isEmpty())
    }

    @Test fun nothingWrittenOrEverythingSavedKeepsNothing() = runTest {
        val (model, _) = app()
        model.present(Composer(Composer.Kind.New, "g1", model.functions))
        model.keepOpenMessages()
        assertTrue(kept().isEmpty())
        val composer = writing(model)
        model.saveDraft(composer)
        model.keepOpenMessages()
        assertTrue(kept().isEmpty())
    }

    @Test fun oneClosedIsKeptAndNotOffered() = runTest {
        val (model, _) = app(isOffline = true)
        model.close(writing(model))
        model.enteredBackground()
        assertEquals(listOf(false), kept().map { it.wasOpen })
        val (again, _) = app(isOffline = true)
        again.catchUpOutbox()
        assertNull(again.state.value.toast)
        assertEquals(1, again.heldDrafts.size)
    }

    @Test fun closedAndOpenedAgainItIsOffered() = runTest {
        val (model, _) = app(isOffline = true)
        model.close(writing(model))
        model.undoToast()
        model.enteredBackground()
        assertEquals(listOf(true), kept().map { it.wasOpen })
    }

    @Test fun emptiedItIsNotKeptAnyMore() = runTest {
        for (closes in listOf(true, false)) {
            val (model, _) = app(isOffline = true)
            val composer = writing(model)
            model.keepOpenMessages()
            assertEquals(1, kept().size)
            empty(composer)
            if (closes) model.close(composer) else model.saveDraft(composer)
            assertTrue("closed: $closes", kept().isEmpty())
        }
    }

    // Refused saves

    @Test fun aRefusedSaveKeepsItAtMostEveryFiveSeconds() = runTest {
        val (model, engine) = app(isOffline = true)
        val composer = writing(model)
        model.saveDraft(composer)
        assertEquals(listOf("Friday?"), kept().map { it.text })
        write("Friday at one?", composer)
        model.saveDraft(composer)
        advanceTimeBy(1_000)
        assertEquals(listOf("Friday?"), kept().map { it.text })
        // Not forgotten: written once the five seconds are over.
        advanceTimeBy(4_001)
        assertEquals(listOf("Friday at one?"), kept().map { it.text })
        // Nothing is said, and it stays open.
        assertSame(composer, model.state.value.composer)
        assertNull(model.state.value.toast)
        // Back online, the next save leaves nothing here.
        engine.savesFail = null
        model.saveDraft(composer)
        assertTrue(kept().isEmpty())
    }

    @Test fun sentOrDeletedItIsGoneAndNotWrittenAgain() = runTest {
        for (isSent in listOf(true, false)) {
            val (model, _) = app(isOffline = true)
            val composer = writing(model)
            model.saveDraft(composer)
            assertEquals(1, kept().size)
            // One more writing is waiting for its time.
            write("Friday at one?", composer)
            model.saveDraft(composer)
            if (isSent) model.send(composer) else model.discard(composer)
            advanceTimeBy(30_000)
            model.enteredBackground()
            assertTrue("sent: $isSent", kept().isEmpty())
        }
    }

    @Test fun oneBeingDeletedIsNotWrittenDown() = runTest {
        val (model, _) = app(isOffline = true)
        val composer = writing(model)
        model.keepOpenMessages()
        composer.isSaving = true
        model.discard(composer)
        assertTrue(composer in model.closingComposers)
        model.keepOpenMessages()
        assertTrue(kept().isEmpty())
        composer.isSaving = false
    }

    /** The copy says which draft it is as soon as there is one: no second draft after a launch. */
    @Test fun aSaveWithMoreToSaveWritesItsDraftDown() = runTest {
        val (model, engine) = app()
        val composer = writing(model)
        model.keepOpenMessages()
        assertNull(kept().single().draftId)
        engine.whileSaving = { write("Friday at one?", composer) }
        model.saveDraft(composer)
        assertNotNull(composer.draftId)
        assertTrue(composer.isUnsaved)
        // At once: not after five seconds.
        assertEquals(composer.draftId to "Friday at one?", kept().single().let { it.draftId to it.text })
    }

    // The next launch

    @Test fun theNextLaunchOffersItOnceAndOpensIt() = runTest {
        closedByAndroid()
        val (model, _) = app(isOffline = true)
        assertNull(model.state.value.composer)
        model.catchUpOutbox()
        val toast = model.state.value.toast!!
        assertEquals(Toast.What.MessageKept, toast.what)
        // Open is no Undo: the Undo key leaves it.
        assertFalse(toast.hasUndo)
        assertNull(model.state.value.newestUndoToast)
        model.undoToast(toast)
        val composer = model.state.value.composer!!
        assertEquals(listOf("Lunch", "Friday?", listOf("ana@example.com")), listOf(composer.subject, composer.text, composer.to))
        assertTrue(model.heldDrafts.isEmpty())
        assertNull(model.state.value.toast)
        model.catchUpOutbox()
        assertNull(model.state.value.toast)
        // Closed by Android again, it is still there.
        assertEquals(1, kept().size)
    }

    @Test fun aLinksMessageLeftUntouchedIsSavedAndKept() = runTest {
        val (model, engine) = app(isOffline = false)
        assertTrue(model.openMailto("mailto:ana@example.com?subject=Lunch&body=Friday%3F"))
        val composer = model.state.value.composer!!
        assertTrue(composer.isUnsaved)
        model.close(composer)
        advanceUntilIdle()
        assertFalse(composer.isUnsaved)
        assertTrue(composer.draftId != null)
        // A link with nothing in it leaves nothing to save.
        model.openMailto("mailto:")
        assertFalse(model.state.value.composer!!.isUnsaved)
    }

    @Test fun oneOfAnotherSpaceWaitsForIt() = runTest {
        closedByAndroid()
        val (model, _) = app(isOffline = true)
        model._state.update { it.copy(spaces = SpacesEngine.three(work = listOf("g1"), personal = emptyList()).spaces(), activeSpace = "personal", spaceAccountIds = emptyList()) }
        model.offerKept()
        assertNull(model.state.value.toast)
        assertEquals(1, model.keptOpen.size)
        model._state.update { it.copy(activeSpace = "work", spaceAccountIds = listOf("g1")) }
        model.offerKept()
        assertEquals(Toast.What.MessageKept, model.state.value.toast!!.what)
    }

    @Test fun leftAloneItIsSavedToDraftsLikeAnyOther() = runTest {
        closedByAndroid()
        val (model, engine) = app()
        model.catchUpOutbox()
        assertEquals(Toast.What.MessageKept, model.state.value.toast?.what)
        assertEquals(listOf("Lunch"), engine.savedDrafts.map { it.subject })
        assertTrue(kept().isEmpty())
        assertNull(model.state.value.composer)
    }

    /** Online it is saved while the toast is up: Open still opens it, over that draft. */
    @Test fun openedAfterItWasSavedItGoesOnWithThatDraft() = runTest {
        closedByAndroid()
        val (model, engine) = app()
        model.catchUpOutbox()
        model.undoToast(model.state.value.toast)
        val composer = model.state.value.composer!!
        val draft = composer.draftId!!
        write("Friday at one?", composer)
        model.saveDraft(composer)
        assertTrue("saveDraft g1 $draft" in engine.base.calls)
    }

    @Test fun itIsNotOfferedOverAnotherMessage() = runTest {
        closedByAndroid()
        val (model, _) = app(isOffline = true)
        val other = Composer(Composer.Kind.New, "g1", model.functions)
        model.present(other)
        model.catchUpOutbox()
        assertNull(model.state.value.toast)
        model.discard(other)
        model.catchUpOutbox()
        assertEquals(Toast.What.MessageKept, model.state.value.toast?.what)
    }

    @Test fun openDoesNotBringBackOneThatWasDeleted() = runTest {
        closedByAndroid()
        val (model, engine) = app()
        engine.savesFail = NimbraException.Failed("No.")
        model.catchUpOutbox()
        val toast = model.state.value.toast
        assertEquals(Toast.What.MessageKept, toast?.what)
        // It could not be saved and came back by itself.
        model.discard(model.state.value.composer!!)
        model.undoToast(toast)
        assertNull(model.state.value.composer)
    }

    @Test fun aScheduledMessageKeepsItsTimeAndDoesNotGoWithoutItsChanges() = runTest {
        val (model, _) = app(isOffline = true)
        val composer = writing(model)
        composer.draftId = "d1"
        composer.scheduledAt = 0
        composer.listedRecipients = composer.recipients
        model.keepOpenMessages()
        val (again, engine) = app(isOffline = true)
        engine.sendsDue = true
        engine.scheduled += ScheduledSend("d1", 0, "Lunch")
        again.catchUpOutbox(inBackground = true)
        assertTrue(engine.sentDue.isEmpty())
        assertNull(again.state.value.toast)
        again.catchUpOutbox()
        assertTrue(engine.sentDue.isEmpty())
        val held = again.heldDrafts.single()
        assertEquals(listOf("d1", 0L, true), listOf(held.draftId, held.scheduledAt, held.isScheduled))
    }

    /** As an earlier version kept it: no word on whether it was open. */
    @Test fun oneAnEarlierVersionKeptIsStillRead() {
        val json = kotlinx.serialization.json.Json { encodeDefaults = false }
        val composer = Composer(Composer.Kind.New, "g1", FakeFunctions()).apply { subject = "Lunch"; isClosed = true }
        val text = json.encodeToString(HeldDraft.serializer(), HeldDraft.of(composer, "one"))
        assertFalse("wasOpen" in text)
        assertFalse(json.decodeFromString(HeldDraft.serializer(), text).wasOpen)
    }
}
