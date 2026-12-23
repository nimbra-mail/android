package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.background.NotificationId
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// An account turned off and on again (its page in Settings), as the Mac's accounts.rs does. Off,
// it keeps its place in Settings, its sign-in and its mail on this phone, and is nowhere else:
// not listed, checked, counted, notified about, pushed or sent from (`AppState.accounts` is only
// those on). Changes and messages waiting for the connection wait until it is on again. This
// phone's own: a settings backup does not carry it.

/** Whether [accountId] can be turned off: one account always stays on. */
fun AppState.canTurnOff(accountId: String): Boolean = accounts.any { it.id != accountId }

/** [turnOffAccountNow], for a screen. */
fun AppModel.turnOffAccount(id: String) {
    work.launch { turnOffAccountNow(id) }
}

/**
 * Turns an account off. A message of it still being sent goes first: the alert says so, and so it
 * does for the only account on. What shows moves to another account of its Space, else of
 * another. Whether it is off now. Disk, then the network to stop its push.
 */
internal suspend fun AppModel.turnOffAccountNow(id: String): Boolean {
    val before = _state.value
    val account = before.accounts.firstOrNull { it.id == id } ?: return false
    val host = host ?: return false
    val sending = MailError.Worded(R.string.account_still_sending)
    if (before.outbox.any { it.accountId == id }) {
        handle(sending, id, report = true)
        return false
    }
    // Written to its store first: it closes.
    before.composer?.takeIf { it.from == id }?.let { close(it) }
    val off = try {
        host.call { it.turnAccountOff(id) }
    } catch (error: MailError) {
        // The engine refuses while a message of it is on its way.
        handle(if (error is MailError.Invalid) sending else error, id, report = true)
        return false
    }
    if (!off) {
        handle(MailError.Worded(R.string.account_last_on), id, report = true)
        return false
    }
    // What is still loading of it, alone or among every account's, keeps nothing.
    spaceGeneration++
    putAwayAccount(id)
    // Its next look starts afresh, so turning it on brings no backlog of notifications.
    upkeep.store.setCursor(null, id)
    upkeep.notifier.withdraw(upkeep.notifier.delivered().map { it.id }.filter { NotificationId.parse(it)?.account == id })
    reloadAccounts()
    val now = _state.value
    val left = now.accountId
    when {
        left != null -> {
            // Every account's lists need two.
            if (now.spaceAccounts.size < 2) _state.update { it.copy(showsEveryAccount = false) }
            showInbox()
        }
        else -> {
            // The Space shown has none on: one that has is shown.
            val other = now.accounts.firstOrNull()
            if (other == null || !switchSpaceNow(other.space, landOn = other.id)) landInSpace()
        }
    }
    show(Toast(Toast.What.AccountTurnedOff(account.email)))
    accountsOnChanged()
    return true
}

/** [turnOnAccountNow], for a screen. */
fun AppModel.turnOnAccount(id: String) {
    work.launch { turnOnAccountNow(id) }
}

/**
 * Turns an account on again, in its place: listed, checked and pushed from now on, and what
 * waited in it goes out. Disk, then network.
 */
internal suspend fun AppModel.turnOnAccountNow(id: String) {
    engine(id, report = true) { it.turnAccountOn(id) } ?: return
    // Every account's lists still on their way lack its mail.
    spaceGeneration++
    reloadAccounts()
    showInbox()
    refreshListedAliases()
    catchUpOutbox()
    accountsOnChanged()
}

/** The accounts that are on changed: the badge, the snoozes' returns, push and the next check follow. */
private suspend fun AppModel.accountsOnChanged() {
    notificationPreferencesChanged()
    scheduleBackgroundRefresh()
}

// Always Bcc

/** The addresses every message from the account has in Bcc (Always Bcc). */
fun AppState.alwaysBcc(accountId: String): List<String> = account(accountId)?.alwaysBcc.orEmpty()

/** What became of an address being added to one of an account's lists (Always Bcc, shared mailboxes). */
sealed interface AddressAdding {
    data object Added : AddressAdding

    /** Not taken: [why], shown under the field. */
    data class Refused(val why: Words) : AddressAdding

    /** Something else went wrong; an alert says what. */
    data object Failed : AddressAdding
}

/**
 * Adds the addresses typed (several with commas or semicolons) to those every message from the
 * account gets in Bcc: new messages, replies and forwards start with them. Disk.
 */
suspend fun AppModel.addAlwaysBcc(typed: String, accountId: String): AddressAdding {
    val found = typed.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }
    if (found.isEmpty()) return AddressAdding.Failed
    if (!found.all(functions::isEmailAddress)) return AddressAdding.Refused(Words.Resource(R.string.not_an_email_address))
    return if (keepAlwaysBcc(_state.value.alwaysBcc(accountId) + found, accountId)) AddressAdding.Added else AddressAdding.Failed
}

/** Takes an address off the account's. A message being written keeps it in its Bcc. Disk. */
suspend fun AppModel.removeAlwaysBcc(address: String, accountId: String) {
    keepAlwaysBcc(_state.value.alwaysBcc(accountId).filterNot { it.equals(address, ignoreCase = true) }, accountId)
}

/** Whether the engine kept them (each once). */
private suspend fun AppModel.keepAlwaysBcc(addresses: List<String>, accountId: String): Boolean {
    val kept = engine(accountId, report = true) { it.setAlwaysBcc(accountId, addresses) } ?: return false
    changeAccount(accountId) { it.copy(alwaysBcc = kept) }
    return true
}
