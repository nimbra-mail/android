package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.Mailbox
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
    _state.update { it.copy(showsEveryAccount = shows) }
    keepPlace()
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
    val key = ListingKey.every(mailbox)
    loadCachedEvery(mailbox)
    if (!beginRefreshing(key)) return
    // Started for the Space shown: another shown by the time it lands, it keeps nothing (rows,
    // unread, first syncs), nor touches that Space's list.
    val generation = spaceGeneration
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
        // Every account's whole listing only when none failed.
        val rows = keepingOutLeft(page.threads, key, fresh = page.failedAccounts == 0u)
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
        askAttachmentFlags(key)
    } finally {
        // A refresh of another Space's list is not this one's to end.
        if (generation == spaceGeneration) updateListingIfPresent(key) { it.copy(isRefreshing = false) }
    }
}

/** The next page of every account's [mailbox]: a page more of each account. Network. */
internal suspend fun AppModel.loadMoreEvery(mailbox: Mailbox) {
    val key = ListingKey.every(mailbox)
    val listing = _state.value.listings[key] ?: return
    if (listing.nextPage == null || !beginLoadingMore(key)) return
    try {
        everyPerAccount[mailbox] = (everyPerAccount[mailbox] ?: ALL_INBOXES_PAGE) + ALL_INBOXES_PAGE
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
    if (_state.value.listings[key] != null) return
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
