package com.riangle.nimbra.model

import com.riangle.nimbra.core.ThreadRow
import kotlinx.coroutines.launch

// The large screens' lists (iOS: App/Regular/ListChoice.swift, MailCommands' `mailIsInFront`):
// what the list column beside the sidebar shows, which thread the column beside it keeps
// as the list changes, and when the keyboard's mail shortcuts apply.

/**
 * What the list column shows beside the sidebar: the inbox of the account shown (its split
 * inbox category, [AppState.split]), or another mailbox's list.
 */
sealed interface ListChoice {
    data object Inbox : ListChoice
    data class Listing(val key: ListingKey) : ListChoice
    /** Who waits for an answer in Gatekeeper, of an account or (null) of every one of the Space. */
    data class Gatekeeper(val accountId: String?) : ListChoice
    /** Scheduled, of an account or of every one of the Space (null): messages, not threads. */
    data class Scheduled(val accountId: String?) : ListChoice
    /** The templates, every account's. */
    data object Templates : ListChoice
}

/** The threads a list column shows, in its order (the inbox as its filter lets through). */
fun AppState.threads(choice: ListChoice): List<ThreadRow> = when (choice) {
    ListChoice.Inbox -> inboxFilter.apply(inboxListing?.threads.orEmpty())
    is ListChoice.Listing -> listings[choice.key]?.threads.orEmpty()
    is ListChoice.Gatekeeper -> waiting(choice.accountId)
    is ListChoice.Scheduled, ListChoice.Templates -> emptyList()
}

/** The key of each thread a list column shows, in its order. */
fun AppState.threadKeys(choice: ListChoice): List<ThreadKey> {
    val listing = when (choice) {
        ListChoice.Inbox -> inboxKey
        is ListChoice.Listing -> choice.key
        is ListChoice.Gatekeeper, is ListChoice.Scheduled, ListChoice.Templates -> null
    }
    return threads(choice).map { ThreadKey(it.accountId ?: listing?.accountId.orEmpty(), it.id) }
}

/** Whether the list has nothing to show yet: no threads, and its first page still coming. */
fun AppState.isLoading(choice: ListChoice): Boolean = when (choice) {
    ListChoice.Inbox -> inboxListing?.threads.isNullOrEmpty() && inboxListing?.isListed != true
    is ListChoice.Listing -> listings[choice.key]?.threads.isNullOrEmpty() && listings[choice.key]?.isListed != true
    is ListChoice.Gatekeeper, is ListChoice.Scheduled, ListChoice.Templates -> false
}

/**
 * Whether the list is known to be empty: Inbox zero, for the account's inbox and for All
 * inboxes alike.
 */
fun AppState.isInboxZero(choice: ListChoice): Boolean = when (choice) {
    ListChoice.Inbox -> inboxListing?.threads.isNullOrEmpty() && inboxListing?.isListed == true
    is ListChoice.Listing -> choice.key == ListingKey.allInboxes &&
        listings[choice.key]?.threads.isNullOrEmpty() && listings[choice.key]?.isListed == true
    is ListChoice.Gatekeeper, is ListChoice.Scheduled, ListChoice.Templates -> false
}

/**
 * The thread a column beside the list shows once the list has changed from [before] to
 * [after]: the one it showed while it is still listed; when it has left (Done, snoozed,
 * trashed), the next one after it that is still listed, else the one before it, as the Mac
 * moves on; else the list's first (another list, or nothing shown yet). A thread opened before
 * the list had shown any (a notification's, as Gatekeeper gave way to the Inbox) stays.
 */
fun nextSelection(before: List<ThreadKey>, after: List<ThreadKey>, selected: ThreadKey?): ThreadKey? {
    if (selected != null && (before.isEmpty() || selected in after)) return selected
    val index = before.indexOf(selected)
    if (selected == null || index < 0) return after.firstOrNull()
    val listed = after.toSet()
    return before.drop(index + 1).firstOrNull { it in listed }
        ?: before.take(index).lastOrNull { it in listed }
        ?: after.firstOrNull()
}

/** The thread above and below [key] in [keys]; null at their ends, or where it is not listed. */
fun neighbours(keys: List<ThreadKey>, key: ThreadKey): Pair<ThreadKey?, ThreadKey?> {
    val index = keys.indexOf(key)
    if (index < 0) return null to null
    return keys.getOrNull(index - 1) to keys.getOrNull(index + 1)
}

/**
 * Nothing covers the mail (Compose, [isSearching], Settings, adding an account, 16 · Ask, an alert):
 * the keyboard's mail shortcuts apply. Under a sheet, its keys are its own. Search is a
 * screen of the layout's on Android, so the layout says whether it is up.
 */
fun AppState.mailIsInFront(isSearching: Boolean): Boolean =
    phase == Phase.SignedIn && composer == null && !isSearching && !showsSettings && addingAccount == null &&
        !notifications.isAsking && alert == null

/** Every unread thread a list column shows marked read (the list bar's More, Mark all as read). */
fun AppModel.markAllRead(choice: ListChoice) {
    val state = _state.value
    val unread = state.threadKeys(choice).filter { state.thread(it)?.unread == true }
    work.launch { for (key in unread) markRead(key) }
}

/** Every account's inbox and counts brought up to date (the keyboard's Check for new mail). Network. */
fun AppModel.checkMailNow() {
    work.launch { refreshAll() }
}
