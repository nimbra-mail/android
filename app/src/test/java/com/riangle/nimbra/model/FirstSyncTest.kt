package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.AllInboxesPage
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The first sync: the card while an account's inbox comes down for the first time, the
 * device's memory of a first listing, and the words per account.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FirstSyncTest {
    /** [FakeEngine], noting what the card said while each inbox listing was under way. */
    private class Watching(val fake: FakeEngine) : MailEngine by fake {
        var model: AppModel? = null
        val seen = mutableListOf<FirstSyncService?>()

        override fun refreshMailbox(accountId: String, mailbox: Mailbox): ThreadPage {
            if (mailbox.isInboxLike) seen += model?.state?.value?.firstSync
            return fake.refreshMailbox(accountId, mailbox)
        }

        override fun allInboxes(perAccount: UInt): AllInboxesPage {
            seen += model?.state?.value?.firstSync
            return fake.allInboxes(perAccount)
        }
    }

    private fun model(engine: Watching, settings: DeviceSettings, scope: TestScope) = AppModel(
        open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = FakeFunctions()) },
        scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
        device = Device(settings = settings),
    ).also { engine.model = it }

    private val microsoft = Account(id = "m1", email = "ana@outlook.com", kind = AccountKind.MICROSOFT, isDefault = false, aliases = emptyList())
    private val jmap = Account(id = "j1", email = "ana@fastmail.com", kind = AccountKind.JMAP, isDefault = false, aliases = emptyList())

    @Test fun anInboxWithNothingKeptShowsTheCardUntilItsFirstListingEnds() = runTest {
        val engine = Watching(FakeEngine(listOf(gmail)))
        val settings = DeviceSettings()
        val app = model(engine, settings, this).also { it.start() }

        // While the inbox came down: "Loading Gmail for the first time…".
        assertEquals(listOf<FirstSyncService?>(FirstSyncService.Gmail), engine.seen)
        // Listed: the card goes, and the device remembers it.
        assertNull(app.state.value.firstSync)
        assertTrue(settings.loadedOnce("g1"))
    }

    @Test fun rowsAlreadyKeptNeverShowTheCard() = runTest {
        val fake = FakeEngine(listOf(gmail))
        fake.cached[ListingKey("g1", Mailbox.Inbox)] = listOf(row("t1"))
        fake.fail("refreshMailbox", NimbraException.Offline())
        val engine = Watching(fake)
        val settings = DeviceSettings()
        val app = model(engine, settings, this).also { it.start() }

        assertEquals(listOf<FirstSyncService?>(null), engine.seen)
        assertNull(app.state.value.firstSync)
        // Someone who already used the app: loaded, although this refresh failed.
        assertTrue(settings.loadedOnce("g1"))
    }

    @Test fun aFailedFirstListingEndsTheCardAndALaterOneMarksItLoaded() = runTest {
        val fake = FakeEngine(listOf(gmail))
        fake.fail("refreshMailbox", NimbraException.Offline())
        val engine = Watching(fake)
        val settings = DeviceSettings()
        val app = model(engine, settings, this).also { it.start() }

        assertEquals(listOf<FirstSyncService?>(FirstSyncService.Gmail), engine.seen)
        assertNull(app.state.value.firstSync)
        assertTrue(app.state.value.isOffline)
        assertFalse(settings.loadedOnce("g1"))

        app.refreshInbox()
        assertTrue(settings.loadedOnce("g1"))
        assertNull(app.state.value.firstSync)
    }

    @Test fun theLoadedOnceFlagSurvivesAndIsForgottenWithTheAccount() = runTest {
        val settings = DeviceSettings()
        model(Watching(FakeEngine(listOf(gmail, imap))), settings, this).start()
        assertTrue(settings.loadedOnce("g1"))

        // The next launch, with the inbox still empty: no card.
        val again = Watching(FakeEngine(listOf(gmail, imap)))
        val app = model(again, settings, this).also { it.start() }
        assertEquals(listOf<FirstSyncService?>(null), again.seen)

        app.removeAccount("g1")
        assertFalse(settings.loadedOnce("g1"))
    }

    @Test fun theCardNamesTheServiceOfTheAccountShown() {
        assertEquals(FirstSyncService.Gmail, AccountKind.GMAIL.firstSyncService)
        assertEquals(FirstSyncService.Outlook, AccountKind.MICROSOFT.firstSyncService)
        assertEquals(FirstSyncService.Mail, AccountKind.IMAP.firstSyncService)
        assertEquals(FirstSyncService.Mail, AccountKind.JMAP.firstSyncService)

        val state = AppState(phase = Phase.SignedIn, accounts = listOf(gmail, microsoft, imap, jmap), firstSyncing = setOf("m1", "j1"))
        assertEquals(FirstSyncService.Outlook, state.copy(accountId = "m1").firstSync)
        assertEquals(FirstSyncService.Mail, state.copy(accountId = "j1").firstSync)
        // Only the account shown's.
        assertNull(state.copy(accountId = "g1").firstSync)
        assertNull(state.copy(accountId = "m1", phase = Phase.Welcome).firstSync)
    }

    @Test fun allInboxesShowsYourMailWhileAnyAccountComesDown() = runTest {
        val state = AppState(phase = Phase.SignedIn, accounts = listOf(gmail, imap), accountId = "g1", inboxMergesAccounts = true)
        assertNull(state.firstSync)
        assertEquals(FirstSyncService.Mail, state.copy(firstSyncing = setOf("i1")).firstSync)

        val fake = FakeEngine(listOf(gmail, imap))
        // The Gmail account was used before; the IMAP one is new.
        fake.cached[ListingKey("g1", Mailbox.Inbox)] = listOf(row("t1"))
        val engine = Watching(fake)
        val settings = DeviceSettings()
        val app = model(engine, settings, this)
        app.setInboxMergesAccounts(true)
        app.start()

        assertEquals(listOf<FirstSyncService?>(FirstSyncService.Mail), engine.seen)
        assertNull(app.state.value.firstSync)
        assertTrue(settings.loadedOnce("g1"))
        assertTrue(settings.loadedOnce("i1"))
    }

    @Test fun theDemoStartsWithNothingKeptUntilTheInboxIsListed() {
        val sample = SampleEngine(firstSync = true, firstSyncHoldMs = 0)
        val id = SampleData.accounts.first().id
        assertTrue(sample.cachedThreads(id, Mailbox.Inbox).isEmpty())
        assertTrue(sample.refreshMailbox(id, Mailbox.Inbox).threads.isNotEmpty())
        assertTrue(sample.cachedThreads(id, Mailbox.Inbox).isNotEmpty())
        // Without it, the inbox is kept from the start.
        assertTrue(SampleEngine().cachedThreads(id, Mailbox.Inbox).isNotEmpty())
    }
}
