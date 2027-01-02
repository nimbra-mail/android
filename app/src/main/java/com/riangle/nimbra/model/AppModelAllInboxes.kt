package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.AllInboxesPage
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadRow
import kotlinx.coroutines.flow.update

// All inboxes (11 · All inboxes) and every account's other mailboxes (06 · Mailboxes ·
// Every account) (iOS: AppModel+AllInboxes.swift): what the device keeps of each account's
// mailbox at once, then each account's newest threads fetched side by side, a page more as
// the list is scrolled.

/** One page of each account's mailbox. */
internal const val ALL_INBOXES_PAGE: UInt = 30u

/**
 * The mailboxes Mailboxes lists for every account at once, as the Mac's sidebar does under
 * All inboxes.
 */
private val EveryAccountMailboxes: List<Mailbox> = listOf(
    Mailbox.Starred, Mailbox.Important, Mailbox.Snoozed, Mailbox.Reminders,
    Mailbox.Drafts, Mailbox.Sent, Mailbox.Spam, Mailbox.Trash,
)

/** Unread threads in every inbox of the Space shown. */
val AppState.allInboxesUnread: Int get() = spaceAccounts.sumOf { inboxUnread(it.id) }

/** What an every-account mailbox's row counts: each account's count in the Space shown added up. */
fun AppState.everyCount(mailbox: Mailbox): Int = spaceAccounts.sumOf { count(mailbox, it.id) }

/** The every-account mailboxes Mailboxes lists: Important only while some account has it (Gmail's own). */
val AppState.everyAccountMailboxes: List<Mailbox>
    get() {
        val hasImportant = spaceAccounts.any { it.kind == AccountKind.GMAIL }
        return EveryAccountMailboxes.filter { it != Mailbox.Important || hasImportant }
    }

/**
 * Mailboxes lists every account's mailboxes (All inboxes selected), or the account shown's.
 * Kept across launches with the account and category (AppModelPlace).
 */
fun AppModel.setShowsEveryAccount(shows: Boolean) {
    val before = _state.value
    _state.update { it.copy(showsEveryAccount = shows) }
    keepPlace()
    // The phone's Inbox shows the same.
    if (before.inboxFollowsMailboxes && before.showsEveryAccount != shows && before.phase == Phase.SignedIn) showInbox()
}

/** Every account's [mailbox], from the device at once, then up to date. */
internal suspend fun AppModel.showEvery(mailbox: Mailbox) {
    loadCachedEvery(mailbox)
    if (mailbox == Mailbox.Snoozed || mailbox == Mailbox.Reminders) {
        for (account in _state.value.spaceAccounts) loadSnoozes(account.id)
    }
    refreshEvery(mailbox)
}

/**
 * Every account's newest threads of [mailbox], as far as the list was scrolled. An account
 * that cannot be reached is left out; all of them failing is the error. Network.
 */
internal suspend fun AppModel.refreshEvery(mailbox: Mailbox) {
    if (_state.value.listsMessages(mailbox)) {
        refreshEveryMessages(mailbox)
        if (mailbox.isInboxLike) loadWaiting()
        return
    }
    val key = ListingKey.every(mailbox)
    loadCachedEvery(mailbox)
    if (!beginRefreshing(key)) return
    // Started for the Space shown: another shown by the time it lands, it keeps nothing (rows,
    // unread, first syncs), nor touches that Space's list.
    val generation = spaceGeneration
    val answers = gatekeeperGeneration
    try {
        val perAccount = everyPerAccount[mailbox] ?: ALL_INBOXES_PAGE
        val page = engine(null) {
            if (mailbox == Mailbox.Inbox) it.allInboxes(perAccount) else it.everyMailbox(mailbox, perAccount)
        }
        if (generation != spaceGeneration) return
        // Every account's inbox listed, or not: their first syncs are over.
        if (mailbox == Mailbox.Inbox) firstSyncEndedEvery(page)
        if (page == null) return
        // A full page from some account means it may have more.
        val mayHaveMore = page.threads.groupBy { it.accountId.orEmpty() }.values.any { it.size >= perAccount.toInt() }
        // What the device keeps past the page (an account's older mail), and of an account that
        // did not answer all of it, stays listed: a list does not shorten as it comes up to date.
        val kept = engine(null) { if (mailbox == Mailbox.Inbox) it.cachedAllInboxes() else it.cachedEveryMailbox(mailbox) }
        if (generation != spaceGeneration) return
        val merged = everyUpToDate(page, kept ?: _state.value.listings[key]?.threads.orEmpty(), perAccount.toInt())
        // Every account's whole listing only when none failed.
        val rows = keepingOutLeft(merged, key, fresh = page.failedAccounts == 0u)
        _state.update { state ->
            val listing = (state.listings[key] ?: Listing()).copy(
                threads = rows,
                nextPage = if (mayHaveMore) perAccount.toString() else null,
                isFresh = true,
                isRefreshing = false,
            )
            // `labelId` is the account here: each account's count of the inbox.
            val unread = if (mailbox == Mailbox.Inbox) {
                page.unread.fold(state.unread) { all, count ->
                    all + (count.labelId to (all[count.labelId].orEmpty() + ("INBOX" to count.unread.toInt())))
                }
            } else {
                state.unread
            }
            state.copy(
                listings = state.listings + (key to listing),
                unread = unread,
                isOffline = if (page.failedAccounts == 0u) false else state.isOffline,
            )
        }
        forgetFoundMail(key)
        askAttachmentFlags(key)
        if (mailbox.isInboxLike) inboxRefreshed(key, answers)
    } finally {
        // A refresh of another Space's list is not this one's to end.
        if (generation == spaceGeneration) updateListingIfPresent(key) { it.copy(isRefreshing = false) }
    }
}

