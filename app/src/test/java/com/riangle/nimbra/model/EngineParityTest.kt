package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.background.NotificationPermission
import com.riangle.nimbra.core.Discovery
import com.riangle.nimbra.core.DraftState
import com.riangle.nimbra.core.MailServer
import com.riangle.nimbra.core.MailServers
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MessageBin
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.Preferences
import com.riangle.nimbra.core.ServerSecurity
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.features.thread.Folding
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What core 0.1.67 brings (iOS: EngineParityTests): unread messages a conversation opens on, a
 * certificate for another name in IMAP setup, Empty Trash and Spam, images in reader mode, the
 * badge for all folders, and a draft sent or deleted elsewhere while it is open. No network.
 */
class EngineParityTest {
    // Unread messages

    @Test fun theSampleConversationOpensOnItsUnreadMessages() {
        val messages = SampleEngine().readThread(SampleData.work.id, "launch").messages
        // Jonah's came since it was read: it opens with the latest; the first stays a line.
        assertEquals(listOf(false, true, true), messages.map { it.unread })
        assertEquals(setOf(messages[1].id), Folding.opening(messages))
    }

    // A certificate for another name

    @Test fun aCertificateForAnotherNameIsAnError() {
        val error = MailError.from(NimbraException.CertificateName(true, "mail.ana.org", listOf("*.hoster.net"), "box1.hoster.net"))
        assertEquals(MailError.CertificateName(true, "mail.ana.org", listOf("*.hoster.net"), "box1.hoster.net"), error)
        assertEquals(Words.Resource(R.string.certificate_offer_incoming, listOf("box1.hoster.net")), error.words)
        val none = MailError.from(NimbraException.CertificateName(false, "smtp.ana.org", listOf("a.net", "b.net"), null))
        assertEquals(Words.Listing(R.string.certificate_names, listOf("smtp.ana.org"), listOf("a.net", "b.net")), none.words)
    }

    @Test fun imapSetupOffersTheCertificatesNameAndUsesItOnYes() = runTest {
        val engine = FakeEngine()
        engine.discovery = Discovery.Servers(
            MailServers("ana@ana.org", MailServer("mail.ana.org", 993u, ServerSecurity.TLS), MailServer("smtp.ana.org", 465u, ServerSecurity.TLS)),
        )
        engine.fail("addImapAccount", NimbraException.CertificateName(true, "mail.ana.org", listOf("*.hoster.net"), "box1.hoster.net"))
        val app = Fixture.app(engine, this)
        app.start()
        val setup = Fixture.setup()
        setup.email = "ana@ana.org"
        setup.password = "secret"
        setup.submit(app)

        val offer = ImapSetup.CertificateOffer(incoming = true, name = "box1.hoster.net")
        assertEquals(ImapSetup.Notice.Certificate(offer), setup.notice)
        assertEquals(offer, setup.confirming)
        assertEquals(ImapSetup.Step.Servers, setup.step)
        assertFalse(setup.isDone)

        setup.useCertificateName(offer, app)
        assertNull(setup.confirming)
        assertEquals("box1.hoster.net", setup.incoming.host)
        assertTrue("addImap ana@ana.org box1.hoster.net:993 smtp.ana.org:465 ana@ana.org" in engine.calls)
        assertTrue(setup.isDone)
    }

    @Test fun signingInAgainSaysWhichNamesTheCertificateIsFor() = runTest {
        val engine = FakeEngine(listOf(imap))
        val app = Fixture.app(engine, this)
        app.start()
        engine.fail("updateImapPassword", NimbraException.CertificateName(false, "smtp.example.org", listOf("mx.hoster.net"), "mx.hoster.net"))
        val refusal = app.updateImapPassword("i1", "new")
        assertEquals(Words.Listing(R.string.certificate_names, listOf("smtp.example.org"), listOf("mx.hoster.net")), refusal?.message)
    }

    // Empty Trash and Spam

    @Test fun emptyTrashDeletesEverythingAndListsItAgain() = runTest {
        val engine = ParityEngine(FakeEngine(listOf(gmail)))
        val trash = ListingKey("g1", Mailbox.Trash)
        engine.base.cached[trash] = listOf(row("t1"), row("t2"))
        engine.binned["g1"] = mutableMapOf(MessageBin.TRASH to 7u)
        val app = engine.app(this)
        app.start()
        app.show(trash)
        assertEquals(2, app.state.value.listings[trash]?.threads?.size)

        engine.base.cached[trash] = emptyList()
        engine.base.pages[trash] = ThreadPage(emptyList(), null)
        assertEquals(EmptyBinOutcome.Emptied(7), app.emptyBin(trash))
        assertTrue("emptyBin g1 TRASH" in engine.base.calls)
        assertTrue(app.state.value.listings[trash]?.threads?.isEmpty() == true)
        assertEquals(Toast.What.BinEmptied(7, spam = false), app.state.value.toast?.what)

        // Nothing left: it says so.
        assertEquals(EmptyBinOutcome.Emptied(0), app.emptyBin(trash))
        assertEquals(Toast.What.BinAlreadyEmpty(spam = false), app.state.value.toast?.what)
    }

