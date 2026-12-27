package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.BackupReview
import com.riangle.nimbra.core.MailTemplate
import com.riangle.nimbra.core.TemplateException
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.model
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Templates: the list, the message started or filled with one, Save, Replace, Rename, Delete and Undo, and why not. */
class TemplatesTest {
    private val functions = FakeFunctions()
    private val thanks = MailTemplate("t1", "Thanks", "Thank you", "<div>Thank <b>you</b> &amp; bye</div>")
    private val quote = MailTemplate("t2", "Quote follow-up", "", "<div>About our quote.</div>")
    private val notes = MailTemplate("t3", "Meeting notes", "Notes from today", "<div>We decided:</div><ul><li>One</li><li>Two.</li></ul><div>Bye</div>")

    private fun engine(vararg templates: MailTemplate = arrayOf(thanks, quote, notes), most: Int = MOST_TEMPLATES) =
        TemplatesEngine(FakeEngine(listOf(gmail, imap)), templates.toList(), most)

    private fun started(engine: TemplatesEngine, scope: TestScope) = model(engine, scope).also { it.start() }

    private fun composer(written: String = "<div>Hi Mira,</div>", subject: String = "Workshop") =
        Composer(Composer.Kind.New, "g1", functions).also {
            it.written = written
            it.subject = subject
        }

    private val AppModel.names get() = state.value.templates.saved?.map { it.template.name }
    private val AppModel.rows get() = state.value.templates.entries().map { if (it is TemplateEntry.Saved) it.saved.template.name else "Undo" }

    private fun AppModel.save(composer: Composer, name: String, replacing: Boolean = false): TemplateSaving? {
        var saving: TemplateSaving? = null
        saveTemplate(composer, name, "Untitled", replacing) { saving = it }
        return saving
    }

    private fun refusal(id: Int, vararg args: String) = Words.Resource(id, args.toList())

    // The list

    @Test fun theyAreCountedAsTheAppOpens() = runTest {
        assertEquals(listOf("Thanks", "Quote follow-up", "Meeting notes"), started(engine(), this).names)
    }

    @Test fun aRowSaysTheStartOfTheTextOnOneLine() {
        assertEquals("Thank you & bye", SavedTemplate(thanks).preview)
        assertEquals("We decided: One, Two. Bye", SavedTemplate(notes).preview)
        assertEquals("Ring the bell", TemplateText.of("<div><img src=\"data:image/png;base64,AAAA\"></div><div>Ring&nbsp;the&#32;bell</div>"))
    }

    @Test fun aSearchLooksInTheNameAndTheSubject() = runTest {
        val templates = started(engine(), this).state.value.templates
        fun found(query: String) = templates.entries(query).map { (it as TemplateEntry.Saved).saved.template.id }
        assertEquals(listOf("t2", "t3"), found("O").filter { it != "t1" })
        assertEquals(listOf("t1"), found("thank YOU"))
        assertEquals(listOf("t2"), found(" quote "))
        assertEquals(emptyList<String>(), found("decided"))
    }

    @Test fun noneIsSaidOnlyOnceRead() = runTest {
        assertFalse(TemplatesState().isEmpty)
        assertTrue(started(engine(templates = arrayOf()), this).state.value.templates.isEmpty)
    }

    @Test fun aBackupsTemplatesShowOnceImported() = runTest {
        val engine = engine()
        val model = started(engine, this)
        engine.inBackup = listOf(notes)
        model.importSettingsBackup(PendingBackupImport("Nimbra Settings.json", ByteArray(0), BackupReview(emptyList(), emptyList(), emptyList())))
        assertEquals(listOf("Meeting notes"), model.names)
    }

    @Test fun theReviewSaysTheTemplatesABackupAdds() {
        val review = BackupReview(listOf(gmail.email), emptyList(), emptyList())
        assertEquals(emptyList<Words>(), addedTemplatesSentence(review))
        assertEquals(emptyList<Words>(), addedTemplatesSentence(review.copy(templatesLeftOut = 2u)))
        assertEquals(listOf(Words.Number(R.plurals.backup_replace_templates, 3)), addedTemplatesSentence(review.copy(templates = 3u)))
    }

    @Test fun theSentenceAfterImportingSaysTheTemplatesLeftOut() {
        val name = "Nimbra Settings.json"
        val review = BackupReview(listOf(gmail.email), listOf("b@x.com"), emptyList(), templates = 3u)
        val listed: (List<String>) -> String = { it.joinToString(" and ") }
        val imported = listOf(Words.Resource(R.string.backup_imported, listOf(name)), Words.Resource(R.string.backup_sign_in_to, listOf("b@x.com")))
        assertEquals(imported, importedSentence(name, review, listed))
        assertEquals(
            imported + Words.Number(R.plurals.backup_templates_skipped, 2),
            importedSentence(name, review.copy(templatesLeftOut = 2u), listed),
        )
    }

