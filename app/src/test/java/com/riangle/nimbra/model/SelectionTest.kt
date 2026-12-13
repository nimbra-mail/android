package com.riangle.nimbra.model

import com.riangle.nimbra.core.ActionOutcome
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadOutcome
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Selecting many conversations and acting on them as one job (iOS: SelectionTests): what is
 * picked, what the bar offers by mailbox, batches through `applyMany`/`relabelMany`, outcomes,
 * Undo as one inverse job, and Cancel stopping only what has not gone out.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SelectionTest {
    private val inbox = ListingKey("g1", Mailbox.Inbox)

    /** A started model whose Gmail inbox lists [ids], in that order. */
    private fun TestScope.app(ids: List<String>, unread: Set<String> = emptySet(), engine: FakeEngine = FakeEngine(listOf(gmail))): Pair<AppModel, FakeEngine> {
        val model = model(engine, this).also { it.start() }
        model._state.update { it.copy(listings = it.listings + (inbox to Listing(ids.map { id -> row(id, unread = id in unread) }))) }
        return model to engine
    }

    private fun id(thread: String, account: String = "g1") = ThreadKey(account, thread)

    private fun AppModel.listed(key: ListingKey = inbox): List<String> = state.value.listings[key]?.threads?.map { it.id }.orEmpty()

    private fun FakeEngine.manyCalls(): List<String> = calls.filter { it.startsWith("applyMany") || it.startsWith("relabelMany") }

    private fun AppModel.list(key: ListingKey, vararg ids: String, account: String? = null) =
        _state.update { it.copy(listings = it.listings + (key to Listing(ids.map { id -> row(id, account) }))) }

    private val receipts = MailLabel("L1", "Receipts", 0)

    // Selection

    @Test fun pickingTogglingAndExtending() = runTest {
        val (app, _) = app(listOf("a", "b", "c", "d", "e"))
        assertFalse(app.state.value.isSelecting(inbox))
        app.beginSelecting(inbox, id("b"))
        assertTrue(app.state.value.isSelecting(inbox))
        assertEquals(listOf("b"), app.state.value.selectedThreads.map { it.first.threadId })

        app.extendSelection(id("d"))
        assertEquals(listOf("b", "c", "d"), app.state.value.selectedThreads.map { it.first.threadId })
        app.toggleSelected(id("c"))
        assertEquals(listOf("b", "d"), app.state.value.selectedThreads.map { it.first.threadId })
        // Extending goes up as well, from the last row picked or unpicked.
        app.extendSelection(id("a"))
        assertEquals(listOf("a", "b", "c", "d"), app.state.value.selectedThreads.map { it.first.threadId })

        app.endSelecting()
        assertNull(app.state.value.selection)
        assertTrue(app.state.value.selectedThreads.isEmpty())
    }

    @Test fun selectAllAndDeselectAll() = runTest {
        val (app, _) = app(listOf("a", "b", "c"))
        app.beginSelecting(inbox)
        assertTrue(app.state.value.selectedThreads.isEmpty())
        assertFalse(app.state.value.isAllSelected)
        app.selectAll()
        assertTrue(app.state.value.isAllSelected)
        assertEquals(3, app.state.value.selectedThreads.size)
        app.deselectAll()
        assertTrue(app.state.value.selectedThreads.isEmpty())
        assertTrue(app.state.value.isSelecting(inbox))
    }

    @Test fun selectAllLoadsTheRestOfTheMailbox() = runTest {
        val (app, engine) = app(listOf("a", "b"))
        app._state.update { it.copy(listings = it.listings + (inbox to it.listings.getValue(inbox).copy(nextPage = "p2"))) }
        engine.more[inbox] = ThreadPage(listOf(row("c"), row("d")), null)
        app.beginSelecting(inbox)
        app.selectAll()
        assertTrue(engine.calls.any { it.startsWith("loadMore") && it.endsWith("p2") })
        assertEquals(listOf("a", "b", "c", "d"), app.state.value.selectedThreads.map { it.first.threadId })
    }

    @Test fun selectAllStopsAtTheMost() = runTest {
        val (app, _) = app((1..SELECT_ALL_MOST + 5).map { "t$it" })
        app.beginSelecting(inbox)
        app.selectAll()
        assertEquals(SELECT_ALL_MOST, app.state.value.selectedThreads.size)
        assertEquals(Toast.What.SelectedFirst(SELECT_ALL_MOST), app.state.value.toast?.what)
    }

    @Test fun aThreadThatLeftTheListIsNoLongerPicked() = runTest {
        val (app, _) = app(listOf("a", "b"))
        app.beginSelecting(inbox, id("a"))
        app.toggleSelected(id("b"))
        app.list(inbox, "b")
        assertEquals(listOf("b"), app.state.value.selectedThreads.map { it.first.threadId })
    }

    // What the bar offers

    @Test fun optionsFollowEachMailboxsRules() {
        val unread = id("a") to row("a", unread = true)
        val read = id("b") to row("b")
        val other = id("c", "i1") to row("c", "i1")
        val labels: (String) -> Boolean? = { it == "g1" }

        val inbox = BulkOptions.of(Mailbox.Inbox, listOf(unread, read), labels)
        assertEquals(BulkAction.Apply(ThreadAction.DONE), inbox.primary)
        assertEquals(ThreadAction.MARK_READ, inbox.read)
        assertEquals(ThreadAction.STAR, inbox.star)
        assertEquals("g1", inbox.accountId)
        assertTrue(inbox.canLabel && inbox.canSnooze && inbox.canReportSpam)
        assertFalse(inbox.deletesForever)

        val trash = BulkOptions.of(Mailbox.Trash, listOf(read), labels)
        assertEquals(BulkAction.Restore(ThreadAction.UNTRASH, Mailbox.Trash), trash.primary)
        assertEquals(ThreadAction.MARK_UNREAD, trash.read)
        assertTrue(trash.deletesForever)
        assertFalse(trash.canReportSpam || trash.canSnooze)

        val spam = BulkOptions.of(Mailbox.Spam, listOf(read), labels)
        assertEquals(BulkAction.Restore(ThreadAction.NOT_SPAM, Mailbox.Spam), spam.primary)
        assertFalse(spam.canReportSpam)

        val done = BulkOptions.of(Mailbox.Done, listOf(read), labels)
        assertEquals(BulkAction.Restore(ThreadAction.MOVE_TO_INBOX, Mailbox.Done), done.primary)

        // A label's own list has no Done; two accounts have no Label or Move to; folders
        // (IMAP) have Move to but no Label.
        val label = BulkOptions.of(Mailbox.Label("L1"), listOf(read, other), labels)
        assertNull(label.primary)
        assertNull(label.accountId)
        assertFalse(label.canLabel)
        val folders = BulkOptions.of(Mailbox.Inbox, listOf(other), labels)
        assertEquals("i1", folders.accountId)
        assertFalse(folders.canLabel)

        val starred = id("b") to row("b").copy(starred = true)
        assertEquals(ThreadAction.UNSTAR, BulkOptions.of(Mailbox.Inbox, listOf(starred), labels).star)
    }

    // One job

    @Test fun doneOnASelectionIsOneCallAndOneToast() = runTest {
        val (app, engine) = app(listOf("a", "b", "c", "d"))
        app.beginSelecting(inbox, id("a"))
        app.toggleSelected(id("c"))
        app.actOnSelection(BulkAction.Apply(ThreadAction.DONE))
        assertNull(app.state.value.selection)
        assertEquals(listOf("b", "d"), app.listed())
        assertEquals(listOf("applyMany a,c DONE"), engine.manyCalls())
        val toast = app.state.value.toast
        assertEquals(Toast.What.BulkDone(BulkAction.Apply(ThreadAction.DONE), 2, undoing = false, whole = true, stopped = 0, failed = 0, reason = null), toast?.what)
        assertNull(toast?.progress)
        assertNotNull(toast?.undo)
    }

    @Test fun batchesGoAccountByAccountAtMostTheBatchSize() = runTest {
        val (app, engine) = app(listOf("a", "b", "c"), engine = FakeEngine(listOf(gmail, imap)))
        app.list(ListingKey("i1", Mailbox.Inbox), "x", "y")
        app.bulkBatchSize = 2
        app.runBulk(BulkAction.Apply(ThreadAction.MARK_READ), listOf(id("a"), id("x", "i1"), id("b"), id("c"), id("y", "i1")))
        assertEquals(listOf("applyMany a,b MARK_READ", "applyMany c MARK_READ", "applyMany x,y MARK_READ"), engine.manyCalls())
        assertTrue(app.state.value.listings.getValue(inbox).threads.none { it.unread })
    }

    @Test fun refusedThreadsArePutBackAndSaid() = runTest {
        val (app, engine) = app(listOf("a", "b", "c"))
        engine.manyOutcomes["b"] = ThreadOutcome.Failed("It is not there any more.")
        val result = app.runBulk(BulkAction.Apply(ThreadAction.TRASH), listOf(id("a"), id("b"), id("c")))!!
        assertEquals(listOf("a", "c"), result.went.map { it.key.threadId })
        assertEquals(listOf("b"), result.failed.map { it.first.key.threadId })
        assertEquals(listOf("b"), app.listed())
        assertEquals(
            Toast.What.BulkDone(BulkAction.Apply(ThreadAction.TRASH), 2, false, whole = false, stopped = 0, failed = 1, reason = Words.Verbatim("It is not there any more.")),
            app.state.value.toast?.what,
        )
    }

    @Test fun aBatchThatFailsWholeFailsEachThread() = runTest {
        val (app, engine) = app(listOf("a", "b"))
        engine.fail("applyMany", NimbraException.Failed("No."))
        val result = app.runBulk(BulkAction.Apply(ThreadAction.SPAM), listOf(id("a"), id("b")))!!
        assertTrue(result.went.isEmpty())
        assertEquals(2, result.failed.size)
        assertEquals(listOf("a", "b"), app.listed())
        assertNull(app.state.value.alert)
        assertNull(app.state.value.toast?.undo)
    }

    @Test fun queuedOfflineStaysDoneAndCanBeUndone() = runTest {
        val (app, engine) = app(listOf("a", "b"))
        engine.outcome = ActionOutcome.QUEUED
        val result = app.runBulk(BulkAction.Apply(ThreadAction.DONE), listOf(id("a"), id("b")))!!
        assertEquals(2, result.went.size)
        assertTrue(app.state.value.isOffline)
        assertTrue(app.listed().isEmpty())
        assertNotNull(app.state.value.toast?.undo)
    }

    // Undo

    @Test fun undoReversesTheWholeJobInOneCall() = runTest {
        val (app, engine) = app(listOf("a", "b", "c", "d"))
        val result = app.runBulk(BulkAction.Apply(ThreadAction.DONE), listOf(id("a"), id("c")))!!
        assertEquals(listOf("b", "d"), app.listed())

        app.undoToast()
        assertEquals(listOf("a", "b", "c", "d"), app.listed())
        assertEquals("applyMany a,c MOVE_TO_INBOX", engine.manyCalls().last())
        assertEquals(Toast.What.BulkDone(BulkAction.Apply(ThreadAction.MOVE_TO_INBOX), 2, undoing = true, whole = true, stopped = 0, failed = 0, reason = null), app.state.value.toast?.what)
        // No Undo of the Undo.
        assertNull(app.state.value.toast?.undo)
        assertEquals(BulkAction.Apply(ThreadAction.MOVE_TO_INBOX), result.action.inverse(FakeFunctions()))
    }

    @Test fun undoSkipsWhatWasRefused() = runTest {
        val (app, engine) = app(listOf("a", "b"), unread = setOf("a", "b"))
        engine.manyOutcomes["b"] = ThreadOutcome.Failed("No")
        val result = app.runBulk(BulkAction.Apply(ThreadAction.MARK_READ), listOf(id("a"), id("b")))!!
        engine.manyOutcomes.clear()
        app.undoBulk(result)
        assertEquals("applyMany a MARK_UNREAD", engine.manyCalls().last())
        assertTrue(app.state.value.listings.getValue(inbox).threads.all { it.unread })
    }

    @Test fun anUndoTheServerRefusesTakesThemOutAgain() = runTest {
        val (app, engine) = app(listOf("a", "b"))
        val result = app.runBulk(BulkAction.Apply(ThreadAction.TRASH), listOf(id("a"), id("b")))!!
        engine.manyOutcomes["a"] = ThreadOutcome.Failed("No")
        app.undoBulk(result)
        assertEquals(listOf("b"), app.listed())
        assertEquals(
            Toast.What.BulkDone(BulkAction.Apply(ThreadAction.UNTRASH), 1, undoing = true, whole = false, stopped = 0, failed = 1, reason = Words.Verbatim("No")),
            app.state.value.toast?.what,
        )
    }

    @Test fun moveLabelsFirstThenLeavesTheInboxAndUndoGoesBack() = runTest {
        val (app, engine) = app(listOf("a", "b", "c"))
        val result = app.runBulk(BulkAction.Move(receipts, leavesInbox = true), listOf(id("a"), id("b")))!!
        assertEquals(listOf("relabelMany a,b +[L1] -[]", "applyMany a,b DONE"), engine.manyCalls())
        assertEquals(listOf("c"), app.listed())
        assertEquals(Toast.What.BulkDone(BulkAction.Move(receipts, true), 2, false, true, 0, 0, null), app.state.value.toast?.what)
        app.undoBulk(result)
        assertEquals(listOf("applyMany a,b MOVE_TO_INBOX", "relabelMany a,b +[] -[L1]"), engine.manyCalls().takeLast(2))
        assertEquals(listOf("a", "b", "c"), app.listed())
        assertTrue(app.state.value.listings.getValue(inbox).threads.none { "L1" in it.labels })
    }

    @Test fun aThreadTheLabelRefusedIsNotArchived() = runTest {
        val (app, engine) = app(listOf("a", "b"))
        engine.manyOutcomes["a"] = ThreadOutcome.Failed("No")
        app.runBulk(BulkAction.Move(receipts, leavesInbox = true), listOf(id("a"), id("b")))
        // relabelMany refused a, so Done goes out for b alone.
        assertEquals("applyMany b DONE", engine.manyCalls().last())
        assertEquals(listOf("a"), app.listed())
    }

    @Test fun labelPutsItOnEveryOneAndUndoTakesItOff() = runTest {
        val (app, engine) = app(listOf("a", "b"))
        val result = app.runBulk(BulkAction.Label(receipts), listOf(id("a"), id("b")))!!
        assertEquals(listOf("relabelMany a,b +[L1] -[]"), engine.manyCalls())
        assertTrue(app.state.value.listings.getValue(inbox).threads.all { "L1" in it.labels })
        app.undoBulk(result)
        assertEquals("relabelMany a,b +[] -[L1]", engine.manyCalls().last())
        assertTrue(app.state.value.listings.getValue(inbox).threads.none { "L1" in it.labels })
    }

    @Test fun restoringFromTrashLeavesTrashOnly() = runTest {
        val (app, engine) = app(emptyList())
        val trash = ListingKey("g1", Mailbox.Trash)
        val starred = ListingKey("g1", Mailbox.Starred)
        app.list(trash, "t")
        app.list(starred, "t")
        app.runBulk(BulkAction.Restore(ThreadAction.UNTRASH, Mailbox.Trash), listOf(id("t")))
        assertEquals(listOf("applyMany t UNTRASH"), engine.manyCalls())
        assertTrue(app.listed(trash).isEmpty())
        assertEquals(listOf("t"), app.listed(starred))
        assertEquals(Toast.What.BulkDone(BulkAction.Restore(ThreadAction.UNTRASH, Mailbox.Trash), 1, false, true, 0, 0, null), app.state.value.toast?.what)
    }

    @Test fun snoozeGoesAThreadAtATimeAndUndoUnsnoozes() = runTest {
        val (app, engine) = app(listOf("a", "b", "c"))
        val result = app.runBulk(BulkAction.Snooze(1_900_000_000_000, onlyIfNoReply = false), listOf(id("a"), id("b")))!!
        assertEquals(listOf("snooze a false", "snooze b false"), engine.calls.filter { it.startsWith("snooze ") })
        assertEquals(listOf("c"), app.listed())
        app.undoBulk(result)
        assertEquals(listOf("unsnooze a", "unsnooze b"), engine.calls.filter { it.startsWith("unsnooze") })
        assertEquals(listOf("a", "b", "c"), app.listed())
    }

    // Cancel

    @Test fun cancelStopsWhatHasNotGoneOutAndSendsNothingBack() = runTest {
        val (app, engine) = app(listOf("a", "b", "c", "d", "e"))
        app.bulkBatchSize = 2
        engine.onMany = {
            engine.onMany = null
            // The rows left at once; the toast runs, with Cancel.
            assertTrue(app.listed().isEmpty())
            val toast = app.state.value.toast!!
            assertEquals(Toast.What.BulkRunning(BulkAction.Apply(ThreadAction.TRASH), 5, undoing = false), toast.what)
            assertEquals(0f, toast.progress)
            assertNotNull(toast.cancel)
            app.cancelToast()
            assertNull(app.state.value.toast?.cancel)
        }
        val result = app.runBulk(BulkAction.Apply(ThreadAction.TRASH), listOf("a", "b", "c", "d", "e").map { id(it) })!!
        assertEquals(listOf("a", "b"), result.went.map { it.key.threadId })
        assertEquals(listOf("c", "d", "e"), result.stopped.map { it.key.threadId })
        // Only the batch already out was sent; no inverse for it.
        assertEquals(listOf("applyMany a,b TRASH"), engine.manyCalls())
        assertEquals(listOf("c", "d", "e"), app.listed())
        assertEquals(Toast.What.BulkDone(BulkAction.Apply(ThreadAction.TRASH), 2, false, whole = false, stopped = 3, failed = 0, reason = null), app.state.value.toast?.what)
        // Undo stays the way to reverse what went.
        assertNotNull(app.state.value.toast?.undo)
    }

    @Test fun undoWhileRunningStopsThenReversesWhatWent() = runTest {
        val (app, engine) = app(listOf("a", "b", "c", "d"))
        app.bulkBatchSize = 2
        engine.onMany = {
            engine.onMany = null
            app.undoToast()
        }
        app.runBulk(BulkAction.Apply(ThreadAction.DONE), listOf("a", "b", "c", "d").map { id(it) })
        assertEquals(listOf("applyMany a,b DONE", "applyMany a,b MOVE_TO_INBOX"), engine.manyCalls())
        assertEquals(listOf("a", "b", "c", "d"), app.listed())
        assertEquals(Toast.What.BulkDone(BulkAction.Apply(ThreadAction.MOVE_TO_INBOX), 2, undoing = true, whole = true, stopped = 0, failed = 0, reason = null), app.state.value.toast?.what)
    }

    @Test fun jobsRunOneAfterAnother() = runTest {
        val (app, engine) = app(listOf("a", "b"))
        launch { app.runBulk(BulkAction.Apply(ThreadAction.STAR), listOf(id("a"))) }
        launch { app.runBulk(BulkAction.Apply(ThreadAction.MARK_READ), listOf(id("b"))) }
        advanceUntilIdle()
        assertEquals(setOf("applyMany a STAR", "applyMany b MARK_READ"), engine.manyCalls().toSet())
        assertTrue(app.bulkRuns.isEmpty())
    }

    // Delete forever

    @Test fun deleteForeverManyPutsBackWhatWasRefused() = runTest {
        val (app, engine) = app(emptyList())
        val trash = ListingKey("g1", Mailbox.Trash)
        app.list(trash, "a", "b")
        engine.fail("delete", NimbraException.Failed("No."))
        assertEquals(DeleteOutcome.Deleted, app.deleteForever(listOf(id("a"), id("b"))))
        assertEquals(listOf("a"), app.listed(trash))
        assertEquals(Toast.What.DeletedManyForever(1, 1, Words.Verbatim("No.")), app.state.value.toast?.what)
    }

    @Test fun deleteForeverManyAsksForFullAccessFirst() = runTest {
        val (app, engine) = app(emptyList())
        val trash = ListingKey("g1", Mailbox.Trash)
        app.list(trash, "a", "b")
        engine.fail("delete", NimbraException.NeedsFullAccess())
        assertEquals(DeleteOutcome.NeedsFullAccess, app.deleteForever(listOf(id("a"), id("b"))))
        assertEquals(listOf("a", "b"), app.listed(trash))
    }

    // The Labels sheet's request

    @Test fun aLabelRequestForManyIsOneAccounts() {
        val one = LabelRequest(id("a"), LabelRequest.Mode.Label)
        assertFalse(one.isMany)
        val many = LabelRequest(listOf(id("a"), id("b")), LabelRequest.Mode.Move)
        assertTrue(many.isMany)
        assertEquals(id("a"), many.thread)
    }
}
