package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.OAuthConfig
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

/** The bar's folder button: what it lists, and the folder following the account (iOS: BarFoldersTests). */
@OptIn(ExperimentalCoroutinesApi::class)
class BarFoldersTest {
    private fun app(scope: TestScope): AppModel {
        val engine = FakeEngine(listOf(Fixture.gmail, Fixture.imap))
        return AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = FakeFunctions()) },
            scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
            device = Device(settings = DeviceSettings()),
        ).also {
            it.start()
            it.setInboxFollowsMailboxes(true)
            it.showMailboxes("g1")
            it.showMailboxes("i1")
        }
    }

    private fun every(mailbox: Mailbox) = ListChoice.Listing(ListingKey.every(mailbox))
    private fun label(account: String, id: String) = ListChoice.Listing(ListingKey(account, Mailbox.Label(id)))

    @Test fun theyAreTheShownAccountsOrEveryOnes() = runTest {
        val app = app(this)
        assertNull(app.state.value.barLabelsAccount)
        assertEquals(app.state.value.everyAccountMailboxes.map { every(it) } + ListChoice.Templates, app.state.value.barFolders.map { it.list })
        app.showAccount("g1")
        assertEquals("g1", app.state.value.barLabelsAccount?.id)
        assertEquals(listOf(ListChoice.Listing(ListingKey("g1", Mailbox.Starred)), ListChoice.Templates), app.state.value.barFolders.map { it.list })
    }

    @Test fun theFolderFollowsTheAccount() = runTest {
        val app = app(this)
        app.showAccount("g1")
        assertEquals(ListChoice.Listing(ListingKey("g1", Mailbox.Starred)), app.state.value.followed(every(Mailbox.Starred)))
        // An account without it, and a label of another account: the inbox.
        assertEquals(ListChoice.Inbox, app.state.value.followed(every(Mailbox.AllMail)))
        assertEquals(ListChoice.Inbox, app.state.value.followed(label("i1", "x")))
        val own = label("g1", "L1")
        assertEquals(own, app.state.value.followed(own))
        app.showAccount(null)
        assertEquals(every(Mailbox.Sent), app.state.value.followed(ListChoice.Listing(ListingKey("g1", Mailbox.Sent))))
        assertEquals(ListChoice.Inbox, app.state.value.followed(own))
        assertEquals(ListChoice.Scheduled(null), app.state.value.followed(ListChoice.Scheduled("g1")))
        assertEquals(ListChoice.Templates, app.state.value.followed(ListChoice.Templates))
    }

    @Test fun aDeletedLabelIsGone() = runTest {
        val app = app(this)
        val label = app.state.value.labels("g1").first()
        assertFalse(app.state.value.isGone(label("g1", label.id)))
        assertTrue(app.state.value.isGone(label("g1", "nowhere")))
        assertFalse(app.state.value.isGone(ListChoice.Inbox))
    }
}
