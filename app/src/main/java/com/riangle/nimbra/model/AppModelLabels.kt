package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ThreadRow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Labels (IMAP: folders) (iOS: AppModel+Labels.swift): an account's list, made, renamed and
// deleted, put on a thread and taken off (15 · Labels), and Move to. Each change shows at
// once and is put back when the engine refuses it, as the Mac's `labels.rs` does. A row
// carries its labels by id; the account's list names them.

/** The account's labels, in the engine's order (Gmail's sorted by name). */
fun AppState.labels(accountId: String?): List<MailLabel> {
    if (accountId == null) return emptyList()
    return mailboxes[accountId].orEmpty()
        .filter { it.section == MailboxSection.LABELS && it.mailbox is Mailbox.Label }
        .mapIndexed { index, entry ->
            val id = (entry.mailbox as Mailbox.Label).id
            MailLabel(id, entry.name ?: id, index, entry.color)
        }
}

/** The labels a thread has, by id. */
fun AppState.labelIds(key: ThreadKey): Set<String> {
    val on = row(key)?.labels.orEmpty().toSet()
    return labelsFor(key).map { it.id }.filter { it in on }.toSet()
}

/** The account's labels fetched again, then its list of mailboxes. Network. */
suspend fun AppModel.refreshLabels(accountId: String) {
    val passwordEmail = _state.value.account(accountId)?.takeIf { it.kind == AccountKind.IMAP }?.email
    val (labels, boxes, onGmail) = engine(accountId) { engine ->
        val labels = engine.labels(accountId)
        val onGmail = passwordEmail != null && try {
            LabelDeletion.isGmail(passwordEmail, engine.roleFolders(accountId))
        } catch (_: Exception) {
            // Not known: deleting a folder warns.
            false
        }
        Triple(labels, engine.mailboxes(accountId), onGmail)
    } ?: return
    reached(accountId)
    val shared = SharedFolder.of(labels)
    val keeping = LabelDeletion.keepingMail(labels, onGmail)
    _state.update {
        it.copy(
            mailboxes = it.mailboxes + (accountId to boxes),
            sharedFolders = it.sharedFolders + (accountId to shared),
            labelsKeepingMail = it.labelsKeepingMail + (accountId to keeping),
        )
    }
}

/**
 * What deleting [label] does to the mail in it. A folder not known to keep its mail is said to
 * take it along: the server deletes both.
 */
fun AppState.deletion(label: MailLabel, accountId: String): LabelDeletion = when (account(accountId)?.kind) {
    AccountKind.GMAIL -> LabelDeletion.GmailLabel
    AccountKind.JMAP -> LabelDeletion.ServerLabel
    else -> labelsKeepingMail[accountId]?.get(label.id) ?: LabelDeletion.FolderWithMail
}

/**
 * A new label, unless one is called that already (in any case): then that one. A blank name
 * makes none. Network.
 */
suspend fun AppModel.createLabel(name: String, accountId: String): MailLabel? {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return null
    _state.value.labels(accountId).firstOrNull { it.name.equals(trimmed, ignoreCase = true) }?.let { return it }
    val made = engine(accountId, report = true) { it.createLabel(accountId, trimmed) } ?: return null
    reached(accountId)
    loadMailboxes(accountId)
    show(Toast(Toast.What.LabelCreated(made.name)))
    return _state.value.labels(accountId).firstOrNull { it.id == made.id } ?: MailLabel(made.id, made.name, 0, made.color)
}

/**
 * Renames a label by its path, here and on the server: "Parent/Name" moves it inside Parent,
 * a name without "/" to the top. The labels inside it move along, on every kind of account
 * (the engine renames them, and lists the labels again). Whether it was renamed. Network.
 */
suspend fun AppModel.renameLabel(label: MailLabel, name: String, accountId: String): Boolean {
    val trimmed = name.trim()
    if (trimmed.isEmpty() || trimmed == label.name) return false
    val before = _state.value.labels(accountId)
    engine(accountId, report = true) { it.renameLabel(accountId, label.id, trimmed) } ?: return false
    reached(accountId)
    loadMailboxes(accountId)
    // A server's folder may change its id with its name: each row's moves to the new one.
    val ids = _state.value.labels(accountId).associate { it.name to it.id }
    val moved = before.mapNotNull { old ->
        LabelTree.renamed(old.name, label.name, trimmed)?.let { new -> ids[new]?.let { old.id to it } }
    }.toMap()
    changeRows(accountId) { row -> row.copy(labels = row.labels.map { moved[it] ?: it }) }
    return true
}

