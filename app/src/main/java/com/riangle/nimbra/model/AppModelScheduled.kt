package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.DraftMessage
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.OutgoingMessage
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.SavedDraft
import com.riangle.nimbra.core.ScheduledOutcome
import com.riangle.nimbra.core.ScheduledReport
import com.riangle.nimbra.core.ScheduledSend
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// Scheduled, as the Mac's scheduled_view.rs: what waits for its time in an account or in every
// account of the Space, and what can be done with it. The engine's list is the truth: each change
// holds [sendLaterLock], which sending what is due holds too, and looks at that list first, so a
// message is never both sent and changed. A new time is set before the old one goes: whatever
// fails, the message is still scheduled.

/** A message waiting for its time, and its account. */
data class ScheduledItem(val accountId: String, val send: ScheduledSend)

/** A scheduled message by its account and its draft's id. */
data class ScheduledKey(val accountId: String, val draftId: String)

val ScheduledItem.key: ScheduledKey get() = ScheduledKey(accountId, send.draftId)

/** What a row shows of a scheduled message's draft: who it is to (To, then Cc), its subject and how it starts. */
data class ScheduledDraft(val people: List<Person>, val subject: String, val snippet: String) {
    companion object {
        /** How much of the message a row takes, as on the Mac. */
        private const val SNIPPET = 140

        fun of(draft: DraftMessage): ScheduledDraft {
            val text = draft.body.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
            val length = text.codePointCount(0, text.length)
            return ScheduledDraft(
                people = Recipients.people(draft.to) + Recipients.people(draft.cc),
                subject = draft.subject,
                snippet = if (length > SNIPPET) text.substring(0, text.offsetByCodePoints(0, SNIPPET)) + "…" else text,
            )
        }
    }
}

/** What is scheduled in [accountId], or in every account of the Space shown (null), soonest first. */
fun AppState.scheduled(accountId: String? = null): List<ScheduledItem> =
    spaceAccounts.map { it.id }.filter { accountId == null || it == accountId }
        .flatMap { id -> scheduledSends[id].orEmpty().map { ScheduledItem(id, it) } }
        .sortedBy { it.send.atMs }

/** Where Scheduled goes among an account's mailboxes (or every account's, null): after Snoozed, else last. Null while nothing waits. */
fun AppState.scheduledPlace(accountId: String?, mailboxes: List<Mailbox>): Int? {
    if (scheduled(accountId).isEmpty()) return null
    val snoozed = mailboxes.indexOf(Mailbox.Snoozed)
    return if (snoozed < 0) mailboxes.size else snoozed + 1
}

/** Reads again what is scheduled in every account of the Space shown. Disk. */
suspend fun AppModel.loadEveryScheduled() = coroutineScope {
    for (account in _state.value.spaceAccounts) launch { loadScheduled(account.id) }
}

/** What Scheduled lists, of an account or of every one of the Space (null), as the engine keeps it. Disk. */
suspend fun AppModel.showScheduled(accountId: String?) = if (accountId == null) loadEveryScheduled() else loadScheduled(accountId)

/**
 * Reads the drafts of the scheduled messages whose rows have nothing of them yet, each once. One
 * that cannot be read keeps its row, from the list alone, and is read again another time. Network.
 */
suspend fun AppModel.readScheduled(accountId: String?) = coroutineScope {
    val unread = _state.value.scheduled(accountId).map { it.key }.filter { it !in _state.value.scheduledDrafts && it !in readingScheduled }
    readingScheduled += unread
    for ((account, keys) in unread.groupBy { it.accountId }) launch {
        try {
            for (key in keys) {
                val draft = engine(account) { it.draft(account, key.draftId) } ?: continue
                _state.update { state ->
                    // Sent, taken off or its account gone meanwhile: nothing of it is kept.
                    if (state.scheduledSends[account].orEmpty().none { it.draftId == key.draftId }) state
                    else state.copy(scheduledDrafts = state.scheduledDrafts + (key to ScheduledDraft.of(draft)))
                }
            }
        } finally {
            readingScheduled -= keys.toSet()
        }
    }
}

