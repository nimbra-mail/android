package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxEntry
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailEngine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Mailboxes and the inbox (iOS: AppModel+Mailboxes.swift): what the device keeps comes
// first, at once and offline, then the server's changes (`refresh`), then more pages as the
// list is scrolled (`loadMore`). Any mailbox of any account goes the same way, by its
// ListingKey; every account's merged goes through AppModelAllInboxes.kt.

/** The Inbox tab's listing (merged, every account's): from the device, then up to date. */
fun AppModel.showInbox() {
    listShown(_state.value.inboxKey)
    work.launch { loadInbox() }
}

internal suspend fun AppModel.loadInbox() {
    // The account or category shown changed: kept for the next launch (AppModelPlace).
    keepPlace()
    val key = _state.value.inboxKey ?: return
    // Whether it lists conversations or messages.
    if (_state.value.preferences == null) loadPreferences()
    // An inbox with nothing kept and never listed: the first-sync card while it comes.
    checkFirstSyncShown()
    // Who waits in Gatekeeper over it, as kept (AppModelGatekeeper).
    work.launch { loadWaiting() }
    if (key.isEveryAccount) {
        showEvery(key.mailbox)
    } else {
        show(key)
    }
}

/** Shows a split inbox category, or (null) the whole inbox. */
fun AppModel.selectSplit(category: InboxSplit?) {
    if (category == _state.value.split) return
    _state.update { it.copy(split = category) }
    showInbox()
}

/** The Inbox tab's listing up to date (pull to refresh, or the app back in front). Network. */
fun AppModel.refreshInbox() {
    val key = _state.value.inboxKey ?: return
    work.launch { refreshListing(key) }
}

/** Refreshes the inbox shown and says how many threads came into it (pull to refresh). Network. */
suspend fun AppModel.refreshInboxCountingNew(): Int {
    val key = _state.value.inboxKey ?: return 0
    return refreshCountingNew(key)
}

/** Refreshes a listing and says how many threads came into it (pull to refresh). Network. */
suspend fun AppModel.refreshCountingNew(key: ListingKey): Int {
    fun listed() = _state.value.listings[key]?.threads.orEmpty().map { ThreadKey(it.accountId ?: key.accountId, it.id) }
    val before = listed().toSet()
    // Sent pulled to refresh: the copies an IMAP account kept go in it now.
    fileSentCopiesShown(key)
    refreshListing(key)
    return listed().count { it !in before }
}

/** The Inbox's next page, as the list reaches its end. */
fun AppModel.loadMoreInbox() {
    val key = _state.value.inboxKey ?: return
    work.launch { loadMoreListing(key) }
}

/** What the Inbox shows: every thread, or only the unread ones. */
fun AppModel.setInboxFilter(filter: InboxFilter) = _state.update { it.copy(inboxFilter = filter) }

/** A mailbox: what the device keeps at once, then brought up to date ([refresh] reads it first). */
internal suspend fun AppModel.show(key: ListingKey) {
    refresh(key)
}

/**
 * A mailbox as kept on the device. An inbox the device has listed before is kept as it was,
 * so an empty one is Inbox zero before the network answers. Disk.
 */
internal suspend fun AppModel.loadCached(key: ListingKey) {
    // Messages listed one by one are not kept.
    if (_state.value.listsMessages(key.mailbox)) return
    val generation = rowsGeneration
    val cached = engine(key.accountId) { it.cachedThreads(key.accountId, key.mailbox) } ?: return
    // Only while nothing lists it yet: a second reader, or a refresh, came first.
    if (generation != rowsGeneration || _state.value.listings[key] != null) return
    val rows = keepingOutLeft(cached, key, fresh = false)
    val kept = key.mailbox == Mailbox.Inbox && device.settings.loadedOnce(key.accountId)
    var applied = false
    _state.update { state ->
        if (state.listings[key] != null) return@update state
        applied = true
        state.copy(listings = state.listings + (key to Listing(threads = rows, isKept = kept)))
    }
    if (applied) askAttachmentFlags(key)
}

/**
 * Brings a mailbox up to date with the server and lists it from the device again, with the
 * account's mailboxes and counts. One refresh of a listing at a time. Network.
 */
