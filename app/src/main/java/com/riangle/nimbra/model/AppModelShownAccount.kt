package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import kotlinx.coroutines.flow.update

// The one choice of an account on the phone (iOS: AppModel+ShownAccount.swift): the bar's round
// button, the Inbox and every mailbox show the same one, or every account of the Space shown.

/**
 * What there is to show one after the other: every account together (null), then each of the
 * Space shown; its one account alone when it has no other.
 */
val AppState.accountStops: List<String?>
    get() = spaceAccounts.map { it.id }.let { ids -> if (ids.size > 1) listOf<String?>(null) + ids else ids }

/** Which of [accountStops] is shown. */
val AppState.accountStop: Int get() = if (isInboxMerged) 0 else accountStops.indexOf(accountId).coerceAtLeast(0)

/**
 * Whether the bar's round button is there to choose with: a Space, or several accounts without
 * one. Settings then takes the account's picture's place at the top.
 */
val AppState.barHasAccounts: Boolean get() = inboxFollowsMailboxes && (spaces.isNotEmpty() || spaceAccounts.size > 1)

/**
 * What an account is called where only its name shows: its address when another of the Space has
 * the same name (two addresses at one provider).
 */
fun AppState.distinctName(account: Account): String {
    val name = account.displayName
    return if (spaceAccounts.any { it.id != account.id && it.displayName == name }) account.email else name
}

/** Shows an account's mail, or (null) every account's, in the Inbox and in the mailboxes. */
fun AppModel.showAccount(id: String?) {
    val state = _state.value
    if (id == null) {
        if (state.spaceAccounts.size > 1) setShowsEveryAccount(true)
        return
    }
    if (state.spaceAccounts.none { it.id == id }) return
    val changes = id != state.accountId
    if (changes) _state.update { it.copy(accountId = id, split = null) }
    if (state.showsEveryAccount) {
        // Lists the inbox itself.
        setShowsEveryAccount(false)
    } else if (changes) {
        showInbox()
    }
}

/**
 * The phone's Inbox shows what the mailboxes do, one account or all of them ([showAccount]), as
 * its layout asks. The first time, every account's.
 */
fun AppModel.setInboxFollowsMailboxes(follows: Boolean) {
    val before = _state.value
    if (follows == before.inboxFollowsMailboxes) return
    // The one account picked stays the one shown as a foldable opens.
    val keepsOne = !follows && !before.showsEveryAccount && before.spaceAccounts.size > 1
    _state.update { it.copy(inboxFollowsMailboxes = follows, inboxMergesAccounts = if (keepsOne) false else it.inboxMergesAccounts) }
    if (follows && !hasFollowedMailboxes) {
        hasFollowedMailboxes = true
        if (before.spaceAccounts.size > 1) _state.update { it.copy(showsEveryAccount = true) }
        keepPlace()
    }
    if (before.phase == Phase.SignedIn && before.inboxKey != _state.value.inboxKey) showInbox()
}

/**
 * The Inbox beside the thread on an open foldable, which has its own menu of accounts: every
 * account's, or the one that was picked on the phone's bar just before.
 */
fun AppModel.showInboxBesideThreads() {
    val picked = _state.value.run { inboxFollowsMailboxes && !showsEveryAccount && spaceAccounts.size > 1 }
    setInboxFollowsMailboxes(false)
    setInboxMergesAccounts(!picked)
}
