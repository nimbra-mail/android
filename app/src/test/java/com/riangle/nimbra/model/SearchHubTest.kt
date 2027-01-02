package com.riangle.nimbra.model

import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.EncryptionState
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MessageSecurity
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.SecurityScheme
import androidx.compose.runtime.saveable.SaverScope
import com.riangle.nimbra.features.search.SearchPlace
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.message
import com.riangle.nimbra.model.FakeEngine.Companion.row
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Search has at hand before anything is typed: people, files, drafts and the mail read last (iOS: SearchHubTests). No network. */
class SearchHubTest {
    private val inbox = ListingKey("g1", Mailbox.Inbox)
    private val sent = ListingKey("g1", Mailbox.Sent)
    private val done = ListingKey("g1", Mailbox.Done)

    @Test fun filesComeFromKeptMailNewestFirst() = runTest {
        val (model, engine) = started()
        engine.kept["old"] = thread("old", 100, "Plan.pdf" to "application/pdf", "signature.asc" to "application/pgp-signature", "invite.ics" to "text/calendar")
        engine.kept["new"] = thread("new", 200, "Photo.jpg" to "image/jpeg")
        engine.kept["plain"] = thread("plain", 300, "Hidden.pdf" to "application/pdf")
        model.list(inbox, files("old"), files("new"), row("plain"))
        val hub = model.hub("g1")
        assertEquals(listOf("Photo.jpg", "Plan.pdf"), hub.files.map { it.attachment.name })
        assertEquals(listOf(true, false), hub.files.map { it.isImage })
        assertEquals("Photo", hub.files.first().title)
        assertEquals(listOf("Plan"), hub.files.filter { it.matches("ana plan") }.map { it.title })
        // Another account's shelves have none of them.
        assertTrue(model.hub("i1").files.isEmpty())
    }

    /** Search's lists know each file by its id: the same twice closes the app. */
    @Test fun oneMessageInTwoThreadsHasAFileInEach() = runTest {
        val (model, engine) = started()
        val copy = thread("copy", 100, "Plan.pdf" to "application/pdf")
        engine.kept["a"] = copy
        engine.kept["b"] = copy
        model.list(inbox, files("a"), files("b"))
        val hub = model.hub("g1")
        assertEquals(2, hub.files.size)
        assertEquals(2, hub.files.map { it.id }.toSet().size)
    }

    @Test fun aFewThreadsWithFilesNotKeptAreReadAheadAndNotMarkedRead() = runTest {
        val (model, engine) = started()
        model.list(inbox, *(0..8).map { files("t$it") }.toTypedArray())
        engine.calls.clear()
        model.hub("g1")
        assertEquals(HUB_READ_AHEAD, engine.calls.count { it.startsWith("read t") })
        assertFalse(engine.calls.any { it.startsWith("apply") })
    }

    @Test fun offlineAsksNothing() = runTest {
        val (model, engine) = started()
        model.offline()
        model.list(inbox, files("t1"))
        model.noteRead(ThreadKey("g1", "gone"))
        engine.calls.clear()
        val hub = model.hub("g1")
        assertFalse(engine.calls.any { it.startsWith("read ") || it.startsWith("summaries") || it.startsWith("refreshMailbox") })
        // The row that is not known here waits; the inbox's read mail is there.
        assertEquals(listOf("t1"), hub.read.map { it.row.id })
    }

    @Test fun peopleAreThoseWrittenToLastMetFirst() = runTest {
        val (model, engine) = started()
        fun to(id: String, address: String, at: Long) = row(id, seconds = at).copy(recipients = listOf(Person("", address)))
        engine.cached[sent] = listOf(
            to("s1", "ana@example.com", 300), to("s2", "Ben@example.com", 200),
            // A machine's address, and the user's own.
            to("s3", "unsubscribe@shop.example", 400), to("s4", "ana@gmail.com", 500),
        )
        model.offline()
        model.list(
            inbox, row("1", seconds = 400).copy(sender = "Ben", senderAddress = "ben@example.com"),
            row("2", seconds = 900).copy(senderAddress = "deals@shop.example"),
        )
        val hub = model.hub("g1")
        assertEquals(listOf("ben@example.com", "ana@example.com"), hub.people.map { it.address })
        // The name their own mail gives.
        assertEquals("Ben", hub.people.first().name)
    }

    @Test fun sentAndDoneAreAskedOnceARunAndAgainOnceTheyFailed() = runTest {
        val (model, engine) = started()
        fun asked() = engine.calls.count { it == "refreshMailbox g1 sent" || it == "refreshMailbox g1 done" }
        engine.calls.clear()
        model.hub("g1")
        val once = asked()
        assertEquals(2, once)
        model.hub("g1")
        assertEquals(once, asked())
        model.sentAsked.clear()
        engine.failing["refreshMailbox"] = NimbraException.Failed("No.")
        model.hub("g1")
        assertTrue(model.sentAsked.isEmpty())
        assertNull(model.state.value.alert)
    }