/**
 * Deletes a label, and on some servers the mail in it ([LabelDeletion]). One already gone counts
 * as deleted. Network.
 */
suspend fun AppModel.deleteLabel(label: MailLabel, accountId: String) {
    val deletion = _state.value.deletion(label, accountId)
    engine(accountId, report = true) { engine ->
        try {
            engine.deleteLabel(accountId, label.id)
        } catch (_: NimbraException.NotFound) {
            // Already gone: what was asked is done.
        }
    } ?: return
    reached(accountId)
    loadMailboxes(accountId)
    _state.update { it.copy(listings = it.listings - ListingKey(accountId, Mailbox.Label(label.id))) }
    changeRows(accountId) { row -> row.copy(labels = row.labels - label.id) }
    show(Toast(Toast.What.LabelDeleted(deletion)))
}

/** Puts a label on a thread, or takes it off. Network. */
suspend fun AppModel.toggleLabel(label: MailLabel, key: ThreadKey) {
    val has = label.id in _state.value.labelIds(key)
    val before = _state.value
    changeRow(key) { row -> row.copy(labels = if (has) row.labels - label.id else row.labels + label.id) }
    val list = ListingKey(key.accountId, Mailbox.Label(label.id))
    if (has) {
        updateListing(list) { listing ->
            listing.copy(threads = listing.threads.filter { it.id != key.threadId })
        }
        noteLeft(key, leaveFound(setOf(key)) { it == list }[key].orEmpty())
    } else {
        left.removeAll { it.listing == list && it.thread == key }
    }
    val add = if (has) emptyList() else listOf(label.id)
    val remove = if (has) listOf(label.id) else emptyList()
    if (engine(key.accountId, report = true) { it.relabel(key.accountId, key.threadId, add, remove) } == null) {
        putBack(before, key)
        if (has) left.removeAll { it.listing == list && it.thread == key }
    } else {
        reached(key.accountId)
    }
}

/**
 * Move to a label: the label added and, from an inbox (the account's, a Split Inbox category,
 * All inboxes) or Gatekeeper, out of it. Network.
 */
suspend fun AppModel.move(key: ThreadKey, label: MailLabel) {
    val from = _state.value.source(key)
    val before = _state.value
    changeRow(key) { row -> if (label.id in row.labels) row else row.copy(labels = row.labels + label.id) }
    if (from.isInboxLike) removeFromInboxes(key)
    val moved = engine(key.accountId, report = true) { it.moveToLabel(key.accountId, key.threadId, label.id, from) } != null
    if (!moved) {
        putBack(before, key)
        forgetLeft(key)
    }
    // It waited in Gatekeeper: gone from there once moved, else it still waits, as it was.
    if (before.waitingRow(key) != null) loadWaiting()
    if (!moved) return
    reached(key.accountId)
    // Moved out of the inbox: its notification goes too.
    if (from.isInboxLike) withdrawNotifications(setOf(key))
    show(Toast(Toast.What.MovedToLabel(label.name)))
}

/** [toggleLabel], for a screen: puts a label on a thread, or takes it off. */
fun AppModel.toggleLabelOn(label: MailLabel, key: ThreadKey) {
    work.launch { toggleLabel(label, key) }
}

/** [move], for a screen: Move to a label. */
fun AppModel.moveToLabel(key: ThreadKey, label: MailLabel) {
    work.launch { move(key, label) }
}

/** [deleteLabel], for a screen, once confirmed. */
fun AppModel.deleteLabelConfirmed(label: MailLabel, accountId: String) {
    work.launch { deleteLabel(label, accountId) }
}

/**
 * The mailbox a thread is shown from, as the engine wants it for a move: an inbox when one
 * shows it or it waits in Gatekeeper, else the first list of its account that does, else
 * All Mail.
 */
fun AppState.source(key: ThreadKey): Mailbox {
    // On the server, what waits is in the inbox: only the lists leave it out.
    if (waitingRow(key) != null) return Mailbox.Inbox
    val holding = listingsOf(key)
    // A shared mailbox's Inbox is an inbox to the engine, which acts within that mailbox.
    if (holding.any { actsAs(it).isInboxLike }) return Mailbox.Inbox
    return holding.firstOrNull { it.accountId == key.accountId }?.let(::actsAs) ?: Mailbox.AllMail
}