    @Test fun aReadOvertakenByAChangeKeepsNothing() = runTest {
        val engine = engine()
        val model = started(engine, this)
        engine.onRead = { model.deleteTemplate("t1") }
        model.showTemplates()
        assertEquals(listOf("Quote follow-up", "Meeting notes"), model.names)
    }

    // Using one

    @Test fun theSubjectIsFilledOnlyWhenEmpty() = runTest {
        val model = started(engine(), this)
        val empty = composer(written = "", subject = " ")
        model.useTemplate(thanks, empty)
        assertEquals("Thank you", empty.subject)
        assertTrue(empty.isDirty)
        val answer = composer(subject = "Re: Lisbon offsite")
        model.useTemplate(thanks, answer)
        assertEquals("Re: Lisbon offsite", answer.subject)
        val untouched = composer(subject = "")
        model.useTemplate(quote, untouched)
        assertEquals("", untouched.subject)
    }

    @Test fun oneStartsAMessageFromTheDefaultAddress() = runTest {
        val model = started(engine(), this)
        model.startCompose(thanks)
        val composer = model.state.value.composer!!
        assertEquals(model.state.value.defaultFrom, composer.from)
        assertEquals(Composer.Kind.New, composer.kind)
        assertEquals("Thank you" to thanks.html, composer.subject to composer.template)
        assertTrue(composer.to.isEmpty())
    }

    // Saving

    @Test fun savesTheSubjectAndWhatIsWrittenAlone() = runTest {
        val engine = engine()
        val model = started(engine, this)
        val composer = composer("<div>Hi <img src=\"data:image/png;base64,AAAA\"></div>")
        composer.signature = Composer.Signature("s1", "<div>Luan</div>")
        composer.quoted = "On Nov 26, Ana wrote"
        composer.to = listOf("ana@example.com")
        assertEquals(TemplateSaving.Saved("For Mira"), model.save(composer, "  For   Mira "))
        assertEquals("save |   For   Mira  | Workshop | <div>Hi <img src=\"data:image/png;base64,AAAA\"></div>", engine.calls.single())
        assertEquals(listOf("Thanks", "Quote follow-up", "Meeting notes", "For Mira"), model.names)
    }

    @Test fun aNameAnotherHasIsAskedAboutThenReplacedInItsPlace() = runTest {
        val engine = engine()
        val model = started(engine, this)
        assertEquals("t2", model.templateNamed(" quote  FOLLOW-UP ")?.id)
        assertEquals(TemplateSaving.NameExists, model.save(composer(), "quote follow-up"))
        assertTrue(engine.calls.isEmpty())
        assertEquals(TemplateSaving.Saved("quote follow-up"), model.save(composer(), "quote follow-up", replacing = true))
        assertEquals(listOf("Thanks", "quote follow-up", "Meeting notes"), model.names)
        assertEquals("Hi Mira,", model.state.value.templates.saved!![1].preview)
    }

    @Test fun withoutANameItIsUntitled() = runTest {
        val model = started(engine(), this)
        assertEquals(TemplateSaving.Saved("Untitled"), model.save(composer(), "  "))
        assertEquals(TemplateSaving.NameExists, model.save(composer(), ""))
    }

    @Test fun nothingWrittenIgnoresTheSignatureAndTheQuote() {
        val composer = composer(written = "<div><br></div><div>&nbsp;</div>")
        composer.signature = Composer.Signature("s1", "<div>Luan</div>")
        composer.quoted = "On Nov 26, Ana wrote"
        assertFalse(composer.isWritten)
        composer.written = "<div><img src=\"data:image/png;base64,AAAA\"></div>"
        assertTrue(composer.isWritten)
        // A draft just reopened: its text is not told until something changes.
        composer.written = "<div>Hi</div>"
        assertTrue(composer.isWritten)
    }

    @Test fun theNameToOfferIsTheFirstLine() {
        assertEquals("Hi Mira,", TemplateText.firstLine("<div><br></div><div>Hi <b>Mira</b>,</div><div>The workshop</div>"))
        assertEquals("One", TemplateText.firstLine("<ul><li>One</li><li>Two</li></ul>"))
        assertEquals("Hi", TemplateText.firstLine("Hi<br>there"))
        assertEquals("", TemplateText.firstLine("<div><img src=\"data:image/png;base64,AAAA\"></div>"))
    }

    @Test fun eachRefusalSaysWhyAndSavesNothing() = runTest {
        val engine = engine()
        val model = started(engine, this)
        for ((error, why) in listOf(
            TemplateException.Empty() to refusal(R.string.template_empty),
            TemplateException.TooLarge() to refusal(R.string.template_too_large),
            TemplateException.NoRoom() to refusal(R.string.template_no_room),
            TemplateException.Full() to refusal(R.string.template_full, "100"),
            TemplateException.NameTaken() to refusal(R.string.template_taken),
            TemplateException.Failed("The disk is full.") to Words.Verbatim("The disk is full."),
        )) {
            engine.fail(error)
            assertEquals(TemplateSaving.Refused(why), model.save(composer(), "New"))
        }
        assertEquals(3, model.names?.size)
        assertNull(model.state.value.alert)
    }