    @Test fun aFileNamedByAMachineIsCalledAsItsMailAndALogoIsLeftOut() = runTest {
        val (model, engine) = started()
        engine.kept["t1"] = thread("t1", 100, "image001.png" to "image/png", "logo.png" to "image/png", small = "logo.png")
        model.list(inbox, files("t1").copy(subject = "Subject t1"))
        assertEquals(listOf("Subject t1"), model.hub("g1").files.map { it.title })
    }

    @Test fun anEncryptedMessagesFilesStayWhereItIsOpen() = runTest {
        val (model, engine) = started()
        val plain = thread("t1", 100, "Secret.pdf" to "application/pdf")
        engine.kept["t1"] = plain.copy(messages = plain.messages.map { it.copy(security = MessageSecurity(SecurityScheme.OPEN_PGP, null, EncryptionState.DECRYPTED, false)) })
        model.list(inbox, files("t1"))
        assertTrue(model.hub("g1").files.isEmpty())
    }

    @Test fun draftsAreThoseTheDeviceKeepsNewestFirst() = runTest {
        val (model, engine) = started()
        engine.cached[ListingKey("i1", Mailbox.Drafts)] = listOf(row("d1", seconds = 100), row("d2", seconds = 200))
        model.list(ListingKey("g1", Mailbox.Drafts), row("d3", seconds = 150))
        model.searchOnly(null)
        model.loadSearchHub()
        assertEquals(listOf("d2", "d3", "d1"), model.state.value.shownHub.drafts.map { it.id })
    }

    @Test fun readMailIsLastFirstOnceEachWithTheRowsNoListHas() = runTest {
        val (model, engine) = started()
        engine.remote["far"] = row("far")
        model.list(inbox, row("near"))
        for (id in listOf("near", "gone", "far", "near")) model.noteRead(ThreadKey("g1", id))
        engine.calls.clear()
        assertEquals(listOf("near", "far"), model.hub("g1").read.map { it.row.id })
        assertTrue(engine.calls.any { it.startsWith("summaries g1") && "far" in it && "near" !in it })
        assertTrue(model.hub("i1").read.isEmpty())
    }

    @Test fun readMailGoesOnWithWhatWasReadInTheInboxAndDone() = runTest {
        val (model, engine) = started()
        engine.cached[done] = listOf(row("done", seconds = 300), row("near", seconds = 100))
        model.offline()
        model.list(inbox, row("near"), row("unread", unread = true, seconds = 400), row("old", seconds = 200))
        model.noteRead(ThreadKey("g1", "near"))
        assertEquals(listOf("near", "done", "old"), model.hub("g1").read.map { it.row.id })
    }

