package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.riangle.nimbra.core.NimbraException

/**
 * Group mail by sender: where a group's row stands in a list, and what the list and the open
 * group do with it. Which conversations share a row is the engine's (`senderGroups`).
 */
class SenderGroupingTest {
    private val inbox = ListingKey("g1", Mailbox.Inbox)
    private val shop = "news@shop.example.com"
    private val ref = SenderGroupRef(inbox, shop)

    private fun thread(id: String, at: Long, unread: Boolean = false) = row(id, account = "g1", unread = unread, seconds = at)

    private fun from(id: String, at: Long, sender: String = shop, unread: Boolean = false) =
        row(id, unread = unread, seconds = at).copy(senderAddress = sender)

    private fun group(vararg threads: ThreadRow) = SenderThreads(shop, threads.toList())

    private fun shown(entries: List<ListEntry>) = entries.map { entry ->
        when (entry) {
            is ListEntry.Conversation -> entry.thread.id
            is ListEntry.Group -> entry.threads.joinToString("+") { it.id }
        }
    }

    private fun list(loaded: List<ThreadRow>, vararg groups: SenderThreads, hasMore: Boolean = false) =
        shown(listEntries(loaded, groups.toList(), hasMore, "g1"))

    // The list

    @Test
    fun aGroupStandsWhereItsNewestDoesAndItsRowsNowhereElse() {
        val loaded = listOf(thread("a", 50), thread("s2", 40), thread("b", 30), thread("s1", 20))
        assertEquals(listOf("a", "s2+s1", "b"), list(loaded, group(loaded[1], loaded[3])))
    }

    @Test
    fun conversationsBeyondThePageAreCounted() {
        val loaded = listOf(thread("s3", 40), thread("b", 30))
        val groups = group(thread("s3", 40), thread("s2", 10), thread("s1", 5))
        assertEquals(listOf("s3+s2+s1", "b"), list(loaded, groups, hasMore = true))
    }

    @Test
    fun aGroupWaitsUntilTheListReachesItsNewest() {
        val loaded = listOf(thread("a", 50), thread("b", 30))
        val groups = group(thread("s2", 10), thread("s1", 5))
        assertEquals(listOf("a", "b"), list(loaded, groups, hasMore = true))
        assertEquals(listOf("a", "b", "s2+s1"), list(loaded, groups))
    }

    @Test
    fun aGroupOfOneIsAPlainRow() {
        val loaded = listOf(thread("s1", 40))
        assertEquals(listOf("s1"), list(loaded, group(loaded[0])))
    }

    @Test
    fun aLoadedCopyIsTheOneShown() {
        val loaded = listOf(thread("s2", 40), thread("s1", 20))
        val stale = group(thread("s2", 40, unread = true), thread("s1", 20))
        val entry = listEntries(loaded, listOf(stale), false, "g1").single() as ListEntry.Group
        assertTrue(entry.threads.none { it.unread })
    }

    // The app

    /** Two conversations from a shop and one from a friend, grouping on. [next]: the list has more to load. */
    private fun TestScope.started(next: String? = null, conversations: Boolean = true): Pair<AppModel, FakeEngine> {
        val engine = FakeEngine(listOf(gmail))
        val rows = listOf(from("s2", 40, unread = true), from("a", 30, "ben@example.com"), from("s1", 20))
        engine.cached[inbox] = rows
        engine.pages[inbox] = ThreadPage(rows, next)
        engine.prefs = engine.prefs.copy(groupBySender = true, conversations = conversations)
        if (!conversations) engine.messagePages[inbox to null] = ThreadPage(rows, next)
        val model = model(engine, this).also { it.start() }
        return model to engine
    }

    private fun entries(model: AppModel) = shown(model.state.value.entries(inbox))

    private fun members(model: AppModel, previous: List<ThreadRow> = emptyList()) =
        model.state.value.members(shop, inbox, previous)

    private fun ids(threads: List<ThreadRow>) = threads.map { it.id }

    private fun older(vararg ids: String, next: String? = null) =
        ThreadPage(ids.mapIndexed { index, id -> from(id, 10L - index) }, next)

    private suspend fun open(model: AppModel) {
        model.openSenderGroup(ref)
        model.loadOlderMail(ref)
    }

    @Test
    fun offAListHasNoGroupsAndTheEngineIsNotAsked() = runTest {
        val (model, engine) = started()
        model._state.update { it.copy(preferences = it.preferences?.copy(groupBySender = false)) }
        engine.calls.clear()
        assertEquals(listOf("s2", "a", "s1"), entries(model))
        assertTrue(engine.calls.none { it.startsWith("senderGroups") })
    }

    @Test
    fun theEngineIsAskedOncePerChangeNotPerRedraw() = runTest {
        val (model, engine) = started()
        model.state.value.grouper?.forget()
        engine.calls.clear()
        assertEquals(listOf("s2+s1", "a"), entries(model))
        assertEquals(listOf("s2+s1", "a"), entries(model))
        assertEquals(1, engine.calls.count { it.startsWith("senderGroups") })
    }

