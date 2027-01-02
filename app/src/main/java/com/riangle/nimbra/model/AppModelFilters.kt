package com.riangle.nimbra.model

import com.riangle.nimbra.core.FilterProblem
import com.riangle.nimbra.core.MailFilter
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

// Mail filters, as the Mac's (iOS: AppModel+Filters.swift): the engine keeps each account's and
// does them to new mail in `checkForChanges`. Here: the list and its pages, a filter done to
// the mail already there, and what came while the app was closed, once a run.

/** The wait after a change before the search is counted again, in ms. */
private const val COUNT_WAIT_MS = 400L

/** How long Undo stays after a filter is deleted, in ms. */
private const val UNDO_MS = 6_000L

/** The rows the page of caught mail shows, at most. */
private val CAUGHT_ROWS = 50u

// The list

/** Every account's filters. Disk. */
internal suspend fun AppModel.loadFilters() {
    for (account in _state.value.accounts) filterTurn.withLock { readFilters(account.id) }
}

fun AppModel.showFilters() {
    work.launch { loadFilters() }
}

/** An account's filters as the engine has them; within a [AppModel.filterTurn]. */
private suspend fun AppModel.readFilters(accountId: String) {
    val list = engine(accountId) { it.filters(accountId) } ?: return
    setFilters(accountId, list)
}

private fun AppModel.setFilters(accountId: String, list: List<MailFilter>) =
    _state.update { state -> if (state.account(accountId) == null) state else state.copy(filters = state.filters + (accountId to list)) }

/** How many filters the accounts have together. */
val AppState.filterCount: Int get() = accounts.sumOf { filters[it.id]?.size ?: 0 }

/** Whether a filter puts mail in a label or folder that is gone; never said while the account's are not known. */
fun AppState.isPlaceGone(filter: MailFilter, accountId: String): Boolean {
    val known = labels(accountId).map { it.id }.toSet()
    return known.isNotEmpty() && (filter.labelIds + listOfNotNull(filter.moveTo)).any { it !in known }
}

/** Deletes a filter: out of the list at once, with Undo, which saves it again and puts it back in its place. */
fun AppModel.deleteFilter(accountId: String, filterId: String) {
    val list = _state.value.filters[accountId].orEmpty()
    val at = list.indexOfFirst { it.id == filterId }
    if (at < 0) return
    val filter = list[at]
    setFilters(accountId, list - filter)
    _state.value.filterForm?.takeIf { it.filter?.id == filterId }?.let(::closeFilterForm)
    val deletion = work.async(start = CoroutineStart.LAZY) {
        filterTurn.withLock {
            val done = engine(accountId, report = true) { it.deleteFilter(accountId, filterId) } != null
            // Refused: it is back, and the alert says why.
            readFilters(accountId)
            done
        }
    }
    val toast = Toast(Toast.What.FilterDeleted, durationMs = UNDO_MS)
    show(toast) { if (deletion.await()) putFilterBack(filter, accountId, at) }
    work.launch { if (!deletion.await() && _state.value.toast?.id == toast.id) dismissToast() }
}

private suspend fun AppModel.putFilterBack(filter: MailFilter, accountId: String, at: Int) {
    if (_state.value.account(accountId) == null) return
    val saved = filterTurn.withLock {
        val saved = engine(accountId) { it.saveFilter(accountId, filter.copy(id = "")) }
        if (saved != null) engine(accountId) { it.moveFilter(accountId, saved.id, at.toUInt()) }
        readFilters(accountId)
        saved
    }
    if (saved == null) show(Toast(Toast.What.FilterNotSaved, durationMs = Toast.TELLING_MS))
}

// The page

/** Settings › Filters and blocking › Filters › New filter, for [accountId]. */
fun AppModel.newFilter(accountId: String) = openFilter(accountId) { hasLabels, changed -> FilterForm(accountId, hasLabels, changed = changed) }

