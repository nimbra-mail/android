package com.riangle.nimbra.model

import com.riangle.nimbra.core.ActionOutcome
import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.StarredSenderEntry
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.gmail2
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StarredSendersTest {
    private val inbox = ListingKey("g1", Mailbox.Inbox)
    private val mira = "mira@example.com"
    private val t1 = ThreadKey("g1", "t1")

    // Collapse starred emails goes with the switch unless a test says otherwise: the section
    // cut to its newest is what most of these are about.
    private fun engine(on: Boolean = true, vararg accounts: com.riangle.nimbra.core.Account = arrayOf(gmail), collapse: Boolean = on) =
        FakeEngine(accounts.toList()).apply { prefs = standardPreferences.copy(starredSendersOn = on, collapseStarred = collapse) }

    private fun TestScope.started(engine: FakeEngine, rows: List<ThreadRow> = listOf(row("t1"))): AppModel {
        engine.cached[inbox] = rows
        return model(engine, this).also { it.start() }
    }

    private fun AppModel.listed(id: String = "t1") = state.value.listings.getValue(inbox).threads.first { it.id == id }

    private fun AppModel.senders() = state.value.starredSenders.map { it.address }

    private fun person(name: String) = Person(name, "${name.lowercase()}@example.com")

    // Starring a sender

    @Test fun starringASenderStarsTheThreadAndUndoTakesBothBack() = runTest {
        val engine = engine()
        val app = started(engine)
        app.toggleStarSender(t1, mira)
        assertEquals(listOf(mira), app.senders())
        assertTrue(app.listed().starred)
        assertEquals(Toast.What.SenderStarred(mira), app.state.value.toast?.what)

        app.undoToast()
        assertEquals(emptyList<String>(), app.senders())
        assertFalse(app.listed().starred)
    }

    @Test fun undoKeepsAStarTheThreadHadBefore() = runTest {
        val app = started(engine(), listOf(row("t1").copy(starred = true)))
        app.toggleStarSender(t1, mira)
        app.undoToast()
        assertEquals(emptyList<String>(), app.senders())
        assertTrue(app.listed().starred)
    }

    @Test fun aRefusedStarChangesNothing() = runTest {
        val engine = engine()
        val app = started(engine)
        engine.fail("starSender", NimbraException.Failed("No."))
        app.toggleStarSender(t1, mira)
        assertEquals(emptyList<String>(), app.senders())
        assertFalse(app.listed().starred)
    }

    @Test fun aSenderAlreadyStarredElsewhereIsNotStarredTwice() = runTest {
        val engine = engine()
        val app = started(engine)
        engine.starred += StarredSenderEntry(mira, 0)
        app.toggleStarSender(t1, mira)
        assertFalse(app.listed().starred)
        assertEquals(null, app.state.value.toast)
    }

    @Test fun aStarWaitingForTheConnectionStays() = runTest {
        val engine = engine().apply { outcome = ActionOutcome.QUEUED }
        val app = started(engine)
        app.toggleStarSender(t1, mira)
        assertTrue(app.listed().starred)
        assertTrue(app.state.value.isOffline)
        assertEquals(listOf(mira), app.senders())
    }

    @Test fun aFullListSaysSo() = runTest {
        val engine = engine()
        repeat(STARRED_SENDERS_MOST) { engine.starred += StarredSenderEntry("p$it@example.com", 0) }
        val app = started(engine)
        app.toggleStarSender(t1, mira)
        assertEquals(Toast.What.StarredSendersFull, app.state.value.toast?.what)
        assertFalse(engine.calls.any { it.startsWith("starSender") })
    }

    @Test fun stoppingAndUndoingRestoresTheEntry() = runTest {
        val engine = engine().apply { starred += StarredSenderEntry("mira@example.com", 7) }
        val app = started(engine)
        app.toggleStarSender(t1, mira)
        assertEquals(emptyList<String>(), app.senders())
        assertEquals(Toast.What.SenderUnstarred(mira), app.state.value.toast?.what)
        app.undoToast()
        assertEquals(listOf(StarredSenderEntry(mira, 7)), app.state.value.starredSenders)
    }

    @Test fun theListIsReadAgainByANewModel() = runTest {
        val engine = engine().apply { starred += StarredSenderEntry("mira@example.com", 0) }
        assertEquals(listOf(mira), started(engine).senders())
        assertEquals(listOf(mira), started(engine).senders())
    }

    // The notice

    @Test fun theNoticeNamesTheAddressNotTheNameTheSenderChose() = runTest {
        val address = "billing.department.of.payments@example.com"
        val rows = listOf(row("t1").copy(sender = "PayPal", senderAddress = address, senders = listOf(Person("PayPal", address))))
        val app = started(engine(), rows)
        app.toggleStarSender(t1, address)
        assertEquals(Toast.What.SenderStarred("billing.department.…@example.com"), app.state.value.toast?.what)
        app.toggleStarSender(t1, address)
        assertEquals(Toast.What.SenderUnstarred("billing.department.…@example.com"), app.state.value.toast?.what)
    }

    // Which senders a conversation offers

    /** What the engine refuses to list: not ASCII, a hidden or a bidi character, over 254 bytes. */
    @Test fun offersOnlyPlainAddresses() = runTest {
        val refused = listOf("mïra@example.com", "mi\u200Bra@example.com", "\u202Emira@example.com", "a".repeat(250) + "@example.com", "mira@localhost")
        val rows = listOf(row("t1").copy(senderAddress = refused.first(), senders = refused.map { Person("Mira", it) } + person("Bo")))
        val app = started(engine(), rows)
        assertEquals(listOf("bo@example.com"), app.state.value.starrableSenders(t1, FakeFunctions()).map { it.address })
    }

    @Test fun offersTheLatestThreeSendersWithoutYourself() = runTest {
        val rows = listOf(row("t1").copy(senderAddress = gmail.email, senders = listOf(Person("Ana", gmail.email), person("Bo"), person("Cy"), person("Di"), person("Ed"))))
        val app = started(engine(), rows)
        assertEquals(listOf("bo@example.com", "cy@example.com", "di@example.com"), app.state.value.starrableSenders(t1, FakeFunctions()).map { it.address })
    }

    @Test fun offersNothingWithTheFeatureOff() = runTest {
        val app = started(engine(on = false))
        assertEquals(emptyList<Person>(), app.state.value.starrableSenders(t1, FakeFunctions()))
    }

    // The switch

    @Test fun theSwitchGoesThroughThePreferences() = runTest {
        val engine = engine(on = false)
        val app = started(engine)
        engine.calls.clear()
        app.setPreferences(app.state.value.preferences!!.copy(starredSendersOn = true))
        assertTrue("setPreferences" in engine.calls)
        assertTrue(engine.prefs.starredSendersOn)
    }

    // New mail

    @Test fun newMailFromAStarredSenderIsListedAgainWithoutFilters() = runTest {
        val engine = FilterEngine(engine())
        engine.base.cached[inbox] = listOf(row("t1"))
        engine.sync = NotifyEngine.news(listOf("t1"))
        val app = model(engine, this).also { it.start() }
        val refreshed = "refreshMailbox g1 ${Mailbox.Inbox.routeId}"
        engine.base.calls.clear()
        app.checkForNewMail(canAsk = false)
        assertFalse(refreshed in engine.base.calls)
        engine.base.starred += StarredSenderEntry(mira, 0)
        app.loadStarredSenders()
        app.checkForNewMail(canAsk = false)
        assertTrue(refreshed in engine.base.calls)
    }

    @Test fun withTheFeatureOffNewMailIsNotListedAgain() = runTest {
        val engine = FilterEngine(engine(on = false))
        engine.base.starred += StarredSenderEntry(mira, 0)
        engine.sync = NotifyEngine.news(listOf("t1"))
        val app = model(engine, this).also { it.start() }
        engine.base.calls.clear()
        app.checkForNewMail(canAsk = false)
        assertFalse("refreshMailbox g1 ${Mailbox.Inbox.routeId}" in engine.base.calls)
    }

    // Blocking removes a starred sender, and unblocking brings them back: the engine's work

    @Test fun blockingAndUnblockingReadTheListAgain() = runTest {
        val base = engine().apply { starred += StarredSenderEntry("mira@example.com", 0) }
        base.cached[inbox] = listOf(row("t1"))
        val engine = AreaEngine(base)
        val app = model(engine, this).also { it.start() }
        base.starred.clear()
        app.blockSender(t1)
        assertEquals(emptyList<String>(), app.senders())
        base.starred += StarredSenderEntry(mira, 0)
        app.unblock(mira, "g1")
        assertEquals(listOf(mira), app.senders())
    }

    // The Starred section

    private fun rows(count: Int) = (1..count).map { row("s$it", unread = true).copy(starred = true) } + row("plain")

    private fun AppModel.layout(picked: Set<ThreadKey> = emptySet()) =
        state.value.inboxLayout(state.value.listings.getValue(inbox).threads, picked = picked)

    private fun starredFirst(app: AppModel) = app._state.update { it.copy(inboxType = InboxType.StarredFirst) }

    @Test fun theStarredSectionShowsTheNewestThreeAndKeepsTheOpenOne() = runTest {
        val app = started(engine(), rows(6))
        starredFirst(app)
        assertEquals(listOf("s1", "s2", "s3"), app.layout().starred?.map { it.id })
        assertTrue(app.layout().hasMoreStarred)
        assertTrue(app.layout().isStarredMarked)

        app.showsOpenThread(ThreadKey("g1", "s5"))
        assertEquals(listOf("s1", "s2", "s3", "s5"), app.layout().starred?.map { it.id })
        assertEquals(listOf("s1", "s2", "s3", "s5", "s6"), app.layout(picked = setOf(ThreadKey("g1", "s6"))).starred?.map { it.id })
        assertEquals(listOf("plain"), app.layout().groups.flatMap { it.threads }.map { it.id })
    }

    @Test fun withTheFeatureOffTheSectionShowsAllAsBefore() = runTest {
        val app = started(engine(on = false), rows(6))
        starredFirst(app)
        assertEquals(6, app.layout().starred?.size)
        assertFalse(app.layout().hasMoreStarred)
        assertFalse(app.layout().isStarredMarked)
    }

    // Collapse starred emails, apart from Starred senders

    @Test fun withoutCollapseTheSectionListsEveryOne() = runTest {
        val app = started(engine(collapse = false), rows(6))
        starredFirst(app)
        assertEquals(6, app.layout().starred?.size)
        assertFalse(app.layout().hasMoreStarred)
        assertTrue(app.layout().isStarredMarked)
    }

    @Test fun collapseCutsTheSectionWithoutStarredSenders() = runTest {
        val app = started(engine(on = false, collapse = true), rows(6))
        starredFirst(app)
        assertEquals(listOf("s1", "s2", "s3"), app.layout().starred?.map { it.id })
        assertTrue(app.layout().hasMoreStarred)
        assertFalse(app.layout().isStarredMarked)
    }

    @Test fun collapsedWithoutStarredSendersTheColumnGoesAsDrawn() = runTest {
        val app = started(engine(on = false, collapse = true), mixed())
        starredFirst(app)
        assertEquals(listOf("s1", "s2", "s3", "p1", "p2"), app.state.value.threadKeys(ListChoice.Inbox).map { it.threadId })
    }

    @Test fun collapsedWithoutStarredSendersDoneOpensTheStarredThatMovesUp() = runTest {
        val app = started(engine(on = false, collapse = true), rows(4))
        starredFirst(app)
        val open = ThreadKey("g1", "s3")
        app.showsOpenThread(open)
        val before = app.state.value.threadKeys(ListChoice.Inbox, open)
        app.markDone(open)
        assertEquals("s4", app.selectionBeside(ListChoice.Inbox, before, open, older = false)?.threadId)
    }

    // Show all under the Unread filter

    private val starredList = ListingKey("g1", Mailbox.Starred)

    private fun TestScope.showsAllStarred(filter: InboxFilter): AppModel {
        val engine = engine()
        engine.cached[starredList] = listOf(row("s1", unread = true), row("s2"), row("s3", unread = true)).map { it.copy(starred = true) }
        val app = started(engine, rows(6))
        app.setInboxFilter(filter)
        app.showAllStarred()
        app.showListing(starredList)
        app.showsMailboxList(starredList)
        return app
    }

    private fun AppModel.listedStarred() = state.value.threads(ListChoice.Listing(starredList)).map { it.id }

    @Test fun showAllUnderUnreadKeepsTheFilter() = runTest {
        val app = showsAllStarred(InboxFilter.Unread)
        assertEquals(listOf("s1", "s3"), app.listedStarred())
        app.beginSelecting(starredList)
        app.selectAll()
        assertEquals(listOf("s1", "s3"), app.state.value.selectedThreads.map { it.first.threadId })
    }

    @Test fun showAllTakesTheStarredListsFilterOff() = runTest {
        val app = showsAllStarred(InboxFilter.Unread)
        app.showAllInStarred()
        assertEquals(listOf("s1", "s2", "s3"), app.listedStarred())
        assertEquals(InboxFilter.Unread, app.state.value.inboxFilter)
    }

    @Test fun leftTheStarredListListsEveryOneAgain() = runTest {
        val app = showsAllStarred(InboxFilter.Unread)
        app.showsMailboxList(null)
        assertEquals(listOf("s1", "s2", "s3"), app.listedStarred())
    }

    @Test fun showAllWithoutTheFilterFiltersNothingLater() = runTest {
        val app = showsAllStarred(InboxFilter.All)
        app.setInboxFilter(InboxFilter.Unread)
        assertEquals(listOf("s1", "s2", "s3"), app.listedStarred())
    }

    @Test fun selectAllPicksWhatTheSectionedInboxLists() = runTest {
        val app = started(engine(), rows(6))
        starredFirst(app)
        app.beginSelecting(inbox, sectioned = true)
        app.selectAll()
        assertEquals(listOf("plain", "s1", "s2", "s3"), app.state.value.selectedThreads.map { it.first.threadId }.sorted())
        assertTrue(app.state.value.isAllSelected)
    }

    @Test fun selectAllPicksEveryRowOfAFlatList() = runTest {
        val app = started(engine(), rows(6))
        starredFirst(app)
        app.beginSelecting(inbox)
        app.selectAll()
        assertEquals(7, app.state.value.selectedThreads.size)
    }

    @Test fun selectInTheColumnsInboxBarLeavesOutWhatShowAllHolds() = runTest {
        val app = started(engine(), rows(6))
        starredFirst(app)
        app.beginSelectingIn(ListChoice.Inbox)
        app.selectAll()
        assertEquals(listOf("plain", "s1", "s2", "s3"), app.state.value.selectedThreads.map { it.first.threadId }.sorted())
    }

    @Test fun selectInTheColumnsFlatListTakesEveryRow() = runTest {
        val app = started(engine(), rows(6))
        starredFirst(app)
        app.beginSelectingIn(ListChoice.Listing(inbox))
        app.selectAll()
        assertEquals(7, app.state.value.selectedThreads.size)
    }

    @Test fun doneOnAListedStarredOpensTheStarredThatMovesUp() = runTest {
        val app = started(engine(), rows(4))
        starredFirst(app)
        val open = ThreadKey("g1", "s3")
        app.showsOpenThread(open)
        val before = app.state.value.threadKeys(ListChoice.Inbox, open)
        app.markDone(open)
        assertEquals("s4", app.selectionBeside(ListChoice.Inbox, before, open, older = false)?.threadId)
    }

    @Test fun unreadCountsComeFromTheEngineNotTheTrimmedList() = runTest {
        val engine = engine().apply { counts["g1"] = listOf(LabelCount("INBOX", 6u, 7u)) }
        val app = started(engine, rows(6))
        starredFirst(app)
        app.layout()
        assertEquals(6, app.state.value.inboxUnread("g1"))
    }

    @Test fun showAllOpensTheStarredOfTheInboxShown() = runTest {
        val app = started(engine(), rows(6))
        app.showAllStarred()
        assertEquals(ListingKey("g1", Mailbox.Starred), app.state.value.requestedList)
        app.showedRequestedList()
        assertEquals(null, app.state.value.requestedList)
    }

    @Test fun theColumnBesideGoesThroughWhatTheInboxLists() = runTest {
        val app = started(engine(), rows(6))
        starredFirst(app)
        assertEquals(listOf("s1", "s2", "s3", "plain"), app.state.value.threadKeys(ListChoice.Inbox).map { it.threadId })
        assertEquals(7, app.state.value.threadKeys(ListChoice.Listing(inbox)).size)
    }

    @Test fun doneOnTheThirdStarredSkipsUnstarredMailDatedBeforeTheOneThatMovesUp() = runTest {
        fun at(id: String, seconds: Long, starred: Boolean = true) = row(id, seconds = seconds).copy(starred = starred)
        val app = started(engine(), listOf(at("s1", 90), at("s2", 80), at("s3", 70), at("plain", 60, starred = false), at("s4", 50)))
        starredFirst(app)
        val open = ThreadKey("g1", "s3")
        app.showsOpenThread(open)
        val before = app.state.value.threadKeys(ListChoice.Inbox, open)
        app.markDone(open)
        assertEquals("s4", app.selectionBeside(ListChoice.Inbox, before, open, older = false)?.threadId)
    }

    // Moving on beside the list (tablet, foldable): the rows as the Inbox draws them

    /** By date: s1, p1, s2, p2, s3. Drawn: s1, s2, s3 in the section, then p1, p2. */
    private fun mixed() = listOf("s1", "p1", "s2", "p2", "s3")
        .mapIndexed { index, id -> row(id, seconds = 90L - index).copy(starred = id.startsWith("s")) }

    private fun AppModel.beside(id: String) = state.value.threadKeys(ListChoice.Inbox, ThreadKey("g1", id))

    private suspend fun TestScope.opensAfter(id: String, engine: FakeEngine = engine(), action: suspend AppModel.(ThreadKey) -> Unit): String? {
        val app = started(engine, mixed())
        starredFirst(app)
        val open = ThreadKey("g1", id)
        app.showsOpenThread(open)
        val before = app.beside(id)
        app.action(open)
        return app.selectionBeside(ListChoice.Inbox, before, open, older = false)?.threadId
    }

    @Test fun doneOnTheFirstStarredOpensTheOneDrawnUnderIt() = runTest {
        assertEquals("s2", opensAfter("s1") { markDoneFromThread(it) })
    }

    @Test fun doneOnTheSecondStarredOpensTheOneDrawnUnderIt() = runTest {
        assertEquals("s3", opensAfter("s2") { markDoneFromThread(it) })
    }

    @Test fun doneOnTheLastStarredOpensTheFirstOfTheRest() = runTest {
        assertEquals("p1", opensAfter("s3") { markDoneFromThread(it) })
    }

    @Test fun snoozeOnAStarredOpensTheOneDrawnUnderIt() = runTest {
        assertEquals("s2", opensAfter("s1") { snooze(it, 1_900_000_000_000) })
    }

    @Test fun trashOnAStarredOpensTheOneDrawnUnderIt() = runTest {
        assertEquals("s3", opensAfter("s2") { trash(it) })
    }

    @Test fun spamOnAStarredOpensTheOneDrawnUnderIt() = runTest {
        assertEquals("s2", opensAfter("s1") { reportSpam(it) })
    }

    @Test fun nextAndPreviousGoThroughTheRowsAsDrawn() = runTest {
        val app = started(engine(), mixed())
        starredFirst(app)
        fun around(id: String) = neighbours(app.beside(id), ThreadKey("g1", id)).let { it.first?.threadId to it.second?.threadId }
        assertEquals(null to "s2", around("s1"))
        assertEquals("s1" to "s3", around("s2"))
        assertEquals("s3" to "p2", around("p1"))
    }

    @Test fun groupedBySenderTheColumnGoesThroughTheStarredFirstToo() = runTest {
        val engine = engine().apply { prefs = prefs.copy(groupBySender = true) }
        val app = started(engine, mixed())
        starredFirst(app)
        // p1 and p2 are one group: it stands after the starred, where p1 was opened from.
        assertEquals(listOf("s1", "s2", "s3", "p1"), app.beside("p1").map { it.threadId })
    }

    @Test fun withTheFeatureOffTheColumnGoesByDateAsBefore() = runTest {
        val app = started(engine(on = false), mixed())
        starredFirst(app)
        assertEquals(listOf("s1", "p1", "s2", "p2", "s3"), app.beside("s1").map { it.threadId })
        assertEquals("p1", opensAfter("s1", engine(on = false)) { markDoneFromThread(it) })
    }
}
