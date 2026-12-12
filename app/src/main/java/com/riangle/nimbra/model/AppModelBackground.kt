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
 * While Nimbra is in front: brings snoozes back and sends what is due at their time, looking
 * again at the soonest deadline (at most a minute apart, so a snooze set meanwhile is not
 * missed). The root runs it while the app is started; it ends when cancelled.
 */
suspend fun AppModel.stayOnTime() {
    if (_state.value.phase != Phase.SignedIn) return
    loadNotificationSettings()
    while (currentCoroutineContext().isActive) {
        val deadline = nextDeadline()
        val wait = ((deadline ?: (upkeep.now() + 60_000)) - upkeep.now()).coerceIn(1_000, 60_000)
        upkeep.sleep(wait)
        if (!currentCoroutineContext().isActive) break
        if (deadline != null && deadline <= upkeep.now()) {
            wakeDueSnoozes()
            sendDueMail()
            updateBadge()
        }
    }
}

/** Going to the background: the badge, what waits written, and the next refresh asked for. */
fun AppModel.enteredBackground() {
    work.launch {
        updateBadge()
        flush()
        scheduleBackgroundRefresh()
    }
}

/**
 * A background refresh: snoozes due, new mail, send later, within [budget], then what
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
        sendDueMail()
    }
    val finished = withTimeoutOrNull(budget) { running.join() } != null
    updateBadge()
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

/** The soonest snooze, send later or retry of every account, in ms since 1970. Disk. */
internal suspend fun AppModel.nextDeadline(): Long? {
    val ids = _state.value.accounts.map { it.id }
    return engine(null) { engine ->
        ids.mapNotNull { id ->
            try {
                engine.pendingWork(id).nextDeadlineMs
            } catch (_: NimbraException) {
                null
            }
        }.minOrNull()
    }
}

/**
 * Sends the send-later messages due, in every account. Sending arrives with Compose; until
 * then what was scheduled elsewhere (the Mac, iOS) still goes from here. Network.
 */
internal suspend fun AppModel.sendDueMail() {
    for (account in _state.value.accounts.map { it.id }) {
        val sent = engine(account) { it.sendDue(account) } ?: continue
        if (sent.isNotEmpty()) reached(account)
    }
}