fun AppModel.editFilter(accountId: String, filterId: String) {
    val filter = _state.value.filters[accountId]?.firstOrNull { it.id == filterId } ?: return
    openFilter(accountId) { hasLabels, changed -> FilterForm(accountId, hasLabels, filter, changed = changed) }
}

/** "Filter messages like this", from an open conversation: a new filter for its latest message's sender. */
fun AppModel.newFilterLike(key: ThreadKey) {
    val source = _state.value.filterSource(key) ?: return
    openFilter(key.accountId) { hasLabels, changed -> FilterForm(key.accountId, hasLabels, source = source, changed = changed) }
}

/**
 * The mail a filter is made from in an open conversation: its latest message the user did not
 * write. None in a shared mailbox, whose mail filters never see.
 */
fun AppState.filterSource(key: ThreadKey): FilterSource? {
    val thread = opened[key] ?: return null
    if (sharedGroup(key) != null) return null
    val from = thread.messages.lastOrNull { !it.ownCopy && it.from.address.contains('@') && !isOwnAddress(it.from.address) }?.from ?: return null
    return FilterSource(from.address, thread.row.subject)
}

private fun AppModel.openFilter(accountId: String, make: (Boolean, (FilterForm) -> Unit) -> FilterForm) {
    val account = _state.value.account(accountId) ?: return
    val form = make(account.kind.hasLabels, ::countMatches)
    _state.update { it.copy(filterForm = form) }
    countMatches(form)
}

fun AppModel.closeFilterForm(form: FilterForm) {
    if (_state.value.filterForm !== form) return
    filterCounting?.cancel()
    _state.update { it.copy(filterForm = null) }
}

private fun AppModel.isOpen(form: FilterForm): Boolean = _state.value.filterForm === form

/** Counts what the form's search catches, once it has rested; what comes back for another search is dropped. Network. */
private fun AppModel.countMatches(form: FilterForm) {
    val query = form.query
    if (query == form.counted) return
    form.counted = query
    filterCounting?.cancel()
    if (query.isEmpty() || FilterSearch.isTooLong(query)) {
        form.count = FilterCount.Unknown
        return
    }
    form.count = FilterCount.Counting
    filterCounting = work.launch {
        filterSleep(COUNT_WAIT_MS)
        // Asked with an action, to hear about its search alone.
        val problem = problemOf(form.made(emptyList()).copy(markRead = true), form.accountId)
        val refused = problem == null || problem.why in refusedSearches
        val count = if (refused) null else engine(form.accountId) { it.countFilterMatches(form.accountId, query) }
        if (!isOpen(form) || form.counted != query) return@launch
        form.count = if (count == null) FilterCount.Unknown else FilterCount.Known(minOf(count.toInt(), FilterCount.MOST))
    }
}

/** What the engine says of a filter: null inside when it can be saved. */
private class Judged(val why: FilterProblem?)

private suspend fun AppModel.problemOf(filter: MailFilter, accountId: String): Judged? =
    engine(accountId) { Judged(it.filterProblem(accountId, filter)) }

private val refusedSearches = setOf(FilterProblem.NOT_A_SEARCH, FilterProblem.ONLY_GMAIL_KNOWS, FilterProblem.MATCHES_EVERYTHING)

/** Why [filter] cannot be saved; null when it can. */
private suspend fun AppModel.refusalOf(filter: MailFilter, accountId: String): FilterRefusal? {
    // The engine's word for one that is too long is the one for no search at all.
    if (FilterSearch.isTooLong(filter.query)) return FilterRefusal.CannotUse
    val judged = problemOf(filter, accountId) ?: return FilterRefusal.NotSaved
    return when (judged.why) {
        FilterProblem.NOT_A_SEARCH, FilterProblem.MATCHES_EVERYTHING -> FilterRefusal.NeedsMatch
        FilterProblem.ONLY_GMAIL_KNOWS -> FilterRefusal.CannotUse
        FilterProblem.NO_ACTION -> FilterRefusal.NeedsAction
        FilterProblem.TOO_MANY -> FilterRefusal.TooMany
        null -> null
    }
}

