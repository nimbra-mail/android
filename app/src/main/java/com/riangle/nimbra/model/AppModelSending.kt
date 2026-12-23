package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.ScheduledSend
import com.riangle.nimbra.core.SendLaterTime
import com.riangle.nimbra.core.SendOutcome
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.flow.update

// Sending, as the Mac sends (iOS: AppModel+Sending.swift): Send keeps the message on the
// device (`queueSend`) and holds it for the undo time from Preferences, with Undo in the
// toast; then it is handed to the server (`deliver`). Offline, it waits for the connection
// and goes with the next catch-up. A message that may already have gone is never sent again by
// itself: it goes to Drafts, and the toast says to check Sent. Send later keeps the draft for a
// time; Nimbra sends it when it next runs at or after it.
//
// `catchUpOutbox()` and `outboxDeadline()`, what background work calls, are in AppModelComposeHooks.

// Send

/**
 * Sends the composer's message: checked and kept by the engine, then held for the undo time.
 * What the engine refuses (no recipient, too large) stays in the composer as a notice, and what
 * cannot be signed or encrypted as it asks as a card ([sealable]). [without] is what the person
 * allowed this sending to go without.
 */
suspend fun AppModel.send(composer: Composer, without: SendWithout? = null) {
    if (composer.isSending) return
    composer.isSending = true
    draftSaves.remove(composer.id)?.cancel()
    // A draft save that is out finishes first: sending uses that draft up.
    while (composer.isSaving) composeSleep(100)
    composer.block = null
    pickUpUnsent(composer.from)
    val (account, message) = sealable(composer, sendAtMs = null, without) ?: run {
        composer.isSending = false
        return
    }
    val draftId = composer.draftId
    val send = try {
        val host = host ?: throw MailError.NotFound
        host.call { it.queueSend(account, message, draftId) }
    } catch (error: MailError) {
        composer.isSending = false
        refused(error, composer, account, sendAtMs = null, without)
        return
    }
    if (_state.value.composer?.id == composer.id) _state.update { it.copy(composer = null) }
    // Sending uses the draft up; after Undo send, its next save follows it again.
    draftId?.let { forgetDraft(it) }
    val item = OutboxItem(send, composer)
    _state.update { it.copy(outbox = it.outbox + item) }
    val start = now()
    val wait = send.deliverAtMs() - start
    if (wait > 0) {
        show(Toast(Toast.What.Sending, durationMs = null, undoSend = item.id, countdown = start..start + wait))
        composeSleep(wait)
    }
    deliver(item.id)
}

/** What the composer says when the engine would not take the message. */
internal fun AppModel.refusal(error: MailError, accountId: String): Words = when (error) {
    is MailError.Invalid -> Words.Verbatim(error.reason)
    is MailError.Failed -> Words.Verbatim(error.reason)
    else -> {
        handle(error, accountId, report = false)
        error.words
    }
}

/** Undo send: the held message comes back to the composer, as it was. False once it has left. */
suspend fun AppModel.undoSend(id: Long): Boolean {
    val item = _state.value.outbox.firstOrNull { it.id == id && it.stage == OutboxItem.Stage.Held } ?: return false
    val send = item.send
    val undone = engine(item.accountId) { send.undo() } ?: false
    if (!undone || _state.value.outbox.none { it.id == id }) return false
    _state.update { state -> state.copy(outbox = state.outbox.filter { it.id != id }) }
    dismissToast()
    item.composer.isSending = false
    presentAgain(item.composer)
    return true
}

/** Hands a held message to the server, unless it was taken back. */
private suspend fun AppModel.deliver(id: Long) {
    val item = _state.value.outbox.firstOrNull { it.id == id && it.stage == OutboxItem.Stage.Held } ?: return
    _state.update { state ->
        state.copy(
            outbox = state.outbox.map { if (it.id == id) it.copy(stage = OutboxItem.Stage.Delivering) else it },
            // Too late for Undo: the toast stays while it goes.
            toast = state.toast?.let { toast -> if (toast.undoSend == id) toast.copy(undoSend = null) else toast },
        )
    }
    val send = item.send
    val outcome = engine(item.accountId) { send.deliver() } ?: SendOutcome.WaitingForConnection
    _state.update { state -> state.copy(outbox = state.outbox.filter { it.id != id }) }
    delivered(outcome, item)
}

/** What became of a message handed to the server, said calmly. */
private suspend fun AppModel.delivered(outcome: SendOutcome, item: OutboxItem) {
    val send = item.send
    val account = item.accountId
    val subject = send.subject()
    when (outcome) {
        SendOutcome.Sent -> {
            reached(account)
            // Its copy in Sent, when not there yet (IMAP): a quiet note, not an error.
            val copy = send.sentCopy().worthTelling
            show(sentToast(Toast.What.MessageSent(copy), copy))
            doneAfterAnswer(item.composer)
        }
        SendOutcome.WaitingForConnection -> {
            engine(account) { it.waitForConnection(send) }
            _state.update { it.copy(isOffline = true) }
            loadPendingWork(account)
            show(Toast(Toast.What.WaitingForConnection(send.isKept()), durationMs = Toast.TELLING_MS))
        }
        is SendOutcome.MaybeSent ->
            show(Toast(Toast.What.MaybeSent(subject, outcome.inDrafts), durationMs = Toast.TELLING_MS))
        is SendOutcome.Refused -> {
            // Back on screen to fix, when nothing else is being written.
            val undone = if (_state.value.composer == null) engine(account) { send.undo() } ?: false else false
            if (undone) {
                item.composer.isSending = false
                item.composer.notice = Words.Resource(R.string.not_sent_because, listOf(outcome.message))
                presentAgain(item.composer)
            } else {
                val saved = engine(account) { send.saveToDrafts() }
                show(Toast(Toast.What.NotSent(subject, saved != null), durationMs = Toast.TELLING_MS))
            }
        }
        SendOutcome.SignedOut -> {
            // Kept on the device: picked up again once the account is signed in.
            handle(MailError.SignedOut(account), account, report = false)
            show(Toast(Toast.What.SignedOutNotSent(subject), durationMs = Toast.TELLING_MS))
        }
        SendOutcome.NotWaiting -> Unit
    }
}