/** It was saved again: its row reads it anew. */
internal fun AppModel.forgetScheduledDraft(accountId: String, draftId: String) =
    _state.update { it.copy(scheduledDrafts = it.scheduledDrafts - ScheduledKey(accountId, draftId)) }

/** What became of a change to a scheduled message; a toast says it. */
enum class ScheduledChange {
    Made,
    /** It had left the list: sent, or taken off, meanwhile. */
    Gone,
    /** Send now: it could not go yet (offline, say). It stays on the list and goes as soon as it can. */
    Waiting,
    /** It is being sent right now: nothing was changed. */
    Sending,
    /** Nothing changed; an alert says why, unless Nimbra is offline. */
    Failed,
}

/** Takes a message off the Send later list; its draft stays in Drafts. Disk. */
suspend fun AppModel.cancelScheduled(scheduled: ScheduledSend, accountId: String): ScheduledChange =
    changingScheduled(accountId, scheduled) { listed ->
        engine(accountId, report = true) { it.cancelScheduled(accountId, listed.draftId) } ?: return@changingScheduled ScheduledChange.Failed
        show(Toast(Toast.What.ScheduleCancelled))
        ScheduledChange.Made
    }

/** Change time: the message goes at [atMs] instead, which is ahead. Network. */
suspend fun AppModel.changeScheduled(scheduled: ScheduledSend, accountId: String, atMs: Long): ScheduledChange {
    if (atMs <= upkeep.now()) return ScheduledChange.Failed
    val change = changingScheduled(accountId, scheduled) { listed ->
        val moved = engine(accountId, report = true) { it.scheduleAgain(accountId, listed.draftId, atMs) } ?: return@changingScheduled ScheduledChange.Failed
        reached(accountId)
        show(Toast(Toast.What.Rescheduled(moved.atMs)))
        ScheduledChange.Made
    }
    if (change == ScheduledChange.Failed && _state.value.isOffline) show(Toast(Toast.What.ScheduleNotSaved))
    return change
}

/**
 * Send now: the message is due at once and sent as any that is, so the engine's own guard against
 * sending one twice holds, and one that cannot go keeps its place. Network.
 */
suspend fun AppModel.sendScheduledNow(scheduled: ScheduledSend, accountId: String): ScheduledChange {
    val change = changingScheduled(accountId, scheduled, isSending = true) { listed ->
        val now = upkeep.now()
        val due = if (listed.atMs <= now) listed else {
            engine(accountId, report = true) { it.scheduleAgain(accountId, listed.draftId, now) } ?: return@changingScheduled ScheduledChange.Failed
        }
        val reports = sendDue(accountId).orEmpty()
        scheduledReported(reports)
        if (reports.any { it.draftId == due.draftId && it.outcome is ScheduledOutcome.Gone }) return@changingScheduled ScheduledChange.Gone
        val left = engine(accountId) { engine -> engine.scheduledSends(accountId).any { it.draftId == due.draftId } }
        if (left == false) ScheduledChange.Made else ScheduledChange.Waiting
    }
    if (change == ScheduledChange.Waiting || change == ScheduledChange.Failed) {
        show(Toast(Toast.What.StaysScheduled(scheduled.subject), durationMs = Toast.TELLING_MS))
    }
    return change
}

/**
 * Runs [change] on a scheduled message as the engine lists it, while nothing is being sent, and
 * reads the list again. Once begun it finishes, whatever screen asked for it. One being sent
 * already is refused at once; [isSending]: this change sends it.
 */
