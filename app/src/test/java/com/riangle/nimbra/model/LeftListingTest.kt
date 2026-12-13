package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import com.riangle.nimbra.model.FakeEngine.Companion.row
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A thread taken out of a listing here stays out of what that listing brings back while the
 * server still lists it (Gmail lags a few seconds behind a move), until the server's listing
 * agrees, Undo puts it back, or two minutes have passed (iOS: LeftListingTests).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LeftListingTest {
    private val inbox = ListingKey("i1", Mailbox.Inbox)
    private val a = ThreadKey("i1", "a")
    private var now = 1_800_000_000_000L

    private fun model(engine: FakeEngine, scope: TestScope) = AppModel(
        open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = FakeFunctions()) },
        scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
        upkeep = Upkeep(now = { now }, sleep = {}),
    )

    private fun started(engine: FakeEngine, scope: TestScope): AppModel {
        engine.cached[inbox] = listOf(row("a"), row("b"))
        return model(engine, scope).also { it.start() }
    }

    private fun AppModel.inbox() = state.value.inboxListing?.threads?.map { it.id }

    @Test fun aThreadMarkedDoneStaysOutOfAStaleRefresh() = runTest {
        val model = started(FakeEngine(listOf(imap)), this)
        model.markDone(a)
        // The server still lists it, as Gmail does for a few seconds after the move.
        model.refreshInboxCountingNew()
        assertEquals(listOf("b"), model.inbox())
    }

    @Test fun onceTheServerAgreesTheThreadCanComeBack() = runTest {
        val engine = FakeEngine(listOf(imap))
        val model = started(engine, this)
        model.markDone(a)
        engine.cached[inbox] = listOf(row("b"))
        model.refreshInboxCountingNew()
        // A new reply brings it back to the inbox: that shows.
        engine.cached[inbox] = listOf(row("a"), row("b"))
        model.refreshInboxCountingNew()
        assertEquals(listOf("a", "b"), model.inbox())
    }

    @Test fun undoShowsTheThreadAgainAndARefreshKeepsIt() = runTest {
        val model = started(FakeEngine(listOf(imap)), this)
        val removal = model.markDoneFromThread(a)!!
        model.undo(removal)
        model.refreshInboxCountingNew()
        assertEquals(listOf("a", "b"), model.inbox())
    }

    @Test fun undoingAMoveToInboxShowsTheThreadInTrashAgainAfterARefresh() = runTest {
        val engine = FakeEngine(listOf(imap))
        val trash = ListingKey("i1", Mailbox.Trash)
        engine.cached[trash] = listOf(row("a"), row("b"))
        val model = started(engine, this)
        model.showListing(trash)
        val removal = model.moveToInbox(a)!!
        // The inverse (Trash) brings nothing back by itself: Undo forgets that it left.
        model.undo(removal)
        model.refreshListing(trash)
        assertEquals(listOf("a", "b"), model.state.value.listings[trash]?.threads?.map { it.id })
    }

    @Test fun aRefusedDoneKeepsNothingOut() = runTest {
        val engine = FakeEngine(listOf(imap))
        val model = started(engine, this)
        engine.fail("apply", NimbraException.Failed("The server said no."))
        model.markDone(a)
        model.refreshInboxCountingNew()
        assertEquals(listOf("a", "b"), model.inbox())
    }

    @Test fun aThreadIsKeptOutForTwoMinutesAtMost() = runTest {
        val model = started(FakeEngine(listOf(imap)), this)
        model.markDone(a)
        now += 121_000
        model.refreshInboxCountingNew()
        assertEquals(listOf("a", "b"), model.inbox())
    }

    @Test fun allInboxesKeepsADoneThreadOutOfAStaleRefresh() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        engine.allInboxRows = listOf(row("b", account = "g1", seconds = 1_800_000_000), row("a", account = "i1", seconds = 1_700_000_000))
        val model = model(engine, this).also { it.start() }
        model.showListing(ListingKey.allInboxes)
        model.markDone(ThreadKey("g1", "b"))
        model.refreshListing(ListingKey.allInboxes)
        assertEquals(listOf("a"), model.state.value.listings[ListingKey.allInboxes]?.threads?.map { it.id })
    }

    @Test fun aSnoozedThreadStaysOutUntilItsSnoozeIsUndone() = runTest {
        val model = started(FakeEngine(listOf(imap)), this)
        val undo = model.snooze(a, untilMs = now + 3_600_000)!!
        model.refreshInboxCountingNew()
        assertEquals(listOf("b"), model.inbox())
        model.undoSnooze(undo)
        model.refreshInboxCountingNew()
        assertEquals(listOf("a", "b"), model.inbox())
    }
}
