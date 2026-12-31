package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadAction

/**
 * What an open group and a group's menu do with the conversations: Select all while older mail
 * is on its way, Delete, Delete forever and Move to, through the app.
 */
class SenderGroupActionsTest {
    private val inbox = ListingKey("g1", Mailbox.Inbox)
    private val trash = ListingKey("g1", Mailbox.Trash)
    private val shop = "news@shop.example.com"
    private val ref = SenderGroupRef(inbox, shop)
    private val trashed = SenderGroupRef(trash, shop)

    private fun from(id: String, at: Long, sender: String = shop, account: String? = null) =
        row(id, account = account, seconds = at).copy(senderAddress = sender)

    private val rows get() = listOf(from("s2", 40), from("a", 30, "ben@example.com"), from("s1", 20))

    /** Two conversations from a shop around one from a friend, in the Inbox and in Trash, grouping on. */
    private fun TestScope.started(next: String? = null): Pair<AppModel, FakeEngine> {
        val engine = FakeEngine(listOf(gmail))
        for (key in listOf(inbox, trash)) {
            engine.cached[key] = rows
            engine.pages[key] = ThreadPage(rows, next.takeIf { key == inbox })
        }
        engine.prefs = engine.prefs.copy(groupBySender = true)
        val model = model(engine, this).also { it.start() }
        return model to engine
    }

    private fun page(vararg ids: String, next: String? = null) =
        ThreadPage(ids.mapIndexed { index, id -> from(id, 10L - index) }, next)

    private fun members(model: AppModel, ref: SenderGroupRef = this.ref) = model.state.value.members(shop, ref.key)

    private fun ids(threads: List<ThreadRow>) = threads.map { it.id }

    private fun listed(model: AppModel, key: ListingKey) = ids(model.state.value.listings[key]?.threads.orEmpty())

    private fun calls(engine: FakeEngine, name: String) = engine.calls.filter { it.startsWith("$name ") }

    // Select all while a page is loading

    /** The group open, its first older page held, and Select all tapped. */
    private fun TestScope.selectingWhileAPageLoads(model: AppModel, held: Job): Pair<Job, Job> {
        model.bulkTail = held
        model.openSenderGroup(ref)
        val loading = launch { model.loadOlderMail(ref) }
        testScheduler.runCurrent()
        model.beginSelecting(inbox, sender = shop)
        val selecting = launch { model.selectAll() }
        testScheduler.runCurrent()
        assertEquals(2, model.state.value.selection?.ids?.size)
        return loading to selecting
    }

    @Test
    fun selectAllWaitsForAPageAlreadyLoading() = runTest {
        val (model, engine) = started(next = "2")
        engine.senderPages["g1 first"] = page("o1", next = "p2")
        engine.senderPages["g1 p2"] = page("o2")
        val held = Job()
        val (loading, selecting) = selectingWhileAPageLoads(model, held)
        held.complete()
        loading.join()
        selecting.join()
        assertEquals(4, model.state.value.selection?.ids?.size)
    }

    @Test
    fun selectAllStopsWhenThePageItWaitedForFails() = runTest {
        val (model, engine) = started(next = "2")
        engine.failing["senderThreads"] = NimbraException.Offline()
        val held = Job()
        val (loading, selecting) = selectingWhileAPageLoads(model, held)
        held.complete()
        loading.join()
        selecting.join()
        assertEquals(2, model.state.value.selection?.ids?.size)
        // The page under way, and one more try.
        assertEquals(2, calls(engine, "senderThreads").size)
    }

    @Test
    fun cancelEndsASelectAllThatWaits() = runTest {
        val (model, engine) = started(next = "2")
        engine.senderPages["g1 first"] = page("o1")
        val held = Job()
        val (loading, selecting) = selectingWhileAPageLoads(model, held)
        model.endSelecting()
        // Ends with the page still held.
        selecting.join()
        assertNull(model.state.value.selection)
        held.complete()
        loading.join()
    }

    @Test
    fun anAnswerFromAnotherSpaceDoesNotLeaveTheSearchLoading() = runTest {
        val (model, _) = started(next = "2")
        val held = Job()
        model.bulkTail = held
        model.openSenderGroup(ref)
        val loading = launch { model.loadOlderMail(ref) }
        testScheduler.runCurrent()
        model.spaceGeneration++
        held.complete()
        loading.join()
        assertFalse(model.state.value.groupSearches.getValue(ref).isLoading)
    }

    // One conversation left

