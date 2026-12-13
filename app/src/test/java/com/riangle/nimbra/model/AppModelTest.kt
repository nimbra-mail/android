package com.riangle.nimbra.model

import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.engine.OAuthProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppModelTest {
    private fun model(scope: TestScope) = AppModel(
        open = { EngineHost(SampleEngine(), OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = FakeFunctions()) },
        scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
    )

    @Test fun opensOnTheDefaultAccountsInbox() = runTest {
        val model = model(this)
        model.start()
        val state = model.state.value
        assertEquals(Phase.SignedIn, state.phase)
        assertEquals(SampleData.work.id, state.accountId)
        assertTrue(state.inboxHasSplit)
        val listing = state.inboxListing!!
        assertTrue(listing.isFresh)
        assertEquals(listOf("launch", "payout", "audit", "offsite", "issues", "website"), listing.threads.map { it.id })
        assertEquals(3, state.unreadCount(null))
    }

    @Test fun anEngineThatCannotOpenShowsWelcomeAndSaysWhy() = runTest {
        val model = AppModel(
            open = { throw MailError.Failed("The disk is full.") },
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
        )
        model.start()
        assertEquals(Phase.Welcome, model.state.value.phase)
        assertEquals(MailError.Failed("The disk is full."), model.state.value.alert)
    }

    @Test fun showsACategory() = runTest {
        val model = model(this)
        model.start()
        model.selectSplit(SplitCategory.UPDATES)
        val state = model.state.value
        assertEquals(listOf("payout", "issues"), state.inboxListing?.threads?.map { it.id })
        assertEquals(1, state.unreadCount(SplitCategory.UPDATES))
    }

    @Test fun opensAThread() = runTest {
        val model = model(this)
        model.start()
        val key = ThreadKey(SampleData.work.id, "launch")
        model.open(key)
        assertEquals(3, model.state.value.opened[key]?.messages?.size)
        // Opened, it counts as read (Preferences: at once).
        assertEquals(false, model.state.value.thread(key)?.unread)
        assertEquals("Q4 launch plan, final review", model.state.value.row(key)?.subject)
    }

    @Test fun signInWithoutAClientIdSaysSo() = runTest {
        val model = model(this)
        model.start()
        model.signIn(OAuthProvider.Google)
        assertEquals(MailError.NotConfigured(OAuthProvider.Google), model.state.value.alert)
    }

    @Test fun ignoresARedirectNobodyWaitsFor() = runTest {
        val model = model(this)
        model.start()
        model.finishSignIn("msauth.com.riangle.nimbra://auth?code=forged")
        assertEquals(false, model.state.value.isSigningIn)
        assertEquals(null, model.state.value.alert)
    }
}
