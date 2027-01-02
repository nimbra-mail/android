package com.riangle.nimbra.model

import com.riangle.nimbra.background.BackgroundRefresh
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.engine.MailError
import kotlin.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// Keeping time (iOS: AppModel+Background.swift): snoozes and send later due while Nimbra is
// in front, and the work a background refresh does while it is not (WorkManager runs it, at
// the soonest time asked for, every 15 minutes at most).

/** After every refresh in front: new mail notified, snoozes due brought back, the badge. */
internal suspend fun AppModel.afterRefresh() {
    checkForNewMail(canAsk = true)
    wakeDueSnoozes()
    // The inboxes were just brought up to date: what was read elsewhere stops showing.
    withdrawReadNotifications()
    updateBadge()
}

/**
 * While Nimbra is in front: schedules the snoozes' returns, brings snoozes back, and catches
 * the outbox up (what waited for the connection, send later, an earlier run's unsent mail) at
 * their time, looking again at the soonest deadline (at most a minute apart, so a snooze set
 * meanwhile is not missed). The outbox is caught up once on coming to the front too, and at
 * least every five minutes ([OUTBOX_CATCH_UP_MS]) when nothing is due, as iOS's
 * `keepOutboxMoving` does. The root runs it while the app is started; it ends when cancelled.
 * It is the app's one loop for the outbox.
 */
suspend fun AppModel.stayOnTime() {
    if (_state.value.phase != Phase.SignedIn) return
    loadNotificationSettings()
    scheduleSnoozeReturns()
    work.launch { syncPush() }
    catchUpOutbox()
    var caughtUp = upkeep.now()
    // The deadline last looked at: one still there (a message that cannot go yet) is past, and
    // is tried again in a minute, not over and over.
    var tried: Long? = null
    while (currentCoroutineContext().isActive) {
        val deadline = nextDeadline()
        val wait = ((deadline ?: (upkeep.now() + 60_000)) - upkeep.now()).coerceIn(if (deadline != null && deadline == tried) 60_000 else 1_000, 60_000)
        upkeep.sleep(wait)
        if (!currentCoroutineContext().isActive) break
        val due = deadline != null && deadline <= upkeep.now()
        if (due) {
            tried = deadline
            wakeDueSnoozes()
        }
        if (due || upkeep.now() - caughtUp >= OUTBOX_CATCH_UP_MS) {
            catchUpOutbox()
            caughtUp = upkeep.now()
        }
        if (due) updateBadge()
    }
}

/** The longest the outbox goes without catching up while Nimbra is in front, in ms. */
internal const val OUTBOX_CATCH_UP_MS = 300_000L

/**
 * Going to the background: what is being written kept on this phone first, then the badge, the
 * snoozes' returns, what waits written, the next refresh asked for, and last, as it waits for the
 * server, the draft of what is being written. What the outbox says meanwhile (sent, waiting, gone to Drafts) is kept for the toast until the app
 * is back ([enteredForeground]); nothing is posted for it.
 */
fun AppModel.enteredBackground() {
    inBackground = true
    work.launch {
        keepOpenMessages()
        updateBadge()
        scheduleSnoozeReturns()
        flush()
        scheduleBackgroundRefresh()
        saveOpenMessage()
        flush()
    }
}

/** Back in front: the toast the outbox kept while Nimbra was away, if any. */
fun AppModel.enteredForeground() {
    inBackground = false
    heldToast?.let { held ->
        heldToast = null
        show(held)
    }
}

/**
 * A background refresh: snoozes due, new mail, the outbox and send later, within [budget], then what
 * changed written and the next one asked for. Whether the work finished in time; it is not
 * stopped when it does not: engine calls cannot be interrupted, and what they finish is kept.
 */
suspend fun AppModel.runBackgroundRefresh(budget: Duration = BackgroundRefresh.budget): Boolean {
    if (!openEngine()) return false
    if (_state.value.accounts.isEmpty()) reloadAccounts()
    if (_state.value.accounts.isEmpty()) return true
    loadNotificationSettings()
    val running = work.launch {
        wakeDueSnoozes()
        checkForNewMail(canAsk = false)
        withdrawReadNotificationsInBackground()
        // The app in front says it itself.
        catchUpOutbox(inBackground = inBackground || _state.value.phase != Phase.SignedIn)
        // Renews what is about to end, and brings back push lost meanwhile.
        syncPush()
    }
    val finished = withTimeoutOrNull(budget) { running.join() } != null
    updateBadge()
    scheduleSnoozeReturns()
    flush()
    scheduleBackgroundRefresh()
    return finished
}

/** Opens the engine when nothing has yet (a background refresh, an answer that started the app). */
internal suspend fun AppModel.openEngine(): Boolean {
    if (host != null) return true
    host = try {
        open()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        handle(MailError.from(error), null, report = false)
        return false
    }
    return true
}

/** Asks for the next refresh: at the soonest deadline, no later than the check interval. Disk. */
internal suspend fun AppModel.scheduleBackgroundRefresh() {
    if (_state.value.accounts.isEmpty()) return
    val deadline = nextDeadline()
    val interval = engine(null) { it.checkIntervalSeconds() } ?: 300u
    upkeep.scheduler.schedule(BackgroundRefresh.earliest(upkeep.now(), listOfNotNull(deadline), interval.toLong() * 1000))
}

/**
 * The soonest snooze, send later or retry of every account, and the outbox's
 * (Compose's `outboxDeadline`), in ms since 1970. Disk.
 */
internal suspend fun AppModel.nextDeadline(): Long? {
    val ids = _state.value.accounts.map { it.id }
    val pending = engine(null) { engine ->
        ids.mapNotNull { id ->
            try {
                engine.pendingWork(id).nextDeadlineMs
            } catch (_: NimbraException) {
                null
            }
        }.minOrNull()
    }
    return listOfNotNull(pending, outboxDeadline()).minOrNull()
}
