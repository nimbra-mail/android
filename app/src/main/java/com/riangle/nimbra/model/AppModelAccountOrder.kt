package com.riangle.nimbra.model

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
