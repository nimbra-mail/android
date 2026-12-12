package com.riangle.nimbra.model

import kotlinx.coroutines.flow.update

// What the root presents for the model: the add-account sheet and alerts
// (iOS: AppModel+Presentation.swift).

/**
 * Where adding an account starts: the providers (09 · Add account), or another address
 * straight away (10 · IMAP setup, from Welcome).
 */
enum class AddAccountStart { Providers, OtherAddress }

/** Opens the add-account sheet at [start]. */
fun AppModel.addAccount(start: AddAccountStart) = _state.update { it.copy(addingAccount = start) }

/** Closes the add-account sheet. */
fun AppModel.closeAddAccount() = _state.update { it.copy(addingAccount = null) }

/** The alert was dismissed. */
fun AppModel.dismissAlert() = _state.update { it.copy(alert = null) }
