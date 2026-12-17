package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.AppPasswordProvider
import com.riangle.nimbra.core.Discovery
import com.riangle.nimbra.core.JmapDiscovery
import com.riangle.nimbra.core.MailServer
import com.riangle.nimbra.core.MailServers
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ServerSecurity
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 10 · IMAP setup, as the iOS app's `ImapSetupTests`. */
class ImapSetupTest {
    private fun filled() = Fixture.setup().apply {
        email = "ana@example.org"
        password = "app-password"
    }

    private fun servers(user: String, imap: String, smtp: String, smtpPort: Int = 465, smtpSecurity: ServerSecurity = ServerSecurity.TLS) =
        MailServers(user, MailServer(imap, 993u, ServerSecurity.TLS), MailServer(smtp, smtpPort.toUShort(), smtpSecurity))

    @Test fun needsAnAddressAndAPassword() {
        val setup = Fixture.setup()
        assertFalse(setup.canSubmit)
        setup.email = "ana at example"
        setup.password = "x"
        assertFalse(setup.canSubmit)
        setup.email = "ana@example.org"
        assertTrue(setup.canSubmit)
    }

    @Test fun foundServersAreUsedAtOnce() = runTest {
        val engine = FakeEngine()
        engine.discovery = Discovery.Servers(servers("ana@example.org", "imap.example.org", "smtp.example.org", 587, ServerSecurity.START_TLS))
        val app = Fixture.app(engine, this)
        app.start()
        val setup = filled()
        setup.submit(app)
        assertTrue(setup.isDone)
        assertTrue("addImap ana@example.org imap.example.org:993 smtp.example.org:587 ana@example.org" in engine.calls)
        assertEquals(Phase.SignedIn, app.state.value.phase)
        assertEquals("added", app.state.value.accountId)
    }

    @Test fun unknownServersAreTypedIn() = runTest {
        val engine = FakeEngine()
        val app = Fixture.app(engine, this)
        app.start()
        val setup = filled()
        setup.submit(app)
        assertEquals(ImapSetup.Step.Servers, setup.step)
        assertEquals(ImapSetup.Notice.NotFound, setup.notice)
        assertEquals("imap.example.org", setup.incoming.suggestion)
        assertEquals("imap.example.org", setup.servers.imap.host)
        assertEquals(465, setup.servers.smtp.port.toInt())
        assertEquals("ana@example.org", setup.servers.username)

        setup.username = "ana"
        setup.outgoing = setup.outgoing.copy(host = "mail.example.org").secured(ServerSecurity.START_TLS)
        setup.submit(app)
        assertTrue("addImap ana@example.org imap.example.org:993 mail.example.org:587 ana" in engine.calls)
        assertTrue(setup.isDone)
    }

    @Test fun aRefusedPasswordSaysSo() = runTest {
        val engine = FakeEngine()
        engine.discovery = Discovery.Servers(servers("ana@example.org", "imap.example.org", "smtp.example.org"))
        engine.fail("addImapAccount", NimbraException.SignedOut(null))
        val app = Fixture.app(engine, this)
        app.start()
        val setup = filled()
        setup.submit(app)
        assertFalse(setup.isDone)
        assertEquals(ImapSetup.Step.Form, setup.step)
        assertEquals(ImapSetup.Notice.Refused(PasswordRefusal(Words.Resource(R.string.imap_password_refused))), setup.notice)
        // An address being added is no account signed out.
        assertTrue(app.state.value.signedOut.isEmpty())
    }

    @Test fun theGmailFormAsksForNoJmapServerAndAddsOverImap() = runTest {
        val engine = FakeEngine()
        // A JMAP server would be found, were it asked: the Gmail form never asks.
        engine.jmap = JmapDiscovery("https://mail.example.org/.well-known/jmap", fastmail = false)
        engine.discovery = Discovery.Google(servers("ana@gmail.com", "imap.gmail.com", "smtp.gmail.com"))
        val app = Fixture.app(engine, this)
        app.start()
        val setup = Fixture.setup(gmail = true)
        setup.email = "ana@gmail.com"
        setup.lookUpJmap(app)
        assertNull(setup.jmapEmail)
        assertFalse(setup.usesJmap)
        setup.password = "abcd efgh ijkl mnop"
        setup.submit(app)

        assertTrue(setup.isDone)
        assertFalse(engine.calls.any { it.startsWith("discoverJmap") })
        assertTrue("addImap ana@gmail.com imap.gmail.com:993 smtp.gmail.com:465 ana@gmail.com" in engine.calls)
    }