private suspend fun AppModel.changingScheduled(
    accountId: String,
    scheduled: ScheduledSend,
    isSending: Boolean = false,
    change: suspend (ScheduledSend) -> ScheduledChange,
): ScheduledChange = withContext(NonCancellable) {
    val key = ScheduledKey(accountId, scheduled.draftId)
    if (key in _state.value.sendingScheduled) {
        show(Toast(Toast.What.BeingSent))
        return@withContext ScheduledChange.Sending
    }
    if (isSending) _state.update { it.copy(sendingScheduled = it.sendingScheduled + key) }
    val result = try { sendLaterLock.withLock {
        var isTold = false
        // A send an earlier run was cut short in may have gone: only the engine knows, by the
        // draft's id, and says so as it sends what is due. A change would lose track of it.
        if (scheduled.atMs <= upkeep.now() && accountId !in host?.sendLaterChecked.orEmpty()) {
            val reports = sendDue(accountId)
            if (reports == null) {
                show(Toast(Toast.What.StaysScheduled(scheduled.subject), durationMs = Toast.TELLING_MS))
                return@withLock ScheduledChange.Failed
            }
            scheduledReported(reports)
            isTold = reports.any { it.draftId == scheduled.draftId }
        }
        val list = engine(accountId, report = true) { it.scheduledSends(accountId) } ?: return@withLock ScheduledChange.Failed
        val listed = list.firstOrNull { it.draftId == scheduled.draftId }
        if (listed == null) {
            // Unless what became of it was just said.
            if (!isTold) show(Toast(Toast.What.NoLongerScheduled))
            return@withLock ScheduledChange.Gone
        }
        change(listed)
    } } finally {
        if (isSending) _state.update { it.copy(sendingScheduled = it.sendingScheduled - key) }
    }
    loadScheduled(accountId)
    checkHeldSends(accountId, inBackground = false)
    result
}

/**
 * Sends what is due in the account; null when it could not be asked, or one of them is being
 * written, or closed and not saved yet: the engine sends all that is due or nothing, and would
 * send it as it was before, for the person to send again. They go once it is closed and saved.
 * Only under [sendLaterLock]. Network.
 */
internal suspend fun AppModel.sendDue(accountId: String): List<ScheduledReport>? {
    val now = upkeep.now()
    val listed = engine(accountId) { it.scheduledSends(accountId) } ?: return null
    // What comes due in the minute a call to the server may take counts too.
    val soon = listed.filter { it.atMs <= now + DUE_SOON_MS }.map { it.draftId }.toSet()
    if (isWriting(accountId, soon, now + DUE_SOON_MS) || (soon.isNotEmpty() && hasEditsOnDisk(accountId, soon, now + DUE_SOON_MS))) return null
    // What comes due as the engine starts is sent too.
    val due = listed.filter { it.atMs <= now + 5_000 }.map { ScheduledKey(accountId, it.draftId) }
    _state.update { it.copy(sendingScheduled = it.sendingScheduled + due) }
    return try {
        engine(accountId) { it.sendDueWithReport(accountId) }?.also { host?.sendLaterChecked?.add(accountId) }
    } finally {
        _state.update { it.copy(sendingScheduled = it.sendingScheduled - due.toSet()) }
    }
}

private const val DUE_SOON_MS = 60_000L

/**
 * Whether a message in Compose, or closed with a save still out or to come, is one of the drafts
 * [due], or goes by itself by [by]: a save out may just have given it another id.
 */
private fun AppModel.isWriting(accountId: String, due: Set<String>, by: Long): Boolean =
    (listOfNotNull(_state.value.composer) + closingComposers + unsavedComposers + heldDrafts).any {
        it.from == accountId && (it.draftId in due || (it.isScheduled && (it.scheduledAt ?: 0) <= by))
    }

/**
 * The same of what an earlier run kept and this one has not read back ([restoreHeldDrafts]), as
 * in a background refresh with no screen. Any that cannot be read now may be one of them. Disk,
 * Keystore.
 */
private suspend fun AppModel.hasEditsOnDisk(accountId: String, due: Set<String>, by: Long): Boolean {
    val store = heldDraftStore ?: return false
    if (areHeldDraftsRestored) return false
    val kept = withContext(store.dispatcher) { store.load() }
    return !kept.isWhole || kept.drafts.any {
        it.account == accountId && (it.draftId in due || (it.scheduledAt != null && !it.isOffSchedule && it.scheduledAt <= by))
    }
}

