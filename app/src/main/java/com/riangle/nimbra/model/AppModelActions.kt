package com.riangle.nimbra.model

import com.riangle.nimbra.core.ActionOutcome
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadRow
import kotlinx.coroutines.flow.update

// What a person does to a thread: read, star, Done, snooze. Each shows at once and goes to the
// engine, which queues it while offline; a refusal puts the listing back as it was and says
// why. (iOS: AppModel+Actions.swift.) Snoozing, with its Undo: AppModelSnooze.

suspend fun AppModel.markRead(key: ThreadKey) {
    if (_state.value.thread(key)?.unread != true) return
    act(key, ThreadAction.MARK_READ) { it.copy(unread = false) }
}

suspend fun AppModel.markUnread(key: ThreadKey) {
    act(key, ThreadAction.MARK_UNREAD) { it.copy(unread = true) }
}

suspend fun AppModel.toggleStar(key: ThreadKey) {
    val starred = _state.value.thread(key)?.starred ?: false
    act(key, if (starred) ThreadAction.UNSTAR else ThreadAction.STAR) { it.copy(starred = !starred) }
}

/** Done: out of the inbox (archived). */
suspend fun AppModel.markDone(key: ThreadKey) {
    act(key, ThreadAction.DONE, removes = true)
}

/**
 * Applies [action]: [change] (or taking the thread out) shows at once, and is undone when the
 * engine refuses it. Null when it was refused.
 */
internal suspend fun AppModel.act(
    key: ThreadKey,
    action: ThreadAction,
    removes: Boolean = false,
    change: (ThreadRow) -> ThreadRow = { it },
): ActionOutcome? {
    val before = _state.value
    if (removes) remove(key) else update(key, change)
    val outcome = engine(key.accountId, report = true) { it.apply(key.accountId, key.threadId, action) }
    when (outcome) {
        null -> putBack(before)
        ActionOutcome.DONE -> reached(key.accountId)
        // Offline: it waits on the device and is made once the server can be reached.
        ActionOutcome.QUEUED -> _state.update { it.copy(isOffline = true) }
    }
    // The counts follow the server's; queued offline, they catch up on the next refresh.
    if (outcome == ActionOutcome.DONE && (action == ThreadAction.MARK_READ || action == ThreadAction.MARK_UNREAD || removes)) {
        loadCachedCounts(key.accountId)
    }
    // Read or out of the inbox: its notification goes too.
    if (outcome != null && (action == ThreadAction.MARK_READ || removes)) withdrawNotifications(setOf(key))
    return outcome
}

/** Changes a thread everywhere it is shown. */
fun AppModel.update(key: ThreadKey, change: (ThreadRow) -> ThreadRow) = changeRow(key, change)

/** Takes a thread out of every listing (Done, snoozed, trashed), Search's results and the open thread. */
fun AppModel.remove(key: ThreadKey) = _state.update { state ->
    state.copy(
        listings = state.listings.mapValues { (listing, value) ->
            if (value.threads.none { it.isThread(key, listing) }) value
            else value.copy(threads = value.threads.filterNot { it.isThread(key, listing) })
        },
        search = state.search.copy(results = state.search.results.filterNot { it.isThread(key, null) }),
        opened = state.opened - key,
    )
}