    @Test fun aGoogleAddressTakesAnAppPassword() = runTest {
        val engine = FakeEngine()
        engine.discovery = Discovery.Google(servers("ana@gmail.com", "imap.gmail.com", "smtp.gmail.com"))
        engine.fail("addImapAccount", NimbraException.NeedsAppPassword(null, AppPasswordProvider.GOOGLE))
        val app = Fixture.app(engine, this)
        app.start()
        val setup = Fixture.setup()
        setup.email = " ana@gmail.com "
        setup.password = "google account password"
        setup.submit(app)
        assertFalse(setup.isDone)
        assertEquals(ImapSetup.Step.Form, setup.step)
        assertEquals(
            ImapSetup.Notice.Refused(
                PasswordRefusal(Words.Resource(R.string.imap_app_password_google), "https://nimbra.me/help/app-passwords#gmail"),
            ),
            setup.notice,
        )

        // As Google shows it: the engine takes the spaces out, not the app.
        setup.password = "abcd efgh ijkl mnop"
        setup.submit(app)
        assertTrue(setup.isDone)
        assertTrue("addImap ana@gmail.com imap.gmail.com:993 smtp.gmail.com:465 ana@gmail.com" in engine.calls)
        assertEquals("abcd efgh ijkl mnop", engine.password)
        assertEquals(Phase.SignedIn, app.state.value.phase)
    }

    @Test fun microsoftGoesBackToItsSignIn() = runTest {
        val engine = FakeEngine()
        engine.discovery = Discovery.NeedsOAuth("Microsoft")
        val app = Fixture.app(engine, this)
        app.start()
        val setup = filled()
        setup.email = "ana@outlook.com"
        setup.submit(app)
        assertEquals(ImapSetup.Notice.Failed(Words.Resource(R.string.imap_needs_microsoft)), setup.notice)
        assertFalse(engine.calls.any { it.startsWith("addImap") })
    }

    @Test fun anotherOAuthProviderIsNamed() = runTest {
        val engine = FakeEngine()
        engine.discovery = Discovery.NeedsOAuth("Example Mail")
        val app = Fixture.app(engine, this)
        app.start()
        val setup = filled()
        setup.submit(app)
        assertEquals(ImapSetup.Notice.Failed(Words.Resource(R.string.imap_needs_oauth, listOf("Example Mail"))), setup.notice)
    }

    @Test fun offlineSaysToCheckTheConnectionAndTheServer() = runTest {
        val engine = FakeEngine()
        engine.fail("discoverServers", NimbraException.Offline())
        val app = Fixture.app(engine, this)
        app.start()
        val setup = filled()
        setup.submit(app)
        assertEquals(ImapSetup.Notice.Failed(Words.Resource(R.string.imap_offline)), setup.notice)
    }

    @Test fun enteringTheServersSuggestsTheDomainsAndGoesBack() {
        val setup = filled()
        setup.enterServers()
        assertEquals(ImapSetup.Step.Servers, setup.step)
        assertTrue(setup.usesPassword)
        assertEquals("smtp.example.org", setup.outgoing.suggestion)
        setup.backToForm()
        assertEquals(ImapSetup.Step.Form, setup.step)
        assertNull(setup.notice)
    }

    @Test fun anICloudCustomDomainAsksForTheICloudAddress() = runTest {
        val engine = FakeEngine()
        engine.discovery = Discovery.Servers(servers("ana@doccupine.com", "imap.mail.me.com", "smtp.mail.me.com", 587, ServerSecurity.START_TLS))
        engine.fail("addImapAccount", NimbraException.NeedsAppPassword(null, AppPasswordProvider.APPLE))
        val app = Fixture.app(engine, this)
        app.start()
        val setup = Fixture.setup()
        setup.email = "ana@doccupine.com"
        setup.password = "app-specific"
        setup.submit(app)
        assertEquals(ImapSetup.Step.Servers, setup.step)
        assertTrue(setup.asksICloudAddress)
        assertEquals("", setup.username)
        assertEquals("imap.mail.me.com", setup.incoming.host)
        assertEquals(
            ImapSetup.Notice.Refused(
                PasswordRefusal(Words.Resource(R.string.imap_icloud_custom_domain), "https://nimbra.me/help/app-passwords#icloud"),
            ),
            setup.notice,
        )
    }

    @Test fun iCloudWantsItsAddressOnlyForAnOwnDomainUnderItsOwnName() {
        val apple = MailError.NeedsAppPassword(null, AppPasswordProvider.APPLE)
        assertTrue(ImapSetup.iCloudWantsItsAddress(apple, "Ana@Doccupine.com", "ana@doccupine.com"))
        assertTrue(ImapSetup.iCloudWantsItsAddress(apple, "ana@doccupine.com", "ana"))
        assertFalse(ImapSetup.iCloudWantsItsAddress(apple, "ana@doccupine.com", "ana@icloud.com"))
        assertFalse(ImapSetup.iCloudWantsItsAddress(apple, "ana@icloud.com", "ana@icloud.com"))
        assertFalse(ImapSetup.iCloudWantsItsAddress(MailError.SignedOut(null), "ana@doccupine.com", "ana"))
    }

