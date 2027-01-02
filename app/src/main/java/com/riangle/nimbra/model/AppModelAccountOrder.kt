package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// The accounts' order (06 · Mailboxes · Edit accounts) (iOS: AppModel+AccountOrder.swift):
// the order is every list of accounts' (Mailboxes, All inboxes, From), as on the Mac.

/**
 * Moves the account at [from] to the place [to] (both places in the list, [to] after the
 * move). Shown at once, kept by the engine, and put back as the engine has it when it
 * refuses (the alert says why).
 */
fun AppModel.moveAccount(from: Int, to: Int) {
    val accounts = _state.value.allAccounts
    if (from !in accounts.indices || to !in accounts.indices || from == to) return
    val id = accounts[from].id
    val moved = accounts.toMutableList().apply { add(to, removeAt(from)) }
    _state.update { it.copy(allAccounts = moved) }
    work.launch {
        engine(id, report = true) { it.moveAccount(id, to.toUInt()) }
        reloadAccounts()
    }
}

/**
 * Moves the account at [from] among the Space shown's accounts to the place [to] (both places
 * in that list, [to] after the move): its place among every account is the one the account
 * at [to] has. Without Spaces, as [moveAccount].
 */
fun AppModel.moveListedAccount(from: Int, to: Int) {
    val state = _state.value
    val listed = state.spaceAccounts
    if (from !in listed.indices || to !in listed.indices || from == to) return
    val all = state.allAccounts.map { it.id }
    moveAccount(all.indexOf(listed[from].id), all.indexOf(listed[to].id))
}

// Settings › Accounts and Spaces

/** The accounts under their Spaces, in order. */
val AppState.arrangement: AccountArrangement
    get() = AccountArrangement.of(spaces.map { it.id }, allAccounts.map { it.id to it.space })

/** Signed out, and on: its mail waits for it to be signed in again. */
fun AppState.needsSignIn(account: Account): Boolean = !account.off && account.id in signedOut

/** The blocked addresses, across the accounts. */
val AppState.blockedCount: Int get() = accounts.sumOf { blockedSenders[it.id]?.size ?: 0 }

/** Makes what a drag in that list asked for, or its row's Move up and Move down. */
internal suspend fun AppModel.arrange(change: AccountArrangement.Change) {
    when (change) {
        is AccountArrangement.Change.MoveSpace -> {
            engine(null, report = true) { it.moveSpace(change.id, change.to.toUInt()) }
            reloadAccounts()
        }
        is AccountArrangement.Change.MoveAccount -> putInSpace(change.id, change.space, change.before)
    }
}

/** Puts an account last in [space], from its menu. */
fun AppModel.placeAccount(id: String, space: String) {
    work.launch { putInSpace(id, space, before = null) }
}

/**
 * Puts an account before another one of a Space, or last in it (null), and says so with Undo
 * when that is another Space than its own. The order is every account's, so the others keep
 * theirs.
 */
private suspend fun AppModel.putInSpace(id: String, space: String?, before: String?) {
    val state = _state.value
    val from = state.allAccounts.indexOfFirst { it.id == id }
    if (from < 0) return
    val account = state.allAccounts[from]
    val others = state.allAccounts - account
    val next = before?.let { next -> others.indexOfFirst { it.id == next } } ?: -1
    val last = others.indexOfLast { space == null || it.space == space }
    val place = if (next >= 0) next else if (last >= 0) last + 1 else from
    val target = space ?: account.space
    if (!put(id, place, target) || target == account.space) return
    val name = _state.value.space(target)?.name ?: return
    show(Toast(Toast.What.MovedToSpace(name), durationMs = 6_000)) {
        // Its Space may have been deleted since.
        if (_state.value.space(account.space) != null) put(id, from, account.space)
    }
}

/** Whether the engine took both the [place], among every account, and the [space]. */
private suspend fun AppModel.put(id: String, place: Int, space: String): Boolean {
    if (_state.value.allAccounts.indexOfFirst { it.id == id } != place) {
        engine(id, report = true) { it.moveAccount(id, place.toUInt()) } ?: return false
    }
    // It lists the accounts again itself, unless it is refused.
    if (_state.value.account(id)?.space != space) moveAccountToSpace(id, space)
    reloadAccounts()
    return _state.value.account(id)?.space == space
}