/** The draft saved again for [atMs], then its old time taken off when the save gave it another id (IMAP, JMAP). */
private fun MailEngine.scheduleAgain(accountId: String, draftId: String, atMs: Long): ScheduledSend =
    replacingSchedule(accountId, draftId) { scheduleSend(accountId, draft(accountId, draftId).asKept, draftId, atMs) }

/** [schedule]s the message of [draftId] anew; its old time goes when the draft has another id since. */
internal fun MailEngine.replacingSchedule(accountId: String, draftId: String, schedule: () -> ScheduledSend): ScheduledSend {
    val made = schedule()
    if (made.draftId == draftId) return made
    try {
        cancelScheduled(accountId, draftId)
    } catch (error: Exception) {
        // Rather once, at its old time, than twice.
        try {
            cancelScheduled(accountId, made.draftId)
        } catch (_: Exception) {
        }
        throw error
    }
    return made
}

/** A saved draft exactly as it is, as the engine itself sends one: nothing of it is rebuilt. */
private val DraftMessage.asKept: OutgoingMessage
    get() = OutgoingMessage(
        to = to, cc = cc, bcc = bcc, subject = subject,
        body = quoted?.let { "$body\n\n$it" } ?: body,
        html = html, files = emptyList(), kept = attachments, reply = reply, from = from, protection = protection,
    )

// A scheduled draft opened and sent from Compose

/**
 * Hands the message of [draftId] to the engine from Compose with [work], which is told the draft
 * when it is scheduled: its schedule then goes with it, so it cannot go a second time at its
 * time. [isScheduled]: it was when it was opened. Null when it left the list meanwhile: it was sent.
 */
internal suspend fun <T : Any> AppModel.usingDraft(accountId: String, draftId: String?, isScheduled: Boolean, work: (MailEngine, scheduled: String?) -> T): T? {
    val host = host ?: throw MailError.NotFound
    if (draftId == null || (!isScheduled && _state.value.scheduledSends[accountId].orEmpty().none { it.draftId == draftId })) {
        return host.call { work(it, null) }
    }
    return sendLaterLock.withLock {
        host.call { engine -> if (engine.scheduledSends(accountId).none { it.draftId == draftId }) null else work(engine, draftId) }
    }
}

/** What opening a scheduled message found: its draft and its time, or null when it had left the list. */
private class Scheduled(val draft: DraftMessage, val atMs: Long)

/**
 * Opens a scheduled message in Compose; it keeps its time as it is saved, and Send sends it now.
 * One sent or taken off meanwhile is not opened. [thread]: its row in Drafts, from there. Network.
 */
fun AppModel.openScheduledDraft(accountId: String, draftId: String, thread: ThreadKey? = null) {
    val key = ScheduledKey(accountId, draftId)
    if (key in _state.value.sendingScheduled) return show(Toast(Toast.What.BeingSent))
    work.launch {
        // Closed a moment ago: its last save may make another draft of it.
        val closing = closingComposers.firstOrNull { it.from == accountId && it.draftId == draftId }
        while (closing != null && closing in closingComposers) composeSleep(200)
        val id = closing?.draftId ?: draftId
        fun isIt(composer: Composer) = composer.from == accountId && composer.draftId == id
        // Closed with edits still to be saved: those, not what was saved before them.
        (unsavedComposers + heldDrafts).firstOrNull(::isIt)?.let { unsaved ->
            unsavedComposers.removeAll { it.id == unsaved.id }
            heldDrafts.removeAll { it.id == unsaved.id }
            present(unsaved)
            unsaved.scheduledAt?.let { unsaved.notice = Words.At(R.string.scheduled_draft_opened, it) }
            loadSecurity(unsaved)
            return@launch
        }
        // Until it is in Compose nothing due is sent, so it is either sent or opened.
        val isListed = sendLaterLock.withLock {
            // Tapped twice.
            if (_state.value.composer?.let(::isIt) == true) return@launch
            val host = host ?: return@launch
            val opened = try {
                host.call { engine ->
                    val send = engine.scheduledSends(accountId).firstOrNull { it.draftId == id }
                    send?.let { Scheduled(engine.draft(accountId, id), it.atMs) }
                }
            } catch (error: MailError) {
                if (!isDraftGone(error)) {
                    handle(error, accountId, report = true)
                    return@launch
                }
                // Sent or deleted elsewhere: nothing is left to go.
                engine(accountId) { it.cancelScheduled(accountId, id) }
                loadScheduled(accountId)
                show(Toast(Toast.What.DraftGone))
                return@launch
            }
            if (opened != null) {
                reached(accountId)
                openDraft(opened.draft, thread ?: ThreadKey(accountId, opened.draft.threadId), scheduledAt = opened.atMs)
            }
            opened != null
        }
        if (isListed) return@launch
        show(Toast(Toast.What.NoLongerScheduled))
        loadScheduled(accountId)
    }
}

