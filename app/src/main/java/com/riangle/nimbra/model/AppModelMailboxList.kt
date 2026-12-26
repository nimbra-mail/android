package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxEntry
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.SharedRole
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// 06 · Mailboxes and the mailbox lists (11) (iOS: AppModel+MailboxList.swift): the account's
// mailboxes by section with their counts, the snoozed and reminder times, and any mailbox's
// listing.

/** The account's mailboxes in one section, in the engine's order. */
fun AppState.mailboxes(accountId: String?, section: MailboxSection): List<MailboxEntry> =
    accountId?.let { id -> mailboxes[id].orEmpty().filter { it.section == section } }.orEmpty()

/**
 * What a mailbox's row counts, as the Mac's sidebar does: unread in the inbox, its
 * categories, Important, Spam and labels; all of Drafts; the snoozed threads and reminders.
 * Zero shows nothing.
 */
fun AppState.count(mailbox: Mailbox, accountId: String): Int = when (mailbox) {
    Mailbox.Snoozed -> snoozes[accountId]?.count { !it.onlyIfNoReply } ?: 0
    Mailbox.Reminders -> snoozes[accountId]?.count { it.onlyIfNoReply } ?: 0
    else -> mailbox.countedLabels?.let { (labels, isUnread) ->
        val counts = (if (isUnread) unread else totals)[accountId].orEmpty()
        labels.sumOf { counts[it] ?: 0 }
    } ?: 0
}

/** The shared mailboxes' folders whose counts are asked for: every one. */
internal fun AppState.sharedCounted(accountId: String): List<String> = sharedFolders[accountId].orEmpty().map { it.id }

/** A shared mailbox's folder's count: its unread, or every thread of its Drafts, as the account's own. */
fun AppState.count(folder: SharedFolder, accountId: String): Int =
    (if (folder.role == SharedRole.DRAFTS) totals else unread)[accountId]?.get(folder.id) ?: 0

/** When a snoozed thread or reminder comes back, in milliseconds. */
fun AppState.wakeTime(key: ThreadKey): Long? =
    snoozes[key.accountId]?.firstOrNull { it.threadId == key.threadId }?.untilMs

/**
 * What Mailboxes shows of an account: its snoozes and mailboxes as kept, then the labels and
 * counts from the server. Disk, then network.
 */
fun AppModel.showMailboxes(accountId: String) {
    work.launch { loadMailboxesShown(accountId) }
}

/** Every account's counts and snoozes (the Space shown's), for Mailboxes with All inboxes selected. */
fun AppModel.showEveryAccountsMailboxes() {
    work.launch {
        for (account in _state.value.spaceAccounts) loadMailboxesShown(account.id)
    }
}

internal suspend fun AppModel.loadMailboxesShown(accountId: String) {
    loadSnoozes(accountId)
    loadScheduled(accountId)
    loadMailboxes(accountId)
    refreshLabels(accountId)
    refreshCounts(accountId)
}

/** The account's snoozes and reminders, as the engine keeps them. Disk. */
internal suspend fun AppModel.loadSnoozes(accountId: String) {
    val list = engine(accountId) { it.snoozed(accountId) } ?: return
    _state.update { it.copy(snoozes = it.snoozes + (accountId to list)) }
}

/**
 * The counts Mailboxes shows, from the server (what was kept when it cannot be reached).
 * Network.
 */
internal suspend fun AppModel.refreshCounts(accountId: String) {
    val labelIds = _state.value.mailboxes[accountId].orEmpty().flatMap { it.mailbox.countedLabels?.first.orEmpty() } +
        _state.value.sharedCounted(accountId)
    val counts = engine(accountId) { engine ->
        try {
            engine.counts(accountId, labelIds)
        } catch (error: NimbraException) {
            engine.cachedCounts(accountId)
        }
    } ?: return
    _state.update { it.withCounts(accountId, counts) }
}

/** A mailbox's list (every account's for an every-account key): from the device, then up to date. */
fun AppModel.showListing(key: ListingKey) {
    listShown(key)
    // Sent opened: the copies an IMAP account kept go in it now.
    fileSentCopiesShown(key)
    work.launch {
        if (key.isEveryAccount) {
            showEvery(key.mailbox)
        } else {
            if (key.mailbox == Mailbox.Snoozed || key.mailbox == Mailbox.Reminders) loadSnoozes(key.accountId)
            show(key)
        }
    }
}

/** A mailbox's list up to date (pull to refresh). Network. */
fun AppModel.refreshMailbox(key: ListingKey) {
    work.launch { refreshListing(key) }
}

/** A mailbox's next page, as its list reaches the end. Network. */
fun AppModel.loadMoreMailbox(key: ListingKey) {
    work.launch { loadMoreListing(key) }
}

/**
 * Mailboxes brought up to date (pull to refresh): every account's counts and snoozes
 * ([everyAccount]), else the account shown's. Disk, then network.
 */
suspend fun AppModel.refreshMailboxesShown(everyAccount: Boolean) {
    if (everyAccount) {
        for (account in _state.value.spaceAccounts) loadMailboxesShown(account.id)
    } else {
        _state.value.accountId?.let { loadMailboxesShown(it) }
    }
}

internal suspend fun AppModel.refreshListing(key: ListingKey) {
    if (key.isEveryAccount) refreshEvery(key.mailbox) else refresh(key)
}

internal suspend fun AppModel.loadMoreListing(key: ListingKey) {
    if (key.isEveryAccount) loadMoreEvery(key.mailbox) else loadMore(key)
}