/**
 * Preferences' Done after reply or forward: a sent reply or forward marks the conversation it
 * answers done, as Done does, when it is still listed in an inbox.
 */
internal suspend fun AppModel.doneAfterAnswer(composer: Composer) {
    val answered = composer.answers ?: return
    val preferences = _state.value.preferences ?: loadPreferences() ?: return
    if (!preferences.doneAfterAnswer || !_state.value.isListedInInbox(answered)) return
    markDone(answered)
}

private fun AppModel.presentAgain(composer: Composer) {
    val open = _state.value.composer
    if (open != null && open.id != composer.id) close(open)
    _state.update { it.copy(composer = composer) }
}

// Waiting for the connection


/** Messages waiting for the connection, in every account. */
val AppState.waitingCount: Int get() = waitingMessages.values.sum()

/**
 * What an earlier run left unsent, once per account and run: what never left is sent, the rest
 * went to Drafts and the toast says so.
 */
internal suspend fun AppModel.pickUpUnsent(accountId: String) {
    if (accountId in pickedUp) return
    val report = engine(accountId) { it.unsent(accountId) } ?: return
    pickedUp += accountId
    report.movedToDrafts.firstOrNull()?.let { show(Toast(Toast.What.LeftBehind(it), durationMs = Toast.TELLING_MS)) }
    for (send in report.toSend) {
        val subject = send.subject()
        when (val outcome = engine(accountId) { send.deliver() } ?: SendOutcome.WaitingForConnection) {
            SendOutcome.Sent -> {
                val copy = send.sentCopy().worthTelling
                show(sentToast(Toast.What.SentWaiting(subject, copy), copy))
            }
            SendOutcome.WaitingForConnection -> {
                engine(accountId) { it.waitForConnection(send) }
                _state.update { it.copy(isOffline = true) }
            }
            is SendOutcome.MaybeSent ->
                show(Toast(Toast.What.MaybeSent(subject, outcome.inDrafts), durationMs = Toast.TELLING_MS))
            is SendOutcome.Refused -> {
                val saved = engine(accountId) { send.saveToDrafts() }
                show(Toast(Toast.What.NotSent(subject, saved != null), durationMs = Toast.TELLING_MS))
            }
            SendOutcome.SignedOut -> handle(MailError.SignedOut(accountId), accountId, report = false)
            SendOutcome.NotWaiting -> Unit
        }
    }
}

internal suspend fun AppModel.loadPendingWork(accountId: String) {
    val work = engine(accountId) { it.pendingWork(accountId) } ?: return
    _state.update { state ->
        state.copy(
            waitingMessages = state.waitingMessages + (accountId to work.waitingMessages.toInt()),
            queuedChanges = state.queuedChanges + (accountId to work.queuedChanges.toInt()),
        )
    }
}

// Send later

/** The times Send later offers from now. */
val AppModel.sendLaterTimes: List<SendLaterTime> get() = functions.sendLaterTimes()

/**
 * Send later: saves the draft and keeps it for [atMs]. Nimbra sends it when it next runs at or
 * after that time. False (with a notice or a card in the composer) when it could not.
 */
suspend fun AppModel.scheduleSend(composer: Composer, atMs: Long, without: SendWithout? = null): Boolean {
    if (composer.isSending) return false
    composer.isSending = true
    draftSaves.remove(composer.id)?.cancel()
    while (composer.isSaving) composeSleep(100)
    composer.block = null
    val (account, message) = sealable(composer, atMs, without) ?: run {
        composer.isSending = false
        return false
    }
    val draftId = composer.draftId
    val scheduled = try {
        val host = host ?: throw MailError.NotFound
        host.call { it.scheduleSend(account, message, draftId, atMs) }
    } catch (error: MailError) {
        composer.isSending = false
        refused(error, composer, account, atMs, without)
        return false
    }
    reached(account)
    if (_state.value.composer?.id == composer.id) _state.update { it.copy(composer = null) }
    loadScheduled(account)
    show(Toast(Toast.What.Scheduled(scheduled.atMs)))
    return true
}

/** Takes a message off the Send later list; its draft stays in Drafts. */
suspend fun AppModel.cancelScheduled(scheduled: ScheduledSend, accountId: String) {
    val draft = scheduled.draftId
    engine(accountId, report = true) { it.cancelScheduled(accountId, draft) }
    loadScheduled(accountId)
}

internal suspend fun AppModel.loadScheduled(accountId: String) {
    val list = engine(accountId) { it.scheduledSends(accountId) } ?: return
    _state.update { it.copy(scheduledSends = it.scheduledSends + (accountId to list)) }
}
