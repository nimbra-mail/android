package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadOutcome
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.OAuthProvider
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Actions on many conversations at once (a selection), as one job, the owner's design for the
// Mac's action queue: the rows change or leave at once; the server is told a batch at a time
// (`applyMany`, `relabelMany`), one account's batch after another, while the toast shows how
// far it is. Stop ends only what has not gone out: those are put back here and nothing is
// sent for them, never an inverse change. Undo reverses everything that went out (queued
// offline included) as one inverse job. A thread the server refused is put back, and the toast
// says how many and why. Jobs run one after another, so an Undo never overtakes what it
// undoes. (iOS: AppModel+BulkActions.swift.)

/** Runs [action] on [ids] as one job, and returns how it went (null: none of them is shown here any more). */
suspend fun AppModel.runBulk(action: BulkAction, ids: List<ThreadKey>): BulkResult? {
    val items = bulkItems(ids)
    if (items.isEmpty()) return null
    reflect(action, items)
    return enqueue(action, items, undoing = null)
}

/**
 * Undo of a job: what went out is listed again as it was at once, and the inverse is sent as a
 * job of its own (no Undo of its own). Null when nothing reverses it.
 */
suspend fun AppModel.undoBulk(result: BulkResult): BulkResult? {
    val inverse = result.action.inverse(functions) ?: return null
    if (result.went.isEmpty()) return null
    putBack(result.went)
    return enqueue(inverse, result.went, undoing = result.action)
}

/** Stop: the job sends nothing more; what has not gone out is put back as it stops. */
fun AppModel.cancelBulk(job: Long) {
    if (job !in bulkRuns) return
    bulkStops += job
}

/** Undo tapped while the job runs: it stops as Stop would, then all it made is undone. */
private suspend fun AppModel.undoWhileRunning(job: Long) {
    val run = bulkRuns[job] ?: return
    bulkStops += job
    bulkUndoAsked += job
    undoBulk(run.await())
}

// The job

private suspend fun AppModel.enqueue(action: BulkAction, items: List<BulkItem>, undoing: BulkAction?): BulkResult {
    val job = bulkIds.incrementAndGet()
    val running = Toast(Toast.What.BulkRunning(action, items.size, undoing != null), durationMs = null, progress = 0f)
    val canUndo = undoing == null && action.inverse(functions) != null
    show(running, undo = if (canUndo) ({ undoWhileRunning(job) }) else null, cancel = { cancelBulk(job) })
    val previous = bulkTail
    // Known as running before it starts, so Cancel and Undo find it as soon as it does.
    val run = work.async(start = CoroutineStart.LAZY) {
        // After the job before it: an Undo waits for what it undoes.
        previous?.join()
        perform(job, action, items, undoing, running.id)
    }
    bulkRuns[job] = run
    bulkTail = run
    run.start()
    val result = run.await()
    if (!bulkUndoAsked.remove(job)) {
        // Undo was not asked while it ran: say how it went, with Undo.
        val made = result.went.size
        val first = result.failed.firstOrNull()?.second
        val said = Toast.What.BulkDone(
            action = action,
            made = made,
            undoing = undoing != null,
            whole = result.failed.isEmpty() && result.stopped.isEmpty(),
            stopped = result.stopped.size,
            failed = result.failed.size,
            reason = first,
        )
        val undo: (suspend () -> Unit)? = if (canUndo && result.went.isNotEmpty()) ({ undoBulk(result) }) else null
        show(Toast(said, durationMs = Toast.TELLING_MS), undo = undo)
    }
    bulkRuns.remove(job)
    bulkStops.remove(job)
    return result
}

/**
 * [action] on [items] in its turn among the jobs, with nothing said of it: for work that shows
 * its own toast. [job] in `bulkStops` stops it.
 */
internal suspend fun AppModel.runQuietly(action: BulkAction, items: List<BulkItem>, job: Long): BulkResult {
    val previous = bulkTail
    val run = work.async(start = CoroutineStart.LAZY) {
        previous?.join()
        perform(job, action, items, undoing = null, toast = null)
    }
    bulkTail = run
    run.start()
    return run.await()
}

