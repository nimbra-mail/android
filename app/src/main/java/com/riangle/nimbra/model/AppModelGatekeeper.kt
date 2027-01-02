package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

// Gatekeeper (iOS: AppModel+Gatekeeper.swift; the engine's `screener.rs`): the first mail from
// someone the user does not know waits for an answer, Accept or Block, out of the inbox, its
// counts and the notifications. On per account in Settings › Privacy & Security, and each
// device has its own. The engine leaves what waits out of every list by itself; this is who
// waits, answering them, and Undo.

/** Someone who waits for an answer in an account's Gatekeeper; [address] in lower case. */
data class WaitingSender(val accountId: String, val address: String)

/** Who wrote a waiting row. */
val ThreadRow.waitingSender: WaitingSender
    get() = WaitingSender(accountId.orEmpty(), senderAddress.orEmpty().trim().lowercase())

/** The name an answer is said with. */
val ThreadRow.waitingName: String get() = sender.trim().ifEmpty { senderAddress.orEmpty().trim() }

/** The key a waiting row opens. */
val ThreadRow.waitingKey: ThreadKey get() = ThreadKey(accountId.orEmpty(), id)

/** The mail that waits for an answer, newest first: an account's, or (null) every account's of the Space shown. */
fun AppState.waiting(accountId: String?): List<ThreadRow> {
    if (waitingMail.isEmpty()) return emptyList()
    val shown = if (accountId != null) setOf(accountId) else spaceAccounts.map { it.id }.toSet()
    return waitingMail.filter { it.accountId in shown }
}

/** The people who wait, each with their newest mail: one who wrote twice waits once. */
fun AppState.waitingPeople(accountId: String?): List<ThreadRow> = waiting(accountId).distinctBy { it.waitingSender }

/** Those who wait over a list: a whole inbox's only (an account's or every account's), not a category's. */
fun AppState.waitingPeople(listing: ListingKey?): List<ThreadRow> =
    if (listing?.mailbox != Mailbox.Inbox) emptyList() else waitingPeople(listing.accountId.ifEmpty { null })

/** The row of a thread that waits for an answer. */
fun AppState.waitingRow(key: ThreadKey): ThreadRow? = waitingMail.firstOrNull { it.waitingKey == key }

/**
 * An answer or its Undo on its way to the engine, which until then lists the sender as before:
 * what is read meanwhile leaves them out (null), or has their mail that waits again.
 */
internal class PendingAnswer(val waits: List<ThreadRow>?)

// Reading

/**
 * Who waits, as the engine last looked it up. Read whenever an inbox is; what comes back after
 * an answer, or once another Space is shown, is read again rather than kept. Disk.
 */
internal suspend fun AppModel.loadWaiting() {
    while (true) {
        val answers = gatekeeperGeneration
        val space = spaceGeneration
        val rows = engine(null) { it.screenerWaiting(null) } ?: return
        if (answers != gatekeeperGeneration || space != spaceGeneration) continue
        _state.update { it.copy(waitingMail = withPending(rows)) }
        return
    }
}

/** [rows] as the answers on their way will leave them. */
private fun AppModel.withPending(rows: List<ThreadRow>): List<ThreadRow> {
    if (pendingAnswers.isEmpty()) return rows
    return (rows.filter { it.waitingSender !in pendingAnswers } + pendingAnswers.values.flatMap { it.waits.orEmpty() })
        .distinctBy { it.waitingKey }
        .sortedByDescending { it.timestampMs }
}

/** The Gatekeeper list opened: who waits as kept, then looked up again. Disk, then network. */
fun AppModel.showGatekeeper(accountId: String?) {
    work.launch {
        loadWaiting()
        checkWaiting(accountId)
    }
}

/**
 * An inbox came up to date: who waits now, and the inbox listed again when someone was
 * answered while it was coming ([answers]: `gatekeeperGeneration` as it started). Disk.
 */
internal suspend fun AppModel.inboxRefreshed(key: ListingKey, answers: Int) {
    if (answers != gatekeeperGeneration) relistInboxes(key.accountId.ifEmpty { null })
    loadWaiting()
}

/**
 * Looks through the inboxes again for who waits, and says how many more do. Someone found to be
 * known is in the inbox at once. Offline, the list stays as it was. Network.
 */
