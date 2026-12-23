package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.Discovery
import com.riangle.nimbra.core.JmapDiscovery
import com.riangle.nimbra.core.MailServer
import com.riangle.nimbra.core.MailServers
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ServerSecurity
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Another address choosing an API token for an address with a JMAP server, as iOS's `JmapTests`. */
class JmapTest {
    private val fastmail = JmapDiscovery("https://api.fastmail.com/jmap/session", fastmail = true)

    private fun sample(scope: TestScope) = Fixture.app(SampleEngine(), scope)

    @Test fun theSampleMailKnowsFastmailsOwnDomainsWithoutTheNetwork() {
        assertTrue(SampleEngine.isFastmailAddress("ana@fastmail.com"))
        assertTrue(SampleEngine.isFastmailAddress(" Ana@FastMail.FM. "))
        assertFalse(SampleEngine.isFastmailAddress("ana@notfastmail.com"))
        assertFalse(SampleEngine.isFastmailAddress("fastmail.com"))
    }

    @Test fun aFastmailAccountIsOneOnFastmailsServerOverJmap() {
        assertTrue(Account("j1", "team@doccupine.com", AccountKind.JMAP, false, emptyList(), fastmail = true).isFastmail)
        assertFalse(Account("j2", "ana@fastmail.com", AccountKind.JMAP, false, emptyList()).isFastmail)
        // Fastmail over IMAP stays an IMAP account.
        assertFalse(Account("i1", "ana@fastmail.com", AccountKind.IMAP, false, emptyList(), fastmail = true).isFastmail)
    }

    @Test fun aFastmailAddressAsksForAnAPITokenOnTheSampleEngine() = runTest {
        val app = sample(this)
        app.start()
        val setup = Fixture.setup()
        setup.email = "ana@fastmail.com"
        assertFalse(setup.usesToken)
        setup.lookUpJmap(app)
        assertTrue(setup.usesToken)
        assertTrue(setup.isFastmail)
        assertFalse(setup.canSubmit)
        setup.password = "a password"
        assertFalse(setup.canSubmit)
        setup.token = "fmu1-token"
        assertTrue(setup.canSubmit)

        // The sample mail signs in to nothing: the token is what was tried.
        setup.submit(app)
        assertFalse(setup.isDone)
        assertEquals(ImapSetup.Notice.Refused(PasswordRefusal(Words.Verbatim("The sample mail has no sign-in."))), setup.notice)
    }

    @Test fun anAddressWithoutAJmapServerKeepsThePassword() = runTest {
        val app = sample(this)
        app.start()
        val setup = Fixture.setup()
        setup.email = "ana@example.org"
        setup.lookUpJmap(app)
        assertFalse(setup.usesToken)
        setup.password = "app-password"
        assertTrue(setup.canSubmit)
    }

    @Test fun theTokenAddsAJmapAccountKnownAsFastmail() = runTest {
        val engine = FakeEngine()
        engine.jmap = fastmail
        val app = Fixture.app(engine, this)
        app.start()
        val setup = Fixture.setup()
        setup.email = " team@doccupine.com "
        setup.lookUpJmap(app)
        assertTrue(setup.isFastmail)
        setup.token = "  fmu1-token\n"
        setup.submit(app)

        assertTrue(setup.isDone)
        assertTrue("addJmap team@doccupine.com https://api.fastmail.com/jmap/session" in engine.calls)
        assertFalse(engine.calls.any { it.startsWith("addImap") || it.startsWith("discover ") })
        assertEquals("fmu1-token", engine.token)
        assertEquals(Phase.SignedIn, app.state.value.phase)
        val added = app.state.value.accounts.first { it.id == "added" }
        assertEquals(AccountKind.JMAP, added.kind)
        assertTrue(added.isFastmail)
    }

    @Test fun anotherOrganizationsServerIsAskedAboutBeforeThePasswordGoes() = runTest {
        val engine = FakeEngine()
        engine.jmap = JmapDiscovery("https://mail.other.net/jmap", fastmail = false, foreignHost = "mail.other.net")
        val app = Fixture.app(engine, this)
        app.start()
        val setup = Fixture.setup()
        setup.email = "Ana@example.org"
        setup.password = "pass word"
        setup.submit(app)

        assertFalse(setup.isDone)
        assertNull(engine.token)
        val offer = setup.confirming!!
        assertEquals(Words.Resource(R.string.jmap_foreign_host, listOf("example.org", "mail.other.net")), offer.message)
        // "Not now", then Sign in again: asked again.
        setup.confirming = null
        setup.submit(app)
        assertNull(engine.token)
        assertEquals(offer, setup.confirming)

        setup.useCertificateName(offer, app)
        assertTrue(setup.isDone)
        assertEquals("pass word", engine.token)
        assertTrue("addJmapPassword Ana@example.org https://mail.other.net/jmap" in engine.calls)
    }