private suspend fun AppModel.perform(job: Long, action: BulkAction, items: List<BulkItem>, undoing: BulkAction?, toast: Long?): BulkResult {
    val went = mutableListOf<BulkItem>()
    val failed = mutableListOf<Pair<BulkItem, Words>>()
    val stopped = mutableListOf<BulkItem>()
    var sent = 0
    for (batch in bulkBatches(items, maxOf(1, bulkBatchSize))) {
        if (job in bulkStops) {
            stopped += batch
            continue
        }
        val account = batch[0].key.accountId
        val outcomes = send(action, account, batch.map { it.key.threadId })
        var madeThere = false
        batch.forEachIndexed { index, item ->
            when (val outcome = outcomes.getOrNull(index) ?: BulkOutcome.Failed(Words.Resource(R.string.error_failed))) {
                BulkOutcome.Done -> {
                    went += item
                    madeThere = true
                }
                BulkOutcome.Queued -> {
                    // Offline: it waits on the device and is made once the server can be reached.
                    went += item
                    _state.update { it.copy(isOffline = true) }
                }
                is BulkOutcome.Failed -> failed += item to outcome.reason
            }
        }
        if (madeThere) reached(account)
        sent += batch.size
        val progress = sent.toFloat() / items.size
        _state.update { state -> state.copy(toast = state.toast?.let { if (it.id == toast) it.copy(progress = progress) else it }) }
    }
    val back = failed.map { it.first } + stopped
    if (back.isNotEmpty()) {
        // An Undo's thread that stays as it was goes out again.
        if (undoing != null) reflect(undoing, back) else putBack(back)
    }
    settle(action, went)
    return BulkResult(action, went, failed, stopped)
}

/** The job's threads in batches: each account's in turn, in their order, at most [size] a batch. */
internal fun bulkBatches(items: List<BulkItem>, size: Int): List<List<BulkItem>> =
    items.groupBy { it.key.accountId }.values.flatMap { it.chunked(size) }

/** One batch to the engine; a call that failed whole fails each of its threads, with why. */
private suspend fun AppModel.send(action: BulkAction, accountId: String, ids: List<String>): List<BulkOutcome> {
    val host = host ?: return ids.map { BulkOutcome.Failed(MailError.Offline.words) }
    return try {
        host.call { sendBatch(action, it, accountId, ids) }
    } catch (error: MailError) {
        handle(error, accountId, report = false)
        ids.map { BulkOutcome.Failed(error.words) }
    }
}

/**
 * The engine's calls for one batch. Move to puts the label on first, then takes those it
 * labelled out of the inbox, so none is archived unlabelled (as on the Mac); its Undo goes the
 * other way. Snoozes go a thread at a time (there is no batch for them).
 */
internal fun sendBatch(action: BulkAction, engine: MailEngine, accountId: String, ids: List<String>): List<BulkOutcome> = when (action) {
    is BulkAction.Apply -> engine.applyMany(accountId, ids, action.action).outcomes()
    is BulkAction.Restore -> engine.applyMany(accountId, ids, action.action).outcomes()
    is BulkAction.Label -> engine.relabelMany(accountId, ids, listOf(action.label.id), emptyList()).outcomes()
    is BulkAction.Unlabel -> engine.relabelMany(accountId, ids, emptyList(), listOf(action.label.id)).outcomes()
    is BulkAction.Move -> {
        val labelled = engine.relabelMany(accountId, ids, listOf(action.label.id), emptyList()).outcomes()
        if (!action.leavesInbox) {
            labelled
        } else {
            then(labelled, ids) { engine.applyMany(accountId, it, ThreadAction.DONE).outcomes() }
        }
    }
    is BulkAction.Unmove -> if (!action.leavesInbox) {
        engine.relabelMany(accountId, ids, emptyList(), listOf(action.label.id)).outcomes()
    } else {
        val back = engine.applyMany(accountId, ids, ThreadAction.MOVE_TO_INBOX).outcomes()
        then(back, ids) { engine.relabelMany(accountId, it, emptyList(), listOf(action.label.id)).outcomes() }
    }
    is BulkAction.Snooze -> ids.map { id -> outcome { engine.snooze(accountId, id, action.untilMs, action.onlyIfNoReply) } }
    BulkAction.Unsnooze -> ids.map { id -> outcome { engine.unsnooze(accountId, id) } }
}

