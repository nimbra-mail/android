package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailEngine
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.update

// One row per message (Settings › Lists and swipes › Group messages into conversations, off), as on
// the Mac. A row is then one email, with an id of its own that the engine takes wherever a
// thread's goes: reading, answering, Done, Trash, labels and read are that email's alone;
// Snooze and Remind me are its conversation's. The engine keeps none of these lists on the
// phone: they are fetched as they open, and offline there is only what this run listed.

/**
 * Whether an id is one message's row's, not a conversation's: how the engine itself tells them
 * apart. Nothing else is ever read out of an id.
 */
fun isMessageRow(id: String): Boolean = id.startsWith("m:")

/** This is one message of a conversation, listed on its own ([isMessageRow]). */
val ThreadKey.isMessage: Boolean get() = isMessageRow(threadId)

/**
 * Whether [mailbox] lists one row per message. Snoozed and Reminders list what was put away,
 * which is conversations, and Drafts opens what is being written by its conversation.
 */
fun AppState.listsMessages(mailbox: Mailbox): Boolean =
    preferences?.conversations == false && mailbox != Mailbox.Snoozed && mailbox != Mailbox.Reminders && mailbox != Mailbox.Drafts

/**
 * What a row opens: its one message, always from the server, or its conversation, as kept on
 * the device, else from the server. Never the conversation in a message's place.
 */
internal fun MailEngine.threadOf(key: ThreadKey): MailThread =
    if (key.isMessage) readMessage(key.accountId, key.threadId)
    else cachedThread(key.accountId, key.threadId) ?: readThread(key.accountId, key.threadId)

/** Messages asked for at once, and the most the engine gives in one page. */
internal const val MESSAGES_PAGE = 30
internal const val MOST_MESSAGES = 100

/** Pages with no row in them followed in a row before the list is left as it is. */
private const val EMPTY_PAGES = 20

/** How many messages a refresh asks for: as many as are listed, in whole pages, within what one page holds. */
internal fun messagesAsked(listed: Int): UInt =
    ((listed + MESSAGES_PAGE - 1) / MESSAGES_PAGE * MESSAGES_PAGE).coerceIn(MESSAGES_PAGE, MOST_MESSAGES).toUInt()

/**
 * An account's messages in [mailbox] from [page] on. A page can come back short, or empty with
 * more behind it, so empty ones are passed over. Null when it failed. Network.
 */
private suspend fun AppModel.messages(accountId: String, mailbox: Mailbox, page: String?, limit: UInt): ThreadPage? {
    var next = page
    repeat(EMPTY_PAGES) {
        val from = next
        val got = engine(accountId) { it.messagesPage(accountId, mailbox, from, limit) } ?: return null
        reached(accountId)
        if (got.threads.isNotEmpty() || got.nextPage == null) return got
        next = got.nextPage
    }
    return ThreadPage(emptyList(), next)
}

/**
 * What stays of [listed] under [fresh], the newest rows of the same list, just fetched: the
 * rows past the last of them, so a refresh never shortens a list someone scrolled. Nothing when
 * the fetch brought the whole list ([whole]), nor when the two do not meet: what came between
 * them is not known.
 */
internal fun olderThan(fresh: List<ThreadRow>, listed: List<ThreadRow>, whole: Boolean): List<ThreadRow> {
    if (whole || fresh.isEmpty()) return emptyList()
    val ids = fresh.map { it.id }.toSet()
    if (listed.none { it.id in ids }) return emptyList()
    val oldest = fresh.minOf { it.timestampMs }
    return listed.filter { it.id !in ids && it.timestampMs <= oldest }
}

/**
 * Brings an account's list of messages up to date. [again]: from the start, keeping no row past
 * what comes (after a change that took more than one row). Network.
 */
