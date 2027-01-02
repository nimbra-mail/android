package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import kotlinx.coroutines.flow.update

// The accounts to sign in to again, where their mail would be: a mailbox that has nothing to
// show until then lists them (`SignInList`), and one that has other mail says so above it
// (`SignedOutCard`). (iOS: AppModel+SignedOut.swift.)

/** The accounts of a listing that are signed out. */
fun AppState.signedOutAccounts(key: ListingKey?): List<Account> = accountsOf(key).filter { it.id in signedOut }

/**
 * The accounts to list in the place of a mailbox's mail: none while it has something to show,
 * or one of its accounts can still bring it. An account's own mailbox names that account
 * first, then the others of its Space that are signed out too.
 */
fun AppState.accountsToSignIn(key: ListingKey?): List<Account> {
    val own = accountsOf(key)
    if (own.isEmpty() || own.any { it.id !in signedOut }) return emptyList()
    if (listings[key]?.let { it.threads.isNotEmpty() || it.isListed } == true) return emptyList()
    return own + spaceAccounts.filter { account -> account.id in signedOut && own.none { it.id == account.id } }
}

/**
 * The accounts the Inbox lists in its mail's place: once the first is signed in to, the list
 * stays for the others (`reconnecting`).
 */
val AppState.inboxAccountsToSignIn: List<Account>
    get() {
        val kept = reconnecting.mapNotNull { id -> accounts.firstOrNull { it.id == id } }
        return if (kept.any { it.id in signedOut }) kept else accountsToSignIn(inboxKey)
    }

/** The Inbox has an account signed in to, so it can be opened without the others. */
val AppState.canOpenInbox: Boolean get() = reconnecting.isNotEmpty() && accountsToSignIn(inboxKey).isEmpty()

/** Whether the list names accounts to sign in to in its mail's place. */
fun AppState.listsAccountsToSignIn(choice: ListChoice): Boolean = when (choice) {
    ListChoice.Inbox -> inboxAccountsToSignIn.isNotEmpty()
    is ListChoice.Listing -> accountsToSignIn(choice.key).isNotEmpty()
    is ListChoice.Gatekeeper, is ListChoice.Scheduled, ListChoice.Templates -> false
}

private fun AppState.accountsOf(key: ListingKey?): List<Account> = when {
    key == null -> emptyList()
    key.isEveryAccount -> spaceAccounts
    else -> accounts.filter { it.id == key.accountId }
}

/** The state with [now] signed out; the Inbox's list of accounts to sign in to goes with the last of them. */
internal fun AppState.withSignedOut(now: Set<String>): AppState =
    copy(signedOut = now, reconnecting = if (reconnecting.any { it in now }) reconnecting else emptyList())

/** A sign-in starts from the Inbox's list: it stays until the last one is done, or the mail is opened without it. */
fun AppModel.startReconnecting() = _state.update { it.copy(reconnecting = it.inboxAccountsToSignIn.map { account -> account.id }) }

/** Open without waiting: the Inbox, without the accounts still signed out. */
fun AppModel.stopReconnecting() = _state.update { it.copy(reconnecting = emptyList()) }

/** Whether the account never had its inbox listed on this phone (it came with imported settings): its first sign-in here. */
fun AppModel.neverSignedIn(accountId: String): Boolean = !device.settings.loadedOnce(accountId)

/** The demo's accounts signed out ([ids]), and ([reconnecting]) the first of them just signed in to from the Inbox's list. */
internal fun AppModel.demoSignedOut(ids: Set<String>, reconnecting: Boolean) = _state.update { state ->
    state.copy(signedOut = ids, reconnecting = if (reconnecting) state.accounts.map { it.id } else emptyList())
}
