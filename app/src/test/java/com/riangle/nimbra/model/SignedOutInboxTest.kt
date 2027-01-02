package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Accounts signed out: a mailbox with nothing to show until they are signed in to lists them,
 * instead of loading for ever (iOS: SignedOutInboxTests).
 */
class SignedOutInboxTest {
    private val inbox = ListingKey("i1", Mailbox.Inbox)
    private val microsoft = Account(id = "o1", email = "ana@outlook.com", kind = AccountKind.MICROSOFT, isDefault = false, aliases = emptyList())

    private fun List<Account>.ids() = map { it.id }

    private fun AppModel.signedOut(vararg ids: String) = _state.update { it.withSignedOut(ids.toSet()) }

    @Test fun anInboxWhoseAccountIsSignedOutListsItInsteadOfLoading() = runTest {
        val engine = FakeEngine(listOf(imap))
        engine.failing["refreshMailbox"] = NimbraException.SignedOut("i1")
        val app = model(engine, this).also { it.start() }
        assertFalse(app.state.value.inboxListing?.isListed == true)
        assertEquals(listOf("i1"), app.state.value.inboxAccountsToSignIn.ids())
        assertFalse(app.state.value.isInboxZero(ListChoice.Inbox))

        engine.failing.clear()
        engine.cached[inbox] = listOf(row("t1"))
        assertNull(app.updateImapPassword("i1", "abcd efgh ijkl mnop"))
        assertEquals(emptyList<String>(), app.state.value.inboxAccountsToSignIn.ids())
        assertEquals(listOf("t1"), app.state.value.inboxListing?.threads?.map { it.id })
    }

    @Test fun mailToShowKeepsItsPlace() = runTest {
        val engine = FakeEngine(listOf(imap))
        engine.cached[inbox] = listOf(row("t1"))
        engine.failing["refreshMailbox"] = NimbraException.SignedOut("i1")
        val app = model(engine, this).also { it.start() }
        assertEquals(1, app.state.value.inboxListing?.threads?.size)
        assertEquals(emptyList<String>(), app.state.value.inboxAccountsToSignIn.ids())
        // The card over the mail names the account instead.
        assertEquals(listOf("i1"), app.state.value.signedOutAccounts(app.state.value.inboxKey).ids())
    }

    @Test fun theInboxOfEveryAccountListsThemUntilTheLastOrUntilOpened() = runTest {
        val app = merged()
        app.signedOut("g1", "i1", "o1")
        assertEquals(listOf("g1", "i1", "o1"), app.state.value.inboxAccountsToSignIn.ids())
        assertFalse(app.state.value.canOpenInbox)

        // The first is signed in to from the list, which stays for the others.
        app.startReconnecting()
        app.signedOut("g1", "o1")
        assertEquals(listOf("g1", "i1", "o1"), app.state.value.inboxAccountsToSignIn.ids())
        assertTrue(app.state.value.canOpenInbox)

        // Opened without waiting: the mail, and the card for the others.
        app.stopReconnecting()
        assertEquals(emptyList<String>(), app.state.value.inboxAccountsToSignIn.ids())
        assertEquals(listOf("g1", "o1"), app.state.value.signedOutAccounts(app.state.value.inboxKey).ids())

        // The last one done closes the list for good.
        app._state.update { it.copy(reconnecting = listOf("g1", "o1")) }
        app.signedOut()
        assertEquals(emptyList<String>(), app.state.value.reconnecting)
        app.signedOut("g1")
        assertEquals(emptyList<String>(), app.state.value.inboxAccountsToSignIn.ids())
    }

    @Test fun anAccountsOwnMailboxNamesItFirstThenTheOthers() = runTest {
        val app = merged()
        app.signedOut("g1", "i1")
        val state = app.state.value
        assertEquals(listOf("i1", "g1"), state.accountsToSignIn(ListingKey("i1", Mailbox.Sent)).ids())
        // One that is signed in to loads as ever.
        assertEquals(emptyList<String>(), state.accountsToSignIn(ListingKey("o1", Mailbox.Sent)).ids())
        // Not every account is signed out, so the inbox can still bring mail.
        assertEquals(emptyList<String>(), state.accountsToSignIn(state.inboxKey).ids())
        assertEquals(emptyList<String>(), state.accountsToSignIn(null).ids())
    }

    @Test fun anotherAccountShownLeavesTheList() = runTest {
        val app = merged()
        app.signedOut("g1", "i1")
        app._state.update { it.copy(reconnecting = listOf("g1", "i1")) }
        app.showInboxOf("o1")
        assertEquals(emptyList<String>(), app.state.value.reconnecting)
        // The account shown already, picked again, leaves it too.
        app._state.update { it.copy(reconnecting = listOf("g1", "i1")) }
        app.selectAccount("o1")
        assertEquals(emptyList<String>(), app.state.value.reconnecting)
    }

    /** Three accounts, their inboxes merged, nothing listed yet. */
    private fun TestScope.merged(): AppModel {
        val app = model(FakeEngine(listOf(gmail, imap, microsoft)), this)
        app.setInboxMergesAccounts(true)
        app.start()
        app._state.update { it.copy(listings = emptyMap()) }
        return app
    }
}
