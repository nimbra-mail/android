package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailError
import java.text.Normalizer
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update

// Search (iOS: AppModel+Search.swift), as the Mac's finder: the account shown (or a Find
// related search's thread's), what the device has listed at once, then the server's results
// (Gmail's search words, or text for an account with its own servers) merged in, a page more
// as the list is scrolled; Trash and Spam too when their switch is on. The screen calls these
// from its own coroutine, so a newer query cancels the one before.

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
    /**
     * A search asked for from elsewhere (Find related), for Search to run: it opens with it, or
     * takes it in while open, then clears it ([takeSearchRequest]).
     */
    val request: SearchRequest? = null,
    /** The account a Find related search looks in, when not the one shown; null otherwise. */
    val account: String? = null,
)

/** A search asked for from elsewhere: its words, and an id of its own, so the same search asked for twice runs twice. */
data class SearchRequest(val query: String, val id: Long = requestIds.incrementAndGet())

private val requestIds = AtomicLong()

/** The account Search looks in: a Find related search's thread's, else the one shown. */
val AppState.searchedAccount: String? get() = search.account ?: accountId

/**
 * Opens Search on [related] mail of a thread (Find related, as on the Mac), in the thread's
 * account; [person] when it is not the thread's ([relatedPerson]). Nothing for a thread
 * without what it needs.
 */
fun AppModel.findRelated(related: RelatedMail, key: ThreadKey, person: String? = null) {
    val state = _state.value
    val row = state.thread(key) ?: return
    val query = related.query(person ?: state.relatedPerson(key), row.subject) ?: return
    _state.update {
        it.copy(search = it.search.copy(account = key.accountId.takeIf { account -> account != it.accountId }, request = SearchRequest(query)))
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
        // Only rows of the kind the server's results are: conversations, or messages.
        .filter { it.accountId == accountId && isMessageRow(it.id) == searchesMessages && seen.add(it.id) }
        .filter { row ->
            val text = folded(
                (listOf(row.sender, row.senderAddress.orEmpty(), row.subject, row.snippet) +
                    (row.senders + row.recipients).flatMap { listOf(it.name, it.address) }).joinToString(" "),
            )
            words.all { it in text }
        }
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

/** Shows the device's matches for what is typed, at once. */
fun AppModel.showLocalMatches(query: String) {
    val account = _state.value.searchedAccount ?: return
    _state.update { it.copy(search = it.search.copy(results = it.localMatches(query, account))) }
}

/**
 * Searches the account shown (or a Find related search's): the device's matches at once, then
 * the server's first page, in Trash and Spam too when [anywhere]. Network.
 */
suspend fun AppModel.find(typed: String, anywhere: Boolean = false) {
    val trimmed = typed.trim()
    val query = SearchAnywhere.query(trimmed, anywhere)
    val account = _state.value.searchedAccount
    if (account == null || trimmed.isEmpty()) {
        _state.update { it.copy(search = it.search.copy(results = emptyList(), nextPage = null, isFinding = false)) }
        return
    }
    val local = _state.value.localMatches(trimmed, account)
    _state.update { it.copy(search = it.search.copy(results = local, nextPage = null)) }
    // One letter is too little to ask the server about.
    if (trimmed.length < 2) return
    _state.update { it.copy(search = it.search.copy(isFinding = true)) }
    val page = try {
        val page = searched(account, query, null) ?: return
        coroutineContext.ensureActive()
        reached(account)
        val found = page.threads.map { it.copy(accountId = account) }
        val known = found.map { it.id }.toSet()
        val merged = (found + local.filter { it.id !in known }).sortedByDescending { it.timestampMs }
        _state.update { it.copy(search = it.search.copy(results = merged, nextPage = page.nextPage)) }
        page
    } finally {
        _state.update { it.copy(search = it.search.copy(isFinding = false)) }
    }
    askSearchFiles(account, query, page.threads)
}

/** The server's next page of results. Network. */
suspend fun AppModel.findMore(typed: String, anywhere: Boolean = false) {
    val query = SearchAnywhere.query(typed.trim(), anywhere)
    val account = _state.value.searchedAccount ?: return
    val search = _state.value.search
    val next = search.nextPage ?: return
    if (search.isFinding) return
    _state.update { it.copy(search = it.search.copy(isFinding = true)) }
    val page = try {
        val page = searched(account, query, next) ?: return
        _state.update { state ->
            val known = state.search.results.map { it.id }.toSet()
            val more = page.threads.map { it.copy(accountId = account) }.filter { it.id !in known }
            state.copy(search = state.search.copy(results = state.search.results + more, nextPage = page.nextPage))
        }
        page
    } finally {
        _state.update { it.copy(search = it.search.copy(isFinding = false)) }
    }
    askSearchFiles(account, query, page.threads)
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
