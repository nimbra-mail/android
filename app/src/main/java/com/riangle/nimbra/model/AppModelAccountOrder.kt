package com.riangle.nimbra.model

import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// The accounts' order (06 · Mailboxes · Edit accounts) (iOS: AppModel+AccountOrder.swift):
// the order is every list of accounts' (Mailboxes, All inboxes, From), as on the Mac.

/**
 * Moves the account at [from] to the place [to] (both places in the list, [to] after the
 * move). Shown at once, kept by the engine, and put back as the engine has it when it
 * refuses (the notice says why).
 */
fun AppModel.moveAccount(from: Int, to: Int) {
    val accounts = _state.value.accounts
    if (from !in accounts.indices || to !in accounts.indices || from == to) return
    val id = accounts[from].id
    val moved = accounts.toMutableList().apply { add(to, removeAt(from)) }
    _state.update { it.copy(accounts = moved) }
    work.launch {
        engine(id, report = true) { it.moveAccount(id, to.toUInt()) }
        reloadAccounts()
    }
}
