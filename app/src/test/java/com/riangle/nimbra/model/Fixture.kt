package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.OAuthConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/** Fixtures for the account tests: accounts, a model whose busy calls wait no time, IMAP setup. */
object Fixture {
    val gmail = Account("g1", "ana@gmail.com", AccountKind.GMAIL, true, emptyList())
    val imap = Account("i1", "ana@example.org", AccountKind.IMAP, false, emptyList())

    /** No client ids, unless a test gives them (a Google id makes its sign-in possible). */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun app(engine: MailEngine, scope: TestScope, oauth: OAuthConfig = OAuthConfig.make("", "", "x")) = AppModel(
        open = { EngineHost(engine, oauth, Dispatchers.Unconfined, sleep = {}) },
        scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
    )

    /** The engine's address check, roughly, as its library is not loaded on the JVM. */
    fun isAddress(text: String) = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(text.trim())

    fun setup(gmail: Boolean = false) = ImapSetup(gmail, ::isAddress)
}
