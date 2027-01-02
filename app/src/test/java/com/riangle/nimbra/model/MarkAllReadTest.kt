package com.riangle.nimbra.model

import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.model
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mark all as read: the whole list, past the pages loaded, as one job with Undo; what it says
 * when some may be left; when it is offered (iOS: MarkAllReadTests).
 */
class MarkAllReadTest {
    private val inbox = ListingKey("g1", Mailbox.Inbox)
    private val updates = ListingKey("g1", InboxSplit.UPDATES.mailbox)

    /** A started app whose Gmail inbox lists [ids], all unread, with a page more. */
    private fun TestScope.app(ids: List<String>, more: List<ThreadRow> = emptyList(), unread: Int? = null): Pair<AppModel, FakeEngine> {
        val engine = FakeEngine(listOf(gmail))
        if (unread != null) engine.counts["g1"] = listOf(LabelCount("INBOX", unread.toUInt(), 0u))
        engine.more[inbox] = ThreadPage(more, null)
        val model = model(engine, this).also { it.start() }
        model.list(inbox, Listing(ids.map { row(it, unread = true) }, nextPage = "p2".takeIf { more.isNotEmpty() }, isFresh = true))
        return model to engine
    }

    private fun AppModel.list(key: ListingKey, listing: Listing) = _state.update { it.copy(listings = it.listings + (key to listing)) }

    private fun AppModel.unread(key: ListingKey = inbox) = state.value.listings[key]?.threads.orEmpty().filter { it.unread }.map { it.id }

    private fun AppModel.count(label: String) = state.value.unread["g1"]?.get(label)

    private val FakeEngine.many get() = calls.filter { it.startsWith("applyMany") }

    private fun marked(count: Int, onlyFirst: Boolean = false) = Toast.What.BulkDone(
        BulkAction.Apply(ThreadAction.MARK_READ), count, undoing = false, whole = true, stopped = 0, failed = 0, reason = null, onlyFirst = onlyFirst,
    )

    @Test fun thePagesNotLoadedAreMarkedTooAndUndoneTogether() = runTest {
        val (app, engine) = app(listOf("a", "b"), more = listOf(row("c"), row("d", unread = true)), unread = 3)
        app.markAllRead(inbox)
        assertEquals(listOf("applyMany a,b MARK_READ", "applyMany d MARK_READ"), engine.many)
        assertEquals(emptyList<String>(), app.unread())
        assertEquals(marked(3), app.state.value.toast?.what)

        app.undoToast()
        assertEquals("applyMany a,b,d MARK_UNREAD", engine.many.last())
        assertEquals(listOf("a", "b", "d"), app.unread())
    }

    @Test fun itStopsLoadingOnceAllThatIsUnreadIsListed() = runTest {
        val (app, engine) = app(listOf("a", "b"), more = listOf(row("c")), unread = 2)
        app.markAllRead(inbox)
        assertTrue(engine.calls.none { it.startsWith("loadMore") })
        assertEquals(marked(2), app.state.value.toast?.what)
    }

    @Test fun aPageThatDoesNotComeIsSaid() = runTest {
        val (app, engine) = app(listOf("a", "b"), more = listOf(row("c", unread = true)), unread = 3)
        engine.fail("loadMore", NimbraException.Failed("No."))
        app.markAllRead(inbox)
        assertEquals(listOf("applyMany a,b MARK_READ"), engine.many)
        assertEquals(marked(2, onlyFirst = true), app.state.value.toast?.what)
        assertEquals(true, app.state.value.toast?.hasUndo)
    }

    @Test fun aListPastTheLimitIsSaid() = runTest {
        val (app, engine) = app((0 until SELECT_ALL_MOST).map { "t$it" }, more = listOf(row("last", unread = true)), unread = 2001)
        app.markAllRead(inbox)
        assertTrue(engine.calls.none { it.startsWith("loadMore") })
        assertEquals(marked(SELECT_ALL_MOST, onlyFirst = true), app.state.value.toast?.what)
    }

