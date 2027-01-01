package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Blocking senders (iOS: AppModel+Blocking.swift), as the Mac does (`labels.rs`, the engine's
// `blocking.rs`): the address on the account's list, their threads in the Blocked label,
// their mail never notifying. The toast's Undo puts it all back.

/** The label blocked senders' mail goes to (made by the engine when there is none). */
const val BLOCKED_LABEL = "Blocked"

/** The account's blocked addresses. Disk. */
suspend fun AppModel.loadBlocked(accountId: String) {
    val list = engine(accountId) { it.blockedSenders(accountId) } ?: return
    _state.update { it.copy(blockedSenders = it.blockedSenders + (accountId to list.sortedWith(String.CASE_INSENSITIVE_ORDER))) }
}

/** Every account's blocked addresses. Disk. */
suspend fun AppModel.loadAllBlocked() {
    for (account in _state.value.accounts) loadBlocked(account.id)
}

/** [loadAllBlocked], for a screen (12 · Blocked senders opening). */
fun AppModel.showBlocked() {
    work.launch { loadAllBlocked() }
}

/**
 * Whether the thread is in the Blocked label (its sender blocked): the thread's More menu
 * then offers Unblock sender.
 */
fun AppState.isBlocked(key: ThreadKey): Boolean {
    val names = labelNames(key.accountId)
    return row(key)?.labels.orEmpty().mapNotNull { names[it] }.any { it == BLOCKED_LABEL || it.endsWith("/$BLOCKED_LABEL") }
}

/**
 * Who wrote the thread, to block: the sender its row names, else the latest message from
 * someone other than the account, its messages read first when they are not yet. Disk or
 * network.
 */
suspend fun AppModel.sender(key: ThreadKey): Person? {
    val account = _state.value.account(key.accountId)
    val own = account?.addresses.orEmpty().map { it.lowercase() }.toSet()
    _state.value.row(key)?.let { row ->
        val address = row.senderAddress.orEmpty()
        if (address.isNotEmpty() && address.lowercase() !in own) return Person(row.sender, address)
    }
    val messages = _state.value.opened[key]?.messages?.takeIf { it.isNotEmpty() }
        ?: engine(key.accountId) { it.threadOf(key) }?.messages.orEmpty()
    return messages.lastOrNull { it.from.address.isNotEmpty() && it.from.address.lowercase() !in own }?.from
}

/**
 * Blocks the thread's sender: it leaves every listing at once for the Blocked label, and a
 * toast says so with Undo. Network.
 */
suspend fun AppModel.blockSender(key: ThreadKey) {
    val person = sender(key)
    if (person == null) {
        _state.update { it.copy(alert = MailError.Worded(R.string.no_address_to_block)) }
        return
    }
    val from = _state.value.source(key)
    val before = _state.value
    removeEverywhere(key)
    if (engine(key.accountId, report = true) { it.blockSender(key.accountId, person.address, key.threadId, from) } == null) {
        putBack(before, key)
        forgetLeft(key)
        // Its row in Gatekeeper too.
        loadWaiting()
        loadStarredSenders()
        return
    }
    reached(key.accountId)
    loadBlocked(key.accountId)
    loadStarredSenders()
    withdrawNotifications(setOf(key))
    relistMessagesAfter(key)
    val name = person.name.ifEmpty { person.address }
    // Six seconds, as the Mac's Undo pill.
    show(Toast(Toast.What.Blocked(name), durationMs = 6_000)) { undoBlock(person.address, key) }
}

/** Undo on the Blocked toast: the sender off the list, and the thread out of Blocked and back in the inbox. Network. */
suspend fun AppModel.undoBlock(address: String, key: ThreadKey) {
    unblock(address, key.accountId, key.threadId)
}

/** Unblocks the thread's sender: off the list, and the thread out of Blocked and back in the inbox. Network. */
suspend fun AppModel.unblockSender(key: ThreadKey) {
    val person = sender(key) ?: return
    unblock(person.address, key.accountId, key.threadId)
    show(Toast(Toast.What.Unblocked(person.name.ifEmpty { person.address })))
}

/**
 * Takes an address off the account's list (Blocked senders), and the thread, when there is
 * one, back to the inbox. Network with a thread, else disk.
 */
suspend fun AppModel.unblock(address: String, accountId: String, threadId: String? = null) {
    val before = _state.value.blockedSenders[accountId]
    _state.update { state ->
        val list = state.blockedSenders[accountId] ?: return@update state
        state.copy(blockedSenders = state.blockedSenders + (accountId to list.filterNot { it.equals(address, ignoreCase = true) }))
    }
    if (engine(accountId, report = true) { it.unblockSender(accountId, address, threadId) } == null) {
        _state.update { state ->
            state.copy(blockedSenders = if (before == null) state.blockedSenders - accountId else state.blockedSenders + (accountId to before))
        }
        return
    }
    loadStarredSenders()
    if (threadId != null) {
        reached(accountId)
        // Back in the inbox: no longer kept out of it.
        forgetLeft(ThreadKey(accountId, threadId))
        loadInbox()
    }
}

/** [blockSender], for a screen (the thread's More menu). */
fun AppModel.blockSenderOf(key: ThreadKey) {
    work.launch { blockSender(key) }
}

/** [unblockSender], for a screen (the thread's More menu). */
fun AppModel.unblockSenderOf(key: ThreadKey) {
    work.launch { unblockSender(key) }
}

/** [unblock], for a screen (12 · Blocked senders, once confirmed). */
fun AppModel.unblockAddress(address: String, accountId: String) {
    work.launch { unblock(address, accountId) }
}