/** What the engine will not schedule, or save, of the message as it is: no recipient, too large, or it cannot be protected as it asks. */
private fun refusesMessage(error: MailError, message: OutgoingMessage) =
    error is MailError.Invalid || error is MailError.Protection || (error == MailError.SecretStore && message.protection != null)

/**
 * Saves a composer's message over its draft; a scheduled one keeps its time, on the draft's new
 * id where a save gives it one (IMAP, JMAP). One the engine will not schedule as it is now comes
 * off the schedule first and is then saved as a draft like any other, its time remembered: the
 * next save that can be scheduled puts it back, unless that time has passed, as it never goes
 * late by itself. One that went at its time all the same is saved as a new draft. Network.
 */
internal suspend fun AppModel.saveKeepingTime(composer: Composer, accountId: String, draftId: String?, message: OutgoingMessage): SavedDraft {
    val host = host ?: throw MailError.NotFound
    val atMs = composer.scheduledAt ?: return host.call { it.saveDraft(accountId, draftId, message) }
    return sendLaterLock.withLock {
        val isListed = draftId != null && host.call { engine -> engine.scheduledSends(accountId).any { it.draftId == draftId } }
        val wasOff = composer.isOffSchedule
        if (!isListed && !wasOff) {
            sentAtItsTime(composer)
            return@withLock host.call { it.saveDraft(accountId, null, message) }
        }
        if (wasOff && atMs <= upkeep.now()) {
            val saved = host.call { engine ->
                if (isListed) engine.cancelScheduled(accountId, draftId)
                engine.saveDraft(accountId, draftId, message)
            }
            composer.scheduledAt = null
            composer.isOffSchedule = false
            if (composer.isClosed) {
                show(Toast(Toast.What.NotScheduled(composer.subject), durationMs = Toast.TELLING_MS))
            } else {
                composer.notice = Words.Resource(R.string.no_longer_scheduled)
            }
            return@withLock saved
        }
        try {
            val made = host.call { engine ->
                val schedule = { engine.scheduleSend(accountId, message, draftId, atMs) }
                if (isListed) engine.replacingSchedule(accountId, draftId, schedule) else schedule()
            }
            composer.listedRecipients = Recipients.named(message.to, message.cc, message.bcc)
            when {
                // From changed meanwhile: this draft is about to be deleted, and must not go before.
                composer.from != accountId -> host.call { it.cancelScheduled(accountId, made.draftId) }
                // Someone was taken out while it was saved, still in what was just scheduled.
                !composer.recipients.containsAll(composer.listedRecipients) -> takeOff(composer, accountId, made.draftId)
                else -> {
                    composer.isOffSchedule = false
                    if (wasOff && composer.notice == null) composer.notice = Words.At(R.string.scheduled_draft_opened, atMs)
                    if (composer.notice == notCancelled) composer.notice = null
                }
            }
            SavedDraft(made.draftId, "", "")
        } catch (error: MailError) {
            if (!refusesMessage(error, message)) throw error
            if (isListed) {
                // Off first, whatever happens next: a save may also move the schedule to the draft it makes.
                try {
                    host.call { it.cancelScheduled(accountId, draftId) }
                } catch (kept: MailError) {
                    composer.notice = notCancelled
                    throw kept
                }
                composer.isOffSchedule = true
                composer.listedRecipients = emptySet()
            }
            if (!composer.isClosed && composer.notice == null) composer.notice = Words.Resource(R.string.not_scheduled_as_it_is)
            host.call { it.saveDraft(accountId, draftId, message) }
        }
    }
}

