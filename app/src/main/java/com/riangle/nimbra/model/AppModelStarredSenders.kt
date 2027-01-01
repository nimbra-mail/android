package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.EngineFunctions
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Starred senders (iOS: AppModel+StarredSenders.swift): Star and Stop starring with their
// Undo, and the Starred section, which Collapse starred emails cuts to the newest. New mail
// is starred by the engine, which also takes a blocked sender off the list and brings an unblocked one back.

/** The Starred section's newest conversations listed, with Collapse starred emails on. */
const val STARRED_SHOWN = 3

/** The engine's most senders on the list. */
const val STARRED_SENDERS_MOST = 500

/** The list, as the engine keeps it. Disk. */
suspend fun AppModel.loadStarredSenders() {
    val read = engine(null) { it.starredSenders() } ?: return
    _state.update { it.copy(starredSenders = read) }
}

val AppState.starredSendersOn: Boolean get() = preferences?.starredSendersOn == true

val AppState.collapseStarred: Boolean get() = preferences?.collapseStarred == true

fun AppState.isStarredSender(address: String): Boolean =
    starredSenders.any { it.address.equals(address, ignoreCase = true) }

/**
 * Who can be starred from a conversation: each sender on it who is not you, the latest first,
 * three at most. None where starring a sender is not offered, and never what the engine
 * would not list ([EngineFunctions.isEmailAddress]).
 */
fun AppState.starrableSenders(key: ThreadKey, functions: EngineFunctions, row: ThreadRow? = thread(key)): List<Person> {
    if (!starredSendersOn || row == null || waitingRow(key) != null) return emptyList()
    val people = listOfNotNull(row.senderAddress?.let { Person(row.sender, it) }) +
        row.senders + opened[key]?.messages.orEmpty().asReversed().map { it.from }
    return people.filter { functions.isEmailAddress(it.address) && !isOwnAddress(it.address) }
        .distinctBy { it.address.lowercase() }
        .take(3)
}

/** Stars the sender, or stops: [key] is the conversation starred with them. */
suspend fun AppModel.toggleStarSender(key: ThreadKey, address: String) {
    if (_state.value.isStarredSender(address)) removeStarredSender(address) else starSender(address, key)
}

/**
 * Adds the sender and stars the conversation; Undo takes back both, the star only where
 * there was none. A refused star leaves the sender listed.
 */
private suspend fun AppModel.starSender(typed: String, key: ThreadKey) {
    val address = typed.lowercase()
    if (_state.value.starredSenders.size >= STARRED_SENDERS_MOST) {
        show(Toast(Toast.What.StarredSendersFull, durationMs = Toast.TELLING_MS))
        return
    }
    val added = engine(null, report = true) { it.starSender(address) } ?: return
    loadStarredSenders()
    if (!added) return
    val wasStarred = _state.value.thread(key)?.starred == true
    // The address, not the display name, which the sender chooses.
    show(Toast(Toast.What.SenderStarred(RelatedMail.shown(typed)), durationMs = 6_000)) {
        if (engine(null, report = true) { listOfNotNull(it.unstarSender(address)) } != null) {
            loadStarredSenders()
            // Not listed anywhere now, it is unstarred all the same.
            if (!wasStarred && _state.value.thread(key)?.starred != false) {
                act(key, ThreadAction.UNSTAR) { it.copy(starred = false) }
            }
        }
    }
    if (!wasStarred) act(key, ThreadAction.STAR) { it.copy(starred = true) }
}

/** Takes a sender off the list; every star stays. Undo puts them back where they were. */
suspend fun AppModel.removeStarredSender(address: String) {
    // In a list: the engine answers null for a sender already gone.
    val gone = engine(null, report = true) { listOfNotNull(it.unstarSender(address)) }
    loadStarredSenders()
    val entry = gone?.firstOrNull() ?: return
    show(Toast(Toast.What.SenderUnstarred(RelatedMail.shown(address)), durationMs = 6_000)) {
        engine(null, report = true) { it.restoreStarredSender(entry) }
        loadStarredSenders()
    }
}

/** [toggleStarSender], for a screen. */
fun AppModel.toggleStarSenderOf(key: ThreadKey, address: String) {
    work.launch { toggleStarSender(key, address) }
}

/** [removeStarredSender], for a screen (Settings). */
fun AppModel.removeStarredSenderOf(address: String) {
    work.launch { removeStarredSender(address) }
}

// The Starred section

/** The thread open beside the list (tablet, foldable): the Starred section keeps it listed. */
fun AppModel.showsOpenThread(key: ThreadKey?) {
    if (_state.value.openInList != key) _state.update { it.copy(openInList = key) }
}

/**
 * The Inbox as it lists ([ThreadGroup.inbox]): with Starred senders on, the Starred section
 * has its own ground; with Collapse starred emails on, it has the newest only, and the open
 * and [picked] conversations.
 */
fun AppState.inboxLayout(
    threads: List<ThreadRow>,
    picked: Set<ThreadKey> = selection?.takeIf { it.sectioned }?.ids.orEmpty(),
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): InboxLayout {
    val layout = ThreadGroup.inbox(threads, starredFirst = inboxType == InboxType.StarredFirst, now = now, zone = zone)
    val starred = layout.starred
    if (starred == null) return layout
    val marked = layout.copy(isStarredMarked = starredSendersOn)
    if (!collapseStarred) return marked
    val listed = starred.filterIndexed { index, row ->
        val key = ThreadKey(row.accountId ?: inboxKey?.accountId.orEmpty(), row.id)
        index < STARRED_SHOWN || key == openInList || key in picked
    }
    return marked.copy(starred = listed, hasMoreStarred = starred.size > STARRED_SHOWN)
}

/** [threads] of [key]'s Inbox without those the Starred section leaves to Show all. */
fun AppState.listedInInbox(threads: List<ThreadRow>): List<ThreadRow> {
    val layout = inboxLayout(threads)
    if (!layout.hasMoreStarred) return threads
    val shown = layout.starred.orEmpty().mapTo(HashSet()) { it.accountId to it.id }
    return threads.filter { !it.starred || (it.accountId to it.id) in shown }
}

/** Show all under the Starred section: the Starred mailbox of the inbox shown, under its filter. */
fun AppModel.showAllStarred() {
    val inbox = _state.value.inboxKey ?: return
    val key = if (inbox.isEveryAccount) ListingKey.every(Mailbox.Starred) else ListingKey(inbox.accountId, Mailbox.Starred)
    _state.update { it.copy(requestedList = key, unreadStarred = key.takeIf { _ -> it.inboxFilter == InboxFilter.Unread }) }
}

/** A layout showed the list asked for. */
fun AppModel.showedRequestedList() {
    if (_state.value.requestedList != null) _state.update { it.copy(requestedList = null) }
}

/** The filter a mailbox's list has: the Unread one only in the Starred list Show all opened under it. */
fun AppState.listFilter(key: ListingKey): InboxFilter = if (key == unreadStarred) inboxFilter else InboxFilter.All

/** Show all over that Starred list: every starred one again. */
fun AppModel.showAllInStarred() {
    _state.update { it.copy(unreadStarred = null) }
}

/** The mailbox a layout lists now, a thread over it or not; null for its first page. Left, the Starred list is unfiltered. */
fun AppModel.showsMailboxList(key: ListingKey?) {
    if (_state.value.unreadStarred.let { it != null && it != key }) showAllInStarred()
}
