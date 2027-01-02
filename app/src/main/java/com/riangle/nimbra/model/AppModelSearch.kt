package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailError
import java.text.Normalizer
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Search (iOS: AppModel+Search.swift), as the Mac's finder: the account shown (or a Find
// related search's thread's), what the device has listed at once, then the server's results
// (Gmail's search words, or text for an account with its own servers) merged in, a page more
// as the list is scrolled; narrowed by the chips under the field (SearchFilters), in Trash and
// Spam too when asked. The screen calls these
// from its own coroutine, so a newer query cancels the one before.
//
// Every account of the Space can be searched at once instead ([searchEveryAccount]), or the one
// picked of them ([searchOnly]): each is asked by itself, side by side, and pages by itself, so
// one that fails hides nothing of the others ([SearchState.failed]).

/** What Search shows for what is typed: the threads found, newest first, and People. */
data class SearchState(
    /** Each row names its account. */
    val results: List<ThreadRow> = emptyList(),
    /** Where each account's next page starts on its server; one at its end has none. */
    val nextPages: Map<String, String> = emptyMap(),
    /** The accounts whose server could not be searched: what is on the phone is all that shows of them. */
    val failed: Set<String> = emptySet(),
    /** The server is being asked. */
    val isFinding: Boolean = false,
    /** The people offered for what is typed (at most [PEOPLE_SHOWN]). */
    val people: List<FoundPerson> = emptyList(),
    /**
     * A search asked for from elsewhere (Find related), for Search to run: it opens with it, or
     * takes it in while open, then clears it ([takeSearchRequest]).
     */
    val request: SearchRequest? = null,
    /** Every account of the Space is searched, not the one shown. */
    val everyAccount: Boolean = false,
    /** The one account looked in: a Find related search's when not the one shown, or the one picked of every account's; null otherwise. */
    val account: String? = null,
    /** The search every account has answered (or failed): only then can nothing be found. */
    val answered: SearchAsk? = null,
    /** How many times the same search was asked for again (Try again, Undo): Search asks at each. */
    val again: Int = 0,
    /** Search is up: it opened in the accounts it looks in ([searchOpened]). */
    val isOpen: Boolean = false,
) {
    /** What the next page is known by: null when no account has more, another once a page came. */
    val nextPage: String? get() = nextPages.values.joinToString("\n").ifEmpty { null }

    /** Without an account's mail: it was removed, turned off or cleared. */
    internal fun without(accountId: String): SearchState = copy(
        results = results.filter { it.accountId != accountId },
        nextPages = nextPages - accountId,
        failed = failed - accountId,
    )
}

/** What a search asks: its words, its filters, and where. */
data class SearchAsk(val typed: String, val filters: SearchFilters, val accounts: List<String>)

/** A search asked for from elsewhere: its words, and an id of its own, so the same search asked for twice runs twice. */
data class SearchRequest(
    val query: String,
    /** Whether it may be kept in the recent searches. */
    val isKept: Boolean = true,
    val id: Long = requestIds.incrementAndGet(),
)

private val requestIds = AtomicLong()

/** The accounts Search looks in: the one picked or a Find related search's thread's, else every one of the Space or the one shown. */
val AppState.searchedAccounts: List<String>
    get() = when {
        search.account != null -> listOf(search.account)
        search.everyAccount -> spaceAccounts.map { it.id }
        else -> listOfNotNull(accountId)
    }

/** The account Search looks in, when only one. */
val AppState.searchedAccount: String? get() = searchedAccounts.singleOrNull()

/**
 * Search opens: nothing of the last one stays, and it looks in every account of the Space with
 * [everyAccount], else in the one shown (a Find related search's own, when it opens with one).
 */
fun AppModel.searchOpened(everyAccount: Boolean) = _state.update { state ->
    val related = state.search.takeIf { it.request != null }
    state.copy(
        search = related?.let { SearchState(request = it.request, account = it.account, everyAccount = it.everyAccount, isOpen = true) }
            ?: SearchState(everyAccount = everyAccount, isOpen = true),
    )
}

/** Asks the same search once more: Try again, back online, or what Undo brought back. */
fun AppModel.searchAgain() = _state.update { it.copy(search = it.search.copy(answered = null, again = it.search.again + 1)) }

/** Searches every account of the Space shown from now on (from All inboxes), or with [on] false the one shown again. */
fun AppModel.searchEveryAccount(on: Boolean = _state.value.showsEveryAccount) =
    _state.update { it.copy(search = it.search.copy(everyAccount = on, account = null)) }

