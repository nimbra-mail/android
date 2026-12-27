package com.riangle.nimbra.model

import com.riangle.nimbra.core.ThreadRow
import kotlinx.coroutines.flow.update

/**
 * A snooze as it was made: the thread, when it comes back, and the listings it was taken out
 * of, so its Undo puts it back as it was.
 */
data class SnoozeUndo(
    val key: ThreadKey,
    val row: ThreadRow,
    val untilMs: Long,
    val onlyIfNoReply: Boolean,
    /** The listings it was in, and where. */
    val places: Map<ListingKey, Int>,
)

// Snoozing: a thread put away until a time (or, as a reminder, until then if nobody replied),
// and Undo. (iOS: AppModel+Snooze.swift; the snoozes' return notifications come with
// notifications.)

/**
 * Puts a thread away until [untilMs]; a reminder ([onlyIfNoReply]) brings it back only if
 * nobody replied by then. It leaves the listings at once, and a toast offers Undo. What Undo
 * needs, when it was snoozed.
 */
suspend fun AppModel.snooze(key: ThreadKey, untilMs: Long, onlyIfNoReply: Boolean = false): SnoozeUndo? {
    val state = _state.value
    val shown = state.thread(key)
    val before = state.listings
    // Its account's listings and every account's (the phone's inbox lists them merged).
    val places = state.listings.mapNotNull { (listing, value) ->
        if (listing.accountId != key.accountId && !listing.isEveryAccount) return@mapNotNull null
        val index = value.threads.indexOfFirst { it.isThread(key, listing) }
        if (index < 0) null else listing to index
    }.toMap()
    remove(key)
    engine(key.accountId, report = true) { it.snooze(key.accountId, key.threadId, untilMs, onlyIfNoReply) } ?: run {
        _state.update { it.copy(listings = before) }
        forgetLeft(key)
        // It waits in Gatekeeper: it still does, as it was.
        if (state.waitingRow(key) != null) loadWaiting()
        return null
    }
    loadSnoozes(key.accountId)
    // Out of the inbox until it comes back: its notification goes too.
    withdrawNotifications(setOf(key))
    // One message's row puts its whole conversation away: its other rows go too.
    relistMessagesAfter(key)
    shown ?: return null
    val undo = SnoozeUndo(key, shown, untilMs, onlyIfNoReply, places)
    // Longer with TalkBack on, so there is time to reach Undo.
    val duration = if (screenReaderOn()) 12_000L else 4_000L
    show(Toast(Toast.What.Snoozed(untilMs, onlyIfNoReply), durationMs = duration)) { undoSnooze(undo) }
    return undo
}

/** Undo of a snooze: cancelled, and the thread back where it was listed. */
suspend fun AppModel.undoSnooze(undo: SnoozeUndo) = unsnooze(undo.key, undo)

/** Cancels a snooze or a reminder: the thread back in the inbox now. Network. */
suspend fun AppModel.unsnooze(key: ThreadKey) = unsnooze(key, null)

private suspend fun AppModel.unsnooze(key: ThreadKey, undo: SnoozeUndo?) {
    engine(key.accountId, report = true) { it.unsnooze(key.accountId, key.threadId) } ?: return
    reached(key.accountId)
    // Back in the inbox: no longer kept out of it.
    forgetLeft(key)
    if (undo != null) {
        _state.update { state ->
            state.copy(listings = undo.places.entries.fold(state.listings) { listings, (listing, index) ->
                val value = listings[listing] ?: return@fold listings
                if (value.threads.any { it.isThread(key, listing) }) return@fold listings
                val threads = value.threads.toMutableList().apply { add(minOf(index, size), undo.row) }
                listings + (listing to value.copy(threads = threads))
            })
        }
    }
    loadSnoozes(key.accountId)
    if (undo != null) relistMessagesAfter(key)
    val inbox = _state.value.inboxKey
    if (undo == null && inbox != null && (inbox.isEveryAccount || inbox.accountId == key.accountId)) refreshListing(inbox)
}
