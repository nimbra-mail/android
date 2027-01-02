package com.riangle.nimbra.model

import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.row
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Search's filters, its recent searches, and what it says when it could not ask (iOS: SearchFiltersTests). No network. */
class SearchFiltersTest {
    private val ana = SearchFilters.Who.from("ana@example.com", "Ana Lima")
    private val inbox = ListingKey("g1", Mailbox.Inbox)

    @Test fun filtersAskWithTheSearchWordsTheyStandFor() {
        val filters = SearchFilters(ana, SearchFilters.Age.Month, hasFile = true, isUnread = true, anywhere = true)
        assertEquals("invoice from:ana@example.com newer_than:30d has:attachment is:unread in:anywhere", filters.query("invoice"))
        assertEquals("has:attachment", SearchFilters(hasFile = true).query(""))
        assertEquals("invoice", SearchFilters().query("invoice"))
        // A name of several words stays one value.
        assertEquals("from:\"Ana Lima\"", SearchFilters(who = SearchFilters.Who.from("Ana Lima")).query(""))
        assertEquals("from:\"(ana)\"", SearchFilters(who = SearchFilters.Who.from("(ana)")).query(""))
        // A phrase still open does not take in what is added.
        val unread = SearchFilters(isUnread = true)
        assertEquals("\"project plan\" is:unread", unread.query("\"project plan"))
        assertEquals("\"project plan\" is:unread", unread.query("\"project plan\""))
        assertEquals("5\" screen is:unread", unread.query("5\" screen"))
    }

    @Test fun aFilterAloneAsksTheServerAndOneLetterDoesNot() = runTest {
        val (model, engine) = started()
        fun searched() = engine.base.calls.filter { it.startsWith("search ") }
        model.find("l")
        model.find("", SearchFilters(anywhere = true))
        assertTrue(searched().isEmpty())
        model.find("", SearchFilters(isUnread = true))
        assertTrue("search is:unread" in searched())
        model.find("from:")
        assertFalse("search from:" in searched())
    }

    @Test fun theDevicesMatchesPassTheFilters() = runTest {
        val (model, _) = started()
        val read = row("read").copy(senderAddress = "ana@example.com", hasAttachments = true)
        val unread = row("unread", unread = true).copy(senderAddress = "ben@example.com")
        model.list(inbox, read, unread)
        fun found(filters: SearchFilters) = model.state.value.localMatches("", "g1", filters).map { it.id }.toSet()
        assertEquals(setOf("unread"), found(SearchFilters(isUnread = true)))
        assertEquals(setOf("read"), found(SearchFilters(hasFile = true)))
        assertEquals(setOf("read"), found(SearchFilters(who = ana)))
        assertTrue(found(SearchFilters()).isEmpty())
        val now = read.timestampMs + 10 * 86_400_000L
        assertFalse(SearchFilters(age = SearchFilters.Age.Week).allows(read, now))
        assertTrue(SearchFilters(age = SearchFilters.Age.Month).allows(read, now))
    }

    @Test fun aSearchWordWithoutItsValueAwaitsIt() {
        assertTrue(SearchWords.awaitsValue("from:"))
        assertTrue(SearchWords.awaitsValue("invoice From: "))
        assertFalse(SearchWords.awaitsValue("from:ana"))
        assertFalse(SearchWords.awaitsValue("is:unread "))
        assertFalse(SearchWords.awaitsValue(""))
    }