internal suspend fun AppModel.refresh(key: ListingKey) {
    if (_state.value.listsMessages(key.mailbox)) {
        refreshBehindMessages(key)
        refreshMessages(key)
        if (key.mailbox.isInboxLike) loadWaiting()
        return
    }
    // What the device keeps first, whichever asks first (the launch's inbox, or the refresh
    // of every account beside it), so nothing waits on the network for it.
    if (_state.value.listings[key] == null) loadCached(key)
    if (!beginRefreshing(key)) return
    val generation = rowsGeneration
    val answers = gatekeeperGeneration
    try {
        val started = upkeep.now()
        val labelIds = countedLabels(key.accountId)
        val fetched = engine(key.accountId) { engine ->
            val page = engine.refreshKept(key.accountId, key.mailbox)
            val rows = engine.cachedThreads(key.accountId, key.mailbox)
            val boxes = engine.mailboxes(key.accountId)
            Refreshed(page, rows, boxes, engine.countsNow(key.accountId, labelIds))
        }
        if (generation != rowsGeneration) return
        if (fetched == null) {
            if (key.mailbox.isInboxLike) firstSyncEnded(key.accountId, succeeded = false)
            return
        }
        reached(key.accountId)
        if (key.mailbox == Mailbox.Inbox) {
            upkeep.inboxCurrentSince[key.accountId] = started
            // A check got through: the copies in Sent an IMAP account kept can be filed now.
            fileKeptCopies(key.accountId, checked = true)
        }
        val rows = keepingOutLeft(fetched.rows, key, fresh = true)
        newerCounts -= key.accountId
        _state.update { state ->
            val listing = state.listings[key] ?: Listing()
            val fresh = listing.copy(
                threads = rows,
                nextPage = if (!listing.isFresh || listing.nextPage == null) fetched.page.nextPage else listing.nextPage,
                isFresh = true,
                isRefreshing = false,
            )
            state.withCounts(key.accountId, fetched.counts).copy(
                mailboxes = state.mailboxes + (key.accountId to fetched.boxes),
                listings = state.listings + (key to fresh),
            )
        }
        if (key.mailbox.isInboxLike) firstSyncEnded(key.accountId, succeeded = true)
        forgetFoundMail(key)
        askAttachmentFlags(key)
        if (key.mailbox.isInboxLike) inboxRefreshed(key, answers)
    } finally {
        if (generation == rowsGeneration) updateListingIfPresent(key) { it.copy(isRefreshing = false) }
    }
}

/** The server's counts; what was kept when they cannot be fetched. */
private fun MailEngine.countsNow(accountId: String, labelIds: List<String>): List<LabelCount> = try {
    counts(accountId, labelIds)
} catch (error: NimbraException) {
    cachedCounts(accountId)
}

/**
 * What [refresh] keeps up besides its rows, for a list of messages: the account's mailboxes and
 * counts, and for an inbox its conversations as kept, which notifications and the first sync go
 * by. Network.
 */
internal suspend fun AppModel.refreshBehindMessages(key: ListingKey) {
    val started = upkeep.now()
    val labelIds = countedLabels(key.accountId)
    val fetched = engine(key.accountId) { engine ->
        if (key.mailbox == Mailbox.Inbox) engine.refreshKept(key.accountId, key.mailbox)
        engine.mailboxes(key.accountId) to engine.countsNow(key.accountId, labelIds)
    }
    if (key.mailbox.isInboxLike) firstSyncEnded(key.accountId, succeeded = fetched != null)
    if (fetched == null) return
    reached(key.accountId)
    if (key.mailbox == Mailbox.Inbox) {
        upkeep.inboxCurrentSince[key.accountId] = started
        fileKeptCopies(key.accountId, checked = true)
    }
    newerCounts -= key.accountId
    _state.update { state ->
        state.withCounts(key.accountId, fetched.second).copy(mailboxes = state.mailboxes + (key.accountId to fetched.first))
    }
}

private class Refreshed(val page: ThreadPage, val rows: List<ThreadRow>, val boxes: List<MailboxEntry>, val counts: List<LabelCount>)

/** The next page of a mailbox, kept after what is listed. Network. */
internal suspend fun AppModel.loadMore(key: ListingKey) {
    if (_state.value.listsMessages(key.mailbox)) return loadMoreMessages(key)
    val generation = rowsGeneration
    val listing = _state.value.listings[key] ?: return
    val next = listing.nextPage ?: return
    if (!beginLoadingMore(key)) return
    try {
        val more = engine(key.accountId) { it.loadMore(key.accountId, key.mailbox, next) } ?: return
        if (generation != rowsGeneration) return
        reached(key.accountId)
        val known = _state.value.listings[key]?.threads.orEmpty().map { it.id }.toSet()
        val added = keepingOutLeft(more.threads.filter { it.id !in known }, key, fresh = false)
        updateListing(key) { current ->
            val listed = current.threads.map { it.id }.toSet()
            current.copy(
                threads = current.threads + added.filter { it.id !in listed },
                nextPage = more.nextPage,
                isLoadingMore = false,
            )
        }
        askAttachmentFlags(key)
    } finally {
        if (generation == rowsGeneration) updateListingIfPresent(key) { it.copy(isLoadingMore = false) }
    }
}