/** The engine's outcomes, with its words for a refusal. */
private fun List<ThreadOutcome>.outcomes(): List<BulkOutcome> = map { outcome ->
    when (outcome) {
        ThreadOutcome.Done -> BulkOutcome.Done
        ThreadOutcome.Queued -> BulkOutcome.Queued
        is ThreadOutcome.Failed -> BulkOutcome.Failed(Words.Verbatim(outcome.reason))
    }
}

/**
 * A second step for the threads the first one made: its outcome takes the place of theirs
 * (queued in either is queued).
 */
private fun then(first: List<BulkOutcome>, ids: List<String>, next: (List<String>) -> List<BulkOutcome>): List<BulkOutcome> {
    val made = ids.indices.filter { index -> first.getOrNull(index).let { it != null && it !is BulkOutcome.Failed } }
    if (made.isEmpty()) return first
    val second = next(made.map { ids[it] })
    val outcomes = first.toMutableList()
    made.forEachIndexed { step, index ->
        val after = second.getOrNull(step) ?: return@forEachIndexed
        outcomes[index] = when {
            after is BulkOutcome.Failed -> after
            first[index] == BulkOutcome.Queued || after == BulkOutcome.Queued -> BulkOutcome.Queued
            else -> BulkOutcome.Done
        }
    }
    return outcomes
}

/** One thread's call: made, or refused with the words for why. */
private fun outcome(work: () -> Unit): BulkOutcome = try {
    work()
    BulkOutcome.Done
} catch (error: NimbraException) {
    BulkOutcome.Failed(MailError.from(error).words)
}

/** After a job: the counts, notifications of what was read or left, and snoozes. */
private suspend fun AppModel.settle(action: BulkAction, went: List<BulkItem>) {
    if (went.isEmpty()) return
    val accounts = went.map { it.key.accountId }.toSet()
    for (account in accounts) loadCachedCounts(account)
    if (action is BulkAction.Snooze || action == BulkAction.Unsnooze) {
        for (account in accounts) loadSnoozes(account)
        scheduleSnoozeReturns()
        // A message's row takes its whole conversation with it.
        for (item in went.filter { it.key.isMessage }.distinctBy { it.key.accountId }) relistMessagesAfter(item.key)
    }
    // Read or out of the inbox: its notification goes too.
    if (action == BulkAction.Apply(ThreadAction.MARK_READ) || action.removesEverywhere || action.takesOutOfInbox) {
        withdrawNotifications(went.map { it.key }.toSet())
    }
}

// Delete forever

/**
 * Deletes many threads for good (Trash's selection), asked first by the list: they leave at
 * once, one call each (there is no batch for it); a refused one comes back. Gmail needing its
 * full mail access first stops it, with those not deleted put back. No Undo. Network.
 */
suspend fun AppModel.deleteForever(keys: List<ThreadKey>): DeleteOutcome {
    val host = host ?: return DeleteOutcome.Failed
    val items = bulkItems(keys)
    if (items.isEmpty()) return DeleteOutcome.Failed
    removeEverywhere(items.map { it.key }.toSet())
    val deleted = mutableListOf<BulkItem>()
    val back = mutableListOf<BulkItem>()
    val reasons = mutableListOf<Words>()
    for ((index, item) in items.withIndex()) {
        val key = item.key
        try {
            host.call { it.deleteThread(key.accountId, key.threadId) }
            deleted += item
        } catch (error: MailError) {
            when (error) {
                // Gone from the server already: deleted all the same.
                MailError.NotFound -> deleted += item
                MailError.NeedsFullAccess -> {
                    putBack(back + items.drop(index))
                    return DeleteOutcome.NeedsFullAccess
                }
                else -> {
                    handle(error, key.accountId, report = false)
                    back += item
                    reasons += error.words
                }
            }
        }
    }
    putBack(back)
    val gone = deleted.map { it.key }.toSet()
    for (account in deleted.map { it.key.accountId }.toSet()) {
        reached(account)
        _state.update { state ->
            state.copy(snoozes = state.snoozes + (account to state.snoozes[account].orEmpty().filter { ThreadKey(account, it.threadId) !in gone }))
        }
        loadCachedCounts(account)
    }
    if (gone.isNotEmpty()) withdrawNotifications(gone)
    show(Toast(Toast.What.DeletedManyForever(deleted.size, reasons.size, reasons.firstOrNull()), durationMs = Toast.TELLING_MS))
    return if (deleted.isEmpty()) DeleteOutcome.Failed else DeleteOutcome.Deleted
}

