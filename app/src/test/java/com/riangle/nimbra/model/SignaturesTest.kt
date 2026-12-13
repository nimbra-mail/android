package com.riangle.nimbra.model

import androidx.compose.ui.text.LinkAnnotation
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.Alias
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.SignatureInfo
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.model
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Signatures and the addresses an account sends from, as Settings keeps them (iOS:
 * SettingsTests' signatures and signature HTML, AliasesTests' Settings and Gmail's Send mail as).
 */
class SignaturesTest {
    private suspend fun started(engine: SignaturesEngine, scope: TestScope): AppModel = model(engine, scope).also { it.start() }

    // Signatures

    @Test fun signaturesAreAddedChangedMadeDefaultAndDeleted() = runTest {
        val engine = SignaturesEngine(FakeEngine(listOf(gmail)))
        val app = started(engine, this)

        assertNotNull(app.saveSignature(null, "g1", "Work", "<div>Ana</div>", isDefault = true))
        var work = app.state.value.signatures["g1"]!!.first()
        assertEquals("Work", work.name)
        assertEquals("<div>Ana</div>", work.html)
        assertTrue(work.isDefault)

        assertNotNull(app.saveSignature(null, "g1", "Short", "<div>A</div>", isDefault = true))
        val short = app.state.value.signatures["g1"]!!.first { it.name == "Short" }
        work = app.state.value.signatures["g1"]!!.first { it.name == "Work" }
        assertTrue(short.isDefault)
        assertFalse(work.isDefault)

        assertNotNull(app.saveSignature(short.id, "g1", "Short", "<div>B</div>", isDefault = false))
        assertTrue("setDefaultSignature g1 none" in engine.base.calls)
        assertFalse(app.state.value.signatures["g1"]!!.any { it.isDefault })
        assertEquals("<div>B</div>", app.state.value.signatures["g1"]!!.first { it.id == short.id }.html)

        assertTrue(app.deleteSignature(work))
        assertEquals(listOf("Short"), app.state.value.signatures["g1"]!!.map { it.name })
    }

    @Test fun aRefusedSignatureSaysWhy() = runTest {
        val engine = SignaturesEngine(FakeEngine(listOf(gmail)))
        val app = started(engine, this)
        engine.base.fail("addSignature", NimbraException.Invalid("An account can have 20 signatures."))
        assertNull(app.saveSignature(null, "g1", "Too many", "", isDefault = false))
        assertTrue(app.state.value.signatures["g1"]!!.isEmpty())
        assertNotNull(app.state.value.alert)
    }

    @Test fun aRemovedAccountForgetsItsSignatures() = runTest {
        val engine = SignaturesEngine(FakeEngine(listOf(gmail, imap)))
        engine.signatureLists["g1"] = mutableListOf(SignatureInfo("s1", "g1", "Work", "<div>Ana</div>", true))
        val app = started(engine, this)
        app.loadSignatures("g1")
        assertTrue(app.removeAccountInSettings("g1"))
        assertNull(app.state.value.signatures["g1"])
    }

    // Signature HTML

    @Test fun formattedTextIsReadFromHtml() {
        val html = """<div>Ana <b>Lima</b></div><div><br></div><div><a href="https://nimbra.me">nimbra.me</a> &amp; <i>more</i> <u>here</u></div>"""
        val parsed = SignatureHTML.text(html)
        assertTrue(parsed.isComplete)
        assertEquals("Ana Lima\n\nnimbra.me & more here", parsed.text.text)
        val link = parsed.text.getLinkAnnotations(0, parsed.text.length).single().item as LinkAnnotation.Url
        assertEquals("https://nimbra.me", link.url)
    }

    @Test fun htmlTheTextEditorCannotKeepIsSaidSo() {
        assertFalse(SignatureHTML.text("""<div><img src="https://x.y/a.png" alt="Logo"></div>""").isComplete)
        assertFalse(SignatureHTML.text("<ul><li>One</li></ul>").isComplete)
        val preview = SignatureHTML.text("""<div>Hi</div><img src="https://x.y/a.png" alt="Logo">""", preview = true)
        assertEquals("Hi\nImage: Logo", preview.text.text)
    }

    @Test fun scriptsAndUnsafeLinksAreLeftOut() {
        val parsed = SignatureHTML.text("""<div><script>alert(1)</script><a href="javascript:alert(1)">x</a> &lt;b&gt;</div>""")
        assertEquals("x <b>", parsed.text.text)
        assertTrue(parsed.text.getLinkAnnotations(0, parsed.text.length).isEmpty())
        assertEquals("&lt;b&gt; &amp; &quot;", SignatureHTML.escape("<b> & \"", quotes = true))
    }

    @Test fun typedLinksGetASafeScheme() {
        assertEquals("https://nimbra.me", SignatureHTML.link("nimbra.me"))
        assertEquals("mailto:ana@example.org", SignatureHTML.link("ana@example.org"))
        assertEquals("http://a.b", SignatureHTML.link("http://a.b"))
        assertNull(SignatureHTML.link("javascript:alert(1)"))
        assertNull(SignatureHTML.link("  "))
    }

    // Addresses

    @Test fun anAddedAddressIsOfferedAndARefusalSaysWhy() = runTest {
        val engine = SignaturesEngine(FakeEngine(listOf(imap)))
        val app = started(engine, this)
        assertEquals(AliasAdding.Refused("That is not an email address."), app.addAlias("nope", "", "i1"))
        assertNull(app.state.value.alert)
        assertEquals(AliasAdding.Added, app.addAlias(" hello@example.org ", " Ana ", "i1"))
        assertTrue("addAlias i1 hello@example.org Ana" in engine.base.calls)
        assertEquals(listOf(Alias("hello@example.org", "Ana", fromGmail = false)), app.state.value.accounts.first().aliases)
    }

    @Test fun aRemovedAliasLeavesTheComposerOnTheAccountsAddress() = runTest {
        val engine = SignaturesEngine(FakeEngine(listOf(imap)))
        val app = started(engine, this)
        app.addAlias("hello@example.org", "", "i1")
        val composer = Composer(Composer.Kind.New, "i1", FakeFunctions())
        composer.alias = app.state.value.accounts.first().aliases.first()
        app.present(composer)
        app.removeAlias("hello@example.org", "i1")
        assertTrue(app.state.value.accounts.first().aliases.isEmpty())
        assertNull(composer.alias)
    }

    @Test fun gmailsSendMailAsAddressesComeIn() = runTest {
        val engine = SignaturesEngine(FakeEngine(listOf(gmail, imap)))
        engine.gmailAliases["g1"] = listOf(info)
        val app = started(engine, this)
        app.refreshListedAliases()
        assertEquals(listOf(info), app.state.value.account("g1")!!.aliases)
        // Only Gmail and JMAP accounts are asked.
        assertFalse("refreshAliases i1" in engine.base.calls)
    }

    @Test fun theLaunchAsksForGmailsSendMailAsAddresses() = runTest {
        val engine = SignaturesEngine(FakeEngine(listOf(gmail, imap)))
        engine.gmailAliases["g1"] = listOf(info)
        val app = started(engine, this)
        assertEquals(listOf(info), app.state.value.account("g1")!!.aliases)
        assertEquals(listOf("refreshAliases g1"), engine.base.calls.filter { it.startsWith("refreshAliases") })
    }

    @Test fun anAliasIsTheUsersOwn() = runTest {
        val engine = SignaturesEngine(FakeEngine(listOf(gmail.copy(aliases = listOf(info)))))
        val app = started(engine, this)
        assertTrue(app.state.value.isOwnAddress("INFO@example.com"))
        assertEquals(listOf("ana@gmail.com", "info@example.com"), app.state.value.ownAddresses)
    }

    @Test fun onlyTypedAddressesAreRemovedHere() {
        assertTrue(info.isListed)
        assertFalse(Alias("a@b.co", "", fromGmail = false).isListed)
    }

    // Gmail's Send mail as

    @Test fun aNewMessageStartsFromGmailsDefaultAddressWithItsSignature() = runTest {
        val (app, engine) = gmailSendAs(this)
        engine.setAliasSignature("g1", "desk@example.com", false, "s2")
        app.startCompose()
        val composer = app.state.value.composer!!
        assertEquals("desk@example.com", composer.alias?.address)
        assertEquals("s2", composer.signature?.id)
    }

    @Test fun anotherAddressOfTheSameAccountTakesItsSignature() = runTest {
        val (app, engine) = gmailSendAs(this)
        engine.setAliasSignature("g1", "desk@example.com", false, null)
        val composer = Composer(Composer.Kind.New, "g1", FakeFunctions())
        composer.signature = Composer.Signature("s1", "<div>Ana</div>")
        app.present(composer)
        val desk = app.state.value.account("g1")!!.alias("desk@example.com")!!
        app.setFrom("g1", desk, composer)
        assertNull(composer.signature)
        app.setFrom("g1", null, composer)
        assertEquals("s1", composer.signature?.id)
        // One chosen in the composer stays.
        composer.signature = Composer.Signature("s2", "<div>Short</div>")
        app.setFrom("g1", app.state.value.account("g1")!!.alias("info@example.com"), composer)
        assertEquals("s2", composer.signature?.id)
    }

    @Test fun anAddressChoosesItsSignatureAndTakesGmailsIn() = runTest {
        val (app, engine) = gmailSendAs(this)
        app.loadSignatures("g1")
        val account = app.state.value.account("g1")!!
        assertEquals("hello@example.com", account.replyTo)
        assertEquals(true, account.alias("desk@example.com")?.unaligned)
        assertEquals(AddressSignature.AccountDefault, app.addressSignature("desk@example.com", account))
        assertEquals(AddressSignature.Signature("s1"), app.addressSignature("ana@gmail.com", account))

        app.setAddressSignature(AddressSignature.Signature("s2"), "desk@example.com", account)
        assertEquals(AddressSignature.Signature("s2"), app.addressSignature("desk@example.com", account))
        // The account's own address sets the account's default.
        app.setAddressSignature(AddressSignature.None, "ana@gmail.com", account)
        assertTrue("setDefaultSignature g1 none" in engine.base.calls)

        app.importGmailSignature("desk@example.com", "g1")
        val taken = app.state.value.signatures["g1"]!!.last()
        assertEquals(false, app.state.value.account("g1")!!.alias("desk@example.com")?.gmailSignature)
        assertEquals(AddressSignature.Signature(taken.id), app.addressSignature("desk@example.com", app.state.value.account("g1")!!))
    }

    @Test fun signaturesBeforeSettingsReadThemAreNotKnown() = runTest {
        val (app, _) = gmailSendAs(this)
        assertNull(app.addressSignature("ana@gmail.com", app.state.value.account("g1")!!))
    }

    @Test fun theSampleTypesInAndRemovesAddressesAndTakesGmailsSignature() {
        val engine = SampleEngine()
        val personal = SampleData.personal.id
        engine.addAlias(personal, "new@example.com", "Ana")
        assertTrue(engine.accounts().first { it.id == personal }.aliases.any { it.address == "new@example.com" })
        val refused = runCatching { engine.addAlias(personal, SampleData.personal.email, "") }.exceptionOrNull()
        assertTrue(refused is NimbraException.Invalid)
        engine.removeAlias(personal, "new@example.com")
        assertFalse(engine.accounts().first { it.id == personal }.aliases.any { it.address == "new@example.com" })

        val work = SampleData.work.id
        val id = engine.importGmailSignature(work, "luan@gjokaj.dev")
        assertEquals(id, engine.signatureFor(work, "luan@gjokaj.dev")?.id)
        assertEquals(false, engine.accounts().first { it.id == work }.aliases.first { it.address == "luan@gjokaj.dev" }.gmailSignature)
    }

    private companion object {
        val info = Alias("info@example.com", "Ana Info", fromGmail = true)

        /**
         * A Gmail account whose Gmail settings send new messages from desk@ (on another domain,
         * with a reply-to and a signature in Gmail), with two signatures.
         */
        suspend fun gmailSendAs(scope: TestScope): Pair<AppModel, SignaturesEngine> {
            val desk = Alias(
                "desk@example.com", "Desk", fromGmail = true, fromServer = false, relay = "",
                replyTo = "help@example.com", gmailDefault = true, gmailSignature = true, unaligned = true,
            )
            val account = Account(
                id = "g1", email = "ana@gmail.com", kind = AccountKind.GMAIL, isDefault = true, aliases = listOf(info, desk),
                replyTo = "hello@example.com", gmailSignature = true,
            )
            val engine = SignaturesEngine(FakeEngine(listOf(account)))
            engine.signatureLists["g1"] = mutableListOf(
                SignatureInfo("s1", "g1", "Work", "<div>Ana</div>", true),
                SignatureInfo("s2", "g1", "Short", "<div>Short</div>", false),
            )
            val app = model(engine, scope)
            app.start()
            return app to engine
        }
    }
}