/** An account's mailboxes as last fetched. Disk. */
internal suspend fun AppModel.loadMailboxes(accountId: String) {
    val boxes = engine(accountId) { it.mailboxes(accountId) } ?: return
    _state.update { it.copy(mailboxes = it.mailboxes + (accountId to boxes)) }
}

/** An account's counts as last fetched. Disk. */
internal suspend fun AppModel.loadCachedCounts(accountId: String) {
    val counts = engine(accountId) { it.cachedCounts(accountId) } ?: return
    // Mark all as read lowered some since: what is kept is older.
    val newer = newerCounts[accountId].orEmpty()
    _state.update { it.withCounts(accountId, counts.filter { count -> count.labelId !in newer }) }
}

/** The account's labels' names, by id. */
fun AppState.labelNames(accountId: String): Map<String, String> =
    mailboxes[accountId].orEmpty().mapNotNull { entry ->
        val label = entry.mailbox as? Mailbox.Label ?: return@mapNotNull null
        entry.name?.let { label.id to it }
    }.toMap()

/** A row's labels the person made, by name, in the row's order (Inbox and the categories left out). */
fun AppState.labelNames(row: ThreadRow, listingAccount: String): List<String> {
    if (row.labels.isEmpty()) return emptyList()
    // Looked up in place: every row asks as it comes into sight, and an account can have hundreds.
    val boxes = mailboxes[row.accountId ?: listingAccount].orEmpty()
    return row.labels.mapNotNull { id -> boxes.lastOrNull { it.name != null && (it.mailbox as? Mailbox.Label)?.id == id }?.name }
}

/**
 * The labels whose counts the app shows: the inbox, the split inbox, Important's and Spam's
 * unread and Drafts' total, as 06 · Mailboxes shows them, and every one of the account's
 * labels, as the Mac counts them.
 */
internal fun AppModel.countedLabels(accountId: String): List<String> {
    val state = _state.value
    val labels = state.mailboxes[accountId].orEmpty().mapNotNull { (it.mailbox as? Mailbox.Label)?.id } + state.sharedCounted(accountId)
    return listOf("INBOX") +
        state.splits(accountId).flatMap { it.labelIds }.distinct() +
        (if (state.account(accountId)?.kind == AccountKind.GMAIL) listOf("IMPORTANT") else emptyList()) +
        listOf("DRAFT", "SPAM") +
        labels
}

/** The state with an account's counts set: unread and totals, by label id. */
internal fun AppState.withCounts(accountId: String, counts: List<LabelCount>): AppState {
    val unreadNow = unread[accountId].orEmpty() + counts.associate { it.labelId to it.unread.toInt() }
    val totalNow = totals[accountId].orEmpty() + counts.associate { it.labelId to it.total.toInt() }
    return copy(unread = unread + (accountId to unreadNow), totals = totals + (accountId to totalNow))
}

/** Changes the listing at [key] (an empty one when there is none yet). */
internal fun AppModel.updateListing(key: ListingKey, change: (Listing) -> Listing) =
    _state.update { state -> state.copy(listings = state.listings + (key to change(state.listings[key] ?: Listing()))) }

/** Changes the listing at [key] when it is still present (a removed account's is not put back). */
internal fun AppModel.updateListingIfPresent(key: ListingKey, change: (Listing) -> Listing) =
    _state.update { state ->
        val listing = state.listings[key] ?: return@update state
        val updated = change(listing)
        if (updated == listing) state else state.copy(listings = state.listings + (key to updated))
    }

/** Marks [key] refreshing if no refresh is already running. */
internal fun AppModel.beginRefreshing(key: ListingKey): Boolean {
    var claimed = false
    _state.update { state ->
        val listing = state.listings[key] ?: Listing()
        if (listing.isRefreshing) {
            claimed = false
            return@update state
        }
        claimed = true
        state.copy(listings = state.listings + (key to listing.copy(isRefreshing = true)))
    }
    return claimed
}

/** Marks [key] loading more if it is present and not already loading more. */
internal fun AppModel.beginLoadingMore(key: ListingKey): Boolean {
    var claimed = false
    _state.update { state ->
        val listing = state.listings[key]
        if (listing == null || listing.isLoadingMore) {
            claimed = false
            return@update state
        }
        claimed = true
        state.copy(listings = state.listings + (key to listing.copy(isLoadingMore = true)))
    }
    return claimed
}