    @Test fun undoIsThereAtOnceAndStopsTheRest() = runTest {
        val (app, engine) = app(listOf("a"), more = listOf(row("b", unread = true)), unread = 2)
        // A page already on its way keeps the rest waiting.
        app.updateListing(inbox) { it.copy(isLoadingMore = true) }
        val marking = launch { app.markAllRead(inbox) }
        testScheduler.runCurrent()
        // Read here already, with Undo, while the rest is still to come.
        assertEquals(listOf("applyMany a MARK_READ"), engine.many)
        assertEquals(emptyList<String>(), app.unread())
        app.undoToast()
        assertEquals(listOf("a"), app.unread())
        marking.join()
        assertEquals(listOf("applyMany a MARK_READ", "applyMany a MARK_UNREAD"), engine.many)
        assertTrue((app.state.value.toast?.what as Toast.What.BulkDone).undoing)
        assertEquals(listOf("a"), app.unread())
    }

    /** The engine counts only the inbox again after a change: the categories' counts it keeps stay those of the last check for mail. */
    @Test fun theCategorysCountGoesAtOnceAndComesBackWithUndo() = runTest {
        val engine = FakeEngine(listOf(gmail))
        engine.counts["g1"] = listOf(LabelCount("INBOX", 5u, 0u), LabelCount("CATEGORY_UPDATES", 1u, 0u), LabelCount("CATEGORY_FORUMS", 1u, 0u))
        val app = model(engine, this).also { it.start() }
        app.loadCachedCounts("g1")
        app.list(updates, Listing(listOf("a", "b").map { row(it, unread = true) }, isFresh = true))
        // Before the server answered.
        var before: List<Int?>? = null
        engine.onMany = { before = before ?: listOf(app.count("CATEGORY_UPDATES"), app.count("CATEGORY_FORUMS"), app.count("INBOX")) }
        app.markAllRead(updates)
        assertEquals(listOf(0, 0, 3), before)
        assertFalse(app.state.value.hasUnread(updates))
        // The older counts the engine keeps do not bring it back.
        assertEquals(0, app.count("CATEGORY_UPDATES"))

        app.undoToast()
        assertEquals(1, app.count("CATEGORY_UPDATES"))
        assertEquals(1, app.count("CATEGORY_FORUMS"))
        assertTrue(app.state.value.hasUnread(updates))
    }

    @Test fun everyAccountsPagesAreMarked() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        val other = ListingKey("i1", Mailbox.Inbox)
        engine.counts["g1"] = listOf(LabelCount("INBOX", 2u, 0u))
        engine.counts["i1"] = listOf(LabelCount("INBOX", 1u, 0u))
        engine.cached[inbox] = listOf(row("a", unread = true))
        engine.pages[inbox] = ThreadPage(emptyList(), "p2")
        engine.more[inbox] = ThreadPage(listOf(row("b", unread = true)), null)
        engine.cached[other] = listOf(row("x", unread = true))
        val app = model(engine, this).also { it.start() }
        app.refresh(inbox)
        app.refresh(other)
        app.list(ListingKey.allInboxes, Listing(listOf(row("a", "g1", unread = true), row("x", "i1", unread = true)), isFresh = true))
        app.markAllRead(ListingKey.allInboxes)
        assertEquals(setOf("applyMany a MARK_READ", "applyMany x MARK_READ", "applyMany b MARK_READ"), engine.many.toSet())
        assertEquals(marked(3), app.state.value.toast?.what)
    }

    @Test fun itIsOfferedOnlyWhileSomethingIsUnread() = runTest {
        val (app, _) = app(listOf("a"))
        assertTrue(app.state.value.hasUnread(inbox))
        app.markAllRead(inbox)
        assertFalse(app.state.value.hasUnread(inbox))
        // Unread further than what is loaded.
        app._state.update { it.copy(unread = mapOf("g1" to mapOf("INBOX" to 4))) }
        assertTrue(app.state.value.hasUnread(inbox))
    }

    @Test fun onlyTheCountsWereBehindSaysNothing() = runTest {
        val (app, engine) = app(listOf("a"))
        app.updateListing(inbox) { it.copy(threads = listOf(row("a"))) }
        app._state.update { it.copy(unread = mapOf("g1" to mapOf("INBOX" to 4))) }
        app.markAllRead(inbox)
        assertEquals(emptyList<String>(), engine.many)
        assertNull(app.state.value.toast)
        assertFalse(app.state.value.hasUnread(inbox))
    }

    @Test fun aCategoryMarksItsOwnMailOnly() = runTest {
        val (app, engine) = app(listOf("a", "b"))
        app.list(updates, Listing(listOf(row("b", unread = true)), isFresh = true))
        app.markAllRead(updates)
        assertEquals(listOf("applyMany b MARK_READ"), engine.many)
        assertEquals(listOf("a"), app.unread())
    }
}
