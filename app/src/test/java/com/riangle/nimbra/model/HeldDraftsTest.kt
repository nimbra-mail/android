package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.AccountSecurity
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.MessageProtection
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ScheduledSend
import com.riangle.nimbra.core.ReplyRef
import com.riangle.nimbra.core.SecretException
import com.riangle.nimbra.core.SecretStore
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.gmail2
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Closed messages that could not be saved (iOS: HeldSendsTests): never lost, never saved with less than they ask, never readable on disk. */
@OptIn(ExperimentalCoroutinesApi::class)
class HeldDraftsTest {
    @get:Rule val temporary = TemporaryFolder()
    private val encrypted = MessageProtection(sign = false, encrypt = true, scheme = SecurityScheme.OPEN_PGP)
    private val secrets = MemorySecrets()
    private val folder: File get() = File(temporary.root, "held-drafts")

    private fun store(secrets: SecretStore = this.secrets) = HeldDraftStore({ folder }, { secrets }, Dispatchers.Unconfined)

    private suspend fun TestScope.app(store: HeldDraftStore = store(), starts: Boolean = true, change: FakeEngine.() -> Unit = {}): Pair<AppModel, ComposeEngine> {
        val base = FakeEngine(listOf(gmail, gmail2)).apply(change)
        val engine = ComposeEngine(base) { testScheduler.currentTime }
        val model = AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, sleep = {}, functions = FakeFunctions()) },
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
            heldDraftStore = store,
        )
        model.now = { testScheduler.currentTime }
        if (starts) model.start()
        return model to engine
    }

    private fun writing(model: AppModel): Composer {
        val composer = Composer(Composer.Kind.New, "g1", model.functions)
        composer.to = listOf("ana@example.com")
        composer.subject = "Lunch"
        composer.written = "<div>Friday?</div>"
        composer.text = "Friday?"
        composer.protection = encrypted
        composer.defaultsOf = "g1"
        composer.changed()
        model.present(composer)
        return composer
    }

    @Test fun closedOfflineItIsKeptSaidOnceAndNeverReopens() = runTest {
        val (model, engine) = app()
        engine.savesFail = NimbraException.Offline()
        model.close(writing(model))
        assertEquals(1, model.heldDrafts.size)
        assertEquals(Toast.What.DraftHeld(null, kept = true), model.state.value.toast?.what)
        assertEquals(listOf("Lunch"), store().load().drafts.map { it.subject })
        // However often it is tried, it stays put away and nothing more is said.
        model.dismissToast()
        repeat(3) {
            model.catchUpOutbox()
            assertNull(model.state.value.composer)
            assertNull(model.state.value.toast)
            assertNull(model.state.value.alert)
        }
        assertEquals(1, model.heldDrafts.size)
        // Back online, it is saved as it asked, and nothing of it stays here.
        engine.savesFail = null
        model.saveHeldDrafts()
        advanceUntilIdle()
        assertEquals(listOf(encrypted), engine.savedDrafts.map { it.protection })
        assertTrue(model.heldDrafts.isEmpty())
        assertTrue(folder.list().orEmpty().isEmpty())
    }

    @Test fun undoOpensItAgainAndSendingItLeavesNothingBehind() = runTest {
        val (model, engine) = app()
        engine.savesFail = NimbraException.Offline()
        val composer = writing(model)
        model.close(composer)
        model.undoToast()
        assertSame(composer, model.state.value.composer)
        assertEquals("Friday?", composer.text)
        // Still on disk while it is open: Nimbra may be closed by the system.
        assertEquals(1, store().load().drafts.size)
        engine.savesFail = null
        model.send(composer)
        advanceUntilIdle()
        assertEquals(encrypted, engine.queued.single().second.protection)
        assertTrue(model.heldDrafts.isEmpty())
        assertTrue(store().load().drafts.isEmpty())
    }

    @Test fun aRestartFindsItAndSavesIt() = runTest {
        val (model, engine) = app()
        engine.savesFail = NimbraException.Offline()
        model.close(writing(model))
        val (again, fresh) = app()
        assertNull(again.state.value.composer)
        again.catchUpOutbox()
        assertEquals(listOf("Lunch" to encrypted), fresh.savedDrafts.map { it.subject to it.protection })
        assertTrue(store().load().drafts.isEmpty())
    }

    @Test fun aScheduledOneWaitsForItsEditsAndKeepsItsTime() = runTest {
        val (model, engine) = app()
        engine.savesFail = NimbraException.Offline()
        val composer = writing(model)
        composer.draftId = "d1"
        composer.scheduledAt = 0
        assertTrue(store().keep(HeldDraft.of(composer, "one")))
        // A refresh in the background, before anything reads them back: what was saved before them does not go.
        val (background, first) = app(starts = false) { accountList = listOf(gmail) }
        background.openEngine()
        background.reloadAccounts()
        first.sendsDue = true
        first.scheduled += ScheduledSend("d1", 0, "Lunch")
        background.catchUpOutbox(inBackground = true)
        assertTrue(first.sentDue.isEmpty())
        // Opened again: saved, still scheduled, and gone as its time is past.
        background.catchUpOutbox()
        assertEquals(1, first.queued.size)
        assertEquals(listOf("d1"), first.sentDue)
        assertTrue(store().load().drafts.isEmpty())
    }

    @Test fun whileWhatIsKeptCannotBeReadNothingDueGoesInTheBackground() = runTest {
        val (model, _) = app()
        assertTrue(store().keep(HeldDraft.of(writing(model), "one")))
        val locked = object : SecretStore {
            override fun get(service: String, account: String) = throw SecretException.Unavailable("No.")
            override fun set(service: String, account: String, secret: ByteArray) = throw SecretException.Unavailable("No.")
            override fun delete(service: String, account: String) = Unit
        }
        for ((secrets, sent) in listOf(locked to emptyList(), this@HeldDraftsTest.secrets to listOf("d9"))) {
            val (background, engine) = app(store(secrets), starts = false) { accountList = listOf(gmail) }
            background.openEngine()
            background.reloadAccounts()
            engine.sendsDue = true
            engine.scheduled += ScheduledSend("d9", 0, "Lunch")
            background.catchUpOutbox(inBackground = true)
            assertEquals(sent, engine.sentDue)
        }
    }

    @Test fun anAccountThatAsksToEncryptIsAskedBeforeARestoredOneIsSaved() = runTest {
        val encrypts: FakeEngine.() -> Unit = { securities["g1"] = AccountSecurity(true, false, encrypted.scheme, encrypted) }
        val (model, engine) = app(change = encrypts)
        engine.savesFail = NimbraException.Offline()
        val composer = writing(model)
        composer.protection = null
        // Its account's defaults were never read before Nimbra closed.
        composer.defaultsOf = null
        assertTrue(store().keep(HeldDraft.of(composer, "one")))
        val (again, fresh) = app(change = encrypts)
        again.catchUpOutbox()
        assertEquals(listOf(true), fresh.savedDrafts.map { it.protection?.encrypt })
    }

    @Test fun anyOtherFailureBringsItBackOnceThenKeepsIt() = runTest {
        val (model, engine) = app()
        engine.savesFail = NimbraException.Failed("No.")
        val composer = writing(model)
        model.close(composer)
        assertSame(composer, model.state.value.composer)
        assertEquals(R.string.draft_not_saved_because, (composer.notice as Words.Because).id)
        model.close(composer)
        assertEquals(1, model.heldDrafts.size)
        model.catchUpOutbox()
        assertNull(model.state.value.composer)
        assertEquals(1, store().load().drafts.size)
    }

    @Test fun whatCannotBeKeptComesBackInsteadOfGoing() = runTest {
        val locked = object : SecretStore {
            override fun get(service: String, account: String) = throw SecretException.Unavailable("No.")
            override fun set(service: String, account: String, secret: ByteArray) = throw SecretException.Unavailable("No.")
            override fun delete(service: String, account: String) = throw SecretException.Unavailable("No.")
        }
        val (model, engine) = app(store(locked))
        engine.savesFail = NimbraException.Offline()
        val composer = writing(model)
        model.close(composer)
        assertSame(composer, model.state.value.composer)
        assertTrue(folder.list().orEmpty().isEmpty())
    }

    @Test fun discardingItRemovesIt() = runTest {
        val (model, engine) = app()
        engine.savesFail = NimbraException.Offline()
        val composer = writing(model)
        model.close(composer)
        model.undoToast()
        model.discard(composer)
        advanceUntilIdle()
        assertTrue(store().load().drafts.isEmpty())
        engine.savesFail = null
        model.catchUpOutbox()
        assertTrue(engine.savedDrafts.isEmpty())
    }

    @Test fun removingItsAccountRemovesItAndOnlyIts() = runTest {
        val (model, engine) = app()
        engine.savesFail = NimbraException.Offline()
        model.close(writing(model))
        model.forgetHeldDrafts("g2")
        assertEquals(1, store().load().drafts.size)
        model.forgetHeldDrafts("g1")
        assertTrue(model.heldDrafts.isEmpty())
        assertTrue(folder.list().orEmpty().isEmpty())
    }

    @Test fun oneOfAnAccountNoLongerHereGoesAndOneTurnedOffStays() = runTest {
        val (model, _) = app()
        val composer = writing(model)
        store().keep(HeldDraft.of(composer, "one"))
        composer.from = "gone"
        store().keep(HeldDraft.of(composer, "two"))
        val (again, _) = app { accountList = listOf(gmail.copy(off = true), gmail2) }
        assertTrue(again.heldDrafts.isEmpty())
        assertEquals(listOf("one"), store().load().drafts.map { it.id })
    }

    // On disk

    @Test fun everythingOfItComesBack() = runTest {
        val (model, _) = app()
        val composer = Composer(Composer.Kind.Reply, "g1", model.functions).apply {
            to = listOf("ana@example.com")
            bcc = listOf("log@example.com")
            applyAlwaysBcc(emptyList())
            typingCc = "ben@"
            subject = "Re: Lunch"
            written = "<div>Да ✓</div>"
            text = "Да ✓"
            signature = Composer.Signature("s1", "<b>L</b>", "<b>L</b>")
            signatureText = "L"
            quoted = "> Friday?"
            quoteHtml = "<blockquote>Friday?</blockquote>"
            files = listOf(Composer.File("a.bin", "x/y", byteArrayOf(1, 0, 2)), Composer.File("b", "x/z", byteArrayOf(), isOwnKey = true))
            kept = listOf(AttachmentInfo("m1", "p1", "c.pdf", "application/pdf", 9u))
            reply = ReplyRef("t1", "<m1@example.com>", listOf("<m0@example.com>"))
            replyHome = "g1" to "t1"
            draftId = "d1"
            protection = encrypted
            defaultsOf = "g1"
            wantsKey = false
        }
        assertTrue(store().keep(HeldDraft.of(composer, "one")))
        val back = store().load().drafts.single().composer(null, model.functions)
        assertEquals(composer.outgoing.copy(files = emptyList()), back.outgoing.copy(files = emptyList()))
        assertEquals(listOf("a.bin", "b"), back.files.map { it.name })
        assertArrayEquals(byteArrayOf(1, 0, 2), back.files[0].bytes)
        assertTrue(back.files[1].isOwnKey)
        assertEquals(composer.kind to composer.replyHome, back.kind to back.replyHome)
        assertEquals(listOf("d1", "g1", false, "one"), listOf(back.draftId, back.defaultsOf, back.wantsKey, back.heldAs))
        assertTrue(back.isDirty)
    }

    @Test fun nothingOfItCanBeReadOnDisk() = runTest {
        val (model, _) = app()
        val composer = writing(model).apply { files = listOf(Composer.File("plan.txt", "text/plain", "Merger".toByteArray())) }
        assertTrue(store().keep(HeldDraft.of(composer, HeldDraftStore.newId())))
        val file = folder.listFiles()!!.single()
        val raw = String(file.readBytes(), Charsets.ISO_8859_1) + file.name
        for (leak in listOf("Lunch", "ana@example.com", "Friday", "g1", "plan.txt", "Merger")) assertFalse(leak, leak in raw)
        // Another key opens nothing, and what never can be read does not stay.
        assertTrue(store(MemorySecrets()).load().drafts.isEmpty())
        assertTrue(folder.list().orEmpty().isEmpty())
    }

    @Test fun aDamagedOneGoesAndTheOthersAreRead() = runTest {
        val (model, _) = app()
        val composer = writing(model)
        store().keep(HeldDraft.of(composer, "one"))
        store().keep(HeldDraft.of(composer, "two"))
        // One file standing for another is refused too.
        File(folder, "one.draft").copyTo(File(folder, "two.draft"), overwrite = true)
        val read = store().load()
        assertEquals(listOf("one"), read.drafts.map { it.id })
        assertTrue(read.isWhole)
        assertNotNull(folder.list()!!.single())
    }
}