    @Test
    fun theOneLeftInAnOpenGroupCanBeSelected() = runTest {
        val (model, engine) = started()
        model.openSenderGroup(ref)
        val shown = members(model)
        // As the open group does with what it lists.
        model.keepGroupRows(ref, shown)
        model.markDone(ThreadKey("g1", "s2"))
        val left = model.state.value.members(shop, inbox, shown)
        assertEquals(listOf("s1"), ids(left))
        model.keepGroupRows(ref, left)
        model.beginSelecting(inbox, ThreadKey("g1", "s1"), shop)
        assertEquals(listOf("s1"), ids(model.state.value.selectedThreads.map { it.second }))
        model.deselectAll()
        model.selectAll()
        assertEquals(listOf("s1"), ids(model.state.value.selectedThreads.map { it.second }))
        assertTrue(model.state.value.isAllSelected)
        model.actOnSelection(BulkAction.Apply(ThreadAction.MARK_READ))
        assertEquals(listOf("applyMany s1 MARK_READ"), calls(engine, "applyMany"))
    }

    // Select all in the grouped list

    /** The Inbox's page "2" holds only the shop's conversations, which its group takes. */
    private fun TestScope.selectingPastAFoldedPage(third: ThreadPage): Pair<AppModel, FakeEngine> {
        val (model, engine) = started(next = "2")
        engine.morePages["2"] = ThreadPage(listOf(from("s0", 15)), "3")
        engine.morePages["3"] = third
        model.beginSelecting(inbox)
        return model to engine
    }

    private fun selected(model: AppModel) = ids(model.state.value.selectedThreads.map { it.second })

    @Test
    fun selectAllGoesOnPastAPageThatFoldsIntoAGroup() = runTest {
        val friend = from("b", 5, "eve@example.com")
        val (model, engine) = selectingPastAFoldedPage(third = ThreadPage(listOf(friend), null))
        model.selectAll()
        assertEquals(listOf("a", "b"), selected(model))
        assertEquals(listOf("loadMore g1 inbox 2", "loadMore g1 inbox 3"), calls(engine, "loadMore"))
    }

    /** The same page again and again brings nothing: no more asking. */
    @Test(timeout = 60_000)
    fun selectAllStopsAtAPageThatBringsNothingNew() = runTest {
        val (model, engine) = selectingPastAFoldedPage(third = ThreadPage(listOf(from("s0", 15)), "2"))
        model.selectAll()
        assertEquals(listOf("a"), selected(model))
        assertTrue(calls(engine, "loadMore").size <= 3)
    }

    /** Pages that only fold into groups pick no row: how much loads has a limit too. */
    @Test(timeout = 60_000)
    fun selectAllLoadsNoWholeMailboxOfGroups() = runTest {
        val (model, engine) = started(next = "0")
        for (page in 0 until 60) {
            val mail = (0 until 100).map { from("p$page-$it", 15) }
            engine.morePages["$page"] = ThreadPage(mail, "${page + 1}")
        }
        model.beginSelecting(inbox)
        model.selectAll()
        assertEquals(listOf("a"), selected(model))
        assertEquals(20, calls(engine, "loadMore").size)
    }

    @Test
    fun selectAllStopsWhenTheNextPageFails() = runTest {
        val (model, engine) = selectingPastAFoldedPage(third = ThreadPage(emptyList(), null))
        engine.failing["loadMore"] = NimbraException.Offline()
        model.selectAll()
        assertEquals(listOf("a"), selected(model))
        assertEquals(1, calls(engine, "loadMore").size)
    }

    // The group's menu

    /** The open group of the Inbox with one older conversation found. */
    private suspend fun TestScope.startedWithOlder(): Pair<AppModel, FakeEngine> {
        val (model, engine) = started(next = "2")
        engine.senderPages["g1 first"] = page("o1")
        model.openSenderGroup(ref)
        model.loadOlderMail(ref)
        return model to engine
    }

    @Test
    fun deletingAGroupAndUndoingBringsAllOfItBack() = runTest {
        val (model, engine) = startedWithOlder()
        model.askGroup(GroupAsk.Kind.Trash, ref, members(model))
        model.confirmGroup(model.state.value.groupAsk!!)
        assertEquals(listOf("a"), listed(model, inbox))
        assertEquals(emptyList<ThreadRow>(), members(model))
        assertEquals(listOf("applyMany s2,s1,o1 TRASH"), calls(engine, "applyMany"))
        model.undoToast()
        assertEquals(listOf("s2", "a", "s1"), listed(model, inbox))
        assertEquals(listOf("s2", "s1", "o1"), ids(members(model)))
        assertEquals(2, calls(engine, "applyMany").size)
    }

    /** New mail comes while the question about a closed group is open. */
    @Test
    fun aMailCheckKeepsTheOlderOnesAQuestionNames() = runTest {
        val (model, engine) = startedWithOlder()
        val older = members(model)
        model.closeSenderGroup(inbox)
        model.askGroup(GroupAsk.Kind.Trash, ref, older)
        model.refresh(inbox)
        model.confirmGroup(model.state.value.groupAsk!!)
        assertEquals(listOf("applyMany s2,s1,o1 TRASH"), calls(engine, "applyMany"))
    }