/**
 * Create filter, or Save: refused with why, else saved and its page closed, and then done to the
 * mail already there when that is asked. A second tap while it is saved does nothing.
 */
fun AppModel.saveFilter(form: FilterForm) {
    if (form.isSaving || !isOpen(form)) return
    form.startSaving()
    work.launch {
        val accountId = form.accountId
        val filter = form.made(_state.value.labels(accountId))
        val refusal = refusalOf(filter, accountId)
        val saved = if (refusal != null) null else filterTurn.withLock {
            engine(accountId) { it.saveFilter(accountId, filter) }?.also { readFilters(accountId) }
        }
        form.isSaving = false
        if (saved == null) {
            form.refuse(refusal ?: FilterRefusal.NotSaved)
            return@launch
        }
        val applies = form.alsoExisting && form.count != FilterCount.Known(0)
        closeFilterForm(form)
        if (applies) applyFilter(saved, accountId, form.isNew) else show(Toast(Toast.What.FilterSaved(form.isNew)))
    }
}

/** Does a saved filter to the mail that matches it now, said in the toast from start to end. Network, long for a lot of mail. */
private suspend fun AppModel.applyFilter(filter: MailFilter, accountId: String, isNew: Boolean) {
    val working = Toast(Toast.What.FilterSaved(isNew, applying = true), durationMs = null)
    show(working)
    val done = engine(accountId) { it.applyFilter(accountId, filter) }?.toInt()
    if (_state.value.account(accountId) == null) {
        if (_state.value.toast?.id == working.id) dismissToast()
        return
    }
    if (done != null && done > 0) relistFiltered(accountId)
    show(
        when (done) {
            null -> Toast(Toast.What.FilterNotApplied, durationMs = Toast.TELLING_MS)
            // Nothing there matched: only saved.
            0 -> Toast(Toast.What.FilterSaved(isNew))
            else -> Toast(Toast.What.FilterDone(done), durationMs = Toast.TELLING_MS)
        },
    )
}

// The mail it catches

/** Opens the page of the mail the form's search catches now, one row a message, newest first. Network. */
fun AppModel.showCaught(form: FilterForm) {
    val query = form.query
    val listing = CaughtMail()
    form.caught = listing
    work.launch {
        val page = engine(form.accountId) { it.searchMessages(form.accountId, query, null, CAUGHT_ROWS) }
        // Closed, or opened again, meanwhile.
        if (!isOpen(form) || form.caught !== listing) return@launch
        // Never the user's own, as the engine counts.
        val rows = page?.threads.orEmpty().filter { row -> row.labels.none { it == "SENT" || it == "DRAFT" } }
        val count = (form.count as? FilterCount.Known)?.count ?: 0
        form.caught = CaughtMail(rows, hasMore = page?.nextPage != null || count > rows.size, failed = page == null)
    }
}

fun closeCaught(form: FilterForm) {
    form.caught = null
}

// New mail

/**
 * Filters what came while the app was closed, once for each account a run (tried again when it
 * could not be), after the first list and never in its way. Network.
 */
internal fun AppModel.sweepFilters() {
    for (account in _state.value.accounts) {
        if (!filtersSwept.add(account.id)) continue
        work.launch {
            val changed = engine(account.id) { it.sweepFilters(account.id) }
            if (changed == null) filtersSwept -= account.id else if (changed > 0u) relistFiltered(account.id)
        }
    }
}

/** Filters changed mail of [accountId]: the lists shown that have it, its counts and the badge follow. Network. */
internal suspend fun AppModel.relistFiltered(accountId: String) {
    val state = _state.value
    val shown = listOfNotNull(state.inboxKey, state.lastShown).distinct().filter { it.isEveryAccount || it.accountId == accountId }
    for (key in shown) {
        // One under way may have started before the change.
        _state.first { it.listings[key]?.isRefreshing != true }
        refreshListing(key)
    }
    loadCachedCounts(accountId)
    updateBadge()
}
