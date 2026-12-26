package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.gmail2
import com.riangle.nimbra.model.FakeEngine.Companion.imap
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

/** The inbox opens where it was left: the account, its category and All inboxes (iOS: ParityTests, Where it was left). */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaceTest {
    private fun model(engine: FakeEngine, settings: DeviceSettings, scope: TestScope) = AppModel(
        open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = FakeFunctions()) },
        scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
        device = Device(settings = settings),
    )

    @Test fun theInboxOpensWhereItWasLeft() = runTest {
        val engine = FakeEngine(listOf(gmail, gmail2)).apply { divide("g2") }
        val settings = DeviceSettings()
        val first = model(engine, settings, this).also { it.start() }
        assertEquals("g1", first.state.value.accountId)
        first.selectAccount("g2")
        first.selectSplit(InboxSplit.PROMOTIONS)

        val again = model(engine, settings, this).also { it.start() }
        assertEquals("g2", again.state.value.accountId)
        assertEquals(InboxSplit.PROMOTIONS, again.state.value.split)
        assertEquals(Mailbox.Split(SplitCategory.PROMOTIONS), again.state.value.inboxMailbox)
    }

    @Test fun aPlaceWhoseAccountIsGoneOpensTheDefault() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        val settings = DeviceSettings()
        settings.place = Place("gone", InboxSplit.PROMOTIONS)
        val model = model(engine, settings, this).also { it.start() }
        assertEquals("g1", model.state.value.accountId)
        assertNull(model.state.value.split)
        assertEquals(Place("g1", null), settings.place)

        // An account with one inbox has no category to put back.
        settings.place = Place("i1", InboxSplit.PROMOTIONS)
        val other = model(engine, settings, this).also { it.start() }
        assertEquals("i1", other.state.value.accountId)
        assertNull(other.state.value.split)
    }

    @Test fun allInboxesOpensWhereItWasLeft() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        val settings = DeviceSettings()
        val first = model(engine, settings, this).also { it.start() }
        // All inboxes, picked in Mailboxes or the sidebar.
        first.setShowsEveryAccount(true)

        val again = model(engine, settings, this).also { it.start() }
        assertTrue(again.state.value.showsEveryAccount)
        // An account picked instead is kept too.
        again.setShowsEveryAccount(false)
        again.selectAccount("i1")

        val third = model(engine, settings, this).also { it.start() }
        assertFalse(third.state.value.showsEveryAccount)
        assertEquals("i1", third.state.value.accountId)
    }

    @Test fun aPlaceKeptBeforeAllInboxesOpensTheAccount() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        val settings = DeviceSettings()
        settings.place = Place("i1", null)
        val model = model(engine, settings, this).also { it.start() }
        assertFalse(model.state.value.showsEveryAccount)
        assertEquals("i1", model.state.value.accountId)
    }

    @Test fun allInboxesWithOneAccountLeftOpensThatAccount() = runTest {
        val engine = FakeEngine(listOf(imap))
        val settings = DeviceSettings()
        settings.place = Place("g1", null, allInboxes = true)
        val model = model(engine, settings, this).also { it.start() }
        assertFalse(model.state.value.showsEveryAccount)
        assertEquals("i1", model.state.value.accountId)
    }

    @Test fun anAccountPickedInMailboxesLeavesTheMergedInbox() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        val settings = DeviceSettings()
        val model = model(engine, settings, this).also { it.start() }
        // The phone's Inbox is every account's.
        model.setInboxMergesAccounts(true)
        model.setShowsEveryAccount(true)
        // Mailboxes' account row: its folders, not the Inbox tab's scope.
        model.setShowsEveryAccount(false)
        model.selectAccount("i1")
        assertEquals(ListingKey.allInboxes, model.state.value.inboxKey)
        assertEquals(Place("i1", null, allInboxes = false), settings.place)
    }
}
