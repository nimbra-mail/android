package com.riangle.nimbra.model

import com.riangle.nimbra.background.BackgroundRefresh
import com.riangle.nimbra.background.NotificationPermission
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.WatchOutcome
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The background refresh and its scheduling, and staying current in front (iOS: BackgroundTests, AppModelTests). */
@OptIn(ExperimentalCoroutinesApi::class)
class BackgroundTest {
    private val now = 1_800_000_000_000

    // Scheduling

    @Test fun theNextRefreshIsTheSoonestDeadlineOrTheInterval() {
        val interval = 900_000L
        // A snooze in five minutes comes before the interval.
        assertEquals(now + 300_000, BackgroundRefresh.earliest(now, listOf(now + 300_000), interval))
        // Nothing due: the check interval.
        assertEquals(now + 900_000, BackgroundRefresh.earliest(now, emptyList(), interval))
        // A deadline after the interval: the interval still comes first.
        assertEquals(now + 900_000, BackgroundRefresh.earliest(now, listOf(now + 7_200_000), interval))
        // Overdue, or a short interval: never sooner than a minute.
        assertEquals(now + 60_000, BackgroundRefresh.earliest(now, listOf(now - 30_000), 10_000))
    }

    @Test fun aRefreshWakesChecksWritesAndAsksForTheNext() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(FakeEngine.gmail)))
        engine.deadlines["g1"] = now + 240_000
        engine.badge = 3u
        val notifier = FakeNotifier().apply { status = NotificationPermission.Allowed }
        val scheduler = FakeScheduler()
        val model = notifyingModel(engine, this, notifier, scheduler, now = { now })

        // Started for it: nothing is open yet.
        val finished = model.runBackgroundRefresh(5.seconds)
        assertTrue(finished)
        val calls = engine.base.calls
        assertTrue(calls.indexOf("wakeDue g1") in 0 until calls.indexOf("check g1 -"))
        assertTrue("sendDue g1" in calls)
        assertTrue("flush" in calls)
        assertEquals(3, notifier.badge)
        // The fake checks every minute: that comes before the deadline in four minutes.
        assertEquals(listOf(now + 60_000), scheduler.asked)
        assertFalse(model.state.value.notifications.isAsking)
    }

    @Test fun aSlowServerDoesNotOutlastTheBudget() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(FakeEngine.gmail)))
        engine.checkDelay = 2_000
        val scheduler = FakeScheduler()
        val model = notifyingModel(engine, this, scheduler = scheduler, dispatcher = Dispatchers.IO)
        val started = System.nanoTime()
        val finished = model.runBackgroundRefresh(200.milliseconds)
        assertFalse(finished)
        assertTrue(System.nanoTime() - started < 2_000_000_000)
        // The next one is still asked for.
        assertEquals(1, scheduler.asked.size)
    }

    @Test fun noAccountNothingToDo() = runTest {
        val engine = NotifyEngine(FakeEngine())
        val scheduler = FakeScheduler()
        val model = notifyingModel(engine, this, scheduler = scheduler)
        assertTrue(model.runBackgroundRefresh(5.seconds))
        assertTrue(scheduler.asked.isEmpty())
    }

    @Test fun inFrontTheOutboxCatchesUpEveryFiveMinutesWithNothingDue() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(FakeEngine.gmail)))
        val model = notifyingModel(engine, this, now = { now + testScheduler.currentTime })
        model.start()
        engine.base.calls.clear()
        val staying = launch { model.stayOnTime() }
        runCurrent()
        // Once on coming to the front.
        assertEquals(1, engine.base.calls.count { it == "sendDue g1" })
        advanceTimeBy(240_500)
        assertEquals(1, engine.base.calls.count { it == "sendDue g1" })
        // Five minutes on, again, though no deadline asked for it.
        advanceTimeBy(60_000)
        assertEquals(2, engine.base.calls.count { it == "sendDue g1" })
        staying.cancel()
    }

    // Staying current

    @Test fun afterAnOfflineCheckItTriesAgainSoon() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(FakeEngine.imap)))
        val model = notifyingModel(engine, this)
        model.start()
        engine.fail("refreshMailbox", NimbraException.Offline())
        engine.fail("checkForChanges", NimbraException.Offline())
        val staying = launch { model.stayCurrent() }
        runCurrent()
        assertTrue(model.state.value.isOffline)
        // The first check found the app offline; the next, soon after, gets through.
        advanceTimeBy(2_500)
        assertTrue(engine.base.calls.count { it.startsWith("refreshMailbox") } >= 3)
        assertFalse(model.state.value.isOffline)
        staying.cancel()
    }

    @Test fun offlineShowsOnceTheRetriesKeepFailing() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(FakeEngine.imap)))
        val model = notifyingModel(engine, this)
        model.start()
        // Truly offline: every server call fails, not only the refresh.
        engine.base.failing["refreshMailbox"] = NimbraException.Offline()
        engine.base.failing["checkForChanges"] = NimbraException.Offline()
        val staying = launch { model.stayCurrent() }
        runCurrent()
        // A failed call alone is not shown: the device still has a network.
        assertTrue(model.state.value.isOffline)
        assertFalse(model.state.value.showsOffline)
        advanceTimeBy(2_500)
        assertFalse(model.state.value.showsOffline)
        // Still failing after two tries: it says so.
        advanceTimeBy(5_500)
        assertTrue(model.state.value.isOfflineConfirmed)
        assertTrue(model.state.value.showsOffline)
        // Back online, it goes.
        engine.base.failing.clear()
        advanceTimeBy(10_500)
        assertFalse(model.state.value.isOffline)
        assertFalse(model.state.value.isOfflineConfirmed)
        assertFalse(model.state.value.showsOffline)
        staying.cancel()
    }

    @Test fun noNetworkShowsOfflineAtOnceAndTheRetryWaitsForIt() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(FakeEngine.imap)))
        val network = FakeNetwork(available = false)
        val model = notifyingModel(engine, this, network = network)
        val following = launch { model.followNetwork() }
        runCurrent()
        assertFalse(model.state.value.hasNetwork)
        model.start()
        engine.fail("refreshMailbox", NimbraException.Offline())
        engine.fail("checkForChanges", NimbraException.Offline())
        val staying = launch { model.stayCurrent() }
        runCurrent()
        assertTrue(model.state.value.showsOffline)
        // No retry while there is no network, however long.
        val tries = engine.base.calls.count { it.startsWith("refreshMailbox") }
        advanceTimeBy(120_000)
        assertEquals(tries, engine.base.calls.count { it.startsWith("refreshMailbox") })
        // The network is back: soon after, it gets through.
        network.available.value = true
        runCurrent()
        assertTrue(model.state.value.hasNetwork)
        advanceTimeBy(2_500)
        assertTrue(engine.base.calls.count { it.startsWith("refreshMailbox") } > tries)
        assertFalse(model.state.value.isOffline)
        staying.cancel()
        following.cancel()
    }

    @Test fun aChangeOnTheServerRefreshesAtOnceAndLeavingEndsTheWatch() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(FakeEngine.imap)))
        engine.watch = NotifyEngine.FakeWatch(mutableListOf(WatchOutcome.CHANGED))
        val model = notifyingModel(engine, this)
        model.start()
        val before = engine.base.calls.count { it.startsWith("refreshMailbox") }
        val staying = launch { model.stayCurrent() }
        runCurrent()
        // Once on starting, once on the change; then the interval is waited out.
        assertEquals(before + 2, engine.base.calls.count { it.startsWith("refreshMailbox") })
        assertTrue("watch i1" in engine.base.calls)
        advanceTimeBy(61_000)
        assertEquals(before + 3, engine.base.calls.count { it.startsWith("refreshMailbox") })
        staying.cancel()
        runCurrent()
        assertTrue(engine.watch.cancelled)
    }

    @Test fun refreshAllBringsEveryAccountUpToDateThenChecks() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(FakeEngine.gmail, FakeEngine.imap)))
        val model = notifyingModel(engine, this)
        model.start()
        engine.base.calls.clear()
        model.refreshAll()
        val calls = engine.base.calls
        assertTrue("refreshMailbox g1 inbox" in calls)
        assertTrue("refreshMailbox i1 inbox" in calls)
        assertTrue(calls.indexOf("check g1 -") > calls.indexOf("refreshMailbox i1 inbox"))
    }
}