internal suspend fun AppModel.refreshMessages(key: ListingKey, again: Boolean = false) {
    if (!beginRefreshing(key)) return
    val generation = rowsGeneration
    try {
        val before = _state.value.listings[key]?.threads.orEmpty()
        val page = messages(key.accountId, key.mailbox, null, messagesAsked(before.size))
        if (generation != rowsGeneration) return
        if (page == null) {
            updateListingIfPresent(key) { it.copy(isUnavailable = it.threads.isEmpty() && !it.isFresh) }
            return
        }
        val fresh = keepingOutLeft(page.threads, key, fresh = page.nextPage == null)
        updateListingIfPresent(key) { listing ->
            val older = if (again) emptyList() else olderThan(page.threads, listing.threads, whole = page.nextPage == null)
            listing.copy(
                threads = fresh + older,
                nextPage = if (older.isEmpty()) page.nextPage else listing.nextPage,
                isFresh = true,
                isUnavailable = false,
            )
        }
        forgetFoundMail(key)
        askAttachmentFlags(key)
    } finally {
        if (generation == rowsGeneration) updateListingIfPresent(key) { it.copy(isRefreshing = false) }
    }
}

/** The next page of an account's messages, after what is listed. Network. */
internal suspend fun AppModel.loadMoreMessages(key: ListingKey) {
    val next = _state.value.listings[key]?.nextPage ?: return
    if (!beginLoadingMore(key)) return
    val generation = rowsGeneration
    try {
        val page = messages(key.accountId, key.mailbox, next, MESSAGES_PAGE.toUInt()) ?: return
        if (generation != rowsGeneration) return
        val rows = keepingOutLeft(page.threads, key, fresh = false)
        updateListingIfPresent(key) { listing ->
            val listed = listing.threads.map { it.id }.toSet()
            listing.copy(threads = listing.threads + rows.filter { it.id !in listed }, nextPage = page.nextPage)
        }
        askAttachmentFlags(key)
    } finally {
        if (generation == rowsGeneration) updateListingIfPresent(key) { it.copy(isLoadingMore = false) }
    }
}

/** The accounts of the Space shown that have [mailbox], as the engine's own every-account lists take them. */
internal fun AppState.accountsWith(mailbox: Mailbox): List<String> = spaceAccounts.filter { account ->
    val split = InboxSplit.of(mailbox)
    when {
        split != null -> split in splits(account.id)
        mailbox == Mailbox.Important -> account.kind == AccountKind.GMAIL
        else -> true
    }
}.map { it.id }

/**
 * Every account's messages in [mailbox] up to date, newest first: each account's asked for by
 * itself, as the engine lists no two together. One that cannot be reached keeps the rows it
 * had. Network.
 */
internal suspend fun AppModel.refreshEveryMessages(mailbox: Mailbox, again: Boolean = false) {
    val key = ListingKey.every(mailbox)
    if (!beginRefreshing(key)) return
    val space = spaceGeneration
    val generation = rowsGeneration
    try {
        val accounts = _state.value.accountsWith(mailbox)
        val before = _state.value.listings[key]?.threads.orEmpty().groupingBy { it.accountId }.eachCount()
        val pages = coroutineScope {
            accounts.map { id -> async { id to messages(id, mailbox, null, messagesAsked(before[id] ?: 0)) } }.awaitAll()
        }.toMap()
        if (space != spaceGeneration || generation != rowsGeneration) return
        if (accounts.isNotEmpty() && pages.values.all { it == null }) {
            updateListingIfPresent(key) { it.copy(isUnavailable = it.threads.isEmpty() && !it.isFresh) }
            return
        }
        val listed = _state.value.listings[key]?.threads.orEmpty().groupBy { it.accountId }
        val next = everyMessagesNext[mailbox].orEmpty().toMutableMap()
        val fresh = mutableListOf<ThreadRow>()
        val older = mutableListOf<ThreadRow>()
        for ((id, page) in pages) {
            val had = listed[id].orEmpty()
            if (page == null) {
                older += had
                continue
            }
            val rows = page.threads.map { it.copy(accountId = id) }
            val kept = if (again) emptyList() else olderThan(rows, had, whole = page.nextPage == null)
            fresh += rows
            older += kept
            if (kept.isEmpty()) page.nextPage.let { if (it == null) next.remove(id) else next[id] = it }
        }
        next.keys.retainAll(accounts.toSet())
        everyMessagesNext[mailbox] = next
        val shown = keepingOutLeft(fresh, key, fresh = pages.values.all { it != null && it.nextPage == null })
        updateListingIfPresent(key) { listing ->
            listing.copy(
                threads = (shown + older).sortedByDescending { it.timestampMs },
                nextPage = MORE.takeIf { next.isNotEmpty() },
                isFresh = true,
                isUnavailable = false,
            )
        }
        forgetFoundMail(key)
        askAttachmentFlags(key)
    } finally {
        if (space == spaceGeneration && generation == rowsGeneration) updateListingIfPresent(key) { it.copy(isRefreshing = false) }
    }
}