    @Test fun emptySpamAsksForFullAccessFirst() = runTest {
        val engine = ParityEngine(FakeEngine(listOf(gmail)))
        val spam = ListingKey("g1", Mailbox.Spam)
        engine.base.cached[spam] = listOf(row("s1"))
        val app = engine.app(this)
        app.start()
        app.show(spam)
        engine.base.fail("emptyBin", NimbraException.NeedsFullAccess())
        assertEquals(EmptyBinOutcome.NeedsFullAccess("g1"), app.emptyBin(spam))
        assertNull(app.state.value.alert)
        // Listed again: what is still there comes back.
        assertEquals(listOf("s1"), app.state.value.listings[spam]?.threads?.map { it.id })
    }

    @Test fun emptyingEveryAccountsTrashEmptiesEachAccount() = runTest {
        val engine = ParityEngine(FakeEngine(listOf(gmail, imap)))
        engine.binned["g1"] = mutableMapOf(MessageBin.TRASH to 2u)
        engine.binned["i1"] = mutableMapOf(MessageBin.TRASH to 3u)
        val app = engine.app(this)
        app.start()
        val every = ListingKey.every(Mailbox.Trash)
        assertEquals(listOf("g1", "i1"), app.state.value.binAccounts(every))
        assertEquals(EmptyBinOutcome.Emptied(5), app.emptyBin(every))
        assertTrue("emptyBin g1 TRASH" in engine.base.calls)
        assertTrue("emptyBin i1 TRASH" in engine.base.calls)
    }

    @Test fun aFailureSaysTheBinWasNotEmptied() = runTest {
        val engine = ParityEngine(FakeEngine(listOf(imap)))
        val app = engine.app(this)
        app.start()
        engine.base.fail("emptyBin", NimbraException.Failed("The server said no."))
        assertEquals(EmptyBinOutcome.Failed, app.emptyBin(ListingKey("i1", Mailbox.Trash)))
        assertEquals(MailError.Failed("The server said no."), app.state.value.alert)
        assertEquals(Toast.What.BinNotEmptied(spam = false), app.state.value.toast?.what)
        // Only Trash and Spam empty.
        assertNull(binOf(Mailbox.Inbox))
    }

    // Images in reader mode

    @Test fun readerModeLeavesImagesOutUntilAConversationShowsThem() = runTest {
        val engine = ParityEngine(FakeEngine(listOf(gmail)))
        val app = engine.app(this)
        app.start()
        val thread = ThreadKey("g1", "t1")
        val message = FakeEngine.message("m1")
        val functions = FakeFunctions()
        // On (the default): shown, loading as Preferences say (the reader asks every time).
        assertTrue(app.state.value.readerImagesShown(thread))
        assertFalse(app.state.value.readerLoadsImages(message, thread, functions))

        app.updatePreference { it.copy(readerImages = false) }
        assertFalse(app.state.value.readingOptions.readerImages)
        assertFalse(app.state.value.readerImagesShown(thread))
        assertFalse(app.state.value.readerLoadsImages(message, thread, functions))
        // Show images: this conversation's, loading at once.
        app.flipReaderImages(thread)
        assertTrue(app.state.value.readerImagesShown(thread))
        assertTrue(app.state.value.readerLoadsImages(message, thread, functions))
        assertFalse(app.state.value.readerImagesShown(ThreadKey("g1", "t2")))
        // Settings changed again: no conversation kept otherwise.
        app.updatePreference { it.copy(readerImages = true) }
        assertTrue(app.state.value.readerImagesFlipped.isEmpty())
        assertTrue(engine.preferences().readerImages)
    }

    // Badge for all folders

    @Test fun theBadgeCountsAllFoldersWhenAsked() = runTest {
        val engine = ParityEngine(FakeEngine(listOf(gmail)))
        engine.notify.badge = 2u
        engine.elsewhere["g1"] = 4u
        val notifier = FakeNotifier().apply { status = NotificationPermission.Allowed }
        val app = notifyingModel(engine, this, notifier)
        app.start()
        app.loadNotificationSettings()

        app.checkForNewMail(canAsk = false)
        assertFalse("countUnreadElsewhere g1" in engine.base.calls)

        // Turned on: counted at once, and the badge adds it.
        app.updatePreference { it.copy(badgeAllFolders = true) }
        assertTrue("countUnreadElsewhere g1" in engine.base.calls)
        assertEquals(6, notifier.badge)

        // Every check for mail counts again.
        engine.elsewhere["g1"] = 1u
        app.checkForNewMail(canAsk = false)
        assertEquals(2, engine.base.calls.count { it == "countUnreadElsewhere g1" })
        app.updateBadge()
        assertEquals(3, notifier.badge)
    }