    @Test
    fun aMailCheckKeepsTheOlderOnesOfAGroupBeingMoved() = runTest {
        val (model, _) = startedWithOlder()
        val older = members(model)
        model.closeSenderGroup(inbox)
        model.moveGroup(ref, older)
        model.refresh(inbox)
        assertEquals(listOf("s2", "s1", "o1"), model.state.value.groupMove!!.request.threads.map { it.threadId })
        assertEquals(1, model.state.value.groupSearches[ref]?.found?.size)
        model.dismissGroupMove()
        model.refresh(inbox)
        assertNull(model.state.value.groupSearches[ref])
    }

    @Test
    fun aSearchUnderUnreadIsNotTheWholeOfAll() = runTest {
        val (model, _) = startedWithOlder()
        model._state.value = model.state.value.copy(wholeGroups = emptySet())
        assertFalse(model.state.value.hasOlderMail(ref))
        model._state.value = model.state.value.copy(inboxFilter = InboxFilter.Unread)
        assertTrue(model.state.value.hasOlderMail(ref))
    }

    /** Trash shown, and Delete forever asked for the shop's group. */
    private suspend fun TestScope.askingToDelete(): Triple<AppModel, FakeEngine, GroupAsk> {
        val (model, engine) = started()
        model.show(trash)
        model.askGroup(GroupAsk.Kind.DeleteForever, trashed, members(model, trashed))
        return Triple(model, engine, model.state.value.groupAsk!!)
    }

    @Test
    fun deleteForeverTakesOnlyWhatWasAskedAboutAndIsStillInTrash() = runTest {
        val (model, engine, ask) = askingToDelete()
        assertEquals(emptyList<String>(), calls(engine, "delete"))
        // Meanwhile one was restored elsewhere and another arrived.
        engine.cached[trash] = listOf(from("s3", 50), from("s2", 40), from("a", 30, "ben@example.com"))
        engine.pages.remove(trash)
        model.refresh(trash)
        model.confirmGroup(ask)
        assertEquals(listOf("delete s2"), calls(engine, "delete"))
        assertEquals(listOf("s3", "a"), listed(model, trash))
    }

    @Test
    fun cancellingTheQuestionDeletesNothing() = runTest {
        val (model, engine, _) = askingToDelete()
        model.dismissGroupAsk()
        model.refresh(trash)
        assertEquals(emptyList<String>(), calls(engine, "delete"))
        assertEquals(listOf("s2", "a", "s1"), listed(model, trash))
    }

    @Test
    fun withoutFullAccessItAsksAndDeletesNothing() = runTest {
        val (model, engine, ask) = askingToDelete()
        engine.failingOnce["delete"] = NimbraException.NeedsFullAccess()
        model.confirmGroup(ask)
        assertEquals(ask, model.state.value.groupNeedsAccess)
        assertEquals(listOf("s2", "a", "s1"), listed(model, trash))
        // The one refused call, and no other.
        assertEquals(listOf("delete s2"), calls(engine, "delete"))
    }

    /** The app comes back in front, and checks for mail, before the sign-in has ended. */
    @Test
    fun aMailCheckDuringTheSignInKeepsTheOlderOnesToDelete() = runTest {
        val engine = FakeEngine(listOf(gmail))
        engine.cached[trash] = rows
        engine.pages[trash] = ThreadPage(rows, "2")
        engine.senderPages["g1 first"] = page("o1")
        engine.prefs = engine.prefs.copy(groupBySender = true)
        val google = OAuthConfig.make("123-abc.apps.googleusercontent.com", "", "com.googleusercontent.apps.123-abc")
        val model = Fixture.app(engine, this, google).also { it.start() }
        model.show(trash)
        model.openSenderGroup(trashed)
        model.loadOlderMail(trashed)
        val all = members(model, trashed)
        model.closeSenderGroup(trash)
        engine.failingOnce["delete"] = NimbraException.NeedsFullAccess()
        model.askGroup(GroupAsk.Kind.DeleteForever, trashed, all)
        model.confirmGroup(model.state.value.groupAsk!!)
        engine.calls.clear()
        model.allowGroupDelete(model.state.value.groupNeedsAccess!!)
        model.signInPageOpened()
        model.refresh(trash)
        model.finishSignIn("com.googleusercontent.apps.123-abc:/oauth2redirect?code=ok")
        assertEquals(listOf("delete s2", "delete s1", "delete o1"), calls(engine, "delete"))
        // Then the search is forgotten as any other.
        model.refresh(trash)
        assertNull(model.state.value.groupSearches[trashed])
    }