/** A page more of each account's messages in [mailbox]. Network. */
internal suspend fun AppModel.loadMoreEveryMessages(mailbox: Mailbox) {
    val key = ListingKey.every(mailbox)
    val asked = everyMessagesNext[mailbox].orEmpty()
    if (asked.isEmpty() || !beginLoadingMore(key)) return
    val space = spaceGeneration
    val generation = rowsGeneration
    try {
        val pages = coroutineScope {
            asked.map { (id, page) -> async { id to messages(id, mailbox, page, MESSAGES_PAGE.toUInt()) } }.awaitAll()
        }
        if (space != spaceGeneration || generation != rowsGeneration) return
        val next = everyMessagesNext[mailbox].orEmpty().toMutableMap()
        val added = mutableListOf<ThreadRow>()
        for ((id, page) in pages) {
            // Listed afresh meanwhile: this page is no longer the one after what is listed.
            if (page == null || next[id] != asked[id]) continue
            added += page.threads.map { it.copy(accountId = id) }
            page.nextPage.let { if (it == null) next.remove(id) else next[id] = it }
        }
        everyMessagesNext[mailbox] = next
        val rows = keepingOutLeft(added, key, fresh = false)
        updateListingIfPresent(key) { listing ->
            val listed = listing.threads.map { it.accountId to it.id }.toSet()
            listing.copy(
                threads = (listing.threads + rows.filter { (it.accountId to it.id) !in listed }).sortedByDescending { it.timestampMs },
                nextPage = MORE.takeIf { next.isNotEmpty() },
            )
        }
        askAttachmentFlags(key)
    } finally {
        if (space == spaceGeneration && generation == rowsGeneration) updateListingIfPresent(key) { it.copy(isLoadingMore = false) }
    }
}

/** An every-account list of messages has more: where each account's starts is in [AppModel.everyMessagesNext]. */
private const val MORE = "more"

/**
 * A change took more than the row it was made on (a conversation snoozed or brought back, a
 * sender blocked): the lists of messages shown are fetched from the start. Nothing for a
 * conversation's row. Network.
 */
internal suspend fun AppModel.relistMessagesAfter(key: ThreadKey) {
    if (!key.isMessage) return
    val state = _state.value
    for (listing in setOfNotNull(state.inboxKey, state.lastShown)) {
        if (!state.listsMessages(listing.mailbox)) continue
        if (listing.isEveryAccount) refreshEveryMessages(listing.mailbox, again = true)
        else if (listing.accountId == key.accountId) refreshMessages(listing, again = true)
    }
}

/** Conversations turned on or off: no list, page or result of the other kind stays, and what is shown is listed again. */
internal suspend fun AppModel.rowsChanged() {
    rowsGeneration++
    spaceGeneration++
    everyPerAccount.clear()
    everyMessagesNext.clear()
    left.clear()
    preparing?.cancel()
    readingAhead?.cancel()
    _state.update { it.copy(listings = emptyMap(), selection = null, search = it.search.copy(results = emptyList(), nextPages = emptyMap())).withoutSenderGroups() }
    if (_state.value.phase != Phase.SignedIn) return
    loadInbox()
    val state = _state.value
    state.lastShown?.takeIf { it != state.inboxKey }?.let { refreshListing(it) }
}

/** Refreshes an account's inbox behind a list of messages: what is kept, its counts and its changes; the engine says if the feed was too old. */
internal fun MailEngine.refreshKept(accountId: String, mailbox: Mailbox): ThreadPage = try {
    refreshMailbox(accountId, mailbox)
} catch (expired: NimbraException.HistoryExpired) {
    // The change feed was too old: the engine lists it afresh on the next try.
    refreshMailbox(accountId, mailbox)
}