internal suspend fun AppModel.checkWaiting(accountId: String?): Int {
    val before = _state.value.waiting(accountId).map { it.waitingKey }.toSet()
    engine(accountId) { it.checkScreener(accountId) } ?: return 0
    loadWaiting()
    val now = _state.value.waiting(accountId).map { it.waitingKey }.toSet()
    if ((before - now).isNotEmpty()) relistInboxes(accountId)
    return (now - before).size
}

/**
 * Lists the inboxes shown again, an account's (null: every one's) and those of every account
 * merged: someone was let in, or waits again. From the device, so also offline; a list of
 * messages, which is not kept, from the server.
 */
internal suspend fun AppModel.relistInboxes(accountId: String?) {
    val keys = _state.value.listings.keys.filter {
        it.mailbox.isInboxLike && (accountId == null || it.isEveryAccount || it.accountId == accountId)
    }
    for (key in keys) {
        if (_state.value.listsMessages(key.mailbox)) {
            if (key.isEveryAccount) refreshEveryMessages(key.mailbox, again = true) else refreshMessages(key, again = true)
            continue
        }
        val space = spaceGeneration
        val look = rowsGeneration
        val rows = engine(key.accountId.ifEmpty { null }) {
            when {
                !key.isEveryAccount -> it.cachedThreads(key.accountId, key.mailbox)
                key.mailbox == Mailbox.Inbox -> it.cachedAllInboxes()
                else -> it.cachedEveryMailbox(key.mailbox)
            }
        } ?: continue
        if (space != spaceGeneration || look != rowsGeneration) return
        val shown = keepingOutLeft(rows, key, fresh = false)
        updateListingIfPresent(key) { it.copy(threads = shown) }
        askAttachmentFlags(key)
    }
}

// Answering

/**
 * Accept or Block for the sender of a waiting thread: all of their mail in that account leaves
 * Gatekeeper at once, and a toast says so with Undo once it is done. Refused, they wait again
 * and it says why. False when the thread does not wait any more.
 */
fun AppModel.answerSender(key: ThreadKey, accept: Boolean): Boolean {
    val row = _state.value.waitingRow(key) ?: return false
    val answer = Answered(row.waitingSender, row.waitingName, accept, _state.value.waitingMail.filter { it.waitingSender == row.waitingSender })
    inTurn(answer.sender, PendingAnswer(null)) { settle -> give(answer, settle) }
    return true
}

/** How long the next person is safe from a second tap, as they move under the same button, in ms. */
private const val SECOND_TAP_MS = 400L

/** Whether a tap on Accept or Block counts: not right after another. */
fun AppModel.takesAnswerTap(): Boolean {
    val at = now()
    if (lastAnswerTap?.let { at - it in 0 until SECOND_TAP_MS } == true) return false
    lastAnswerTap = at
    return true
}

/** An answer given, for its Undo. */
internal class Answered(val sender: WaitingSender, val name: String, val accept: Boolean, val rows: List<ThreadRow>)

/** A sender's answers and Undos one after another, [pending] shown at once; [work] settles it once the engine is done. */
private fun AppModel.inTurn(sender: WaitingSender, pending: PendingAnswer, work: suspend (settle: () -> Unit) -> Unit): Job {
    pendingAnswers[sender] = pending
    gatekeeperGeneration++
    _state.update { it.copy(waitingMail = withPending(it.waitingMail)) }
    val before = answerTurns[sender]
    val turn = this.work.launch {
        before?.join()
        work {
            // A later answer about the same person keeps its own.
            if (pendingAnswers[sender] === pending) pendingAnswers.remove(sender)
            gatekeeperGeneration++
        }
    }
    answerTurns[sender] = turn
    return turn
}

private suspend fun AppModel.give(answer: Answered, settle: () -> Unit) {
    val (account, address) = answer.sender
    val refused = refusal {
        if (answer.accept) it.letSenderIn(account, address) else it.blockWaitingSender(account, address)
    }
    settle()
    if (refused != null) {
        // They wait again: at once, then as the engine has it.
        _state.update { state -> state.copy(waitingMail = withPending((state.waitingMail + answer.rows).distinctBy { it.waitingKey }.sortedByDescending { it.timestampMs })) }
        loadWaiting()
        when {
            answer.accept && refused.isAboutSettings -> _state.update { it.copy(alert = MailError.Worded(R.string.gatekeeper_not_saved)) }
            refused == MailError.Offline -> {
                handle(refused, account, report = false)
                show(Toast(Toast.What.BlockNeedsConnection))
            }
            else -> handle(refused, account, report = true)
        }
        return
    }
    if (!answer.accept) {
        reached(account)
        loadBlocked(account)
    }
    say(answer)
    recount(account, relists = answer.accept)
    if (answer.accept) {
        // The account's filters left their mail alone while it waited. Network.
        filtersSwept -= account
        sweepFilters()
    }
}