    @Test fun aYesToAnotherServerIsForItsAddressOnly() = runTest {
        val engine = FakeEngine()
        engine.jmap = JmapDiscovery("https://mail.other.net/jmap", fastmail = false, foreignHost = "mail.other.net")
        engine.fail("addJmapPasswordAccount", NimbraException.Invalid("Check the password."))
        val app = Fixture.app(engine, this)
        app.start()
        val setup = Fixture.setup()
        setup.email = "ana@example.org"
        setup.password = "wrong"
        setup.submit(app)
        setup.useCertificateName(setup.confirming!!, app)
        assertFalse(setup.isDone)
        setup.email = "ben@third.example"
        setup.submit(app)
        assertEquals("third.example", setup.confirming?.asked)
        assertEquals(1, engine.calls.count { it.startsWith("addJmapPassword") })
    }

    @Test fun anotherJmapServerSignsInWithThePasswordAsTyped() = runTest {
        val engine = FakeEngine()
        engine.jmap = JmapDiscovery("https://mail.example.org/.well-known/jmap", fastmail = false)
        val app = Fixture.app(engine, this)
        app.start()
        val setup = Fixture.setup()
        setup.email = "ana@example.org"
        setup.lookUpJmap(app)
        assertTrue(setup.usesJmapPassword)
        assertFalse(setup.usesToken)
        assertFalse(setup.canSubmit)
        setup.password = " pass word "
        assertTrue(setup.canSubmit)
        setup.submit(app)

        assertTrue(setup.isDone)
        assertTrue("addJmapPassword ana@example.org https://mail.example.org/.well-known/jmap" in engine.calls)
        assertFalse(engine.calls.any { it.startsWith("addImap") || it.startsWith("addJmap ") })
        // A password is kept as typed, spaces and all.
        assertEquals(" pass word ", engine.token)

        // Use IMAP instead: the same password goes to the servers.
        val imap = Fixture.setup()
        imap.email = "bo@example.org"
        imap.lookUpJmap(app)
        imap.choosePassword()
        assertFalse(imap.usesJmapPassword)
        assertFalse(imap.usesToken)
    }

    @Test fun aRefusedJmapPasswordSaysTheEnginesWords() = runTest {
        val engine = FakeEngine()
        engine.jmap = JmapDiscovery("https://mail.example.org/.well-known/jmap", fastmail = false)
        engine.fail("addJmapPasswordAccount", NimbraException.Invalid("The server did not take that password."))
        val app = Fixture.app(engine, this)
        app.start()
        val setup = Fixture.setup()
        setup.email = "ana@example.org"
        setup.lookUpJmap(app)
        setup.password = "wrong"
        setup.submit(app)
        assertEquals(ImapSetup.Notice.Refused(PasswordRefusal(Words.Verbatim("The server did not take that password."))), setup.notice)
    }

    @Test fun signingInBeforeTheAddressWasAskedAboutTurnsToTheToken() = runTest {
        val engine = FakeEngine()
        engine.jmap = fastmail
        val app = Fixture.app(engine, this)
        app.start()
        val setup = Fixture.setup()
        setup.email = "team@doccupine.com"
        setup.password = "fastmail password"
        setup.submit(app)

        assertEquals(ImapSetup.Notice.UseToken, setup.notice)
        assertTrue(setup.usesToken)
        assertFalse(setup.isDone)
        assertFalse(engine.calls.any { it.startsWith("addImap") || it.startsWith("addJmap") })
    }