/**
 * Every account's newest rows, just fetched ([page], at most [perAccount] of each), over what
 * the device keeps ([kept]), newest first and each once: an account's older kept rows follow
 * its fresh ones where the two meet ([olderThan]), and an account that could not be reached
 * keeps its own.
 */
internal fun everyUpToDate(page: AllInboxesPage, kept: List<ThreadRow>, perAccount: Int): List<ThreadRow> {
    val fresh = page.threads.groupBy { it.accountId }
    // Each account that answered is counted there (`labelId` is its id).
    val answered = page.unread.map { it.labelId }.toSet() + fresh.keys
    val older = kept.groupBy { it.accountId }.flatMap { (account, rows) ->
        when {
            account !in answered -> if (page.failedAccounts > 0u) rows else emptyList()
            else -> fresh[account].orEmpty().let { olderThan(it, rows, whole = it.size < perAccount) }
        }
    }
    return (page.threads + older).distinctBy { it.accountId to it.id }.sortedByDescending { it.timestampMs }
}

/** The most of one account's threads the engine lists for every account at once. */
private const val EVERY_MOST = 480

/**
 * How many of each account's threads the next page asks for: a page more than the shortest
 * listed of those that may have more, so it brings rows not listed yet.
 */
internal fun nextPerAccount(listed: List<ThreadRow>, now: UInt): UInt {
    val full = listed.groupingBy { it.accountId }.eachCount().values.filter { it >= now.toInt() }.minOrNull() ?: now.toInt()
    val page = ALL_INBOXES_PAGE.toInt()
    return ((full + page - 1) / page * page + page).coerceAtMost(EVERY_MOST).toUInt()
}

/** The next page of every account's [mailbox]: a page more of each account. Network. */
internal suspend fun AppModel.loadMoreEvery(mailbox: Mailbox) {
    if (_state.value.listsMessages(mailbox)) return loadMoreEveryMessages(mailbox)
    val key = ListingKey.every(mailbox)
    val listing = _state.value.listings[key] ?: return
    if (listing.nextPage == null || !beginLoadingMore(key)) return
    try {
        val now = everyPerAccount[mailbox] ?: ALL_INBOXES_PAGE
        val next = nextPerAccount(listing.threads, now)
        if (next <= now) {
            // As far as the engine lists every account's together.
            updateListingIfPresent(key) { it.copy(nextPage = null) }
            return
        }
        everyPerAccount[mailbox] = next
        refreshEvery(mailbox)
    } finally {
        updateListingIfPresent(key) { it.copy(isLoadingMore = false) }
    }
}

/**
 * Every account's [mailbox] as kept on the device, when nothing lists it yet. All inboxes is
 * kept as it was when the device has listed every account's inbox, so an empty one is Inbox
 * zero before the network answers. Disk.
 */
private suspend fun AppModel.loadCachedEvery(mailbox: Mailbox) {
    val key = ListingKey.every(mailbox)
    if (_state.value.listings[key] != null || _state.value.listsMessages(mailbox)) return
    // Kept only while the Space it was read for is still shown.
    val generation = spaceGeneration
    // All inboxes is the engine's every inbox; its own call says so.
    val rows = engine(null) { if (mailbox == Mailbox.Inbox) it.cachedAllInboxes() else it.cachedEveryMailbox(mailbox) } ?: return
    if (generation != spaceGeneration || _state.value.listings[key] != null) return
    val shown = keepingOutLeft(rows, key, fresh = false)
    val accounts = _state.value.spaceAccounts
    val kept = mailbox == Mailbox.Inbox && accounts.isNotEmpty() && accounts.all { device.settings.loadedOnce(it.id) }
    var applied = false
    _state.update { state ->
        if (state.listings[key] != null) return@update state
        applied = true
        state.copy(listings = state.listings + (key to Listing(threads = shown, isKept = kept)))
    }
    if (applied) askAttachmentFlags(key)
}