/**
 * Signs the account in again on Google's page, asking for the full mail access deleting for
 * good needs, then deletes the threads once the sign-in is through; [needsAccessAgain] when
 * Gmail still needs it after.
 */
fun AppModel.grantFullAccessThenDelete(keys: List<ThreadKey>, needsAccessAgain: () -> Unit) {
    val accountId = keys.firstOrNull()?.accountId ?: return
    signIn(OAuthProvider.Google, again = accountId, fullAccess = true)
    work.launch {
        if (!signedInAgain()) return@launch
        if (deleteForever(keys) == DeleteOutcome.NeedsFullAccess) needsAccessAgain()
    }
}

// Shown here

/** Each thread as shown now, and where it is listed. */
internal fun AppModel.bulkItems(keys: List<ThreadKey>): List<BulkItem> {
    val state = _state.value
    val wanted = keys.toSet()
    val places = mutableMapOf<ThreadKey, MutableMap<ListingKey, Int>>()
    val shown = mutableMapOf<ThreadKey, ThreadRow>()
    for ((listing, value) in state.listings) {
        value.threads.forEachIndexed { index, row ->
            val key = ThreadKey(row.accountId ?: listing.accountId, row.id)
            if (key !in wanted) return@forEachIndexed
            places.getOrPut(key) { mutableMapOf() }[listing] = index
            shown.putIfAbsent(key, row)
        }
    }
    return keys.distinct().mapNotNull { key ->
        val row = shown[key] ?: state.thread(key) ?: return@mapNotNull null
        val found = state.groupSearches.filter { (ref, search) -> search.found.any { it.isThread(key, ref.key) } }.keys.toList()
        BulkItem(key, row, places[key].orEmpty(), found)
    }
}

/**
 * Shows [action] on the threads at once: changed, or out of the lists it takes them from (kept
 * out of what those lists bring back until the server agrees).
 */
internal fun AppModel.reflect(action: BulkAction, items: List<BulkItem>) {
    val ids = items.map { it.key }.toSet()
    if (action.removesEverywhere) {
        removeEverywhere(ids)
        return
    }
    when (action) {
        is BulkAction.Apply -> when (action.action) {
            ThreadAction.MARK_READ -> updateMany(ids) { _, row -> row.copy(unread = false) }
            ThreadAction.MARK_UNREAD -> updateMany(ids) { _, row -> row.copy(unread = true) }
            ThreadAction.STAR -> updateMany(ids) { _, row -> row.copy(starred = true) }
            ThreadAction.UNSTAR -> updateMany(ids) { _, row -> row.copy(starred = false) }
            else -> Unit
        }
        is BulkAction.Restore -> takeOut(ids) { _state.value.actsAs(it) == action.from }
        is BulkAction.Snooze, BulkAction.Unsnooze -> Unit
        is BulkAction.Label -> updateMany(ids) { _, row -> row.withLabel(action.label.id) }
        is BulkAction.Unlabel -> {
            updateMany(ids) { _, row -> row.copy(labels = row.labels - action.label.id) }
            takeOut(ids) { it.mailbox == Mailbox.Label(action.label.id) }
        }
        is BulkAction.Move -> {
            updateMany(ids) { _, row -> row.withLabel(action.label.id) }
            if (action.leavesInbox) takeOut(ids) { _state.value.actsAs(it).isInboxLike }
        }
        is BulkAction.Unmove -> {
            updateMany(ids) { _, row -> row.copy(labels = row.labels - action.label.id) }
            takeOut(ids) { it.mailbox == Mailbox.Label(action.label.id) }
        }
    }
}

private fun ThreadRow.withLabel(id: String) = if (id in labels) this else copy(labels = labels + id)