/**
 * The toast for an answer, with Undo. While the one for the answers before it is up, one toast
 * speaks for all of them, and its Undo takes them all back.
 */
private fun AppModel.say(answer: Answered) {
    val before = answerNotice?.takeIf { it.first == _state.value.toast?.id }?.second.orEmpty()
    val answers = before + answer
    val what = when {
        answers.size > 1 -> Toast.What.SendersAnswered(answers.size, anyAccepted = answers.any { it.accept })
        answer.accept -> Toast.What.SenderAccepted(answer.name)
        else -> Toast.What.SenderRefused(answer.name)
    }
    // Six seconds, as Block sender's.
    val notice = Toast(what, durationMs = 6_000)
    show(notice) { undo(answers) }
    answerNotice = notice.id to answers
}

/**
 * Undo: the senders wait for an answer again, and accepted mail leaves the inbox. A block cannot
 * be undone offline, so Undo is offered again for those, for when the connection is back.
 */
private suspend fun AppModel.undo(answers: List<Answered>) {
    val offline = mutableListOf<Answered>()
    answers.map { answer ->
        inTurn(answer.sender, PendingAnswer(answer.rows)) { settle ->
            val (account, address) = answer.sender
            val refused = refusal { it.undoSenderAnswer(account, address) }
            settle()
            loadWaiting()
            if (refused != null) {
                handle(refused, account, report = true)
                if (refused == MailError.Offline) offline += answer
                return@inTurn
            }
            if (!answer.accept) loadBlocked(account)
            recount(account, relists = true)
        }
    }.joinAll()
    if (offline.isNotEmpty()) show(Toast(Toast.What.UnblockNeedsConnection, durationMs = Toast.TELLING_MS)) { undo(offline) }
}

/** The inbox (when it changed), the counts and the badge after an answer. Disk. */
private suspend fun AppModel.recount(accountId: String, relists: Boolean) {
    if (relists) relistInboxes(accountId)
    loadCachedCounts(accountId)
    updateBadge()
}

/** Makes an engine call; why it was refused, or null once it is done. */
private suspend fun AppModel.refusal(work: (MailEngine) -> Unit): MailError? = try {
    (host ?: return MailError.Unsupported).call(work)
    null
} catch (error: MailError) {
    error
}

/** A refusal with nothing to say of its own: not a sign-in that is gone. */
private val MailError.isAboutSettings: Boolean get() = this !is MailError.SignedOut && this !is MailError.NeedsAppPassword

// Settings

/** Whether each account's Gatekeeper is on, for Settings. Disk. */
fun AppModel.showGatekeeperSettings() {
    work.launch {
        for (account in _state.value.accounts) {
            val on = engine(account.id) { it.screenerOn(account.id) } ?: continue
            // A switch just flipped is not flipped back by what was read before it.
            if (gatekeeperSwitches[account.id]?.isActive != true) _state.update { it.copy(gatekeeperOn = it.gatekeeperOn + (account.id to on)) }
        }
    }
}

/**
 * Turns an account's Gatekeeper on, for the mail that comes from now on, or off: what waited is
 * in the inbox again. Shown at once, and put back, with why, when it could not be kept. Disk.
 */
fun AppModel.setGatekeeper(on: Boolean, accountId: String) {
    if ((_state.value.gatekeeperOn[accountId] ?: false) == on) return
    _state.update { it.copy(gatekeeperOn = it.gatekeeperOn + (accountId to on)) }
    val before: Job? = gatekeeperSwitches[accountId]
    gatekeeperSwitches[accountId] = work.launch {
        before?.join()
        if (refusal { it.setScreener(accountId, on) } != null) {
            _state.update { it.copy(gatekeeperOn = it.gatekeeperOn + (accountId to !on), alert = MailError.Worded(R.string.gatekeeper_not_saved)) }
            return@launch
        }
        gatekeeperGeneration++
        loadWaiting()
        recount(accountId, relists = !on)
    }
}