    // A draft changed elsewhere

    private suspend fun composing(state: DraftState, scope: TestScope): Composing {
        val engine = ParityEngine(FakeEngine(listOf(gmail)))
        engine.draftStates["d1"] = state
        val app = engine.app(scope)
        var clock = 1_800_000_000_000
        app.now = { clock }
        app.start()
        val composer = Composer(Composer.Kind.New, "g1", FakeFunctions())
        composer.draftId = "d1"
        composer.listedAs = ThreadKey("g1", "th1")
        composer.inDraftsAt = clock
        app.present(composer)
        return Composing(app, engine, composer) { clock += it }
    }

    private class Composing(val app: AppModel, val engine: ParityEngine, val composer: Composer, val advance: (Long) -> Unit)

    @Test fun aDraftSentElsewhereSaysSoAndSavesAsANewDraft() = runTest {
        val composing = composing(DraftState.SENT_ELSEWHERE, this)
        val (app, engine, composer) = Triple(composing.app, composing.engine, composing.composer)
        // Just saved: not asked yet.
        app.checkDraft(composer)
        assertFalse(engine.base.calls.any { it.startsWith("draftState") })

        composing.advance(15_000)
        app.checkDraft(composer)
        assertTrue("draftState d1 th1" in engine.base.calls)
        assertNull(composer.draftId)
        assertNull(composer.listedAs)
        assertTrue(composer.isDirty)
        assertEquals(Words.Resource(R.string.draft_sent_elsewhere), composer.notice)

        // Asked again no sooner than 15 seconds later.
        app.checkDraft(composer)
        assertEquals(1, engine.base.calls.count { it.startsWith("draftState") })
    }

    @Test fun aDraftDeletedElsewhereSaysSo() = runTest {
        val composing = composing(DraftState.DELETED, this)
        composing.advance(20_000)
        composing.app.checkDraft(composing.composer)
        assertNull(composing.composer.draftId)
        assertEquals(Words.Resource(R.string.draft_deleted_elsewhere), composing.composer.notice)
    }

    @Test fun aDraftStillSavedOrUnknownChangesNothing() = runTest {
        val composing = composing(DraftState.SAVED, this)
        val composer = composing.composer
        composing.advance(20_000)
        composing.app.checkDraft(composer)
        assertEquals("d1", composer.draftId)
        assertNull(composer.notice)
        // Offline tells nothing: asked again later.
        composing.engine.base.fail("draftState", NimbraException.Offline())
        composing.advance(20_000)
        composing.app.checkDraft(composer)
        assertEquals("d1", composer.draftId)
        assertNull(composer.notice)
    }
}

/**
 * [NotifyEngine] over a [FakeEngine], with what core 0.1.67 adds, as iOS's FakeEngine answers
 * it: what `countUnreadElsewhere` counts (the badge adds it while Preferences count all
 * folders), what each account's Trash and Spam hold, and what `draftState` says (else saved).
 * Preferences are the base's, kept as they are set.
 */
class ParityEngine(val base: FakeEngine, val notify: NotifyEngine = NotifyEngine(base)) : MailEngine by notify {
    val elsewhere = mutableMapOf<String, UInt>()
    private val counted = mutableMapOf<String, UInt>()
    val binned = mutableMapOf<String, MutableMap<MessageBin, UInt>>()
    val draftStates = mutableMapOf<String, DraftState>()

    private fun record(call: String, method: String) {
        base.calls += call
        base.failingOnce.remove(method)?.let { throw it }
        base.failing[method]?.let { throw it }
    }

    /** A model over it whose busy calls wait no time. */
    fun app(scope: TestScope) = notifyingModel(this, scope)

    override fun preferences(): Preferences = base.prefs

    override fun setPreferences(preferences: Preferences) = base.setPreferences(preferences)

    override fun badgeCount(): UInt = notify.badge + if (base.prefs.badgeAllFolders) counted.values.sum() else 0u

    override fun countUnreadElsewhere(accountId: String): UInt {
        record("countUnreadElsewhere $accountId", "countUnreadElsewhere")
        val count = elsewhere[accountId] ?: 0u
        counted[accountId] = count
        return count
    }

    override fun emptyBin(accountId: String, bin: MessageBin): UInt {
        record("emptyBin $accountId $bin", "emptyBin")
        return binned[accountId]?.remove(bin) ?: 0u
    }

    override fun draftState(accountId: String, draftId: String, threadId: String?, savedAtMs: Long): DraftState {
        record("draftState $draftId ${threadId ?: "-"}", "draftState")
        return draftStates[draftId] ?: DraftState.SAVED
    }
}
