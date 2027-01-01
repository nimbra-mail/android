package com.riangle.nimbra.model

import kotlinx.coroutines.delay
import com.riangle.nimbra.core.ThreadRow
import kotlinx.coroutines.flow.update

// Selecting threads in a list to act on together, as the Mac picks them: started from a row's
// menu or the list's More, rows picked and unpicked, Select all (the rest of the mailbox
// loading as it goes, up to SELECT_ALL_MOST), Shift to extend, Cancel. What is done to them is
// AppModelBulkActions. (iOS: AppModel+Selection.swift.)

/** Select all stops here, as on the Mac (`SELECT_ALL_MOST`). */
const val SELECT_ALL_MOST = 2000

/** Selecting in the list [key]. */
fun AppState.isSelecting(key: ListingKey?): Boolean = key != null && selection?.key == key

/**
 * The threads a list shows, in its order, each with its thread: the Inbox's as its filter lets
 * through. Grouped ones are picked inside their group, not from the list.
 */
fun AppState.selectableThreads(key: ListingKey): List<Pair<ThreadKey, ThreadRow>> {
    val sender = selection?.takeIf { it.key == key }?.sender
    val shown = if (sender != null) members(sender, key, openGroupRows)
    else {
        val entries = entries(key)
        val rows = entries.filterIsInstance<ListEntry.Conversation>().map { it.thread }
        // In the Inbox with a Starred section, only what it lists.
        if (selection?.takeIf { it.key == key }?.sectioned == true && key == inboxKey) {
            val listed = listedInInbox(entries.map { it.thread }).toSet()
            rows.filter { it in listed }
        } else rows
    }
    return shown.map { ThreadKey(it.accountId ?: key.accountId, it.id) to it }
}

/** What is picked and still listed, in the list's order. */
val AppState.selectedThreads: List<Pair<ThreadKey, ThreadRow>>
    get() {
        val selection = selection ?: return emptyList()
        if (selection.ids.isEmpty()) return emptyList()
        return selectableThreads(selection.key).filter { it.first in selection.ids }
    }

fun AppState.isSelected(key: ThreadKey): Boolean = selection?.ids?.contains(key) == true

/** Every thread the list shows is picked. */
val AppState.isAllSelected: Boolean
    get() {
        val selection = selection ?: return false
        val threads = selectableThreads(selection.key)
        return threads.isNotEmpty() && threads.all { it.first in selection.ids }
    }

/** What the bar offers for what is picked, by the list's mailbox. */
val AppState.bulkOptions: BulkOptions?
    get() {
        val selection = selection ?: return null
        val shared = sharedFolder(selection.key.accountId, selection.key.mailbox) != null
        return BulkOptions.of(actsAs(selection.key), selectedThreads, { id -> account(id)?.kind?.hasLabels }, isShared = shared)
    }

/** Starts selecting in [key], or in its open group of [sender], with [thread] picked (a row's Select). */
fun AppModel.beginSelecting(key: ListingKey, thread: ThreadKey? = null, sender: String? = null, sectioned: Boolean = false) {
    _state.update { it.copy(selection = ThreadSelection(key, setOfNotNull(thread), thread, sender, sectioned)) }
}

/** The list bar's Select, beside the thread (tablet, foldable). */
fun AppModel.beginSelectingIn(choice: ListChoice) {
    // The Inbox has a Starred section: only what it lists is taken.
    beginSelecting(_state.value.listingKey(choice) ?: return, sectioned = choice == ListChoice.Inbox)
}

/** Cancel, Escape, or an action taken: nothing is picked any more. */
fun AppModel.endSelecting() {
    if (_state.value.selection != null) _state.update { it.copy(selection = null) }
}

/** A row tapped while selecting: picked, or unpicked. */
fun AppModel.toggleSelected(thread: ThreadKey) = _state.update { state ->
    val selection = state.selection ?: return@update state
    val ids = if (thread in selection.ids) selection.ids - thread else selection.ids + thread
    state.copy(selection = selection.copy(ids = ids, anchor = thread))
}

/**
 * Shift-click: every row from the last one picked to [thread] is picked (just [thread] when
 * there is none to extend from). The anchor stays, as in a Mac list.
 */