    @Test
    fun messageRowsAreGroupedFromTheListItself() = runTest {
        val (model, _) = started(conversations = false)
        assertEquals(listOf("s2+s1", "a"), entries(model))
    }

    @Test
    fun theCountMayGrowWhileTheListHasMore() = runTest {
        assertTrue(started(next = "2").first.state.value.hasOlderMail(ref))
        assertFalse(started().first.state.value.hasOlderMail(ref))
    }

    @Test
    fun selectAllLeavesGroupsOut() = runTest {
        val (model, _) = started()
        assertEquals(listOf("a"), model.state.value.selectableThreads(inbox).map { it.first.threadId })
    }

    @Test
    fun markingAllReadTakesGroupedConversationsToo() = runTest {
        val (model, _) = started()
        model.markAllRead(ListChoice.Inbox)
        assertTrue(members(model).none { it.unread })
    }

    @Test
    fun theOpenGroupKeepsItsLastConversationAndEmptiesWithIt() = runTest {
        val (model, _) = started()
        val both = members(model)
        assertEquals(listOf("s2", "s1"), ids(both))
        model.markDone(ThreadKey("g1", "s2"))
        val one = members(model, both)
        assertEquals(listOf("s1"), ids(one))
        model.markDone(ThreadKey("g1", "s1"))
        assertEquals(emptyList<ThreadRow>(), members(model, one))
    }

    @Test
    fun openingAGroupMarksNothingRead() = runTest {
        val (model, engine) = started()
        open(model)
        assertTrue(engine.calls.none { it.startsWith("apply") })
    }

    // The group's menu

    @Test
    fun aGroupIsDoneAsOneActionWithOneUndo() = runTest {
        val (model, engine) = started()
        model.askGroup(GroupAsk.Kind.Done, ref, members(model))
        val ask = model.state.value.groupAsk!!
        assertEquals(2, ask.ids.size)
        model.confirmGroup(ask)
        assertEquals(listOf("a"), entries(model))
        assertEquals(listOf("applyMany s2,s1 DONE"), engine.calls.filter { it.startsWith("apply") })
    }

    @Test
    fun mailArrivingWhileTheQuestionIsOpenStays() = runTest {
        val (model, engine) = started()
        model.askGroup(GroupAsk.Kind.Trash, ref, members(model))
        engine.cached[inbox] = listOf(from("s3", 50)) + engine.cached.getValue(inbox)
        engine.pages.remove(inbox)
        model.refreshInbox()
        model.confirmGroup(model.state.value.groupAsk!!)
        assertEquals(listOf("s3", "a"), entries(model))
    }

    @Test
    fun markingAGroupReadAsksOnlyForItsUnreadOnes() = runTest {
        val (model, engine) = started()
        engine.calls.clear()
        model.markGroupRead(ref, members(model))
        assertTrue(members(model).none { it.unread })
        assertEquals(listOf("applyMany s2 MARK_READ"), engine.calls.filter { it.startsWith("apply") })
    }

    // Older mail

    @Test
    fun olderMailJoinsAndTheCountBecomesExact() = runTest {
        val (model, engine) = started(next = "2")
        engine.senderPages["g1 first"] = older("s1", "o1", "o2")
        open(model)
        assertEquals(listOf("s2", "s1", "o1", "o2"), ids(members(model)))
        assertFalse(model.state.value.hasOlderMail(ref))
        assertEquals("o1", model.state.value.thread(ThreadKey("g1", "o1"))?.subject)
    }

    @Test
    fun anEmptyPageWaitsForAScroll() = runTest {
        val (model, engine) = started(next = "2")
        engine.senderPages["g1 first"] = ThreadPage(emptyList(), "p2")
        engine.senderPages["g1 p2"] = older("o1")
        open(model)
        model.loadOlderMail(ref)
        assertEquals(2, members(model).size)
        model.wakeOlderMail(ref)
        model.loadOlderMail(ref)
        assertEquals(3, members(model).size)
    }

    @Test
    fun offlineSaysSoAndAScrollTriesAgain() = runTest {
        val (model, engine) = started(next = "2")
        engine.failingOnce["senderThreads"] = NimbraException.Offline()
        open(model)
        assertTrue(model.state.value.groupSearches.getValue(ref).isOffline)
        engine.senderPages["g1 first"] = older("o1")
        model.wakeOlderMail(ref)
        model.loadOlderMail(ref)
        assertEquals(3, members(model).size)
    }

    @Test
    fun theCountStaysExactAtAMailCheck() = runTest {
        val (model, engine) = started(next = "2")
        engine.more[inbox] = older("o1")
        model.loadMore(inbox)
        assertFalse(model.state.value.hasOlderMail(ref))
        engine.cached[inbox] = model.state.value.listings.getValue(inbox).threads
        model.refreshInbox()
        assertEquals(3, members(model).size)
        assertFalse(model.state.value.hasOlderMail(ref))
    }