/** Takes a thread out of the account's inboxes, All inboxes, their groups and Gatekeeper (a move). */
internal fun AppModel.removeFromInboxes(key: ThreadKey) {
    // Kept out of what the group's search brings back until the server agrees (AppModelLeft).
    noteLeft(key, _state.value.listingsOf(key).filter { _state.value.actsAs(it).isInboxLike })
    leaveFound(setOf(key)) { _state.value.actsAs(it).isInboxLike }
    _state.update { state ->
        state.copy(
            listings = state.listings.mapValues { (listing, value) ->
                if ((listing.accountId == key.accountId || listing.isEveryAccount) && state.actsAs(listing).isInboxLike) {
                    value.copy(threads = value.threads.filterNot { it.isThread(key, listing) })
                } else {
                    value
                }
            },
            waitingMail = state.waitingMail.filterNot { it.waitingKey == key },
        )
    }
}

/** Takes a thread out of every listing, Search's results and the open thread (blocked, its mail elsewhere now). */
internal fun AppModel.removeEverywhere(key: ThreadKey) = remove(key)

/** Changes a thread's row wherever it is listed, among Search's results, and in the open thread. */
internal fun AppModel.changeRow(key: ThreadKey, change: (ThreadRow) -> ThreadRow) = _state.update { state ->
    state.copy(
        listings = state.listings.mapValues { (listing, value) ->
            if (value.threads.none { it.isThread(key, listing) }) value
            else value.copy(threads = value.threads.map { if (it.isThread(key, listing)) change(it) else it })
        },
        search = state.search.copy(results = state.search.results.map { if (it.isThread(key, null)) change(it) else it }),
        waitingMail = if (state.waitingRow(key) == null) state.waitingMail else state.waitingMail.map { if (it.waitingKey == key) change(it) else it },
        opened = state.opened[key]?.let { state.opened + (key to it.copy(row = change(it.row))) } ?: state.opened,
        groupSearches = state.groupSearches.mapValues { (ref, found) ->
            if (found.found.none { it.isThread(key, ref.key) }) found
            else found.copy(found = found.found.map { if (it.isThread(key, ref.key)) change(it) else it })
        },
    )
}

/** Changes every row of an account, wherever it is listed, and among Search's results. */
internal fun AppModel.changeRows(accountId: String, change: (ThreadRow) -> ThreadRow) = _state.update { state ->
    state.copy(
        listings = state.listings.mapValues { (listing, value) ->
            value.copy(threads = value.threads.map { if ((it.accountId ?: listing.accountId) == accountId) change(it) else it })
        },
        search = state.search.copy(results = state.search.results.map { if (it.accountId == accountId) change(it) else it }),
        groupSearches = state.groupSearches.mapValues { (ref, found) ->
            found.copy(found = found.found.map { if ((it.accountId ?: ref.key.accountId) == accountId) change(it) else it })
        },
    )
}

/** The listings, Search's results and the open threads as they were before a change to [key] the engine refused. */
internal fun AppModel.putBack(before: AppState, key: ThreadKey) = _state.update {
    it.givingBack(key, before.foundCopies(key)).copy(
        listings = before.listings,
        opened = before.opened,
        search = it.search.copy(results = before.search.results),
    )
}

/**
 * Saves the label sheet (New label, Edit label) with the label's whole name [path]
 * ("Parent/Name") and its [color] (`#rrggbb`, null for none): a new label made, given its
 * colour, and put on its thread when it has one; or the label's colour kept first (a renamed
 * folder keeps it), then the label renamed, [onRenamed] then told the account's label names
 * before it (for the folds). Network.
 */
fun AppModel.saveLabel(edit: LabelEdit, path: String, color: String?, onRenamed: (names: List<String>) -> Unit = {}) {
    work.launch {
        when (edit) {
            is LabelEdit.New -> {
                val label = createLabel(path, edit.accountId) ?: return@launch
                if (color != null) setLabelColor(label, color, edit.accountId)
                val thread = edit.thread ?: return@launch
                if (label.id !in _state.value.labelIds(thread)) toggleLabel(label, thread)
            }
            is LabelEdit.Rename -> {
                // The colour first: a renamed folder keeps it.
                val current = _state.value.labels(edit.accountId).firstOrNull { it.id == edit.label.id } ?: edit.label
                if (current.color != color) setLabelColor(current, color, edit.accountId)
                if (path == edit.label.name) return@launch
                val names = _state.value.labels(edit.accountId).map { it.name }
                if (renameLabel(edit.label, path, edit.accountId)) onRenamed(names)
            }
            is LabelEdit.Delete -> Unit
        }
    }
}