fun AppModel.extendSelection(thread: ThreadKey) {
    val state = _state.value
    val selection = state.selection ?: return
    val ids = state.selectableThreads(selection.key).map { it.first }
    val from = selection.anchor?.let(ids::indexOf) ?: -1
    val to = ids.indexOf(thread)
    if (from < 0 || to < 0) {
        toggleSelected(thread)
        return
    }
    val range = ids.subList(minOf(from, to), maxOf(from, to) + 1)
    _state.update { it.copy(selection = selection.copy(ids = selection.ids + range)) }
}

fun AppModel.deselectAll() = _state.update { state ->
    state.copy(selection = state.selection?.copy(ids = emptySet(), anchor = null))
}

/**
 * Every thread the list shows, and the rest of the mailbox as its pages load, up to
 * [SELECT_ALL_MOST]. Stops when the selection changes meanwhile (another list, a row unpicked,
 * Cancel). Network.
 */
suspend fun AppModel.selectAll() {
    val selection = _state.value.selection ?: return
    val key = selection.key
    var picked = pickAll(key)
    if (selection.sender != null) return selectAllOfSender(SenderGroupRef(key, selection.sender), picked)
    val asked = mutableSetOf(_state.value.listings[key]?.nextPage)
    while (picked < SELECT_ALL_MOST && _state.value.listings[key]?.nextPage != null) {
        val loaded = _state.value.listings[key]?.threads.orEmpty().size
        // Mail in groups, or hidden by the Unread filter, is not picked: as much of it is
        // loaded as may be picked, no more.
        if (loaded >= SELECT_ALL_MOST) break
        loadMoreListing(key)
        // Changed meanwhile: what the person did since wins.
        val now = _state.value.selection
        if (now?.key != key || now.ids.size != picked) return
        picked = pickAll(key)
        // No mail and no new page (offline, or it failed): stop rather than ask again. A page
        // may add no row to pick, all of it in groups.
        val listing = _state.value.listings[key]
        val isNewPage = listing?.nextPage?.let(asked::add) == true
        if (listing?.threads.orEmpty().size <= loaded && !isNewPage) break
    }
    if (picked >= SELECT_ALL_MOST) show(Toast(Toast.What.SelectedFirst(SELECT_ALL_MOST)))
}

/** Select all in an open group: the sender's older mail loads, up to [SELECT_ALL_MOST]. */
private suspend fun AppModel.selectAllOfSender(ref: SenderGroupRef, first: Int) {
    var picked = first
    fun changed(): Boolean {
        val now = _state.value.selection
        return now?.key != ref.key || now.sender != ref.sender || now.ids.size != picked
    }
    while (picked < SELECT_ALL_MOST && _state.value.hasOlderMail(ref)) {
        // A page the list is already loading comes first.
        while (!changed() && _state.value.groupSearches[ref]?.isLoading == true) delay(50)
        if (changed()) return
        wakeOlderMail(ref)
        val asked = _state.value.groupSearches[ref]?.ask
        loadOlderMail(ref)
        if (changed()) return
        picked = pickAll(ref.key)
        // The page failed: stop rather than ask again.
        if (_state.value.groupSearches[ref]?.ask == asked) break
    }
    if (picked >= SELECT_ALL_MOST) show(Toast(Toast.What.SelectedFirst(SELECT_ALL_MOST)))
}

/** Picks what the list shows now (at most [SELECT_ALL_MOST]); how many are picked. */
private fun AppModel.pickAll(key: ListingKey): Int {
    _state.update { state ->
        val ids = state.selectableThreads(key).take(SELECT_ALL_MOST).map { it.first }.toSet()
        state.copy(selection = state.selection?.copy(ids = ids))
    }
    return _state.value.selection?.ids?.size ?: 0
}

/**
 * Acts on what is picked, ending the selection first (the rows leave or change at once; the
 * toast follows how it goes). Nothing picked, nothing done.
 */
suspend fun AppModel.actOnSelection(action: BulkAction) {
    if (_state.value.selection == null) return
    val ids = _state.value.selectedThreads.map { it.first }
    endSelecting()
    if (ids.isEmpty()) return
    runBulk(action, ids)
}
