package com.riangle.nimbra.model

import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

// The recent searches Search offers while its field is empty, kept on this phone only (iOS:
// AppModel+RecentSearches.swift).

/** The most kept. */
internal const val RECENT_SEARCHES_KEPT = 5

/** Reads them as Search opens. Disk. */
suspend fun AppModel.loadRecentSearches() = searchTurn.withLock {
    val lists = searchLists ?: return@withLock
    val kept = lists.searches.load()
    _state.update { it.copy(recentSearches = kept) }
}

/** Keeps a search someone went through with (the keyboard's Search, or a result opened), first in the list. Disk. */
fun AppModel.keepSearch(words: String, filters: SearchFilters = SearchFilters()) {
    val search = RecentSearch(words.trim(), filters, _state.value.searchedAccounts)
    if (search.isEmpty) return
    changeRecentSearches { kept -> (listOf(search) + kept.filterNot { it.isSame(search) }).take(RECENT_SEARCHES_KEPT) }
}

/**
 * Those made where Search looks now: another Space's stay its own, and are never sent to this
 * one's provider.
 */
val AppState.shownRecentSearches: List<RecentSearch>
    get() = searchedAccounts.toSet().let { here -> recentSearches.filter { search -> search.accounts.any { it in here } } }

fun AppModel.forgetSearch(search: RecentSearch) = changeRecentSearches { it - search }

/** Clear. Disk. */
fun AppModel.clearRecentSearches() = changeRecentSearches { emptyList() }

/** Whenever mail kept on this phone goes: they name the people in it. Disk. */
internal suspend fun AppModel.forgetRecentSearches() = searchTurn.withLock {
    _state.update { it.copy(recentSearches = emptyList()) }
    hiddenSearch = null
    searchLists?.searches?.save(emptyList())
}

private fun AppModel.changeRecentSearches(change: (List<RecentSearch>) -> List<RecentSearch>) {
    work.launch {
        searchTurn.withLock {
            _state.update { it.copy(recentSearches = change(it.recentSearches)) }
            searchLists?.searches?.save(_state.value.recentSearches)
        }
    }
}
