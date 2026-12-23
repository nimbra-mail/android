package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.background.MailNotification
import com.riangle.nimbra.background.NotificationId
import com.riangle.nimbra.core.DraftMessage
import com.riangle.nimbra.core.OutgoingMessage
import com.riangle.nimbra.core.ProtectionProblem
import com.riangle.nimbra.core.ScheduledSend
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Send later that was due and could not be protected as asked: the engine keeps it on its list
// and tries again, never with less, and says nothing. So Nimbra looks, says which message and
// why, once, and opens it. In the background a notification says only that there is one: the
// subject may be what was encrypted.

/** A message due that stays unsent because it cannot be signed or encrypted as it asks. */
data class HeldSend(
    val accountId: String,
    val draftId: String,
    /** When it was to go: scheduled again, it is told again. */
    val atMs: Long,
    val subject: String,
    /** What is missing; null when its draft cannot be read here (why is not known), and so not opened. */
    val problem: ProtectionProblem?,
) {
    /** What it is remembered by once told: ids only, nothing of the message. */
    val id: String get() = "${NotificationId.heldSend(accountId, draftId)}:$atMs"

    val why: Words get() = problem?.let { MailError.Protection(it).words } ?: Words.Resource(R.string.held_send_unreadable)
}

/**
 * Looks at what an account's Send later list still has past its time, after the engine sent
 * what it could ([catchUpOutbox]): one that cannot be protected is told of, here or with
 * [inBackground] by a notification. One already told of is left alone until it is off the list.
 * Network, only for one not looked at yet.
 */
internal suspend fun AppModel.checkHeldSends(accountId: String, inBackground: Boolean) {
    val due = _state.value.scheduledSends[accountId].orEmpty().filter { it.atMs <= upkeep.now() }
    val store = upkeep.store
    val ids = due.map { heldId(accountId, it) }.toSet()
    // Sent, taken off, or put off: forgotten, and so told again if it comes to that again.
    val its = NotificationId.heldSend(accountId, "")
    store.toldHeldSends = store.toldHeldSends.filterNot { it.startsWith(its) && it !in ids }.toSet()
    val notified = store.notifiedHeldSends
    val gone = notified.filter { it.startsWith(its) && it !in ids }
    if (gone.isNotEmpty()) {
        upkeep.notifier.withdraw(gone.map { it.substringBeforeLast(':') })
        store.notifiedHeldSends = notified - gone.toSet()
    }
    val held = due.mapNotNull { send ->
        val id = heldId(accountId, send)
        _state.value.heldSends.firstOrNull { it.id == id } ?: if (id in store.toldHeldSends) null else held(accountId, send)
    }
    _state.update { state -> state.copy(heldSends = state.heldSends.filter { it.accountId != accountId } + held) }
    if (!inBackground) return
    for (send in held.filter { it.id !in store.notifiedHeldSends }) {
        store.notifiedHeldSends += send.id
        upkeep.notifier.post(MailNotification.heldSend(accountId, send.draftId, sound = _state.value.preferences?.notificationSound ?: true))
    }
}

private fun heldId(accountId: String, send: ScheduledSend) = "${NotificationId.heldSend(accountId, send.draftId)}:${send.atMs}"

/**
 * Whether a due message is held for its protection: its draft as it was saved, asked of the
 * engine as Send asks. Null when it is not, or cannot be told now (offline, the server).
 */
private suspend fun AppModel.held(accountId: String, send: ScheduledSend): HeldSend? {
    val host = host ?: return null
    return try {
        val draft = host.call { it.draft(accountId, send.draftId) }
        val message = asSaved(draft, accountId)
        if (message.protection == null) return null
        val problem = host.call { it.protectionProblem(accountId, message) } ?: return null
        HeldSend(accountId, send.draftId, send.atMs, draft.subject.ifEmpty { send.subject }, problem)
    } catch (error: MailError) {
        if (error !is MailError.Failed || !error.reason.contains(UNREADABLE_DRAFT)) return null
        HeldSend(accountId, send.draftId, send.atMs, send.subject, problem = null)
    }
}

/**
 * A draft as the engine sends it: from the alias it was saved with, as [openDraft] has it. A
 * From that is neither the account's own address nor an alias known here goes as it is.
 */
