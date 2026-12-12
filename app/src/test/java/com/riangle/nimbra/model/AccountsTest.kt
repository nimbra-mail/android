package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.engine.OAuthProvider
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Accounts and the add-account sheet: signing in, the default, removing one, alerts. */
class AccountsTest {
    private val google = OAuthConfig.make("123-abc.apps.googleusercontent.com", "", "com.googleusercontent.apps.123-abc")

    private fun app(engine: FakeEngine, scope: TestScope) = Fixture.app(engine, scope, google).also { it.start() }

    @Test fun signingInWaitsForThePageAndClosingItCancels() = runTest {
        val engine = FakeEngine(listOf(Fixture.imap.copy(isDefault = true)))
        val app = app(engine, this)
        app.addAccount(AddAccountStart.Providers)
        app.signIn(OAuthProvider.Google)
        assertTrue(app.state.value.isSigningIn)
        assertTrue("beginGoogle new" in engine.calls)

        // Back in front before the page was opened: nothing to cancel yet.
        app.signInPageClosed()
        assertTrue(app.state.value.isSigningIn)

        app.signInPageOpened()
        app.signInPageClosed()
        assertFalse(app.state.value.isSigningIn)
        assertTrue("cancel r1" in engine.calls)
        // Closing the page is no failure, and the sheet stays.
        assertNull(app.state.value.alert)
        assertEquals(AddAccountStart.Providers, app.state.value.addingAccount)

        // Its answer after that is taken by nobody.
        app.finishSignIn("com.googleusercontent.apps.123-abc:/oauth2redirect?code=late")
        assertFalse(engine.calls.any { it.startsWith("finishGoogle") })
    }

    @Test fun theAnswerAddsTheAccountAndClosesTheSheet() = runTest {
        val engine = FakeEngine(listOf(Fixture.imap.copy(isDefault = true)))
        val app = app(engine, this)
        app.addAccount(AddAccountStart.Providers)
        app.signIn(OAuthProvider.Google)
        app.signInPageOpened()
        app.finishSignIn("com.googleusercontent.apps.123-abc:/oauth2redirect?code=ok")
        // The activity comes back in front after the answer: no cancel.
        app.signInPageClosed()

        val state = app.state.value
        assertTrue("finishGoogle r1" in engine.calls)
        assertFalse("cancel r1" in engine.calls)
        assertFalse(state.isSigningIn)
        assertNull(state.addingAccount)
        assertEquals("added", state.accountId)
        assertEquals(Phase.SignedIn, state.phase)
    }

    @Test fun signingInAgainNamesTheAccount() = runTest {
        val engine = FakeEngine(listOf(Fixture.gmail))
        val app = app(engine, this)
        app._state.value = app.state.value.copy(signedOut = setOf("g1"))
        app.signIn(OAuthProvider.Google, again = "g1")
        assertTrue("beginGoogle g1" in engine.calls)
    }

    @Test fun aRefusedSignInIsAnAlertAndAPageThatCannotOpenToo() = runTest {
        val engine = FakeEngine(listOf(Fixture.gmail))
        val app = app(engine, this)
        engine.fail("finishGoogleSignIn", NimbraException.SignedOut(null))
        app.signIn(OAuthProvider.Google)
        app.signInPageOpened()
        app.finishSignIn("com.googleusercontent.apps.123-abc:/oauth2redirect?code=no")
        assertEquals(MailError.SignedOut(null), app.state.value.alert)
        assertFalse(app.state.value.isSigningIn)
        // Nil is the address being added: no listed account is signed out.
        assertTrue(app.state.value.signedOut.isEmpty())

        app.dismissAlert()
        app.signIn(OAuthProvider.Google)
        app.signInPageFailed()
        assertEquals(MailError.Worded(R.string.sign_in_page_failed), app.state.value.alert)
        assertFalse(app.state.value.isSigningIn)
    }

    @Test fun aSignInWithoutAClientIdSaysSo() = runTest {
        val app = Fixture.app(FakeEngine(), this).also { it.start() }
        app.signIn(OAuthProvider.Microsoft)
        assertEquals(MailError.NotConfigured(OAuthProvider.Microsoft), app.state.value.alert)
        assertFalse(app.state.value.isSigningIn)
    }

    @Test fun welcomeOpensAnotherAddressAndTheSheetCloses() = runTest {
        val app = Fixture.app(FakeEngine(), this).also { it.start() }
        assertEquals(Phase.Welcome, app.state.value.phase)
        app.addAccount(AddAccountStart.OtherAddress)
        assertEquals(AddAccountStart.OtherAddress, app.state.value.addingAccount)
        app.closeAddAccount()
        assertNull(app.state.value.addingAccount)
    }

    @Test fun theDefaultAccountIsTheEnginesAndRemovingTheLastGoesToWelcome() = runTest {
        val engine = FakeEngine(listOf(Fixture.gmail, Fixture.imap))
        val app = app(engine, this)
        assertEquals("g1", app.state.value.accountId)

        app.sendNewMessagesFrom("i1")
        assertTrue("default i1" in engine.calls)
        assertTrue(app.state.value.accounts.first { it.id == "i1" }.isDefault)

        app.removeAccount("g1")
        assertEquals(listOf("i1"), app.state.value.accounts.map { it.id })
        assertEquals("i1", app.state.value.accountId)
        assertTrue(app.state.value.listings.keys.none { it.accountId == "g1" })

        app.removeAccount("i1")
        assertEquals(Phase.Welcome, app.state.value.phase)
    }

    @Test fun offlineIsNeverAnAlertAndASignedOutAccountIsNamed() = runTest {
        val engine = FakeEngine(listOf(Fixture.gmail, Fixture.imap))
        val app = app(engine, this)
        app.handle(MailError.Offline, "g1", report = true)
        assertTrue(app.state.value.isOffline)
        assertNull(app.state.value.alert)

        app.handle(MailError.NeedsAppPassword("i1", com.riangle.nimbra.core.AppPasswordProvider.YAHOO), "g1", report = false)
        assertEquals(setOf("i1"), app.state.value.signedOut)
        assertNull(app.state.value.alert)

        // An id the engine names but the app does not list falls back to the account asked.
        app.handle(MailError.SignedOut("gone"), "g1", report = true)
        assertEquals(setOf("i1", "g1"), app.state.value.signedOut)
        assertEquals(MailError.SignedOut("gone"), app.state.value.alert)
    }
}
