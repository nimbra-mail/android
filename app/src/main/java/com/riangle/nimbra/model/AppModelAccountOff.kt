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
 * another. What is being written from it is saved to its Drafts first: not saved, it stays open
 * and the account on. Whether it is off now. Network for that draft, disk, then the network to
 * stop its push.
 */
internal suspend fun AppModel.turnOffAccountNow(id: String): Boolean = switching(id) { turnOff(id) } ?: false

/** Runs [work] unless the account is being turned off or on already (null then). */
private suspend fun <T> AppModel.switching(id: String, work: suspend () -> T): T? {
    if (id in _state.value.switchingAccounts) return null
    _state.update { it.copy(switchingAccounts = it.switchingAccounts + id) }
    try {
        return work()
    } finally {
        _state.update { it.copy(switchingAccounts = it.switchingAccounts - id) }
    }
}

/**
 * Saves what is being written from the account and closes it, before the engine refuses its
 * saves; those closed a moment ago finish their saves too. False, with why in the alert, while a
 * message of the account is being sent, or when one could not be saved: the open one stays open,
 * a closed one comes back once Settings closes ([AppModel.unsavedComposers]).
 */
private suspend fun AppModel.putAwayComposers(id: String): Boolean {
    // Not saved the last time it was turned off: tried again.
    val again = (unsavedComposers + heldDrafts).filter { it.from == id }
    unsavedComposers.removeAll(again)
    heldDrafts.removeAll(again)
    again.forEach { close(it) }

    // Those tried again too: their saves may have failed already.
    val closed = again.toMutableSet()
    fun unsaved() = closed.filter { it.from == id && it.isDirty && it.hasContent && !it.isSaving }
    while (true) {
        val state = _state.value
        val open = state.composer?.takeIf { it.from == id }
        // In its undo time or being handed over: the engine hears of it only once it is out.
        if (open?.isSending == true || state.outbox.any { it.accountId == id }) {
            unsavedComposers += unsaved()
            handle(MailError.Worded(R.string.account_still_sending), id, report = true)
            return false
        }
        val closing = closingComposers.filter { it.from == id }
        closed += closing
        if (closing.isNotEmpty() || open?.isSaving == true) {
            composeSleep(200)
            continue
        }
        val left = unsaved()
        if (left.isNotEmpty()) {
            unsavedComposers += left
            sayNotSaved(left.firstNotNullOfOrNull { it.saveRefused })
            return false
        }
        if (open == null) return true
        if (!open.isDirty || !open.hasContent) {
            // Nothing waits between this look and its closing, so nothing typed falls between.
            draftSaves.remove(open.id)?.cancel()
            open.isClosed = true
            forgetIfSaved(open)
            _state.update { it.copy(composer = null) }
            return true
        }
        val saved = open.savedEdits
        saveDraft(open)
        // Typed in while it was saving: saved again. Not saved at all: it stays open.
        if (open.isDirty && open.savedEdits == saved && !open.isSaving) {
            sayNotSaved(open.saveRefused)
            return false
        }
    }
}

/** [refused]: it cannot be protected as it asks, which says more than a failure. */
private fun AppModel.sayNotSaved(refused: MailError? = null) =
    _state.update { it.copy(alert = refused?.takeIf { it is MailError.Protection || it == MailError.SecretStore } ?: if (it.isOffline) MailError.Offline else MailError.Worded(R.string.error_failed)) }

private suspend fun AppModel.turnOff(id: String): Boolean {
    val account = _state.value.accounts.firstOrNull { it.id == id } ?: return false
    val host = host ?: return false
    if (!_state.value.canTurnOff(id)) {
        handle(MailError.Worded(R.string.account_last_on), id, report = true)
        return false
    }
    if (!putAwayComposers(id)) return false
    val off = try {
        host.call { it.turnAccountOff(id) }
    } catch (error: MailError) {
        // The engine refuses while a message of it is on its way.
        handle(if (error is MailError.Invalid) MailError.Worded(R.string.account_still_sending) else error, id, report = true)
        return false
    }
    if (!off) {
        handle(MailError.Worded(R.string.account_last_on), id, report = true)
        return false
    }
    // What is still loading of it, alone or among every account's, keeps nothing.
    spaceGeneration++
    putAwayAccount(id)
    // Turned on again, what came meanwhile is filtered.
    filtersSwept -= id
    // Its next look starts afresh, so turning it on brings no backlog of notifications.
    upkeep.store.setCursor(null, id)
    forgetHeldSends(id)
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
    switching(id) { turnOn(id) }
}

private suspend fun AppModel.turnOn(id: String) {
    engine(id, report = true) { it.turnAccountOn(id) } ?: return
    // Every account's lists still on their way lack its mail.
    spaceGeneration++
    reloadAccounts()
    // What is kept of its unsaved messages is held again (`catchUpOutbox`).
    areHeldDraftsRestored = false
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