    // Renaming and deleting

    @Test fun renamesUnlessAnotherHasTheName() = runTest {
        val model = started(engine(), this)
        val told = mutableListOf<Words?>()
        model.renameTemplate("t2", "meeting NOTES") { told += it }
        assertEquals(listOf(refusal(R.string.template_taken)), told)
        assertEquals("Quote follow-up", model.names?.get(1))
        model.renameTemplate("t2", " ") { told += it }
        assertEquals("Quote follow-up", model.names?.get(1))
        model.renameTemplate("t2", "Quote") { told += it }
        assertEquals(listOf(null, null), told.drop(1))
        assertEquals(listOf("Thanks", "Quote", "Meeting notes"), model.names)
    }

    @Test fun undoTakesTheDeletedOnesPlace() = runTest {
        val model = started(engine(), this)
        model.deleteTemplate("t2")
        assertEquals(listOf("Thanks", "Undo", "Meeting notes"), model.rows)
        assertEquals(TemplateEntry.Deleted("Quote follow-up", null), model.state.value.templates.entries()[1])
        // What is searched keeps its place too.
        assertEquals(2, model.state.value.templates.entries("notes").size)
        model.undoDeletedTemplate()
        assertEquals(listOf("Thanks", "Quote follow-up", "Meeting notes"), model.rows)
        model.deleteTemplate("t3")
        assertEquals(listOf("Thanks", "Quote follow-up", "Undo"), model.rows)
    }

    @Test fun theLastOneDeletedStillOffersUndo() = runTest {
        val model = started(engine(thanks), this)
        model.deleteTemplate("t1")
        assertFalse(model.state.value.templates.isEmpty)
        assertEquals(listOf("Undo"), model.rows)
        model.forgetDeletedTemplate()
        assertTrue(model.state.value.templates.isEmpty)
    }

    @Test fun undoGoesOnceSomethingElseIsDone() = runTest {
        val model = started(engine(), this)
        model.deleteTemplate("t1")
        model.showTemplates()
        assertEquals(listOf("Quote follow-up", "Meeting notes"), model.rows)
        model.deleteTemplate("t2")
        model.useTemplate(notes, composer())
        assertEquals(listOf("Meeting notes"), model.rows)
    }

    @Test fun aRefusedUndoSaysWhyAndStays() = runTest {
        val engine = engine(most = 3)
        val model = started(engine, this)
        model.deleteTemplate("t1")
        model.save(composer(), "thanks")
        model.undoDeletedTemplate()
        assertEquals(TemplateEntry.Deleted("Thanks", refusal(R.string.template_taken)), model.state.value.templates.entries().first())
        engine.keeper.delete(engine.keeper.named("thanks")!!.id)
        model.undoDeletedTemplate()
        assertEquals("Thanks", model.rows.first())
        assertNull(model.state.value.templates.deleted)
    }

    @Test fun aRefusedDeleteShowsAnAlert() = runTest {
        val engine = engine()
        val model = started(engine, this)
        engine.fail(TemplateException.Failed("The disk is full."))
        model.deleteTemplate("t1")
        assertEquals(MailError.Failed("The disk is full."), model.state.value.alert)
        assertEquals(3, model.rows.size)
    }

    // The sample's keeper, which the tests' engine uses too

    @Test fun theSampleKeepsTheEnginesLimits() {
        val keeper = SampleTemplates(listOf(thanks), most = 2)
        fun large(size: Int) = "<div>${"a".repeat(size)}</div>"
        fun refused(work: () -> Unit) = runCatching(work).exceptionOrNull()!!::class
        assertEquals(TemplateException.Empty::class, refused { keeper.save("Nothing", "Untitled", "", "<div><br></div>") })
        assertEquals(TemplateException.TooLarge::class, refused { keeper.save("Large", "Untitled", "", large(1024 * 1024)) })
        keeper.save("Large", "Untitled", "", large(1024 * 1024 - 12))
        assertEquals(TemplateException.Full::class, refused { keeper.save("One more", "Untitled", "", "<div>Hi</div>") })
        assertEquals(TemplateException.NoRoom::class, refused { SampleTemplates(keeper.all()).save("One more", "Untitled", "", large(1024 * 1024 - 12)) })
    }

    @Test fun theDemoHasFive() = runTest {
        val model = model(SampleEngine(), this).also { it.start() }
        assertEquals(listOf("Thanks for the call", "Quote follow-up", "Meeting notes", "Way to the studio", "Away this week"), model.names)
        assertEquals(
            "Here is what we decided: Launch on December 9, One more round of tests. Tell me if I missed something.",
            model.state.value.templates.saved!![2].preview,
        )
    }
}
