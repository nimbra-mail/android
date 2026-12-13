package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxEntry
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadAction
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
    else -> mailbox.countedLabel?.let { (label, isUnread) ->
        (if (isUnread) unread[accountId]?.get(label) else totals[accountId]?.get(label))
    } ?: 0
}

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

/** Every account's counts and snoozes, for Mailboxes with All inboxes selected. */
fun AppModel.showEveryAccountsMailboxes() {
    work.launch {
        for (account in _state.value.accounts) loadMailboxesShown(account.id)
    }
}

internal suspend fun AppModel.loadMailboxesShown(accountId: String) {
    loadSnoozes(accountId)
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
    val labelIds = _state.value.mailboxes[accountId].orEmpty().mapNotNull { it.mailbox.countedLabel?.first }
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
        for (account in _state.value.accounts) loadMailboxesShown(account.id)
    } else {
        _state.value.accountId?.let { loadMailboxesShown(it) }
    }
}

/** Reports a thread as spam: out of the list at once. Network. */
suspend fun AppModel.reportSpam(key: ThreadKey) {
    act(key, ThreadAction.SPAM, removes = true)
}

internal suspend fun AppModel.refreshListing(key: ListingKey) {
    if (key.isEveryAccount) refreshEvery(key.mailbox) else refresh(key)
}

internal suspend fun AppModel.loadMoreListing(key: ListingKey) {
    if (key.isEveryAccount) loadMoreEvery(key.mailbox) else loadMore(key)
}

