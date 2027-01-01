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
    is ListChoice.Listing -> listFilter(choice.key).apply(listings[choice.key]?.threads.orEmpty())
    is ListChoice.Gatekeeper -> waiting(choice.accountId)
    is ListChoice.Scheduled, ListChoice.Templates -> emptyList()
}

/** The mailbox a list column lists; null for one that lists none. */
fun AppState.listingKey(choice: ListChoice): ListingKey? = when (choice) {
    ListChoice.Inbox -> inboxKey
    is ListChoice.Listing -> choice.key
    is ListChoice.Gatekeeper, is ListChoice.Scheduled, ListChoice.Templates -> null
}

/**
 * The key of each thread a list column shows, in its order, as the column beside it goes
 * through them from [beside]: an open group's when it is one of them, else those with a row of
 * their own, [beside] standing where its group does. With Starred senders or Collapse
 * starred emails on, the Inbox's starred come first, as it draws them.
 */
fun AppState.threadKeys(choice: ListChoice, beside: ThreadKey? = null): List<ThreadKey> {
    val listing = listingKey(choice)
    fun key(row: ThreadRow) = ThreadKey(row.accountId ?: listing?.accountId.orEmpty(), row.id)
    // The Inbox leaves some starred mail to Show all.
    val rows = threads(choice).let { if (choice == ListChoice.Inbox) listedInInbox(it) else it }
    val starredOnTop = choice == ListChoice.Inbox && (starredSendersOn || collapseStarred) && inboxType == InboxType.StarredFirst
    fun <T> asDrawn(list: List<T>, row: (T) -> ThreadRow) = if (starredOnTop) list.sortedBy { !row(it).starred } else list
    if (listing == null || !groupsBySender) return asDrawn(rows) { it }.map(::key)
    openGroup?.takeIf { it.key == listing }?.let { open ->
        val members = members(open.sender, listing, openGroupRows).map(::key)
        // From the one left, on in the list.
        if (beside == null || (members.size > 1 && beside in members)) return members
    }
    return asDrawn(entries(listing, rows)) { it.thread }.mapNotNull { entry ->
        when (entry) {
            is ListEntry.Conversation -> key(entry.thread)
            is ListEntry.Group -> beside?.takeIf { it in entry.threads.map(::key) }
        }
    }
}

/** Whether the list, or a group in it, shows the thread. */
private fun AppState.isShown(key: ThreadKey, choice: ListChoice): Boolean {
    val listing = listingKey(choice)
    return threads(choice).any { it.isThread(key, listing) } || foundCopies(key).keys.any { it.key == listing }
}

/** Whether only a group's search has the thread, not the list. */
fun AppState.isOlder(key: ThreadKey, choice: ListChoice): Boolean =
    isShown(key, choice) && threads(choice).none { it.isThread(key, listingKey(choice)) }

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

/** Whether [key] was taken out of the list here (Done, snoozed, moved). */
internal fun AppModel.hasLeft(key: ThreadKey, choice: ListChoice): Boolean {
    val listing = _state.value.listingKey(choice)
    return left.any { it.thread == key && it.listing == listing }
}

/**
 * [nextSelection] for [choice], where a thread stays while a group shows it. One that was
 * [older] than the list (`isOlder`) stays until it is taken out here: a mail check forgets what
 * a closed group found.
 */
fun AppModel.selectionBeside(choice: ListChoice, before: List<ThreadKey>, selected: ThreadKey?, older: Boolean): ThreadKey? {
    val state = _state.value
    val left = selected != null && older && hasLeft(selected, choice)
    if (selected != null && !left && (older || state.isShown(selected, choice))) return selected
    // A starred one gone from the Starred section: the one Show all held moves into its place.
    if (choice == ListChoice.Inbox && (state.starredSendersOn || state.collapseStarred) && selected != null) {
        // Among the starred only: unstarred mail may be dated between them.
        fun starred(keys: List<ThreadKey>) = keys.filter { state.thread(it)?.starred == true }
        val above = starred(before.take(before.indexOf(selected).coerceAtLeast(0)))
        val now = starred(state.threadKeys(choice))
        val moved = now.getOrNull(above.size)?.takeIf { it !in before }
        if (moved != null && now.take(above.size) == above) return moved
    }
    // Of those around it, a group's too, the ones still shown.
    val around = if (selected in before) before.filter { state.isShown(it, choice) } else emptyList()
    val after = around.ifEmpty { state.threadKeys(choice) }
    // Nothing else was listed.
    if (left && before.isEmpty()) return after.firstOrNull()
    return nextSelection(before, after, selected)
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
    // The list's threads, those a group's row stands for too.
    val account = if (choice == ListChoice.Inbox) state.inboxKey?.accountId else (choice as? ListChoice.Listing)?.key?.accountId
    val unread = state.threads(choice).filter { it.unread }.map { ThreadKey(it.accountId ?: account.orEmpty(), it.id) }
    work.launch { for (key in unread) markRead(key) }
}

/** Every account's inbox and counts brought up to date (the keyboard's Check for new mail). Network. */
fun AppModel.checkMailNow() {
    work.launch { refreshAll() }
}