/** The threads listed again where they were, as they were (flags and labels too). */
internal fun AppModel.putBack(items: List<BulkItem>) {
    if (items.isEmpty()) return
    val ids = items.map { it.key }.toSet()
    left.removeAll { it.thread in ids }
    _state.update { state ->
        // Each list's in its old order, so every thread lands where it was.
        val listings = state.listings.toMutableMap()
        val byListing = items.flatMap { item -> item.places.map { (listing, index) -> Triple(listing, index, item) } }.groupBy { it.first }
        for ((listing, entries) in byListing) {
            val value = listings[listing] ?: continue
            val threads = value.threads.toMutableList()
            val listed = threads.map { ThreadKey(it.accountId ?: listing.accountId, it.id) }.toMutableSet()
            for ((_, index, item) in entries.sortedBy { it.second }) {
                if (item.key in listed) continue
                threads.add(minOf(index, threads.size), item.row)
                listed += item.key
            }
            listings[listing] = value.copy(threads = threads)
        }
        val searches = state.groupSearches.toMutableMap()
        for (item in items) {
            for (ref in item.found) {
                val search = searches[ref] ?: continue
                if (search.found.none { it.isThread(item.key, ref.key) }) searches[ref] = search.copy(found = search.found + item.row)
            }
        }
        state.copy(listings = listings, groupSearches = searches)
    }
    val before = items.associate { it.key to it.row }
    updateMany(ids) { key, row ->
        val was = before[key] ?: return@updateMany row
        row.copy(unread = was.unread, starred = was.starred, labels = was.labels)
    }
}

/** `update` for many threads, each list looked through once. */
private fun AppModel.updateMany(ids: Set<ThreadKey>, change: (ThreadKey, ThreadRow) -> ThreadRow) = _state.update { state ->
    state.copy(
        listings = state.listings.mapValues { (listing, value) ->
            fun key(row: ThreadRow) = ThreadKey(row.accountId ?: listing.accountId, row.id)
            if (value.threads.none { key(it) in ids }) value
            else value.copy(threads = value.threads.map { if (key(it) in ids) change(key(it), it) else it })
        },
        opened = state.opened.mapValues { (key, opened) -> if (key in ids) opened.copy(row = change(key, opened.row)) else opened },
        groupSearches = state.groupSearches.mapValues { (ref, found) ->
            fun key(row: ThreadRow) = ThreadKey(row.accountId ?: ref.key.accountId, row.id)
            if (found.found.none { key(it) in ids }) found
            else found.copy(found = found.found.map { if (key(it) in ids) change(key(it), it) else it })
        },
        search = state.search.copy(results = state.search.results.map { row ->
            val key = ThreadKey(row.accountId.orEmpty(), row.id)
            if (key in ids) change(key, row) else row
        }),
    )
}

/** `remove` for many threads: out of every list, the open ones and the search's. */
private fun AppModel.removeEverywhere(ids: Set<ThreadKey>) {
    takeOut(ids) { true }
    _state.update { state ->
        state.copy(
            opened = state.opened - ids,
            search = state.search.copy(results = state.search.results.filterNot { ThreadKey(it.accountId.orEmpty(), it.id) in ids }),
        )
    }
}

/**
 * Takes the threads out of the lists [picks] picks, keeping them out of what those lists bring
 * back until the server's agree (AppModelLeft).
 */
private fun AppModel.takeOut(ids: Set<ThreadKey>, picks: (ListingKey) -> Boolean) {
    val from = mutableMapOf<ThreadKey, MutableList<ListingKey>>()
    _state.update { state ->
        from.clear()
        state.copy(listings = state.listings.mapValues { (listing, value) ->
            if (!picks(listing)) return@mapValues value
            fun key(row: ThreadRow) = ThreadKey(row.accountId ?: listing.accountId, row.id)
            val out = value.threads.filter { key(it) in ids }
            if (out.isEmpty()) return@mapValues value
            for (row in out) from.getOrPut(key(row)) { mutableListOf() } += listing
            value.copy(threads = value.threads.filterNot { key(it) in ids })
        })
    }
    // What open groups found leaves with them.
    for ((key, listings) in leaveFound(ids, picks)) from.getOrPut(key) { mutableListOf() }.addAll(listings)
    for ((key, listings) in from) noteLeft(key, listings)
}

internal val bulkIds = AtomicLong()