private fun AppModel.asSaved(draft: DraftMessage, accountId: String): OutgoingMessage {
    val composer = Composer.draft(draft, accountId, functions)
    composer.alias = _state.value.account(accountId)?.alias(draft.from?.address)
    return if (hasKnownFrom(draft, accountId)) composer.outgoing else composer.outgoing.copy(from = draft.from)
}

/** Whether a draft is from the account's own address (it names none, or that one) or one of its aliases. */
private fun AppModel.hasKnownFrom(draft: DraftMessage, accountId: String): Boolean {
    val from = draft.from?.address ?: return true
    val account = _state.value.account(accountId) ?: return false
    return account.email.equals(from, ignoreCase = true) || account.alias(from) != null
}

/** The engine's words for a draft it could not read, whatever the cause: a missing key is only one (it has no kind of its own). */
private const val UNREADABLE_DRAFT = "That draft could not be read."

/** Not now: the message stays in Drafts, and still goes by itself once it can be protected. */
fun AppModel.leaveHeldSend(held: HeldSend) {
    upkeep.store.toldHeldSends += held.id
    upkeep.notifier.withdraw(listOf(NotificationId.heldSend(held.accountId, held.draftId)))
    _state.update { state -> state.copy(heldSends = state.heldSends.filter { it.id != held.id }) }
}

/**
 * Held while due messages are sent ([catchUpOutbox]) and while one is taken off Send later to
 * be opened ([openHeldSend]), so a message is either sent or opened, never both. One for the
 * whole process: a background refresh can run a model of its own over the same engine.
 */
internal val sendLaterLock = Mutex()

/** What Open found: the draft, now off Send later, or null when it had already left the list. */
private class TakenOff(val draft: DraftMessage?)

/**
 * Open: the message in Compose with what is missing said there, off Send later first, so it
 * cannot go behind the one writing it. One sent or taken off meanwhile is not opened. Network.
 */
fun AppModel.openHeldSend(held: HeldSend) {
    // Off the screen while it is fetched; back when it cannot be.
    _state.update { state -> state.copy(heldSends = state.heldSends.filter { it.id != held.id }) }
    work.launch {
        val account = held.accountId
        val taken = sendLaterLock.withLock {
            engine(account, report = true) { engine ->
                // The engine's list, not the one shown: taking off what is no longer there succeeds too.
                if (engine.scheduledSends(account).none { it.draftId == held.draftId }) return@engine TakenOff(null)
                TakenOff(engine.draft(account, held.draftId).also { engine.cancelScheduled(account, held.draftId) })
            }
        }
        if (taken == null) {
            _state.update { state -> if (state.heldSends.any { it.id == held.id }) state else state.copy(heldSends = state.heldSends + held) }
            return@launch
        }
        leaveHeldSend(held)
        loadScheduled(account)
        val draft = taken.draft ?: return@launch
        val composer = openDraft(draft, ThreadKey(account, draft.threadId))
        // A From not known here opens as the account's own address, which Send checks for itself.
        if (held.problem != null && composer.protection != null && hasKnownFrom(draft, account)) composer.block = ProtectionBlock(held.problem, composer.about, null, null)
    }
}

/** Its notification was tapped: what is held is said in the app, again if it was put off. */
fun AppModel.showHeldSend(notification: String) {
    val account = NotificationId.heldSendAccount(notification) ?: return
    work.launch {
        upkeep.store.toldHeldSends = upkeep.store.toldHeldSends.filterNot { it.startsWith("$notification:") }.toSet()
        if (state.first { it.phase != Phase.Starting }.phase != Phase.SignedIn) return@launch
        if (_state.value.accounts.none { it.id == account }) return@launch
        loadScheduled(account)
        checkHeldSends(account, inBackground = false)
    }
}

/** An account left this phone, or was turned off: nothing of what it held stays. */
internal fun AppModel.forgetHeldSends(accountId: String) {
    val its = NotificationId.heldSend(accountId, "")
    val store = upkeep.store
    upkeep.notifier.withdraw(store.notifiedHeldSends.filter { it.startsWith(its) }.map { it.substringBeforeLast(':') })
    store.notifiedHeldSends = store.notifiedHeldSends.filterNot { it.startsWith(its) }.toSet()
    store.toldHeldSends = store.toldHeldSends.filterNot { it.startsWith(its) }.toSet()
    _state.update { state -> state.copy(heldSends = state.heldSends.filter { it.accountId != accountId }) }
}