    /** The open group with its end on screen, as SenderGroupScreen follows it. */
    private fun TestScope.showing(model: AppModel) {
        model.openSenderGroup(ref)
        backgroundScope.launch { model.followOlderMail(ref) }
        backgroundScope.launch {
            model.state.map { it.groupSearches[ref]?.step ?: 0 }.distinctUntilChanged().collectLatest { model.loadOlderMail(ref) }
        }
        testScheduler.runCurrent()
    }

    private fun asked(engine: FakeEngine) = engine.calls.count { it.startsWith("senderThreads ") }

    @Test
    fun anOpenGroupAsksAgainOnceBackOnline() = runTest {
        val (model, engine) = started(next = "2")
        engine.senderPages["g1 first"] = older("o1")
        engine.failing["senderThreads"] = NimbraException.Offline()
        showing(model)
        // Not while offline, whatever else changes.
        model.setInboxFilter(InboxFilter.All)
        testScheduler.advanceTimeBy(60_000)
        assertEquals(1, asked(engine))
        assertTrue(model.state.value.groupSearches.getValue(ref).isOffline)
        // Back, and gone again as it asks: once more, and no further.
        model.refresh(inbox)
        testScheduler.advanceTimeBy(60_000)
        assertEquals(2, asked(engine))
        assertTrue(model.state.value.groupSearches.getValue(ref).isOffline)
        engine.failing.remove("senderThreads")
        model.refresh(inbox)
        testScheduler.runCurrent()
        assertEquals(3, asked(engine))
        assertFalse(model.state.value.groupSearches.getValue(ref).isOffline)
        assertEquals(listOf("s2", "s1", "o1"), ids(members(model)))
    }

    @Test
    fun backOnlineAnAccountThatRestsWaitsForAScroll() = runTest {
        val (model, engine) = started(next = "2")
        engine.senderPages["g1 first"] = ThreadPage(emptyList(), "p2")
        showing(model)
        assertEquals(1, asked(engine))
        model._state.update { it.copy(isOffline = true) }
        testScheduler.runCurrent()
        model.refresh(inbox)
        testScheduler.runCurrent()
        assertEquals(1, asked(engine))
    }

    @Test
    fun aLateAnswerAfterTheGroupClosedChangesNothing() = runTest {
        val (model, engine) = started(next = "2")
        engine.senderPages["g1 first"] = older("o1")
        val held = Job()
        model.bulkTail = held
        model.openSenderGroup(ref)
        val asking = launch { model.loadOlderMail(ref) }
        testScheduler.runCurrent()
        assertTrue(model.state.value.groupSearches.getValue(ref).isLoading)
        model.closeSenderGroup(inbox)
        held.complete()
        asking.join()
        assertEquals(emptyList<ThreadRow>(), model.state.value.groupSearches.getValue(ref).found)
    }

    @Test
    fun whatAGroupFoundGoesWithTheNextMailCheckAfterItCloses() = runTest {
        val (model, engine) = started(next = "2")
        engine.senderPages["g1 first"] = older("o1")
        open(model)
        model.refreshInbox()
        assertEquals(3, members(model).size)
        model.closeSenderGroup(inbox)
        model.refreshInbox()
        assertEquals(2, members(model).size)
    }

    @Test
    fun aFoundConversationCanBePutAwayAndBroughtBack() = runTest {
        val (model, engine) = started(next = "2")
        engine.senderPages["g1 first"] = older("o1")
        open(model)
        model.askGroup(GroupAsk.Kind.Done, ref, members(model))
        val ask = model.state.value.groupAsk!!
        assertFalse(ask.more)
        val result = model.runBulk(BulkAction.Apply(com.riangle.nimbra.core.ThreadAction.DONE), ask.ids)!!
        assertEquals(listOf("a"), entries(model))
        model.undoBulk(result)
        assertEquals(listOf("s2", "s1", "o1"), ids(members(model)))
    }

    @Test
    fun selectAllInAnOpenGroupLoadsTheOlderOnes() = runTest {
        val (model, engine) = started(next = "2")
        engine.senderPages["g1 first"] = ThreadPage(emptyList(), "p2")
        engine.senderPages["g1 p2"] = older("o1", "o2")
        model.openSenderGroup(ref)
        model.beginSelecting(inbox, sender = shop)
        model.selectAll()
        assertEquals(4, model.state.value.selection?.ids?.size)
    }

    /** Under the Unread filter an older one goes once read, as the list's own do. */
    @Test
    fun theLastOneOfAnUnreadGroupGoesOnceRead() = runTest {
        val (model, engine) = started(next = "2")
        engine.senderPages["g1 first"] = ThreadPage(listOf(from("o1", 10, unread = true)), null)
        model.setInboxFilter(InboxFilter.Unread)
        open(model)
        var listed = members(model)
        assertEquals(listOf("s2", "o1"), ids(listed))
        for (id in listOf("s2", "o1")) {
            model.markRead(ThreadKey("g1", id))
            listed = members(model, listed)
        }
        assertEquals(emptyList<String>(), ids(listed))
    }
}