    @Test fun readMailKeepsIdsOnlyAndGoesWithTheMail() = runTest {
        val folder = Files.createTempDirectory("search").toFile()
        val secrets = MemorySecrets()
        try {
            val (model, _) = started(lists(folder, secrets))
            model.list(inbox, row("t1"))
            model.noteRead(ThreadKey("g1", "t1"))
            model.noteRead(ThreadKey("i1", "t2"))
            assertEquals(listOf("t2", "t1"), lists(folder, secrets).read.load().map { it.thread })

            model.removeAccountNow("i1")
            assertEquals(listOf("g1"), model.loadReadMail().map { it.account })
            assertEquals(listOf("g1"), lists(folder, secrets).read.load().map { it.account })
            model.clearKeptMailNow()
            assertTrue(model.loadReadMail().isEmpty())
            assertTrue(folder.walk().none { it.isFile })
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test fun readMailHasAnEnd() = runTest {
        val (model, _) = started()
        repeat(READ_MAIL_KEPT + 5) { model.noteRead(ThreadKey("g1", "t$it")) }
        assertEquals(READ_MAIL_KEPT, model.loadReadMail().size)
        assertEquals("t${READ_MAIL_KEPT + 4}", model.loadReadMail().first().thread)
    }

    // Privacy

    @Test fun gatekeepersMailIsNeitherNotedNorShown() = runTest {
        val (model, _) = started()
        model.offline()
        model._state.update { it.copy(waitingMail = listOf(files("wait").copy(accountId = "g1"))) }
        model.noteRead(ThreadKey("g1", "wait"))
        assertTrue(model.loadReadMail().isEmpty())
        model.list(inbox, files("wait"))
        val hub = model.hub("g1")
        assertTrue(hub.read.isEmpty() && hub.files.isEmpty())
    }

    @Test fun anEncryptedSubjectStaysWhereItIsOpen() = runTest {
        val (model, _) = started()
        model.offline()
        model.list(inbox, row("t1"))
        val key = ThreadKey("g1", "t1")
        val open = OpenedThread(row("t1").copy(subject = "The secret plan"), listOf(message("<1>").copy(protectedSubject = "The secret plan")))
        model._state.update { it.copy(opened = mapOf(key to open)) }
        model.noteRead(key)
        assertEquals(listOf("t1"), model.hub("g1").read.map { it.row.subject })
        // In no list any more, it is left out rather than shown with what it hid.
        model._state.update { it.copy(listings = emptyMap()) }
        assertTrue(model.hub("g1").read.isEmpty())
        // Nor is the search for it kept.
        model.findRelated(RelatedMail.Subject, key)
        assertEquals(false, model.state.value.search.request?.isKept)
        model.findRelated(RelatedMail.From, key, "ana@example.com")
        assertEquals(true, model.state.value.search.request?.isKept)
    }

    @Test fun aSearchFromMailInGatekeeperIsNotKept() = runTest {
        val (model, _) = started()
        model.offline()
        val key = ThreadKey("g1", "wait")
        model._state.update { it.copy(waitingMail = listOf(files("wait").copy(accountId = "g1")), opened = mapOf(key to OpenedThread(files("wait")))) }
        for (related in listOf(RelatedMail.Subject, RelatedMail.From)) {
            model.findRelated(related, key, "ana@example.com")
            assertEquals(false, model.state.value.search.request?.isKept)
        }
    }

    @Test fun aSearchThatIsNotKeptIsNeverGivenToAndroidToSave() = runTest {
        val (model, _) = started()
        val saver = SearchPlace.saver(model)
        fun saved(place: SearchPlace) = with(saver) { SaverScope { true }.save(place) }!!
        val open = SearchPlace(query = "lunch")
        assertEquals(open, saver.restore(saved(open)))
        val hidden = SearchPlace(query = "The secret plan", isHidden = true)
        val written = saved(hidden)
        assertEquals("", written)
        // Back from a result it is still there; not once Android closed the app.
        assertEquals(hidden, saver.restore(written))
        model.hiddenSearch = null
        assertEquals(SearchPlace(), saver.restore(written))
    }

    @Test fun aHistoryThatCannotBeWrittenIsNotLeftAsItWas() = runTest {
        val folder = Files.createTempDirectory("kept").toFile()
        val kept = SearchLists.of({ folder }, { MemorySecrets() }, Dispatchers.Unconfined).read
        kept.save(listOf(ReadMail("g1", "t1", 1), ReadMail("g2", "t2", 2)))
        // Nothing can be written where the new file goes.
        File(folder, "read.part/full").mkdirs()
        kept.save(listOf(ReadMail("g2", "t2", 2)))
        assertFalse(File(folder, "read.list").exists())
        folder.deleteRecursively()
    }

    @Test fun mailTrashedLeavesTheMailReadLast() = runTest {
        val (model, engine) = started()
        engine.remote["far"] = row("far")
        val key = ThreadKey("g1", "far")
        model.noteRead(key)
        assertEquals(listOf(key), model.hub("g1").read.map { it.key })
        model.remove(key)
        assertNull(model.readRows[key])
        assertTrue(model.state.value.searchHub.read.isEmpty())
    }

    @Test fun anothersShelvesNeverShow() = runTest {
        val (model, _) = started()
        model.offline()
        model.list(inbox, row("t1"))
        assertFalse(model.hub("g1").isEmpty)
        model.searchOnly("i1")
        assertTrue(model.state.value.shownHub.isEmpty)
    }

    @Test fun clearingOneAccountTakesItsRowsOutOfTheMergedLists() = runTest {
        val (model, _) = started()
        model.offline()
        val sentByAll = ListingKey.every(Mailbox.Sent)
        model.list(sentByAll, row("t1", account = "g1"), row("t2", account = "i1"))
        model.clearAccountMail("g1")
        assertEquals(listOf("i1"), model.state.value.listings[sentByAll]?.threads?.map { it.accountId })
    }

    @Test fun readMailNoListHasOpensFromItsRow() = runTest {
        val (model, engine) = started()
        engine.cached[done] = listOf(row("done"))
        model.offline()
        model.hub("g1")
        val key = ThreadKey("g1", "done")
        assertNull(model.state.value.thread(key))
        model.prepareToOpen(key)
        assertEquals("done", model.state.value.thread(key)?.subject)
    }

    @Test fun openingAnEmailNotesIt() = runTest {
        val (model, _) = started()
        model.list(inbox, row("t1"))
        model.open(ThreadKey("g1", "t1"))
        assertEquals(listOf("t1"), model.loadReadMail().map { it.thread })
    }

    // Fixtures

    private fun files(id: String) = row(id).copy(hasAttachments = true)

    /** The hub of one account, loaded. */
    private suspend fun AppModel.hub(account: String): SearchHub {
        searchOnly(account)
        loadSearchHub()
        return state.value.shownHub
    }

    private fun AppModel.offline() = _state.update { it.copy(isOffline = true) }

    /** One message with files: names, each with its type. */
    private fun thread(id: String, seconds: Long, vararg files: Pair<String, String>, small: String? = null) = MailThread(
        id,
        listOf(
            message(id, attachments = files.map { (name, mime) -> AttachmentInfo(id, name, name, mime, if (name == small) 900uL else 90_000uL) })
                .copy(timestampMs = seconds * 1000),
        ),
    )

    private fun TestScope.started(lists: SearchLists? = null): Pair<AppModel, FakeEngine> {
        val engine = AreaEngine(FakeEngine(listOf(gmail, imap)))
        return AreaEngine.model(engine, this, lists) to engine.base
    }
}