    @Test fun securityMovesTheUsualPortAlong() {
        var server = ServerFields(ServerFields.Role.Imap)
        assertEquals(993, server.port)
        server = server.secured(ServerSecurity.START_TLS)
        assertEquals(143, server.port)
        server = server.copy(port = 1143).secured(ServerSecurity.TLS)
        assertEquals(1143, server.port)
    }

    @Test fun anAppPasswordSaysHowPerProvider() {
        val cases = listOf(
            Triple(AppPasswordProvider.GOOGLE, R.string.imap_app_password_google, "gmail"),
            Triple(AppPasswordProvider.YAHOO, R.string.imap_app_password_yahoo, "yahoo"),
            Triple(AppPasswordProvider.AOL, R.string.imap_app_password_aol, "aol"),
            Triple(AppPasswordProvider.APPLE, R.string.imap_app_password_apple, "icloud"),
        )
        for ((provider, message, section) in cases) {
            val refusal = PasswordRefusal.of(MailError.NeedsAppPassword(null, provider))
            assertEquals(Words.Resource(message), refusal.message)
            assertEquals("https://nimbra.me/help/app-passwords#$section", refusal.help)
        }
    }

    @Test fun onlyAnAppPasswordHasTheLink() {
        for (error in listOf(MailError.SignedOut(null), MailError.Offline, MailError.Failed("The server closed the connection."))) {
            assertNull(error.appPasswordHelp)
            assertNull(PasswordRefusal.of(error).help)
        }
        assertEquals(Words.Verbatim("The server closed the connection."), PasswordRefusal.of(MailError.Failed("The server closed the connection.")).message)
    }

    @Test fun aYahooPasswordIsRefusedWithTheLink() = runTest {
        val engine = FakeEngine()
        engine.discovery = Discovery.Servers(servers("ana@yahoo.com", "imap.mail.yahoo.com", "smtp.mail.yahoo.com"))
        engine.fail("addImapAccount", NimbraException.NeedsAppPassword(null, AppPasswordProvider.YAHOO))
        val app = Fixture.app(engine, this)
        app.start()
        val setup = Fixture.setup()
        setup.email = "ana@yahoo.com"
        setup.password = "yahoo account password"
        setup.submit(app)
        assertFalse(setup.isDone)
        assertEquals(
            ImapSetup.Notice.Refused(
                PasswordRefusal(Words.Resource(R.string.imap_app_password_yahoo), "https://nimbra.me/help/app-passwords#yahoo"),
            ),
            setup.notice,
        )
    }

    @Test fun aNewPasswordSignsAnImapAccountInAgain() = runTest {
        val engine = FakeEngine(listOf(Fixture.imap.copy(isDefault = true)))
        val app = Fixture.app(engine, this)
        app.start()
        app._state.value = app.state.value.copy(signedOut = setOf("i1"))

        engine.fail("updateImapPassword", NimbraException.NeedsAppPassword("i1", AppPasswordProvider.AOL))
        val refused = app.updateImapPassword("i1", "old")
        assertEquals(PasswordRefusal(Words.Resource(R.string.imap_app_password_aol), "https://nimbra.me/help/app-passwords#aol"), refused)
        assertTrue("i1" in app.state.value.signedOut)

        engine.fail("updateImapPassword", NimbraException.Offline())
        assertEquals(PasswordRefusal(Words.Resource(R.string.imap_offline)), app.updateImapPassword("i1", "new"))
        assertTrue(app.state.value.isOffline)

        assertNull(app.updateImapPassword("i1", " new pass "))
        assertEquals(" new pass ", engine.password)
        assertFalse("i1" in app.state.value.signedOut)
        assertFalse(app.state.value.isOffline)
    }

    @Test fun signingInAgainBringsEveryAccountUpToDate() = runTest {
        val engine = FakeEngine(listOf(Fixture.imap.copy(isDefault = true), Fixture.gmail.copy(isDefault = false)))
        val app = Fixture.app(engine, this)
        app.start()
        engine.calls.clear()

        assertNull(app.updateImapPassword("i1", "new"))
        assertTrue(engine.calls.any { it.startsWith("refreshMailbox i1") })
        assertTrue(engine.calls.any { it.startsWith("refreshMailbox g1") })

        engine.calls.clear()
        assertNull(app.updateJmapToken("i1", "token"))
        assertTrue(engine.calls.any { it.startsWith("refreshMailbox g1") })
    }
}