    @Test fun recentSearchesAreTheLastFiveOnceEachAndKept() = runTest {
        val folder = Files.createTempDirectory("search").toFile()
        val secrets = MemorySecrets()
        try {
            val (model, _) = started(lists(folder, secrets))
            for (words in listOf("one", "two", "three", "four", "five", "six", "THREE ")) model.keepSearch(words)
            model.keepSearch("  ")
            assertEquals(listOf("THREE", "six", "five", "four", "two"), model.state.value.recentSearches.map { it.words })
            // The same words with a filter are another search.
            model.keepSearch("six", SearchFilters(who = ana))
            assertEquals(5, model.state.value.recentSearches.size)
            // Sealed: neither the words nor the person can be read in the file.
            val written = folder.walk().filter { it.isFile }.joinToString { String(it.readBytes(), Charsets.ISO_8859_1) }
            assertTrue(written.isNotEmpty())
            assertFalse("THREE" in written || "ana@example.com" in written)

            val (again, _) = started(lists(folder, secrets))
            again.loadRecentSearches()
            assertEquals(model.state.value.recentSearches, again.state.value.recentSearches)
            assertEquals(ana, again.state.value.recentSearches.first().filters.who)

            model.forgetSearch(model.state.value.recentSearches.first())
            assertEquals(4, model.state.value.recentSearches.size)
            model.clearRecentSearches()
            assertTrue(folder.walk().none { it.isFile })
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test fun aListThatCannotBeOpenedIsEmpty() = runTest {
        val folder = Files.createTempDirectory("search").toFile()
        try {
            lists(folder, MemorySecrets()).searches.save(listOf(RecentSearch("one")))
            assertTrue(lists(folder, MemorySecrets()).searches.load().isEmpty())
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test fun recentSearchesStayWhereTheyWereMade() = runTest {
        val (model, _) = started()
        model.searchOnly("g1")
        model.keepSearch("launch")
        fun shown() = model.state.value.shownRecentSearches.map { it.words }
        assertEquals(listOf("launch"), shown())
        model.searchOnly("i1")
        assertTrue(shown().isEmpty())
        model.searchOnly(null)
        assertEquals(listOf("launch"), shown())
    }

    @Test fun trashAndSpamStayOutUntilAskedFor() = runTest {
        val (model, _) = started()
        model.list(ListingKey("g1", Mailbox.Spam), row("spam", unread = true, labels = emptyList()))
        fun found(filters: SearchFilters) = model.state.value.localMatches("", "g1", filters).size
        assertEquals(0, found(SearchFilters(isUnread = true)))
        assertEquals(1, found(SearchFilters(isUnread = true, anywhere = true)))
    }

    @Test fun mailFoundInTrashIsRestoredFromThere() = runTest {
        val (model, engine) = started()
        engine.foundIn["g1"] = mutableMapOf(null to ThreadPage(listOf(row("t1", labels = listOf("TRASH"))), null))
        model.find("t1", SearchFilters(anywhere = true))
        val key = ThreadKey("g1", "t1")
        assertEquals(Mailbox.Trash, model.state.value.source(key))
        model.moveToInbox(key)
        assertEquals(Mailbox.Inbox, model.state.value.search.results.single().place)
        assertTrue(engine.base.calls.any { "t1" in it && "trash" in it.lowercase() })
    }

    @Test fun aSearchIsAnsweredOnceEveryAccountIsAndUndoAsksItAgain() = runTest {
        val (model, engine) = started()
        engine.foundIn["g1"] = mutableMapOf(null to ThreadPage(listOf(row("t1")), null))
        model.searchOpened(everyAccount = true)
        model.find("t1")
        assertEquals(SearchAsk("t1", SearchFilters(), listOf("g1", "i1")), model.state.value.search.answered)
        model.trash(ThreadKey("g1", "t1"))
        assertTrue(model.state.value.search.results.isEmpty())
        model.undoToast()
        assertEquals(1, model.state.value.search.again)
        assertEquals(null, model.state.value.search.answered)
        // One letter asks nothing, so nothing is said to be missing.
        model.find("t")
        assertEquals(null, model.state.value.search.answered)
        // Opened again, nothing of the last search stays.
        model.searchOpened(everyAccount = false)
        assertTrue(model.state.value.search.results.isEmpty())
        assertEquals(listOf("g1"), model.state.value.searchedAccounts)
    }

    @Test fun recentSearchesGoWithTheMail() = runTest {
        val (model, _) = started()
        model.keepSearch("launch")
        model.clearKeptMailNow()
        assertTrue(model.state.value.recentSearches.isEmpty())
        model.keepSearch("launch")
        model.clearAccountMail("i1")
        assertTrue(model.state.value.recentSearches.isEmpty())
        model.keepSearch("launch")
        model.removeAccountNow("i1")
        assertTrue(model.state.value.recentSearches.isEmpty())
    }

    @Test fun familiarPeopleAreThoseTheEngineKnowsMostMailFirst() = runTest {
        val (model, engine) = started()
        engine.peopleByAddress = true
        engine.people = listOf("ana", "ben").map { FoundPerson(it, "$it@example.com", "", false) }
        fun from(id: String, address: String) = row(id).copy(senderAddress = address)
        model.list(inbox, from("1", "ana@example.com"), from("2", "ben@example.com"), from("3", "Ben@example.com"), from("4", "no-reply@example.com"))
        assertEquals(listOf("ben@example.com", "ana@example.com"), model.familiarPeople(listOf("g1")).map { it.address })
        assertTrue(model.familiarPeople(listOf("i1")).isEmpty())
    }

    @Test fun theSampleAnswersTheChips() {
        val engine = SampleEngine()
        fun found(query: String) = engine.search(SampleData.work.id, query, null, 20u).threads.map { it.id }
        assertTrue("launch" in found("has:attachment"))
        assertFalse("payout" in found("has:attachment"))
        assertTrue(engine.search(SampleData.work.id, "is:unread", null, 20u).threads.all { it.unread })
        assertTrue("offsite" in found(SearchFilters(who = SearchFilters.Who.from(SampleData.ana.name)).query("")))
    }

    private fun TestScope.started(lists: SearchLists? = null): Pair<AppModel, AreaEngine> {
        val engine = AreaEngine(FakeEngine(listOf(gmail, imap)))
        return AreaEngine.model(engine, this, lists) to engine
    }
}

/** Lists in a folder of the test's own, written at once. */
internal fun lists(folder: File, secrets: MemorySecrets) = SearchLists.of({ folder }, { secrets }, Dispatchers.Unconfined)

/** Lists [rows] in a mailbox, as if it had been opened. */
internal fun AppModel.list(key: ListingKey, vararg rows: ThreadRow) =
    _state.update { it.copy(listings = it.listings + (key to Listing(rows.toList()))) }