/** Search's account chip: one account, or every one of the Space (null), wherever it was opened from. */
fun AppModel.searchOnly(accountId: String?) =
    _state.update { it.copy(search = it.search.copy(account = accountId, everyAccount = it.search.everyAccount || accountId == null)) }

/**
 * Opens Search on [related] mail of a thread (Find related, as on the Mac), in the thread's
 * account; [person] when it is not the thread's ([relatedPerson]). Nothing for a thread
 * without what it needs.
 */
fun AppModel.findRelated(related: RelatedMail, key: ThreadKey, person: String? = null) {
    val state = _state.value
    val row = state.thread(key) ?: return
    val query = related.query(person ?: state.relatedPerson(key), row.subject) ?: return
    // Searched for, never kept in the recent searches: a subject its encryption hid, and anything
    // of mail that waits in Gatekeeper.
    val isHidden = (related == RelatedMail.Subject && state.opened[key]?.hidesSubject == true) || state.waitingRow(key) != null
    _state.update {
        it.copy(
            search = it.search.copy(
                account = key.accountId.takeIf { account -> it.search.everyAccount || account != it.accountId },
                request = SearchRequest(query, isKept = !isHidden),
            ),
        )
    }
}

/**
 * The person a thread's related mail is about ([RelatedMail.person]): its sender unless that
 * is the user, else the first other person on it (everyone once it was read, the sender until then).
 */
fun AppState.relatedPerson(key: ThreadKey): String? {
    val row = thread(key) ?: return null
    val thread = opened[key] ?: OpenedThread(row)
    return RelatedMail.person(row.senderAddress, thread.participants.map { it.address }, ::isOwnAddress)
}

/** Search took in its request ([SearchState.request]). */
fun AppModel.takeSearchRequest() = _state.update { it.copy(search = it.search.copy(request = null)) }

/** Search closed: a Find related search's account gives way to the one shown again. */
fun AppModel.endRelatedSearch() = _state.update { it.copy(search = it.search.copy(account = null)) }

/** How many threads the server is asked for at a time. */
private const val SEARCH_PAGE = 30u

/**
 * The threads listed on the device whose sender, subject or snippet has every word typed and
 * that pass the filters, newest first. Words with a colon (`from:`, `is:unread`) are the
 * server's.
 */
fun AppState.localMatches(
    query: String,
    accountId: String,
    filters: SearchFilters = SearchFilters(),
    now: Long = System.currentTimeMillis(),
    limit: Int = 8,
): List<ThreadRow> {
    val words = query.split(Regex("\\s+")).filter { it.isNotEmpty() && ':' !in it }.joinToString(" ")
    if (words.isEmpty() && filters.isEmpty) return emptyList()
    val anywhere = filters.anywhere || SearchAnywhere.isIn(query)
    val seen = mutableSetOf<String>()
    return listings.entries
        .filter { (key, _) -> (key.accountId == accountId || key.isEveryAccount) && (anywhere || !isBin(key)) }
        .flatMap { (key, listing) -> listing.threads.map { it.copy(accountId = it.accountId ?: key.accountId) } }
        // Only rows of the kind the server's results are: conversations, or messages.
        .filter { it.accountId == accountId && isMessageRow(it.id) == searchesMessages && seen.add(it.id) }
        .filter { row -> filters.allows(row, now) && (anywhere || !row.isInBin) && row.matches(words) }
        .sortedByDescending { it.timestampMs }
        .take(limit)
}

/** Whether Search finds messages, one a row, as the lists show them. */
private val AppState.searchesMessages: Boolean get() = preferences?.conversations == false

/** A page of the server's results: conversations, or messages. */
private suspend fun AppModel.searched(account: String, query: String, page: String?): ThreadPage? =
    if (_state.value.searchesMessages) engine(account) { it.searchMessages(account, query, page, SEARCH_PAGE) }
    else engine(account) { it.search(account, query, page, SEARCH_PAGE) }

/**
 * Whether the results in [rows] that do not say (Gmail's) have files attached, asked apart from
 * them as the lists' are ([askAttachmentFlags]). A failure leaves them without a paperclip. Network.
 */
private suspend fun AppModel.askSearchFiles(account: String, query: String, rows: List<ThreadRow>) {
    val unknown = rows.filter { it.hasAttachments == null }
    if (unknown.isEmpty() || _state.value.account(account)?.kind != AccountKind.GMAIL) return
    val host = host ?: return
    for (run in unknown.chunked(ATTACHMENT_RUN)) {
        val facts = try {
            host.call { it.searchAttachmentFacts(account, query, run.map { row -> row.id }, run.maxOf { row -> row.timestampMs }) }
        } catch (error: MailError) {
            return
        }
        val files = run.map { it.id }.zip(facts.map { it.files }).toMap()
        _state.update { state ->
            state.copy(search = state.search.copy(results = state.search.results.map { row ->
                if (row.accountId == account && row.hasAttachments == null) row.copy(hasAttachments = files[row.id]) else row
            }))
        }
    }
}

