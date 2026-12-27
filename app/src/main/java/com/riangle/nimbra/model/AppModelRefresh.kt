package com.riangle.nimbra.model

import com.riangle.nimbra.core.ChangeWatchInterface
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.WatchOutcome
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// Staying current while the app is in front (iOS: AppModel+Refresh.swift): everything at
// once on launch and on coming back, then again whenever the server says something changed
// (`ChangeWatch`: IMAP IDLE, Gmail's live updates) or the check interval from Preferences
// passes, and soon after a check that found the app offline. In the background it is
// `BackgroundRefresh`.

/** The waits between tries while offline, once the network is there, in ms. */
internal val offlineWaits = listOf(2_000L, 5_000L, 10_000L, 20_000L, 30_000L)

/** Brings every account's inbox and counts up to date, side by side, then notifies. Network. */
internal suspend fun AppModel.refreshAll() {
    val state = _state.value
    if (state.phase != Phase.SignedIn) return
    // Each account's own (its counts, what notifies); merged, the Inbox tab's after.
    val merged = state.inboxKey?.takeIf { it.isEveryAccount }
    val keys = state.accounts.mapNotNull { account ->
        if (account.id == state.accountId && merged == null) state.inboxKey else ListingKey(account.id, Mailbox.Inbox)
    }
    coroutineScope {
        for (key in keys) {
            launch {
                // Messages are fetched for the list shown only: nothing keeps the others'.
                if (state.listsMessages(key.mailbox) && key != state.inboxKey) refreshBehindMessages(key) else refresh(key)
            }
        }
    }
    if (merged != null) {
        refreshEvery(merged.mailbox)
    } else if (_state.value.listings[ListingKey.allInboxes] != null) {
        refreshEvery(Mailbox.Inbox)
    }
    state.accountId?.let { loadSnoozes(it) }
    // What came in, kept before it is opened.
    readInboxAhead()
    afterRefresh()
}

/**
 * Refreshes now, then each time the account shown says it changed or the interval passes,
 * until cancelled (the app leaves the front, another account is shown). The root runs it
 * while the app is started.
 */
suspend fun AppModel.stayCurrent() {
    if (_state.value.phase != Phase.SignedIn) return
    refreshAll()
    sweepFilters()
    val account = _state.value.accountId
    // One watch for the run: it keeps its connection between waits.
    var watch: ChangeWatchInterface? = account?.let { id -> engine(id) { it.watch(id) } }
    var offlineTries = 0
    try {
        while (currentCoroutineContext().isActive) {
            if (_state.value.isOffline) {
                // Back in front, Android can take a moment to give the app its network again,
                // and a check that fails then must not leave it "offline" for a whole interval:
                // once the network is there, try again soon, then less often.
                upkeep.network.available()
                upkeep.sleep(offlineWaits[minOf(offlineTries, offlineWaits.size - 1)])
                offlineTries += 1
            } else {
                offlineTries = 0
                waitForChange(watch)
            }
            if (!currentCoroutineContext().isActive) break
            refreshAll()
            sweepFilters()
            // Still failing after two tries with the network there: say so. Back online, it goes
            // (iOS: `isOffline`'s didSet).
            _state.update { it.copy(isOfflineConfirmed = it.isOffline && (it.isOfflineConfirmed || offlineTries >= 2)) }
            // A watch that could not connect while offline connects once the app is back.
            if (watch == null && !_state.value.isOffline && account != null) watch = engine(account) { it.watch(account) }
        }
    } finally {
        watch?.cancel()
    }
}

/**
 * Follows whether the device has a network ([com.riangle.nimbra.engine.NetworkPath]), until
 * cancelled. The root runs it while the app is started.
 */
suspend fun AppModel.followNetwork() {
    upkeep.network.updates().collect { available -> _state.update { it.copy(hasNetwork = available) } }
}

/**
 * Waits for the server to say something changed, at most the check interval; without a
 * watch (offline, or it could not connect), just the interval.
 */
private suspend fun AppModel.waitForChange(watch: ChangeWatchInterface?) {
    val seconds = engine(null) { it.checkIntervalSeconds() } ?: 300u
    if (watch == null) {
        upkeep.sleep(seconds.toLong() * 1000)
        return
    }
    // The wait blocks an engine thread; being cancelled ends it within a moment.
    var waited = false
    val outcome = coroutineScope {
        val ender = launch {
            try {
                awaitCancellation()
            } finally {
                if (!waited) watch.cancel()
            }
        }
        try {
            engine(null) { watch.wait(seconds) }
        } finally {
            waited = true
            ender.cancel()
        }
    }
    if (outcome == WatchOutcome.CANCELLED && currentCoroutineContext().isActive) {
        // The watch ended on its own: wait out the interval instead.
        upkeep.sleep(seconds.toLong() * 1000)
    }
}

/** The app went to the background: write what waits to be written. Disk. */
internal suspend fun AppModel.flush() {
    engine(null) { it.flush() }
}
