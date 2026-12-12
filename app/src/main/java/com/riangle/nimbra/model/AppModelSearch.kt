package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.core.ThreadRow
import java.text.Normalizer
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update

// Search (iOS: AppModel+Search.swift), as the Mac's finder: the account shown, what the
// device has listed at once, then the server's results (Gmail's search words, or text for an
// account with its own servers) merged in, a page more as the list is scrolled. The screen
// calls these from its own coroutine, so a newer query cancels the one before.

/** What Search shows for what is typed: the threads found, newest first, and People. */
data class SearchState(
    /** Each row names its account. */
    val results: List<ThreadRow> = emptyList(),
    /** Where the server's next page starts; null at the end. */
    val nextPage: String? = null,
    /** The server is being asked. */
    val isFinding: Boolean = false,
    /** The people offered for what is typed (at most [PEOPLE_SHOWN]). */
    val people: List<FoundPerson> = emptyList(),
)

/** How many threads the server is asked for at a time. */
private const val SEARCH_PAGE = 30u

/**
 * The threads listed on the device whose sender, subject or snippet has every word typed,
 * newest first. Words with a colon (`from:`, `is:unread`) are the server's.
 */
fun AppState.localMatches(query: String, accountId: String, limit: Int = 8): List<ThreadRow> {
    val words = query.split(Regex("\\s+")).filter { it.isNotEmpty() && ':' !in it }.map(::folded)
    if (words.isEmpty()) return emptyList()
    val seen = mutableSetOf<String>()
    return listings.entries
        .filter { (key, _) -> key.accountId == accountId || key.isEveryAccount }
        .flatMap { (key, listing) -> listing.threads.map { it.copy(accountId = it.accountId ?: key.accountId) } }
        .filter { it.accountId == accountId && seen.add(it.id) }
        .filter { row ->
            val text = folded(listOf(row.sender, row.senderAddress.orEmpty(), row.subject, row.snippet).joinToString(" "))
            words.all { it in text }
        }
        .sortedByDescending { it.timestampMs }
        .take(limit)
}

/** Shows the device's matches for what is typed, at once. */
fun AppModel.showLocalMatches(query: String) {
    val account = _state.value.accountId ?: return
    _state.update { it.copy(search = it.search.copy(results = it.localMatches(query, account))) }
}

/** Searches the account shown: the device's matches at once, then the server's first page. Network. */
suspend fun AppModel.find(query: String) {
    val trimmed = query.trim()
    val account = _state.value.accountId
    if (account == null || trimmed.isEmpty()) {
        _state.update { it.copy(search = it.search.copy(results = emptyList(), nextPage = null, isFinding = false)) }
        return
    }
    val local = _state.value.localMatches(trimmed, account)
    _state.update { it.copy(search = it.search.copy(results = local, nextPage = null)) }
    // One letter is too little to ask the server about.
    if (trimmed.length < 2) return
    _state.update { it.copy(search = it.search.copy(isFinding = true)) }
    try {
        val page = engine(account) { it.search(account, trimmed, null, SEARCH_PAGE) } ?: return
        coroutineContext.ensureActive()
        reached(account)
        val found = page.threads.map { it.copy(accountId = account) }
        val known = found.map { it.id }.toSet()
        val merged = (found + local.filter { it.id !in known }).sortedByDescending { it.timestampMs }
        _state.update { it.copy(search = it.search.copy(results = merged, nextPage = page.nextPage)) }
    } finally {
        _state.update { it.copy(search = it.search.copy(isFinding = false)) }
    }
}

/** The server's next page of results. Network. */
suspend fun AppModel.findMore(query: String) {
    val trimmed = query.trim()
    val account = _state.value.accountId ?: return
    val search = _state.value.search
    val next = search.nextPage ?: return
    if (search.isFinding) return
    _state.update { it.copy(search = it.search.copy(isFinding = true)) }
    try {
        val page = engine(account) { it.search(account, trimmed, next, SEARCH_PAGE) } ?: return
        _state.update { state ->
            val known = state.search.results.map { it.id }.toSet()
            val more = page.threads.map { it.copy(accountId = account) }.filter { it.id !in known }
            state.copy(search = state.search.copy(results = state.search.results + more, nextPage = page.nextPage))
        }
    } finally {
        _state.update { it.copy(search = it.search.copy(isFinding = false)) }
    }
}

/** Search closed: nothing of it stays. */
fun AppModel.clearSearch() = _state.update { it.copy(search = SearchState()) }

/**
 * A search tip shown while the search field is empty: what to type, and what it finds. The
 * Mac finder's tips, in its order; the engine understands each of them for every account
 * (Gmail's own search, or IMAP search criteria).
 */
enum class SearchTip(val words: String, val meaning: Int) {
    From("from:", R.string.search_tip_from),
    Cc("cc:", R.string.search_tip_cc),
    Bcc("bcc:", R.string.search_tip_bcc),
    Attachment("has:attachment", R.string.search_tip_attachment),
    Unread("is:unread", R.string.search_tip_unread),
    Week("newer_than:7d", R.string.search_tip_week);

    /** What the field holds once the tip is picked: a word that takes a value ends at its colon, anything else gets a space to type on. */
    val query: String get() = words + if (words.endsWith(":")) "" else " "
}

/** Text as compared: lowercase, without accents (as iOS's `localizedStandardContains`). */
private fun folded(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()
