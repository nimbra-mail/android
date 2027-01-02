package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.OAuthConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The bar's round button choosing an account, and the Inbox and the mailboxes following it (iOS: BarAccountsTests). */
@OptIn(ExperimentalCoroutinesApi::class)
class BarAccountsTest {
    private val gmail2 = Fixture.gmail.copy(id = "g2", email = "bo@gmail.com", isDefault = false)

    private fun model(engine: FakeEngine, scope: TestScope, spaces: SampleSpaces? = null, settings: DeviceSettings = DeviceSettings()): AppModel {
        val host = if (spaces == null) engine else SpacesEngine(engine, spaces)
        return AppModel(
            open = { EngineHost(host, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = FakeFunctions()) },
            scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
            device = Device(settings = settings),
        )
    }

    private fun app(scope: TestScope, vararg accounts: com.riangle.nimbra.core.Account = arrayOf(Fixture.gmail, Fixture.imap)): AppModel =
        model(FakeEngine(accounts.toList()), scope).also {
            it.start()
            it.setInboxFollowsMailboxes(true)
        }

    @Test fun theInboxAndMailboxesShowTheSameAccount() = runTest {
        val app = app(this)
        assertEquals(listOf(null, "g1", "i1"), app.state.value.accountStops)
        assertTrue(app.state.value.showsEveryAccount)
        assertEquals(ListingKey.every(Mailbox.Inbox), app.state.value.inboxKey)

        app.showAccount("i1")
        assertFalse(app.state.value.showsEveryAccount)
        assertEquals(2, app.state.value.accountStop)
        assertEquals(ListingKey("i1", Mailbox.Inbox), app.state.value.inboxKey)

        app.showAccount(null)
        assertEquals(0, app.state.value.accountStop)
        assertEquals(ListingKey.every(Mailbox.Inbox), app.state.value.inboxKey)
    }

    /** Every account's mail from the first frame: no one account's flashes by before it. */
    @Test fun aPhoneOpensOnEveryAccount() = runTest {
        val app = model(FakeEngine(listOf(Fixture.gmail, Fixture.imap)), this)
        val shown = mutableListOf<ListingKey?>()
        val watching = TestScope(UnconfinedTestDispatcher(testScheduler)).launch {
            app.state.collect { if (it.phase == Phase.SignedIn) shown += it.inboxKey }
        }
        app.opensOnPhone = true
        app.start()
        watching.cancel()
        assertEquals(setOf(ListingKey.every(Mailbox.Inbox)), shown.toSet())
    }

    @Test fun oneAccountHasNothingToGoBetween() = runTest {
        val app = app(this, Fixture.gmail)
        assertEquals(listOf("g1"), app.state.value.accountStops)
        app.showAccount(null)
        assertFalse(app.state.value.showsEveryAccount)
        assertEquals(0, app.state.value.accountStop)
        assertFalse("nothing for a round button", app.state.value.barHasAccounts)
    }

    @Test fun theOneAccountLeftShowsItsOwnMailboxes() = runTest {
        val app = app(this)
        app.removeAccount("i1")
        assertEquals(listOf("g1"), app.state.value.accountStops)
        assertFalse(app.state.value.showsEveryAccount)
    }

    @Test fun aSecondAccountShowsBoth() = runTest {
        val engine = FakeEngine(listOf(Fixture.gmail))
        val app = model(engine, this)
        app.start()
        app.setInboxFollowsMailboxes(true)
        engine.accountList = listOf(Fixture.gmail, Fixture.imap)
        app.reloadAccounts()
        assertEquals(0, app.state.value.accountStop)
        assertTrue(app.state.value.isInboxMerged)
        // Picked, it stays as the accounts are listed again.
        app.showAccount("i1")
        app.reloadAccounts()
        assertEquals(2, app.state.value.accountStop)
    }

    @Test fun theAccountPickedStaysAsAFoldableOpens() = runTest {
        val app = app(this)
        app.showAccount("i1")
        app.showInboxBesideThreads()
        assertFalse(app.state.value.isInboxMerged)
        assertEquals(ListingKey("i1", Mailbox.Inbox), app.state.value.inboxKey)
        // And as it closes again.
        app.setInboxFollowsMailboxes(true)
        assertEquals(ListingKey("i1", Mailbox.Inbox), app.state.value.inboxKey)
    }

    @Test fun everyAccountStaysAsAFoldableOpens() = runTest {
        val app = app(this)
        app.showInboxBesideThreads()
        assertTrue(app.state.value.isInboxMerged)
    }

    @Test fun eachSpaceComesBackOnItsAccount() = runTest {
        val spaces = SpacesEngine.three(work = listOf("g1", "g2"), personal = listOf("i1"))
        val app = model(FakeEngine(listOf(Fixture.gmail, gmail2, Fixture.imap)), this, spaces)
        app.start()
        app.setInboxFollowsMailboxes(true)
        app.showAccount("g2")
        app.switchSpace("personal")
        assertEquals(listOf("i1"), app.state.value.accountStops)
        assertTrue("a Space keeps the button", app.state.value.barHasAccounts)
        // Another Space's account is not one to show.
        app.showAccount("g1")
        assertEquals("i1", app.state.value.accountId)
        app.switchSpace("work")
        assertEquals(2, app.state.value.accountStop)
        assertEquals(ListingKey("g2", Mailbox.Inbox), app.state.value.inboxKey)
    }

    @Test fun theLaunchShowsEveryAccountAsTheInboxDid() = runTest {
        val settings = DeviceSettings()
        settings.place = Place("i1", null, allInboxes = false)
        val app = model(FakeEngine(listOf(Fixture.gmail, Fixture.imap)), this, settings = settings)
        app.start()
        app.setInboxFollowsMailboxes(true)
        assertEquals(0, app.state.value.accountStop)
    }

    @Test fun twoAccountsOfOneNameSayTheirAddress() = runTest {
        val state = app(this, Fixture.gmail, gmail2, Fixture.imap).state.value
        assertEquals("ana@gmail.com", state.distinctName(Fixture.gmail))
        assertEquals("example.org", state.distinctName(Fixture.imap))
        assertEquals("Home", state.distinctName(Fixture.gmail.copy(nickname = "Home")))
    }

    @Test fun theButtonsSideIsKept() = runTest {
        val settings = DeviceSettings()
        val app = model(FakeEngine(listOf(Fixture.gmail)), this, settings = settings)
        assertEquals(SpaceButtonSide.Right, app.state.value.spaceButtonSide)
        app.setSpaceButtonSide(SpaceButtonSide.Left)
        assertEquals(SpaceButtonSide.Left, settings.spaceButtonSide)
        assertEquals(SpaceButtonSide.Left, model(FakeEngine(listOf(Fixture.gmail)), this, settings = settings).state.value.spaceButtonSide)
        assertEquals(SpaceButtonSide.Right, SpaceButtonSide.of("middle"))
    }
}