    /** The open group's screen: keeps what it lists, and goes back to the list as it does. */
    private fun TestScope.showOpenGroup(model: AppModel, ref: SenderGroupRef) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            var hasListed = false
            model.state.collect { state ->
                if (state.openGroup != ref) return@collect
                val listed = state.members(shop, ref.key, state.openGroupRows)
                model.keepGroupRows(ref, listed)
                if (listed.isNotEmpty()) hasListed = true
                if (hasListed && listed.isEmpty() && state.leavesWhenEmpty(ref)) model.closeSenderGroup(ref.key)
            }
        }
    }

    /** The shop's group open in Trash, "o1" of it known only from its own search. */
    private suspend fun TestScope.openInTrash(): Pair<AppModel, FakeEngine> {
        val engine = FakeEngine(listOf(gmail))
        engine.cached[trash] = rows
        engine.pages[trash] = ThreadPage(rows, "2")
        engine.senderPages["g1 first"] = page("o1")
        engine.prefs = engine.prefs.copy(groupBySender = true)
        val google = OAuthConfig.make("123-abc.apps.googleusercontent.com", "", "com.googleusercontent.apps.123-abc")
        val model = Fixture.app(engine, this, google).also { it.start() }
        model.show(trash)
        model.openSenderGroup(trashed)
        model.loadOlderMail(trashed)
        showOpenGroup(model, trashed)
        assertEquals(listOf("s2", "s1", "o1"), ids(members(model, trashed)))
        return model to engine
    }

    /** All of it selected and refused; mail is checked before the question about access is answered. */
    @Test
    fun anOpenGroupRefusedFullAccessKeepsTheOlderOnesToDelete() = runTest {
        val (model, engine) = openInTrash()
        val all = members(model, trashed).keys(trash)
        engine.failingOnce["delete"] = NimbraException.NeedsFullAccess()
        assertEquals(DeleteOutcome.NeedsFullAccess, model.deleteForever(all))
        model.refresh(trash)
        engine.calls.clear()
        model.grantFullAccessThenDelete(all) {}
        model.signInPageOpened()
        model.finishSignIn("com.googleusercontent.apps.123-abc:/oauth2redirect?code=ok")
        assertEquals(listOf("delete s2", "delete s1", "delete o1"), calls(engine, "delete"))
        // Deleted now: the group is left.
        assertNull(model.state.value.openGroup)
    }

    @Test
    fun anOpenGroupStaysUntilDeleteForeverIsAnswered() = runTest {
        val (model, engine) = openInTrash()
        val all = members(model, trashed).keys(trash)
        var meanwhile: SenderGroupRef? = null
        engine.onFail = { meanwhile = model.state.value.openGroup }
        engine.failingOnce["delete"] = NimbraException.NeedsFullAccess()
        model.deleteForever(all)
        assertEquals(trashed, meanwhile)
        assertEquals(trashed, model.state.value.openGroup)
        assertEquals(listOf("s2", "s1", "o1"), ids(members(model, trashed)))
    }

    /** One left is no group in the list: only the open one still has it. */
    @Test
    fun theLastOfAnOpenGroupComesBackToItWhenRefused() = runTest {
        val (model, engine) = openInTrash()
        val (first, second, last) = members(model, trashed).keys(trash)
        model.deleteForever(listOf(first, second))
        assertEquals(listOf("o1"), ids(model.state.value.openGroupRows))
        engine.failingOnce["delete"] = NimbraException.NeedsFullAccess()
        assertEquals(DeleteOutcome.NeedsFullAccess, model.deleteForever(last))
        assertEquals(trashed, model.state.value.openGroup)
        assertEquals(listOf("o1"), ids(model.state.value.openGroupRows))
        model.deleteForever(last)
        assertNull(model.state.value.openGroup)
    }

    @Test
    fun movingAGroupTakesAllOfItWithOneUndo() = runTest {
        val (model, engine) = startedWithOlder()
        val label = MailLabel(id = "L1", name = "Travel", index = 0, color = null)
        model.runBulk(BulkAction.Move(label, leavesInbox = true), members(model).keys(inbox))
        assertEquals(listOf("a"), listed(model, inbox))
        assertEquals(emptyList<ThreadRow>(), members(model))
        assertEquals(listOf("relabelMany s2,s1,o1 +[L1] -[]"), calls(engine, "relabelMany"))
        model.undoToast()
        assertEquals(listOf("s2", "a", "s1"), listed(model, inbox))
        assertEquals(listOf("s2", "s1", "o1"), ids(members(model)))
    }

    @Test
    fun moveToIsNotOfferedAcrossAccountsNorInTrashAndSpam() = runTest {
        val (model, _) = started()
        val mine = members(model)
        val other = from("m1", 5, account = imap.id)
        assertTrue(canMoveGroup(ref, mine))
        assertFalse(canMoveGroup(ref, mine + other))
        assertFalse(canMoveGroup(trashed, mine))
        assertFalse(canMoveGroup(SenderGroupRef(ListingKey("g1", Mailbox.Spam), shop), mine))
    }
}
