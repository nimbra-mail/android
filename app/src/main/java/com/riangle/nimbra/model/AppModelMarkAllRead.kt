package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadAction
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Mark all as read (a list's More): every unread conversation of the list, those of the pages
// not loaded yet too. What is listed changes at once, with its counts, and Undo is there from
// the start; the rest is marked page by page as it loads. Undo stops it and reverses all of
// it. (iOS: AppModel+MarkAllRead.swift.)

private val markRead = BulkAction.Apply(ThreadAction.MARK_READ)

/** Whether the list has unread mail, listed or only counted: Mark all as read is offered. */
fun AppState.hasUnread(key: ListingKey): Boolean =
    listings[key]?.threads.orEmpty().any { it.unread } || sources(key).any { unreadCounted(it) > 0 }

/** [markAllRead], for a screen. */
fun AppModel.markAllRead(choice: ListChoice) {
    val key = _state.value.listingKey(choice) ?: return
    work.launch { markAllRead(key) }
}

/**
 * Marks the list's unread conversations as read, loading the rest of it up to
 * [SELECT_ALL_MOST] of each account. When some may be left (that limit, or a page that did not
 * come), the toast says only the first were marked. Network.
 */
suspend fun AppModel.markAllRead(key: ListingKey) {
    if (key in markingAllRead) return
    val run = MarkAllReadRun(bulkIds.incrementAndGet())
    markingAllRead += key
    try {
        val before = _state.value
        val sources = before.sources(key)
        // An every-account list stops short of what each account has: theirs are loaded instead.
        val (whole, partly) = sources.partition { before.listsAllUnread(it, shownIn = key) }
        run.expected = maxOf(before.listings[key]?.threads.orEmpty().count { it.unread }, sources.sumOf { before.unreadCounted(it) })
        val running = Toast(Toast.What.BulkRunning(markRead, run.expected, undoing = false), durationMs = null, progress = 0f)
        run.toast = running.id
        show(running, undo = { stopMarking(run) })

        markListed(key, run, whole)
        var isWhole = true
        for (source in partly) {
            val all = markRest(source, shownIn = key, run)
            if (all && !run.isStopped) clearCounts(source, run)
            isWhole = isWhole && all
        }

        val result = BulkResult(markRead, run.went, run.failed, stopped = emptyList())
        when {
            run.isStopped -> undoBulk(result)
            // Nothing was unread after all: only the counts were behind.
            run.marked.isEmpty() -> if (_state.value.toast?.id == running.id) dismissToast()
            else -> {
                val said = Toast.What.BulkDone(
                    action = markRead,
                    made = run.went.size,
                    undoing = false,
                    whole = run.failed.isEmpty(),
                    stopped = 0,
                    failed = run.failed.size,
                    reason = run.failed.firstOrNull()?.second,
                    onlyFirst = !isWhole,
                )
                val undo: (suspend () -> Unit)? = if (run.went.isEmpty()) null else ({
                    restoreCounts(run)
                    undoBulk(result)
                })
                show(Toast(said, durationMs = Toast.TELLING_MS), undo = undo)
            }
        }
    } finally {
        markingAllRead -= key
        bulkStops -= run.id
    }
}

/**
 * Undo while it runs: all of it is unread again at once, and nothing more goes out. What went
 * is reversed once the batch on its way is back.
 */
private fun AppModel.stopMarking(run: MarkAllReadRun) {
    run.isStopped = true
    bulkStops += run.id
    putBack(run.marked)
    restoreCounts(run)
}

/** The accounts' own lists behind [key]: itself, or each account's that has the mailbox. */
private fun AppState.sources(key: ListingKey): List<ListingKey> =
    if (key.isEveryAccount) accountsWith(key.mailbox).map { ListingKey(it, key.mailbox) } else listOf(key)

/**
 * Marks what [list] shows as unread now: here at once, then on the server. [whole]: the
 * accounts' lists it shows all the unread mail of.
 */
private suspend fun AppModel.markListed(list: ListingKey, run: MarkAllReadRun, whole: List<ListingKey> = emptyList()) {
    if (run.isStopped) return
    val unread = bulkItems(
        _state.value.listings[list]?.threads.orEmpty().filter { it.unread }.map { ThreadKey(it.accountId ?: list.accountId, it.id) },
    )
    reflect(markRead, unread)
    // A page asked for before the server took a change lists it as unread once more.
    val marked = run.marked.map { it.key }.toSet()
    val items = unread.filter { it.key !in marked }
    run.marked += items
    for ((account, theirs) in items.groupBy { it.key.accountId }) lowerCounts(ListingKey(account, list.mailbox), theirs.size, run)
    for (source in whole) clearCounts(source, run)
    if (items.isEmpty()) return
    val result = runQuietly(markRead, items, run.id)
    run.went += result.went
    run.failed += result.failed
    val progress = (run.went.size.toFloat() / maxOf(1, run.expected)).coerceAtMost(1f)
    _state.update { state -> state.copy(toast = state.toast?.let { if (it.id == run.toast) it.copy(progress = progress) else it }) }
}

/**
 * Loads an account's list, marking each page, until all that is unread was listed; false when
 * some may be missing.
 */
private suspend fun AppModel.markRest(source: ListingKey, shownIn: ListingKey, run: MarkAllReadRun): Boolean {
    settled(source, run)
    if (!run.isStopped && (source != shownIn || _state.value.listings[source]?.isFresh != true)) {
        refresh(source)
        markListed(source, run)
    }
    while (!run.isStopped) {
        settled(source, run)
        if (_state.value.listsAllUnread(source, shownIn = source)) return true
        val listing = _state.value.listings[source] ?: return false
        val page = listing.nextPage
        if (!listing.isFresh || page == null || listing.threads.size >= SELECT_ALL_MOST) return false
        loadMore(source)
        // The page did not come (offline, or refused): stop rather than ask again.
        if (_state.value.listings[source]?.nextPage == page) return false
        markListed(source, run)
    }
    return false
}

/** Waits for a page or a refresh already on its way: another asked for meanwhile is dropped. */
private suspend fun AppModel.settled(source: ListingKey, run: MarkAllReadRun) {
    while (!run.isStopped && _state.value.listings[source]?.let { it.isRefreshing || it.isLoadingMore } == true) delay(50)
}

/**
 * Whether [shownIn] is known to list every unread conversation of an account's list: it lists
 * all of it, or as many unread as the server counts.
 */
private fun AppState.listsAllUnread(source: ListingKey, shownIn: ListingKey): Boolean {
    val listing = listings[shownIn]?.takeIf { it.isFresh } ?: return false
    if (shownIn == source && listing.nextPage == null) return true
    // Every account's list brings its accounts' counts up to date for the inbox alone.
    if (shownIn != source && source.mailbox != Mailbox.Inbox) return false
    if (!countsAllUnread(source)) return false
    return listing.threads.count { it.unread && (it.accountId ?: shownIn.accountId) == source.accountId } >= unreadCounted(source)
}

/**
 * Whether the count of an account's list covers every unread row in it. Not a list of messages
 * (conversations are counted), nor Other (its mail of no category is not counted), nor
 * categories outside Gmail (counted only as far back as mail is indexed).
 */
private fun AppState.countsAllUnread(source: ListingKey): Boolean {
    if (listsMessages(source.mailbox) || source.mailbox == Mailbox.Other) return false
    if (InboxSplit.of(source.mailbox) != null && account(source.accountId)?.kind != AccountKind.GMAIL) return false
    val labels = source.mailbox.unreadLabels
    return labels.isNotEmpty() && labels.all { unread[source.accountId]?.containsKey(it) == true }
}

// Counts

/** The labels whose unread counts together are the mailbox's; none where it counts all its mail, or nothing. */
private val Mailbox.unreadLabels: List<String> get() = countedLabels?.takeIf { it.second }?.first.orEmpty()

private fun AppState.unreadCounted(source: ListingKey): Int =
    source.mailbox.unreadLabels.sumOf { unread[source.accountId]?.get(it) ?: 0 }

/** Takes [count] conversations off a list's count, and off the inbox's for a category's. */
private fun AppModel.lowerCounts(source: ListingKey, count: Int, run: MarkAllReadRun) {
    var left = count
    for (label in source.mailbox.unreadLabels) if (left > 0) left -= lower(label, source.accountId, left, run)
    if (InboxSplit.of(source.mailbox) != null) lower("INBOX", source.accountId, count, run)
}

/** All of a list is read: nothing is left to count in it, nor in an inbox's categories. */
private fun AppModel.clearCounts(source: ListingKey, run: MarkAllReadRun) {
    val left = _state.value.unreadCounted(source)
    if (left > 0) lowerCounts(source, left, run)
    if (source.mailbox != Mailbox.Inbox) return
    for (label in _state.value.splits(source.accountId).flatMap { it.labelIds }.distinct()) lower(label, source.accountId, Int.MAX_VALUE, run)
}

/**
 * Takes up to [count] off a label's count, and says how many. The engine counts only the inbox
 * again after a change: until the next check for mail, the other counts kept on the device are
 * older than these ([AppModel.newerCounts]).
 */
private fun AppModel.lower(label: String, accountId: String, count: Int, run: MarkAllReadRun): Int {
    val taken = minOf(_state.value.unread[accountId]?.get(label) ?: 0, count)
    if (taken <= 0) return 0
    addToCount(accountId, label, -taken)
    run.lowered.merge(accountId to label, taken, Int::plus)
    if (label != "INBOX") newerCounts.getOrPut(accountId) { mutableSetOf() } += label
    return taken
}

private fun AppModel.restoreCounts(run: MarkAllReadRun) {
    for ((place, taken) in run.lowered) addToCount(place.first, place.second, taken)
    run.lowered.clear()
}

private fun AppModel.addToCount(accountId: String, label: String, change: Int) = _state.update { state ->
    val counts = state.unread[accountId].orEmpty()
    state.copy(unread = state.unread + (accountId to (counts + (label to (counts[label] ?: 0) + change))))
}

/** A list being marked as read, page after page ([markAllRead]). */
private class MarkAllReadRun(val id: Long) {
    /** The toast that shows how far it is. */
    var toast: Long? = null
    /** How many it should mark, as far as is known. */
    var expected = 0
    /** Undo was tapped: nothing more is loaded or sent. */
    var isStopped = false
    /** What was marked here, as it was before, and what became of it. */
    val marked = mutableListOf<BulkItem>()
    val went = mutableListOf<BulkItem>()
    val failed = mutableListOf<Pair<BulkItem, Words>>()
    /** What was taken off each account's counts, by label, to put back. */
    val lowered = mutableMapOf<Pair<String, String>, Int>()
}
