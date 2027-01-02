package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.DraftMessage
import com.riangle.nimbra.core.DraftStart
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.ReplyRef
import com.riangle.nimbra.core.SignatureInfo
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.model
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Writing: the HTML the engine builds and takes apart, addresses as chips, drafts that save
 * themselves, answers, drafts reopened and `mailto:` links (iOS: ComposeTests). No network.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ComposeTest {
    private val functions = FakeFunctions()

    private fun composer(kind: Composer.Kind = Composer.Kind.New, from: String = "g1") = Composer(kind, from, functions)

    // HTML

    @Test fun ccAndBccMayBeHiddenOnlyWhileBothAreEmpty() {
        val composer = composer()
        assertTrue(composer.ccAndBccAreEmpty)
        composer.typingBcc = "  "
        assertTrue(composer.ccAndBccAreEmpty)
        composer.typingCc = "ana@"
        assertFalse(composer.ccAndBccAreEmpty)
        composer.typingCc = ""
        composer.add("ben@example.com", Composer.Field.Bcc)
        assertFalse(composer.ccAndBccAreEmpty)
    }

    @Test fun aDraftsHtmlComesBackAsItWasWritten() {
        val written = "<div>Looks <b>great</b>, signing off.</div><div><ul><li>Slide 14</li></ul></div>"
        val signature = "<div>Luan Gjokaj</div><div>nimbra.me</div>"
        val html = functions.messageHtml(written, signature, "On Nov 26, Mira wrote:\n\nHi")
        val draft = DraftMessage(
            id = "d1", threadId = "", to = "mira@northwind.studio, Jonah <jonah@northwind.studio>", cc = "", bcc = "ana@northwind.studio",
            subject = "Re: Q4", body = "", quoted = "On Nov 26, Mira wrote:\n\nHi", html = html, attachments = emptyList(), reply = null, from = null,
        )
        val composer = Composer.draft(draft, "g1", functions)
        assertEquals(written, composer.written)
        assertEquals(signature, composer.signature?.html)
        assertEquals("On Nov 26, Mira wrote:\n\nHi", composer.quoted)
        assertEquals(listOf("mira@northwind.studio", "jonah@northwind.studio"), composer.to)
        assertEquals(listOf("ana@northwind.studio"), composer.bcc)
        assertTrue(composer.showsCcBcc)
        assertEquals("d1", composer.draftId)
    }

    @Test fun whatMessageHtmlPutAroundWhatWasWrittenComesOffOnce() {
        assertEquals("<div>One</div><div><br></div><div>Two</div>", Composer.unwrapped("<div dir=\"ltr\"><div>One</div><div><br></div><div>Two</div></div><br>"))
        assertEquals("<div>A</div>", Composer.unwrapped("<div dir=\"ltr\"><div>A</div></div>"))
        // A wrapper that is not one element stays.
        assertEquals("<div dir=\"ltr\">A</div><div>B</div>", Composer.unwrapped("<div dir=\"ltr\">A</div><div>B</div>"))
        // Saved and reopened again and again, nothing nests.
        var written = "<div>One</div><div><br></div><div>Two</div>"
        repeat(3) {
            val html = functions.messageHtml(written, null, null)
            written = Composer.unwrapped(functions.splitDraftHtml(html).written)
        }
        assertEquals("<div>One</div><div><br></div><div>Two</div>", written)
    }

    @Test fun aPlainDraftOpensAsTheEditorsLines() {
        val draft = DraftMessage("d2", "", "", "", "", "", "One\nTwo <3", null, null, emptyList(), null, null)
        val composer = Composer.draft(draft, "g1", functions)
        assertEquals(functions.textToHtml("One\nTwo <3"), composer.written)
        assertTrue(composer.written.contains("&lt;3"))
        assertNull(composer.signature)
    }

    @Test fun theTextPartHasTheSignatureAfterDashesThenTheQuote() {
        val composer = composer(Composer.Kind.Reply)
        composer.text = "Thanks!\n"
        composer.signature = Composer.Signature("s1", "<div>Luan</div>")
        composer.signatureText = "Luan"
        composer.quoted = "On Nov 26, Mira wrote:\n\nHi"
        composer.to = listOf("mira@northwind.studio")
        composer.typingTo = "ben@example.com"
        val message = composer.outgoing
        assertEquals("Thanks!\n\n-- \nLuan\n\nOn Nov 26, Mira wrote:\n\nHi", message.body)
        assertEquals("mira@northwind.studio, ben@example.com", message.to)
        assertTrue(message.html!!.contains("Luan"))
    }

    @Test fun anAliasGoesAsTheFromWithItsName() {
        val composer = composer()
        composer.alias = SampleData.gmailAliases.first()
        assertEquals(Person("Luan Gjokaj", "info@riangle.com"), composer.outgoing.from)
        composer.alias = null
        assertNull(composer.outgoing.from)
    }

    // The cursor

    @Test fun anEmptyReplyStartsInTheMessage() {
        for (kind in listOf(Composer.Kind.Reply, Composer.Kind.ReplyAll)) {
            val composer = composer(kind)
            // With no one to send it to, To comes first.
            assertFalse(composer.startsInMessage)
            composer.to = listOf("mira@northwind.studio")
            assertTrue(composer.startsInMessage)
            // Back from Undo send.
            composer.written = "<div>Thanks!</div>"
            assertFalse(composer.startsInMessage)
        }
    }

    @Test fun theOthersDoNot() {
        for (kind in listOf(Composer.Kind.New, Composer.Kind.Forward, Composer.Kind.Draft)) {
            val composer = composer(kind)
            composer.to = listOf("mira@northwind.studio")
            assertFalse(composer.startsInMessage)
        }
    }

    // Addresses

    @Test fun whatIsNoAddressIsNamed() {
        for ((typed, mistake) in listOf(
            "" to null, "  " to null, "jo" to "jo", " jo " to "jo", "mira@northwind.studio" to null,
            "Mira <mira@northwind.studio>" to null, "mira@northwind.studio, jo; ana" to "jo",
        )) {
            assertEquals(typed, mistake, Recipients.mistake(typed, Fixture::isAddress))
        }
    }

    @Test fun aCommaOrSemicolonFinishesAnAddress() {
        var found = Recipients.chipify("mira@northwind.studio, jo", emptyList(), all = false, Fixture::isAddress)
        assertEquals(listOf("mira@northwind.studio"), found.chips)
        assertEquals("jo", found.rest)

        found = Recipients.chipify(
            "Jonah Reyes <jonah@northwind.studio>; MIRA@northwind.studio;", listOf("mira@northwind.studio"), all = false, Fixture::isAddress,
        )
        assertEquals(listOf("mira@northwind.studio", "jonah@northwind.studio"), found.chips)
        assertTrue(found.rest.isEmpty())

        found = Recipients.chipify("not an address, ana@northwind.studio", emptyList(), all = true, Fixture::isAddress)
        assertEquals(listOf("ana@northwind.studio"), found.chips)
        assertEquals("not an address", found.rest)
    }

    @Test fun aSavedFieldComesBackAsChips() {
        assertEquals(listOf("a@x.com", "b@y.com"), Recipients.chips("a@x.com, Ben <b@y.com>", Fixture::isAddress))
        assertEquals(listOf("a@x.com", "not one"), Recipients.chips("a@x.com, not one", Fixture::isAddress))
        assertEquals("a@x.com, b@y.com", Recipients.field(listOf("a@x.com"), " b@y.com "))
    }

    @Test fun pickingASuggestionReplacesWhatWasTyped() {
        val composer = composer()
        composer.typingTo = "jo"
        composer.add("jonah@northwind.studio", Composer.Field.To)
        composer.typingTo = "jon"
        composer.add("JONAH@northwind.studio", Composer.Field.To)
        assertEquals(listOf("jonah@northwind.studio"), composer.to)
        assertTrue(composer.typingTo.isEmpty())
    }

    @Test fun suggestionsLeaveOutWhoIsAlreadyThere() = runTest {
        val (model, engine) = started()
        engine.contacts = listOf(Person("Jonah Reyes", "jonah@northwind.studio"), Person("Joana Silva", "joana@riangle.com"))
        val composer = composer()
        composer.to = listOf("jonah@northwind.studio")
        assertEquals(listOf("joana@riangle.com"), model.suggestions("jo", composer).map { it.address })
        assertTrue(model.suggestions("  ", composer).isEmpty())
    }

    // Drafts

    @Test fun aDraftSavesOnceTypingPauses() = runTest {
        val (model, engine) = started()
        val composer = composer()
        composer.to = listOf("mira@northwind.studio")
        repeat(3) { model.composerChanged(composer) }
        advanceTimeBy(2_499)
        assertFalse(engine.base.calls.any { it.startsWith("saveDraft") })

        advanceTimeBy(2)
        assertEquals("d1", composer.draftId)
        assertEquals(listOf("saveDraft g1 new"), engine.base.calls.filter { it.startsWith("saveDraft") })
        assertFalse(composer.isDirty)

        // The next save goes over the same draft.
        model.composerChanged(composer)
        advanceTimeBy(2_501)
        assertTrue(engine.base.calls.contains("saveDraft g1 d1"))
    }

    @Test fun attachmentsMakeTheDraftWaitLonger() = runTest {
        val (model, engine) = started()
        val composer = composer()
        model.attach(listOf(Composer.File("a.pdf", "application/pdf", ByteArray(10))), composer)
        advanceTimeBy(2_501)
        assertFalse(engine.base.calls.any { it.startsWith("saveDraft") })
        advanceTimeBy(8_000)
        assertTrue(engine.base.calls.contains("saveDraft g1 new"))
    }

    @Test fun attachmentsStopAt25MB() = runTest {
        val (model) = started()
        val composer = composer()
        model.attach(listOf(Composer.File("big.mov", "video/quicktime", ByteArray(20 * 1024 * 1024))), composer)
        model.attach(listOf(Composer.File("more.mov", "video/quicktime", ByteArray(6 * 1024 * 1024))), composer)
        assertEquals(listOf("big.mov"), composer.files.map { it.name })
        assertEquals(Words.Resource(R.string.attachments_limit), composer.notice)
    }

    @Test fun aFileKeptFromTheMessageCountsTowardsTheLimit() {
        val composer = composer()
        composer.kept = listOf(AttachmentInfo("m1", "a1", "deck.pdf", "application/pdf", 1_000u))
        composer.files = listOf(Composer.File("a.png", "image/png", ByteArray(24)))
        assertEquals(1_024L, composer.attachmentBytes)
    }

    @Test fun closingSavesWhatChangedAndDiscardingDeletesTheDraft() = runTest {
        val (model, engine) = started()
        val composer = composer()
        composer.subject = "Plans"
        model.composerChanged(composer)
        model.present(composer)
        model.close(composer)
        assertNull(model.state.value.composer)
        assertEquals("d1", composer.draftId)

        model.discard(composer)
        assertTrue(engine.base.calls.contains("deleteDraft g1 d1"))
    }

    @Test fun anEmptyComposerClosesWithoutADraft() = runTest {
        val (model, engine) = started()
        model.close(composer())
        advanceTimeBy(5_000)
        assertFalse(engine.base.calls.any { it.startsWith("saveDraft") })
    }

    @Test fun changingFromMovesTheDraftOutOfTheOldAccount() = runTest {
        val (model, engine) = started(listOf(gmail, imap))
        engine.signatureLists["g1"] = listOf(SignatureInfo("s-g", "g1", "Work", "<div>G</div>", true))
        engine.signatureLists["i1"] = listOf(SignatureInfo("s-i", "i1", "Home", "<div>I</div>", true))
        model.startCompose()
        val composer = model.state.value.composer!!
        assertEquals("g1", composer.from)
        assertEquals("s-g", composer.signature?.id)
        composer.draftId = "d9"

        model.setFrom("i1", null, composer)
        assertEquals("i1", composer.from)
        assertEquals("s-i", composer.signature?.id)
        assertNull(composer.draftId)
        assertEquals("g1", model.state.value.accountId)
        assertTrue(engine.base.calls.contains("deleteDraft g1 d9"))
    }

    @Test fun aReplyFromAnotherAccountGoesWithoutItsThreadAndGetsItBackHome() = runTest {
        val (model) = started(listOf(gmail, imap))
        val composer = composer(Composer.Kind.Reply)
        composer.reply = ReplyRef("t1", "<m1@x>")
        model.present(composer)

        model.setFrom("i1", null, composer)
        assertEquals(ReplyRef("", "<m1@x>"), composer.reply)
        assertEquals("", composer.outgoing.reply?.threadId)

        model.setFrom("g1", null, composer)
        assertEquals(ReplyRef("t1", "<m1@x>"), composer.reply)

        // A new message has no reply to change.
        val new = composer()
        model.present(new)
        model.setFrom("i1", null, new)
        assertNull(new.reply)
    }

    @Test fun anotherAddressOfTheSameAccountKeepsTheDraft() = runTest {
        val account = gmail.copy(aliases = SampleData.gmailAliases)
        val (model) = started(listOf(account))
        val composer = composer()
        composer.draftId = "d3"
        model.setFrom("g1", SampleData.gmailAliases[1], composer)
        assertEquals("luan@gjokaj.dev", composer.alias?.address)
        assertEquals("d3", composer.draftId)
    }

    // Opening

    @Test fun anAnswerStartsWithWhatTheEngineSays() = runTest {
        val (model, engine) = started()
        engine.start = DraftStart(
            subject = "Re: Q4", to = listOf("mira@northwind.studio"), cc = emptyList(), bcc = emptyList(), quoted = "On …, Mira wrote:",
            kept = emptyList(), reply = ReplyRef("t1", "<m1@x>"),
            signature = SignatureInfo("s1", "g1", "Work", "<div>L</div>", true), from = "ana@gmail.com",
        )
        model.startAnswer(Answer.ReplyAll, ThreadKey("g1", "t1"))
        val composer = model.state.value.composer!!
        assertTrue(engine.base.calls.contains("startAnswer t1 REPLY_ALL"))
        assertEquals(Composer.Kind.ReplyAll, composer.kind)
        assertEquals("g1", composer.from)
        assertEquals(listOf("mira@northwind.studio"), composer.to)
        assertEquals("Re: Q4", composer.subject)
        assertEquals("<m1@x>", composer.reply?.messageId)
        assertEquals("s1", composer.signature?.id)
        assertEquals(ThreadKey("g1", "t1"), composer.answers)
    }

    @Test fun anAnswerThatFailsSaysSoAndOpensNothing() = runTest {
        val (model, engine) = started()
        engine.fail("startAnswer", NimbraException.Failed("The server said no."))
        model.startAnswer(Answer.Reply, ThreadKey("g1", "t1"))
        assertNull(model.state.value.composer)
        assertEquals(MailError.Failed("The server said no."), model.state.value.alert)
    }

    @Test fun aDraftFromDraftsReopens() = runTest {
        val (model, engine) = started()
        engine.draft = DraftMessage("d5", "", "a@b.co", "", "", "Hi", "x", null, "<div>x</div>", emptyList(), null, null)
        model.openDraft(ThreadKey("g1", "t5"))
        val composer = model.state.value.composer!!
        assertEquals("d5", composer.draftId)
        assertEquals(Composer.Kind.Draft, composer.kind)
        // Opened from Drafts, it is kept: closing it saves without asking again.
        assertTrue(composer.isKeptDraft)
    }

    @Test fun aNewMessageIsNotKeptUntilTheUserSaysSo() = runTest {
        val (model) = started()
        model.startCompose()
        assertFalse(model.state.value.composer!!.isKeptDraft)
    }

    @Test fun aNewMessageStartsFromGmailsDefaultAddress() = runTest {
        val account = gmail.copy(aliases = listOf(SampleData.gmailAliases[0].copy(gmailDefault = true)))
        val (model) = started(listOf(account))
        model.startCompose()
        assertEquals("info@riangle.com", model.state.value.composer!!.alias?.address)
    }

    @Test fun aMailtoLinkOpensANewMessage() = runTest {
        val (model) = started()
        assertTrue(model.openMailto("mailto:ana@example.com?cc=ben@example.com&subject=Lunch&body=Friday%3F"))
        val composer = model.state.value.composer!!
        assertEquals(listOf("ana@example.com"), composer.to)
        assertEquals(listOf("ben@example.com"), composer.cc)
        assertEquals("Lunch", composer.subject)
        assertEquals("Friday?", composer.text)
        assertFalse(model.openMailto("https://example.com"))
    }

    @Test fun aMailtoLinksFromIsUsedOnlyForTheUsersOwnAddresses() = runTest {
        val alias = SampleData.gmailAliases[0]
        val second = FakeEngine.gmail2.copy(aliases = listOf(alias))
        val off = FakeEngine.imap.copy(off = true)
        val (model) = started(listOf(gmail, second, off))
        fun from(address: String): Pair<String, String?> {
            assertTrue(model.openMailto("mailto:ben@example.com?from=$address"))
            return model.state.value.composer!!.let { it.from to it.alias?.address }
        }
        assertEquals("g2" to null, from(second.email.uppercase()))
        assertEquals("g2" to alias.address, from(alias.address))
        assertEquals("g2" to alias.address, from("Info%20%3C${alias.address}%3E"))
        // Anyone else's, one of an account turned off, or none: From as it would be.
        for (other in listOf("ceo@example.com", off.email, "", "not%20an%20address")) assertEquals(other, "g1" to null, from(other))
    }

    @Test fun aMailtoLinkWaitsForAnAccount() = runTest {
        val base = FakeEngine(emptyList())
        val model = model(ComposeEngine(base) { testScheduler.currentTime }, this, functions)
        model.start()
        assertFalse(model.openMailto("mailto:ana@example.com"))
        assertNull(model.state.value.composer)
    }

    @Test fun unsubscribingByMailPreparesTheListsMessage() = runTest {
        val (model) = started()
        model.startUnsubscribe(to = "leave@list.example", subject = "unsubscribe", body = "", accountId = "g1")
        val composer = model.state.value.composer!!
        assertEquals(listOf("leave@list.example"), composer.to)
        assertEquals("unsubscribe", composer.subject)
        assertNull(composer.signature)
        assertTrue(composer.outgoing.body.isEmpty())

        // Never into a message being written.
        model.startUnsubscribe(to = "other@list.example", subject = "x", body = "", accountId = "g1")
        assertSame(composer, model.state.value.composer)
        assertEquals(Toast.What.FinishWriting, model.state.value.toast?.what)
    }

    @Test fun oneComposerAtATimeTheOtherIsKeptAsADraft() = runTest {
        val (model, engine) = started()
        val first = composer()
        first.subject = "First"
        first.changed()
        model.present(first)
        model.present(composer())
        runCurrent()
        assertTrue(engine.base.calls.contains("saveDraft g1 new"))
        assertEquals("d1", first.draftId)
    }

    private fun TestScope.started(accounts: List<Account> = listOf(gmail)): Pair<AppModel, ComposeEngine> {
        val engine = ComposeEngine(FakeEngine(accounts)) { testScheduler.currentTime }
        val model = model(engine, this, functions)
        model.now = { testScheduler.currentTime }
        model.start()
        return model to engine
    }
}
