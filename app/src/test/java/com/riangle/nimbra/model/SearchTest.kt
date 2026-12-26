package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Search and People in it, as iOS's MailboxesTests and PeopleSearchTests. No network. */
class SearchTest {
    @Test fun searchShowsTheDevicesMatchesThenTheServers() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(imap)))
        engine.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("t1"), row("t2"))
        val model = AreaEngine.model(engine, this)

        assertEquals(listOf("t2"), model.state.value.localMatches("T2", "i1").map { it.id })
        // Search words with a colon are the server's.
        assertTrue(model.state.value.localMatches("is:unread", "i1").isEmpty())

        model.find("T1")
        assertEquals(listOf("t1"), model.state.value.search.results.map { it.id })
        assertTrue("search T1" in engine.base.calls)

        model.find("")
        assertTrue(model.state.value.search.results.isEmpty())
    }

    @Test fun theServersResultsMergeWithTheDevicesAndPage() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(imap)))
        engine.base.cached[ListingKey("i1", Mailbox.Inbox)] = listOf(row("mira-1", seconds = 10))
        engine.found[null] = ThreadPage(listOf(row("mira-2", seconds = 20), row("mira-1", seconds = 10)), "p2")
        engine.found["p2"] = ThreadPage(listOf(row("mira-3", seconds = 5), row("mira-2", seconds = 20)), null)
        val model = AreaEngine.model(engine, this)

        model.find("mira")
        val search = model.state.value.search
        assertEquals(listOf("mira-2", "mira-1"), search.results.map { it.id })
        assertTrue(search.results.all { it.accountId == "i1" })
        assertEquals("p2", search.nextPage)
        assertFalse(search.isFinding)

        model.findMore("mira")
        assertEquals(listOf("mira-2", "mira-1", "mira-3"), model.state.value.search.results.map { it.id })
        assertNull(model.state.value.search.nextPage)
        // A searched thread opens from its result.
        assertEquals("mira-3", model.state.value.row(ThreadKey("i1", "mira-3"))?.id)
    }

    // Every account

    private fun rows(vararg ids: Pair<String, Long>, next: String? = null) = ThreadPage(ids.map { (id, at) -> row(id, seconds = at) }, next)

    private fun AppModel.found() = state.value.search.results.map { "${it.accountId}/${it.id}" }

    @Test fun everyAccountIsSearchedAndMergedNewestFirstEachPagingByItself() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(gmail, imap)))
        // The same id in two accounts is two conversations.
        engine.foundIn["g1"] = mutableMapOf(null to rows("a" to 40, "b" to 10, next = "g-2"), "g-2" to rows("b" to 10, "c" to 5))
        engine.foundIn["i1"] = mutableMapOf(null to rows("a" to 30, next = "i-2"), "i-2" to rows("d" to 20, next = "i-3"))
        val model = AreaEngine.model(engine, this)
        model.searchEveryAccount(true)
        model.find("mira")
        assertEquals(listOf("g1/a", "i1/a", "g1/b"), model.found())
        val key = model.state.value.search.nextPage
        model.findMore("mira")
        assertEquals(listOf("g1/a", "i1/a", "i1/d", "g1/b", "g1/c"), model.found())
        assertEquals(mapOf("i1" to "i-3"), model.state.value.search.nextPages)
        assertFalse(key == model.state.value.search.nextPage)

        // Narrowed to one, then every one again.
        model.searchOnly("i1")
        model.find("mira")
        assertEquals(listOf("i1/a"), model.found())
        model.searchOnly(null)
        assertEquals(listOf("g1", "i1"), model.state.value.searchedAccounts)
        model.endRelatedSearch()
        model.searchEveryAccount(false)
        assertEquals("g1", model.state.value.searchedAccount)
    }

    @Test fun oneAccountThatFailsHidesNothingOfTheOthers() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(gmail, imap)))
        engine.base.cached[ListingKey("g1", Mailbox.Inbox)] = listOf(row("mira-kept", seconds = 50))
        engine.foundIn["i1"] = mutableMapOf(null to rows("a" to 30, next = "i-2"))
        engine.unsearchable += "g1"
        val model = AreaEngine.model(engine, this)
        model.searchEveryAccount(true)
        model.find("mira")
        assertEquals(listOf("g1/mira-kept", "i1/a"), model.found())
        assertEquals(setOf("g1"), model.state.value.search.failed)
        assertFalse(model.state.value.search.isFinding)
        assertNull(model.state.value.alert)
        // A page that fails can be asked for again.
        engine.unsearchable += "i1"
        model.findMore("mira")
        assertEquals(mapOf("i1" to "i-2"), model.state.value.search.nextPages)
        assertEquals(2, model.found().size)
        engine.unsearchable.clear()
        model.find("mira")
        assertTrue(model.state.value.search.failed.isEmpty())
    }

    @Test fun aRelatedSearchLooksInItsOwnAccountWhileEveryOneIsSearched() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(gmail, imap)))
        engine.base.cached[ListingKey("g1", Mailbox.Inbox)] = listOf(row("t1"))
        val model = AreaEngine.model(engine, this)
        model.searchEveryAccount(true)
        model.findRelated(RelatedMail.entries.first(), ThreadKey("g1", "t1"), "mira@example.com")
        assertEquals(listOf("g1"), model.state.value.searchedAccounts)
    }

    @Test fun oneLetterIsNotAskedOfTheServer() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(imap)))
        val model = AreaEngine.model(engine, this)
        model.find("m")
        assertFalse(engine.base.calls.any { it.startsWith("search") })
    }

    @Test fun peopleAreOfferedForNamesAndNotForSearchWords() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(gmail)))
        engine.people = listOf(FoundPerson("Elena Brooks", "elena@example.com", "Northwind", true))
        val model = AreaEngine.model(engine, this)

        model.findPeople(" ele ")
        assertEquals(listOf("elena@example.com"), model.state.value.search.people.map { it.address })
        assertTrue("searchPeople ele 3" in engine.base.calls)

        model.findPeople("from:elena")
        assertTrue(model.state.value.search.people.isEmpty())
        model.findPeople("")
        assertEquals(1, engine.base.calls.count { it.startsWith("searchPeople") })
    }

    @Test fun choosingAPersonSearchesMailWithThemOnEveryAccount() = runTest {
        for (kind in listOf(AccountKind.GMAIL, AccountKind.MICROSOFT, AccountKind.IMAP)) {
            val account = Account("a1", "ana@example.org", kind, true, emptyList())
            val model = AreaEngine.model(AreaEngine(FakeEngine(listOf(account))), this)
            val query = model.searchQuery(FoundPerson("Elena Brooks", "elena@example.com", "", true))
            assertEquals("with:elena@example.com", query)
            assertFalse(PersonSearch.offersPeople(query.orEmpty()))
        }
    }

    @Test fun aPersonWhoseAddressCannotBeSearchedForChangesNothing() = runTest {
        val model = AreaEngine.model(AreaEngine(FakeEngine(listOf(gmail))), this)
        // Search words in a contact's address stay out of the search.
        assertNull(model.searchQuery(FoundPerson("Elena", "elena@example.com OR label:secret", "", false)))
        assertNull(model.state.value.alert)
    }

    @Test fun aPersonsPictureNeedsTheirOwnMailToHavePassed() = runTest {
        val engine = AreaEngine(FakeEngine(listOf(gmail)))
        engine.base.cached[ListingKey("g1", Mailbox.Inbox)] = listOf(
            row("t1").copy(senderAddress = "mira@example.com", authenticity = Authenticity.PASS),
            row("t2").copy(senderAddress = "jonah@example.com", authenticity = Authenticity.FAIL),
        )
        val state = AreaEngine.model(engine, this).state.value
        assertEquals(Authenticity.PASS, state.vouched("MIRA@example.com"))
        assertEquals(Authenticity.UNKNOWN, state.vouched("jonah@example.com"))
        assertEquals(Authenticity.UNKNOWN, state.vouched("nobody@example.com"))
    }

    @Test fun theSampleFindsMailFromToOrCopiedToAPerson() {
        val engine = SampleEngine()
        fun found(query: String) = engine.search(SampleData.work.id, query, null, 20u).threads.map { it.id }.toSet()
        // Ana wrote the offsite, and is copied on the launch plan's latest; the user wrote back.
        // Mira wrote the launch plan, the deck in its text.
        assertEquals(setOf("launch", "offsite", "sent-offsite"), found("with:${SampleData.ana.address}"))
        assertEquals(setOf("launch"), found("WITH:\"Mira@Northwind.studio\" deck"))
        // Elena's mail to Jonah, and the notes marked done; not hers on the other account.
        assertEquals(setOf("audit", "kickoff"), found("with:${SampleData.elena.address}"))
    }

    @Test fun theSampleSearchesTrashAndSpamOnlyAnywhere() {
        val engine = SampleEngine()
        fun found(query: String) = engine.search(SampleData.work.id, query, null, 20u).threads
        assertEquals(setOf("launch", "sent-launch"), found("subject:Q4 subject:launch").map { it.id }.toSet())
        val anywhere = found("subject:Q4 subject:launch in:anywhere")
        assertEquals(setOf("launch", "sent-launch", "spam-prize", "trash-launch"), anywhere.map { it.id }.toSet())
        // Each row says where it is, as the engine's do.
        assertEquals(
            mapOf("launch" to Mailbox.Inbox, "sent-launch" to Mailbox.Sent, "spam-prize" to Mailbox.Spam, "trash-launch" to Mailbox.Trash),
            anywhere.associate { it.id to it.place },
        )
        assertEquals(Mailbox.Trash, found("first draft in:anywhere").first().place)
        assertTrue("launch" in found("from:${SampleData.mira.address}").map { it.id })
        assertFalse("sent-launch" in found("from:${SampleData.mira.address}").map { it.id })
    }

    @Test fun theSamplesPeopleAreFoundByAWordOfTheirName() {
        val engine = SampleEngine()
        assertEquals(listOf("jonah@northwind.studio"), engine.searchPeople("jo", 3u).map { it.address })
        assertEquals(listOf("Elena Brooks"), engine.searchPeople("brooks", 3u).map { it.name })
        assertTrue(engine.searchPeople(" ", 3u).isEmpty())
    }

    @Test fun aTipEndsAtItsColonOrWithASpace() {
        assertEquals("from:", SearchTip.From.query)
        assertEquals("is:unread ", SearchTip.Unread.query)
    }

    @Test fun theChipsPickWhereItLooksFromAnyStart() {
        val g1 = FakeEngine.gmail
        val g2 = g1.copy(id = "g2")
        val one = AppState(allAccounts = listOf(g1, g2), accountId = "g1")
        fun AppState.with(every: Boolean, account: String?) = copy(search = search.copy(everyAccount = every, account = account))
        // From one account's inbox: its chip; another's picked; All accounts.
        assertEquals("g1", one.with(false, null).searchedAccount)
        assertEquals("g2", one.with(false, "g2").searchedAccount)
        assertEquals(listOf("g1", "g2"), one.with(true, null).searchedAccounts)
        // All accounts is the chip selected only when they all are searched.
        assertEquals(null, one.with(true, null).searchedAccount)
        assertEquals("g2", one.with(true, "g2").searchedAccount)
    }
}