/** The device's matches in every account searched, newest first: up to [limit] from each. */
fun AppState.localMatches(query: String, filters: SearchFilters, now: Long, limit: Int = 8): List<ThreadRow> =
    newestFirst(searchedAccounts.flatMap { localMatches(query, it, filters, now, limit) })

private fun newestFirst(rows: List<ThreadRow>): List<ThreadRow> = rows.sortedByDescending { it.timestampMs }

/** Shows the device's matches for what is typed, at once. */
fun AppModel.showLocalMatches(query: String, filters: SearchFilters = SearchFilters()) {
    if (_state.value.searchedAccounts.isEmpty()) return
    _state.update { it.copy(search = it.search.copy(results = it.localMatches(query, filters, now()))) }
}

/**
 * Searches the accounts looked in ([searchedAccounts]): the device's matches at once, then each
 * server's first page as it comes, narrowed by [filters]. An account that fails leaves the
 * others' results, and is in [SearchState.failed]. Network.
 */
suspend fun AppModel.find(typed: String, filters: SearchFilters = SearchFilters()) {
    val trimmed = typed.trim()
    searchRun++
    val accounts = _state.value.searchedAccounts
    if (accounts.isEmpty() || (trimmed.isEmpty() && filters.isEmpty)) {
        _state.update { it.copy(search = it.search.copy(results = emptyList(), nextPages = emptyMap(), failed = emptySet(), isFinding = false, answered = null)) }
        return
    }
    _state.update { it.copy(search = it.search.copy(results = it.localMatches(trimmed, filters, now()), nextPages = emptyMap(), failed = emptySet(), isFinding = false, answered = null)) }
    if (!SearchWords.asksServer(trimmed, filters)) return
    findPages(accounts.associateWith { null }, filters.query(trimmed), SearchAsk(typed, filters, accounts))
}

/** Each account's next page of results. Network. */
suspend fun AppModel.findMore(typed: String, filters: SearchFilters = SearchFilters()) {
    val search = _state.value.search
    if (search.nextPages.isEmpty() || search.isFinding) return
    findPages(search.nextPages, filters.query(typed.trim()))
}

/** Asks each account for the page given (null: its first), side by side, and merges each in as it comes. */
private suspend fun AppModel.findPages(pages: Map<String, String?>, query: String, ask: SearchAsk? = null) {
    val run = searchRun
    _state.update { it.copy(search = it.search.copy(isFinding = true)) }
    val found = try {
        coroutineScope {
            pages.map { (account, from) ->
                async {
                    val page = searched(account, query, from)
                    ensureActive()
                    // Another search took this one's place.
                    if (run != searchRun) return@async account to emptyList()
                    if (page != null) reached(account)
                    _state.update { it.copy(search = it.search.with(page, account, from, isOn = it.accounts.any { on -> on.id == account })) }
                    account to page?.threads.orEmpty()
                }
            }.awaitAll()
        }
    } finally {
        if (run == searchRun) _state.update { it.copy(search = it.search.copy(isFinding = false)) }
    }
    if (run != searchRun) return
    if (ask != null) _state.update { it.copy(search = it.search.copy(answered = ask)) }
    coroutineScope { for ((account, rows) in found) launch { askSearchFiles(account, query, rows) } }
}

/**
 * The results with an account's [page] (null: it could not be had) in them, newest first. One
 * asked for [from] a place the search is no longer at, or of an account removed or turned off
 * meanwhile, changes nothing.
 */
private fun SearchState.with(page: ThreadPage?, account: String, from: String?, isOn: Boolean): SearchState {
    if (!isOn || nextPages[account] != from) return this
    if (page == null) return copy(failed = failed + account)
    val new = page.threads.map { it.copy(accountId = account) }
    val ids = new.map { it.id }.toSet()
    // The server's row takes the device's place; a page more never takes one already listed.
    val merged = if (from == null) {
        new + results.filterNot { it.accountId == account && it.id in ids }
    } else {
        val listed = results.filter { it.accountId == account }.map { it.id }.toSet()
        results + new.filter { it.id !in listed }
    }
    val next = page.nextPage
    return copy(
        results = newestFirst(merged),
        nextPages = if (next == null) nextPages - account else nextPages + (account to next),
        failed = failed - account,
    )
}

/** Text as compared: lowercase, without accents (as iOS's `localizedStandardContains`). */
internal fun folded(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()