private val notCancelled = Words.Resource(R.string.schedule_not_cancelled)

/**
 * Takes what is scheduled of a message being written off at once, its time remembered for the
 * next save ([saveKeepingTime]): it must not go as it was. Not held up by a save still out,
 * which sees it and does the same with what it lists; nothing due is sent meanwhile, as it is
 * open ([sendDue]). When it cannot be taken off that is said, and the next save tries again. Disk.
 */
internal suspend fun AppModel.takeOffSchedule(composer: Composer) {
    takeOff(composer, composer.from, composer.draftId ?: return)
    loadScheduled(composer.from)
}

private suspend fun AppModel.takeOff(composer: Composer, accountId: String, draftId: String) {
    composer.isOffSchedule = true
    val wasListed = withContext(NonCancellable) {
        engine(accountId) { engine ->
            engine.scheduledSends(accountId).any { it.draftId == draftId }.also { if (it) engine.cancelScheduled(accountId, draftId) }
        }
    }
    when {
        wasListed == null -> {
            composer.isOffSchedule = false
            composer.notice = notCancelled
        }
        // It went all the same: never scheduled again by itself.
        !wasListed && !composer.isSaving -> sentAtItsTime(composer)
        else -> composer.listedRecipients = emptySet()
    }
}

/** Takes a composer's draft off the schedule, for another From. False when it could not be, which is said: it is still there. Disk. */
internal suspend fun AppModel.unschedule(composer: Composer): Boolean {
    val account = composer.from
    val draft = composer.draftId
    if (composer.scheduledAt != null && draft != null) {
        sendLaterLock.withLock { engine(account, report = true) { it.cancelScheduled(account, draft) } } ?: return false
        loadScheduled(account)
    }
    composer.scheduledAt = null
    composer.isOffSchedule = false
    return true
}

/** Send took the message off the schedule and then could not have it: it goes back on, with what is written now. */
internal fun AppModel.putBackOnSchedule(composer: Composer) {
    val key = ScheduledKey(composer.from, composer.draftId ?: return)
    composer.scheduledAt = composer.scheduledAt
        ?: _state.value.scheduledSends[key.accountId].orEmpty().firstOrNull { it.draftId == key.draftId }?.atMs ?: return
    composer.isOffSchedule = true
    composer.savedEdits = composer.edits - 1
    work.launch { withContext(NonCancellable) { saveDraft(composer) } }
}

/** Closed as something that cannot go by itself: it is only in Drafts, and that is said. */
internal fun AppModel.tellNotScheduled(composer: Composer) {
    if (composer.scheduledAt == null || !composer.isOffSchedule || (composer.isDirty && composer.hasContent)) return
    composer.scheduledAt = null
    composer.isOffSchedule = false
    show(Toast(Toast.What.NotScheduled(composer.subject), durationMs = Toast.TELLING_MS))
}

/** Deletes a draft, off Send later first when it may be on it. Network. */
internal suspend fun AppModel.deleteDraft(accountId: String, draftId: String, isScheduled: Boolean) {
    if (!isScheduled && _state.value.scheduledSends[accountId].orEmpty().none { it.draftId == draftId }) {
        engine(accountId) { it.deleteDraft(accountId, draftId) }
        return
    }
    sendLaterLock.withLock {
        engine(accountId) {
            it.cancelScheduled(accountId, draftId)
            it.deleteDraft(accountId, draftId)
        }
    }
    loadScheduled(accountId)
}
