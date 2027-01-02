package com.riangle.nimbra.model

import kotlinx.serialization.Serializable

/** A search made before, offered again while the field is empty (iOS: RecentSearch.swift). */
@Serializable
data class RecentSearch(
    val words: String,
    val filters: SearchFilters = SearchFilters(),
    /** Where it was made: it is offered, and asked, only where one of them is searched. */
    val accounts: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = words.isBlank() && filters.isEmpty

    /** The same search in the same place, whatever the case of its words. */
    fun isSame(other: RecentSearch): Boolean =
        filters == other.filters && words.equals(other.words, ignoreCase = true) &&
            (accounts == other.accounts || accounts.any { it in other.accounts })
}