    @Test fun aPasswordStaysAChoiceOverIMAP() = runTest {
        val engine = FakeEngine()
        engine.jmap = fastmail
        engine.discovery = Discovery.Servers(
            MailServers(
                "ana@fastmail.com",
                MailServer("imap.fastmail.com", 993u, ServerSecurity.TLS),
                MailServer("smtp.fastmail.com", 465u, ServerSecurity.TLS),
            ),
        )
        val app = Fixture.app(engine, this)
        app.start()
        val setup = Fixture.setup()
        setup.email = "ana@fastmail.com"
        setup.lookUpJmap(app)
        assertTrue(setup.usesToken)
        setup.choosePassword()
        assertFalse(setup.usesToken)
        setup.password = "app-password"
        setup.submit(app)

        assertTrue(setup.isDone)
        assertTrue("addImap ana@fastmail.com imap.fastmail.com:993 smtp.fastmail.com:465 ana@fastmail.com" in engine.calls)
        assertFalse(engine.calls.any { it.startsWith("addJmap") })
        assertEquals(AccountKind.IMAP, app.state.value.accounts.first { it.id == "added" }.kind)
    }

    @Test fun aRefusedTokenSaysWhyAndKeepsNothing() = runTest {
        val engine = FakeEngine()
        engine.jmap = fastmail
        engine.fail("addJmapAccount", NimbraException.Invalid("That API token may not send mail. Give it Email submission access."))
        val app = Fixture.app(engine, this)
        app.start()
        val setup = Fixture.setup()
        setup.email = "team@doccupine.com"
        setup.lookUpJmap(app)
        setup.token = "fmu1-token"
        setup.submit(app)

        assertFalse(setup.isDone)
        assertEquals(
            ImapSetup.Notice.Refused(PasswordRefusal(Words.Verbatim("That API token may not send mail. Give it Email submission access."))),
            setup.notice,
        )
        assertTrue(app.state.value.accounts.isEmpty())
    }

    @Test fun anOfflineTokenSaysToTryAgain() = runTest {
        val engine = FakeEngine()
        engine.jmap = fastmail
        engine.fail("addJmapAccount", NimbraException.Offline())
        val app = Fixture.app(engine, this)
        app.start()
        val setup = Fixture.setup()
        setup.email = "team@doccupine.com"
        setup.lookUpJmap(app)
        setup.token = "fmu1-token"
        setup.submit(app)
        assertEquals(ImapSetup.Notice.Failed(Words.Resource(R.string.imap_token_offline)), setup.notice)
    }

    @Test fun anotherAddressDropsTheTokenUntilItIsAskedAbout() = runTest {
        val engine = FakeEngine()
        engine.jmap = fastmail
        val app = Fixture.app(engine, this)
        app.start()
        val setup = Fixture.setup()
        setup.email = "ana@fastmail.com"
        setup.lookUpJmap(app)
        assertTrue(setup.usesToken)
        setup.email = "ana@example.org"
        assertFalse(setup.usesToken)
    }

    // Sign in again

    @Test fun aNewTokenSignsAJmapAccountInAgain() = runTest {
        val jmap = Account("j1", "ana@fastmail.com", AccountKind.JMAP, true, emptyList(), fastmail = true)
        val engine = FakeEngine(listOf(jmap))
        val app = Fixture.app(engine, this)
        app.start()
        app._state.value = app.state.value.copy(signedOut = setOf("j1"))

        engine.fail("updateJmapToken", NimbraException.Invalid("Fastmail did not take that API token."))
        assertEquals(PasswordRefusal(Words.Verbatim("Fastmail did not take that API token.")), app.updateJmapToken("j1", "revoked"))
        assertTrue("j1" in app.state.value.signedOut)

        engine.fail("updateJmapToken", NimbraException.SignedOut("j1"))
        assertEquals(PasswordRefusal(Words.Resource(R.string.imap_token_refused)), app.updateJmapToken("j1", "revoked"))

        assertNull(app.updateJmapToken("j1", " fmu1-new "))
        assertTrue("updateJmapToken j1" in engine.calls)
        assertEquals("fmu1-new", engine.token)
        assertFalse("j1" in app.state.value.signedOut)
    }

    @Test fun anotherJmapServersAccountSignsInAgainWithThePasswordAsTyped() = runTest {
        val jmap = Account("j2", "ana@example.org", AccountKind.JMAP, true, emptyList(), jmapPassword = true)
        val engine = FakeEngine(listOf(jmap))
        val app = Fixture.app(engine, this)
        app.start()
        app._state.value = app.state.value.copy(signedOut = setOf("j2"))

        engine.fail("updateJmapToken", NimbraException.SignedOut("j2"))
        assertEquals(PasswordRefusal.of(MailError.SignedOut("j2")), app.updateJmapToken("j2", "old"))

        assertNull(app.updateJmapToken("j2", " new pass "))
        assertEquals(" new pass ", engine.token)
        assertFalse("j2" in app.state.value.signedOut)
    }
}
