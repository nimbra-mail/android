package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.DraftMessage
import com.riangle.nimbra.core.DraftStart
import com.riangle.nimbra.core.EncryptionState
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.MessageProtection
import com.riangle.nimbra.core.MessageSecurity
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.OutgoingMessage
import com.riangle.nimbra.core.ProtectionProblem
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.core.SendOutcome
import com.riangle.nimbra.model.FakeEngine.Companion.model
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Signing and encrypting what is written. What every test here holds to: a message goes out with
 * all the protection it asks for, or it does not go, whatever happens on the way (an error,
 * another From, a draft opened again, Undo, Send later, trying again), unless the person said to
 * send this one without. No network.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProtectionTest {
    private val functions = FakeFunctions()
    private val gmail = FakeEngine.gmail
    private val imap = FakeEngine.imap
    private val ana = "ana@example.com"
    private val both = MessageProtection(sign = true, encrypt = true, scheme = SecurityScheme.OPEN_PGP)
    private val encrypted = both.copy(sign = false)
    private val signed = both.copy(encrypt = false)
    private val missing = ProtectionProblem.MissingKeys(SecurityScheme.OPEN_PGP, listOf(ana))

    /** No key for Ana, as the engine says of anything that is to be encrypted. */
    private val noKeyForAna: (OutgoingMessage) -> ProtectionProblem? = { if (it.protection?.encrypt == true) missing else null }

    private fun ComposeEngine.lastProtection() = queued.last().second.protection

    // What a message asks for

    @Test fun aNewMessageStartsWithItsAccountsDefaults() = runTest {
        val (model) = started { securities["g1"] = SecurityFixture.openpgp(sign = true, encrypt = true) }
        model.startCompose()
        assertEquals(both, model.state.value.composer!!.protection)
    }

    @Test fun anAccountWithNothingToSignWithAsksForNothing() = runTest {
        val (model, engine) = started()
        val composer = writing(model)
        model.send(composer)
        assertNull(engine.lastProtection())
        assertFalse(engine.base.calls.any { it.startsWith("protectionProblem") })
    }

    @Test fun theDefaultsAreReadBeforeSendEvenWhenTheComposerNeverDid() = runTest {
        val (model, engine) = started { securities["g1"] = SecurityFixture.openpgp(sign = true, encrypt = true) }
        model.send(writing(model))
        assertEquals(both, engine.lastProtection())
    }

    @Test fun offIsThePersonsChoiceAndStays() = runTest {
        val (model, engine) = started { securities["g1"] = SecurityFixture.openpgp(sign = true, encrypt = true) }
        val composer = writing(model)
        model.ensureProtection(composer)
        model.setProtection(sign = false, encrypt = false, composer)
        model.send(composer)
        assertNull(engine.lastProtection())
    }

    // Errors

    @Test fun aKeystoreThatRefusesStopsSend() = runTest {
        val (model, engine) = started { failing["accountSecurity"] = NimbraException.Keychain("locked") }
        val composer = writing(model)
        model.send(composer)
        assertTrue(engine.queued.isEmpty())
        assertSame(composer, model.state.value.composer)
        assertNotNull(composer.notice)
        assertFalse(composer.isSending)
        // Once it answers, the message goes with what the account asks.
        engine.base.failing.clear()
        engine.base.securities["g1"] = SecurityFixture.openpgp(encrypt = true)
        model.send(composer)
        assertEquals(encrypted, engine.lastProtection())
    }

    @Test fun aKeystoreThatRefusesStopsSendLater() = runTest {
        val (model, engine) = started { failing["accountSecurity"] = NimbraException.Keychain("locked") }
        assertFalse(model.scheduleSend(writing(model), 5_000))
        assertTrue(engine.queued.isEmpty())
    }

    @Test fun aCheckThatFailsStopsSend() = runTest {
        val (model, engine) = started { securities["g1"] = SecurityFixture.openpgp(encrypt = true) }
        engine.base.fail("protectionProblem", NimbraException.Failed("no"))
        val composer = writing(model)
        model.send(composer)
        assertTrue(engine.queued.isEmpty())
        assertEquals(encrypted, composer.protection)
        model.send(composer)
        assertEquals(encrypted, engine.lastProtection())
    }

    @Test fun aMissingKeyShowsTheCardAndSendsNothing() = runTest {
        val (model, engine) = started(encrypting = true) { problem = noKeyForAna }
        val composer = writing(model)
        model.send(composer)
        assertTrue(engine.queued.isEmpty())
        assertEquals(missing, composer.block?.problem)
        assertTrue(composer.block!!.isEncrypting)
        // Send again is not a yes: it is asked again.
        repeat(3) { model.send(composer) }
        assertTrue(engine.queued.isEmpty())
        assertEquals(encrypted, composer.protection)
    }

    @Test fun whatTheEngineRefusesAsItTakesTheMessageShowsTheCardToo() = runTest {
        val (model, engine) = started(encrypting = true)
        engine.fail("queueSend", NimbraException.Protection(missing))
        val composer = writing(model)
        model.send(composer)
        assertEquals(missing, composer.block?.problem)
        assertEquals(encrypted, composer.protection)
        assertTrue(engine.queued.isEmpty())
    }

    // Send unencrypted

    @Test fun sendUnencryptedIsForThatSendingAlone() = runTest {
        val (model, engine) = started(encrypting = true) { problem = noKeyForAna }
        val composer = writing(model)
        model.send(composer)
        model.sendWithout(composer)
        assertEquals(1, engine.queued.size)
        assertNull(engine.lastProtection())
        // Taken back, it asks for everything again.
        assertTrue(model.undoSend(model.state.value.outbox.single().id))
        assertEquals(encrypted, composer.protection)
        model.send(composer)
        assertEquals(1, engine.queued.size)
        assertEquals(missing, composer.block?.problem)
    }

    @Test fun sendUnencryptedStillSigns() = runTest {
        val (model, engine) = started { securities["g1"] = SecurityFixture.openpgp(sign = true, encrypt = true); problem = noKeyForAna }
        val composer = writing(model)
        model.send(composer)
        model.sendWithout(composer)
        assertEquals(signed, engine.lastProtection())
    }

    @Test fun unsignedIsAskedForOnItsOwn() = runTest {
        // No key at all: neither encrypting nor signing can be done.
        val (model, engine) = started {
            securities["g1"] = SecurityFixture.openpgp(sign = true, encrypt = true)
            problem = { if (it.protection == null) null else ProtectionProblem.NoKey(SecurityScheme.OPEN_PGP) }
        }
        val composer = writing(model)
        model.send(composer)
        assertTrue(composer.block!!.isEncrypting)
        model.sendWithout(composer)
        // Unencrypted was allowed; unsigned was not yet.
        assertTrue(engine.queued.isEmpty())
        assertFalse(composer.block!!.isEncrypting)
        model.sendWithout(composer)
        assertNull(engine.lastProtection())
        assertEquals(both, composer.protection)
    }

    @Test fun sendUnencryptedNoLongerCountsOnceTheMessageChanged() = runTest {
        val (model, engine) = started(encrypting = true) { problem = noKeyForAna }
        val composer = writing(model)
        model.send(composer)
        val allowed = SendWithout(composer.block!!.about, encryption = true, signature = false)
        composer.add("eve@example.com", Composer.Field.Cc)
        model.composerChanged(composer)
        assertNull(composer.block)
        model.send(composer, allowed)
        assertTrue(engine.queued.isEmpty())
        assertNotNull(composer.block)
    }

    @Test fun aRefusedMessageComesBackAskingForAllOfIt() = runTest {
        val (model, engine) = started(encrypting = true, undo = 0u)
        engine.outcomes += SendOutcome.Refused("Too large.")
        val composer = writing(model)
        model.send(composer)
        assertSame(composer, model.state.value.composer)
        assertEquals(encrypted, composer.protection)
        model.send(composer)
        assertEquals(listOf(encrypted, encrypted), engine.queued.map { it.second.protection })
    }

    // Undo and Send later

    @Test fun undoKeepsTheProtection() = runTest {
        val (model, engine) = started(encrypting = true)
        val composer = writing(model)
        model.work.launch { model.send(composer) }
        assertTrue(model.undoSend(model.state.value.outbox.single().id))
        assertEquals(encrypted, composer.protection)
        model.work.launch { model.send(composer) }
        assertEquals(listOf(encrypted, encrypted), engine.queued.map { it.second.protection })
    }

    @Test fun sendLaterKeepsTheProtection() = runTest {
        val (model, engine) = started(encrypting = true)
        assertTrue(model.scheduleSend(writing(model), 5_000))
        assertEquals(encrypted, engine.lastProtection())
    }

    @Test fun sendLaterAsksToo() = runTest {
        val (model, engine) = started(encrypting = true) { problem = noKeyForAna }
        val composer = writing(model)
        assertFalse(model.scheduleSend(composer, 5_000))
        assertTrue(engine.queued.isEmpty())
        assertEquals(5_000L, composer.block?.sendAtMs)
        // Send unencrypted there is still for later, not now.
        model.sendWithout(composer)
        assertTrue(engine.sends.isEmpty())
        assertEquals(listOf(5_000L), engine.scheduled.map { it.atMs })
        assertNull(engine.lastProtection())
    }

    // Another From

    @Test fun anotherFromNeverTakesProtectionAway() = runTest {
        val (model, engine) = started { securities["g1"] = SecurityFixture.openpgp(sign = true, encrypt = true) }
        val composer = writing(model)
        model.ensureProtection(composer)
        model.setFrom("i1", composer = composer)
        // The other account has nothing to sign or encrypt with: it still asks, so it stops.
        assertEquals(both, composer.protection)
        engine.base.problem = { ProtectionProblem.NoKey(SecurityScheme.OPEN_PGP) }
        model.send(composer)
        assertTrue(engine.queued.isEmpty())
        assertNotNull(composer.block)
    }

    @Test fun anotherFromBringsItsOwnDefaultsAndStandard() = runTest {
        val (model, engine) = started {
            securities["g1"] = SecurityFixture.openpgp(sign = true)
            securities["i1"] = SecurityFixture.smime(encrypt = true)
        }
        val composer = writing(model)
        model.ensureProtection(composer)
        model.setFrom("i1", composer = composer)
        model.send(composer)
        assertEquals("i1", engine.queued.last().first)
        assertEquals(MessageProtection(sign = true, encrypt = true, scheme = SecurityScheme.SMIME), engine.lastProtection())
    }

    @Test fun anotherFromWhoseDefaultsCannotBeReadStopsSend() = runTest {
        val (model, engine) = started { securities["i1"] = SecurityFixture.smime(encrypt = true) }
        val composer = writing(model)
        model.ensureProtection(composer)
        engine.base.failing["accountSecurity"] = NimbraException.Keychain("locked")
        model.setFrom("i1", composer = composer)
        model.send(composer)
        assertTrue(engine.queued.isEmpty())
    }

    @Test fun theOldAccountsPublicKeyDoesNotGoWithAnotherFrom() = runTest {
        val (model) = started {
            securities["g1"] = SecurityFixture.openpgp()
            ownKeys["g1"] = SecurityFixture.key("own")
        }
        val composer = writing(model)
        model.ensureProtection(composer)
        model.setAttachesKey(true, composer)
        assertTrue(composer.attachesKey)
        assertEquals(1, composer.outgoing.files.size)
        model.setFrom("i1", composer = composer)
        assertFalse(composer.attachesKey)
        assertTrue(composer.outgoing.files.isEmpty())
        // Back on the account that has one, it goes again, as was asked.
        model.setFrom("g1", composer = composer)
        assertTrue(composer.attachesKey)
    }

    // Drafts

    @Test fun aDraftIsSavedAsItAsks() = runTest {
        val (model, engine) = started(encrypting = true)
        val composer = writing(model)
        model.saveDraft(composer, explicit = true)
        assertEquals(encrypted, engine.savedDrafts.single().protection)
    }

    @Test fun aDraftThatCannotBeProtectedIsNotSavedWithLess() = runTest {
        val (model, engine) = started(encrypting = true)
        engine.fail("saveDraft", NimbraException.Protection(ProtectionProblem.NoKey(SecurityScheme.OPEN_PGP)))
        val composer = writing(model)
        model.saveDraft(composer, explicit = true)
        assertTrue(engine.savedDrafts.isEmpty())
        assertTrue(composer.notice is Words.Because)
        assertEquals(encrypted, composer.protection)
    }

    @Test fun aDraftIsNotSavedBeforeTheDefaultsAreKnown() = runTest {
        val (model, engine) = started { failing["accountSecurity"] = NimbraException.Keychain("locked") }
        model.saveDraft(writing(model), explicit = true)
        assertTrue(engine.savedDrafts.isEmpty())
    }

    @Test fun aClosedMessageThatCannotBeSavedComesBack() = runTest {
        val (model, engine) = started(encrypting = true)
        val composer = writing(model)
        model.ensureProtection(composer)
        composer.changed()
        engine.fail("saveDraft", NimbraException.Protection(ProtectionProblem.NoKey(SecurityScheme.OPEN_PGP)))
        model.close(composer)
        assertSame(composer, model.state.value.composer)
        assertEquals("Friday?", composer.text)
    }

    @Test fun aReopenedDraftAsksForWhatItWasSavedWith() = runTest {
        // Its account asks for nothing by itself.
        val (model, engine) = started { securities["g1"] = SecurityFixture.openpgp(); problem = noKeyForAna }
        engine.draft = DraftMessage("d1", "t1", ana, "", "", "Hi", "x", null, "<div>x</div>", emptyList(), null, null, encrypted)
        model.openDraft(ThreadKey("g1", "t1"))
        val composer = model.state.value.composer!!
        assertEquals(encrypted, composer.protection)
        model.send(composer)
        assertTrue(engine.queued.isEmpty())
        assertNotNull(composer.block)
    }

    @Test fun aReopenedDraftStaysOffWhenItWasSavedSo() = runTest {
        val (model) = started { securities["g1"] = SecurityFixture.openpgp(sign = true, encrypt = true) }
        val draft = DraftMessage("d1", "t1", ana, "", "", "Hi", "x", null, "<div>x</div>", emptyList(), null, null, null)
        val composer = Composer.draft(draft, "g1", functions)
        model.present(composer)
        model.ensureProtection(composer)
        assertNull(composer.protection)
    }

    // Answers

    @Test fun anAnswerToEncryptedMailIsEncrypted() = runTest {
        val (model, engine) = started { securities["g1"] = SecurityFixture.openpgp() }
        engine.start = DraftStart("Re: Hi", listOf(ana), emptyList(), emptyList(), null, emptyList(), null, null, "ana@gmail.com")
        engine.base.kept["t1"] = MailThread("t1", listOf(FakeEngine.message("m1").copy(security = MessageSecurity(SecurityScheme.OPEN_PGP, null, EncryptionState.DECRYPTED, false))))
        model.startAnswer(Answer.Reply, ThreadKey("g1", "t1"))
        assertEquals(encrypted, model.state.value.composer?.protection)
    }

    // Find key

    @Test fun findKeyAsksTheirDomainAndNeverTheKeyServerByItself() = runTest {
        val (model, engine) = started(encrypting = true) { problem = noKeyForAna; keyless = listOf(ana) }
        val composer = writing(model)
        model.send(composer)
        model.findKeys(composer, onServer = false)
        assertEquals(ProtectionBlock.Step.NoneOnDomain, composer.block?.step)
        assertTrue("discover $ana" in engine.base.calls)
        assertTrue(engine.base.calls.none { it.startsWith("keyserver") })
        // The button is the key server's now, and only its tap asks it.
        assertTrue(composer.block!!.asksServer)
        model.findKeys(composer, onServer = true)
        assertEquals(ProtectionBlock.Step.NoneOnServer, composer.block?.step)
        assertTrue("keyserver $ana" in engine.base.calls)
        assertTrue(engine.queued.isEmpty())
    }

    @Test fun aFoundKeyIsSaidAndNothingIsSentByItself() = runTest {
        val (model, engine) = started(encrypting = true) { problem = noKeyForAna; keyless = listOf(ana); onDomain += ana }
        val composer = writing(model)
        model.send(composer)
        model.findKeys(composer, onServer = false)
        assertNull(composer.block)
        assertEquals(Words.Resource(R.string.keys_found), composer.notice)
        assertTrue(engine.queued.isEmpty())
        engine.base.problem = { null }
        model.send(composer)
        assertEquals(encrypted, engine.lastProtection())
    }

    @Test fun aSearchThatFailedSaysSoRatherThanThatThereIsNoKey() = runTest {
        val (model, engine) = started(encrypting = true) { problem = noKeyForAna; keyless = listOf(ana) }
        val composer = writing(model)
        model.send(composer)
        engine.base.fail("discover", NimbraException.Offline())
        model.findKeys(composer, onServer = false)
        val step = composer.block?.step
        assertTrue(step is ProtectionBlock.Step.Failed)
        assertFalse(composer.block!!.asksServer)
    }

    // Set up

    private fun TestScope.started(encrypting: Boolean = false, undo: UInt = 10u, setUp: FakeEngine.() -> Unit = {}): Pair<AppModel, ComposeEngine> {
        val base = FakeEngine(listOf(gmail, imap))
        base.prefs = standardPreferences.copy(undoSendSeconds = undo)
        if (encrypting) base.securities["g1"] = SecurityFixture.openpgp(encrypt = true)
        base.setUp()
        val engine = ComposeEngine(base) { testScheduler.currentTime }
        val model = model(engine, this, functions)
        model.now = { testScheduler.currentTime }
        model.start()
        return model to engine
    }

    private fun writing(model: AppModel): Composer {
        val composer = Composer(Composer.Kind.New, "g1", functions)
        composer.to = listOf(ana)
        composer.subject = "Lunch"
        composer.text = "Friday?"
        model.present(composer)
        return composer
    }
}
