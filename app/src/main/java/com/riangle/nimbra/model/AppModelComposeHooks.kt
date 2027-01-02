package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.Alias
import com.riangle.nimbra.core.DraftMessage
import com.riangle.nimbra.core.MailTemplate
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ScheduledOutcome
import com.riangle.nimbra.core.ScheduledReport
import com.riangle.nimbra.engine.MailError
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

// What other areas call to write and send (iOS: AppModel+ComposeHooks.swift): the Thread
// screen (`startAnswer`, `startUnsubscribe`), Drafts (`openDraft`), the tab bar
// (`startCompose`), links (`openMailto`), and the background work (`catchUpOutbox`,
// `outboxDeadline`). The rest is in AppModelCompose and AppModelSending.

// Opening the composer

/**
 * A new, empty message from the account shown, from Gmail's default address (as in Gmail),
 * with that address's signature. From the Compose button beside the tab bar; from Mailboxes ›
 * Templates, with a [template]'s subject and text in it.
 */
fun AppModel.startCompose(template: MailTemplate? = null) {
    val from = _state.value.defaultFrom ?: return
    work.launch {
        val composer = Composer(Composer.Kind.New, from, functions)
        composer.alias = _state.value.account(from)?.newMessageAlias
        composer.signature = startingSignature(from, composer.alias)
        composer.applyAlwaysBcc(_state.value.alwaysBcc(from))
        startProtected(composer)
        if (template != null) {
            composer.subject = template.subject
            composer.template = template.html
        }
        present(composer)
    }
}

/**
 * Answers a thread's latest message (Reply, Reply all, Forward, Forward as attachment, from
 * 03 · Thread): who it goes to, the subject, the quote, a forward's files and the account's
 * default signature come from the engine. The composer opens once they are there; a failure
 * shows in an alert.
 */
fun AppModel.startAnswer(answer: Answer, to: ThreadKey) {
    work.launch {
        val state = _state.value
        val date = state.opened[to]?.latest?.timestampMs ?: state.thread(to)?.timestampMs ?: now()
        val dateText = answerDate.format(Instant.ofEpochMilli(date).atZone(ZoneId.systemDefault()))
        // What it answers is read again: an answer to encrypted mail is encrypted from the start,
        // and one whose conversation cannot be read does not start.
        val (started, asked) = engine(to.accountId, report = true) {
            val started = it.startAnswer(to.accountId, to.threadId, answer.kind, dateText)
            // From one message's row, that message alone is answered, whatever came after it.
            started to answerProtection(it.threadOf(to).messages)
        } ?: return@launch
        val composer = Composer(answer.composerKind, to.accountId, functions)
        composer.answers = to
        composer.to = started.to
        // Reply-all keeps who was on Cc, and on the account's own message who was on Bcc.
        composer.cc = started.cc
        composer.bcc = started.bcc
        composer.showsCcBcc = started.cc.isNotEmpty() || started.bcc.isNotEmpty()
        composer.subject = started.subject
        composer.quoted = started.quoted
        composer.kept = started.kept
        composer.reply = started.reply
        composer.signature = started.signature?.let { Composer.Signature(it) }
        // From the alias the answered message was sent to, as on the Mac.
        composer.alias = _state.value.account(to.accountId)?.alias(started.from)
        composer.applyAlwaysBcc(_state.value.alwaysBcc(to.accountId))
        composer.protection = asked
        startProtected(composer)
        present(composer)
    }
}

/** Reads what the account's new messages ask for; one it cannot be read for says so, and is not saved or sent until it is. */
private suspend fun AppModel.startProtected(composer: Composer) {
    ensureProtection(composer)?.let { composer.notice = refusal(it, composer.from) }
}

/** The answered message's date, as the quote's "On … wrote:" line says it. */
private val answerDate: DateTimeFormatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)

/**
 * Opens the draft in a Drafts thread to go on writing it, from the server (never a kept copy,
 * so it is what was last saved). One saved here is asked for by its draft id, as its thread
 * may have just changed ([followDraft]). A draft that is gone (sent, discarded or trashed
 * elsewhere) takes its row out of Drafts, which is listed again, rather than leaving a row that
 * opens nothing.
 */
fun AppModel.openDraft(thread: ThreadKey) {
    val host = host ?: return
    work.launch {
        val byId = savedDrafts[thread]
        val (draft, isScheduled) = try {
            host.call { engine ->
                val draft = if (byId != null) engine.draft(thread.accountId, byId) else engine.draftForThread(thread.accountId, thread.threadId)
                draft to engine.scheduledSends(thread.accountId).any { it.draftId == draft.id }
            }
        } catch (error: MailError) {
            if (!isDraftGone(error)) {
                handle(error, thread.accountId, report = true)
                return@launch
            }
            reached(thread.accountId)
            if (byId != null) forgetDraft(byId)
            _state.update { state ->
                state.copy(
                    listings = state.listings.mapValues { (key, listing) ->
                        if (key.accountId == thread.accountId && key.mailbox == Mailbox.Drafts) {
                            listing.copy(threads = listing.threads.filter { it.id != thread.threadId })
                        } else {
                            listing
                        }
                    },
                )
            }
            show(Toast(Toast.What.DraftGone))
            refreshDrafts(thread.accountId)
            return@launch
        }
        reached(thread.accountId)
        // One that is to go by itself is opened as from Scheduled, so it cannot go meanwhile.
        if (isScheduled) openScheduledDraft(thread.accountId, draft.id, thread) else openDraft(draft, thread)
    }
}

/** Opens a draft just read to go on writing it; [thread]: its row in Drafts; [scheduledAt]: when it goes by itself. */
internal suspend fun AppModel.openDraft(draft: DraftMessage, thread: ThreadKey, scheduledAt: Long? = null): Composer {
    val composer = Composer.draft(draft, thread.accountId, functions)
    composer.alias = _state.value.account(thread.accountId)?.alias(draft.from?.address)
    composer.isKeptDraft = true
    composer.scheduledAt = scheduledAt
    if (scheduledAt != null) composer.notice = Words.At(R.string.scheduled_draft_opened, scheduledAt)
    composer.recognizeAlwaysBcc(_state.value.alwaysBcc(thread.accountId))
    if (scheduledAt != null) composer.listedRecipients = composer.recipients
    composer.savedChips = composer.chips
    composer.listedAs = thread
    composer.inDraftsAt = now()
    composer.signature?.let { signature ->
        // Its id, when it is one of the account's signatures as they are now.
        val known = signatures(thread.accountId)
        // One with a picture comes back with the picture itself in it.
        val same = known.firstOrNull { it.html == signature.html }
            ?: known.firstOrNull { SignaturePictures.SCHEME in it.html && signatureShown(it.html) == signature.html }
        composer.signature = signature.copy(id = same?.id)
    }
    loadSecurity(composer)
    present(composer)
    return composer
}

/** The engine found no draft for the thread: core's `DraftGone`, which arrives as `NotFound` or as its own words. */
fun isDraftGone(error: MailError): Boolean = when (error) {
    MailError.NotFound -> true
    is MailError.Failed -> error.reason.contains("That draft is no longer in Gmail.")
    else -> false
}

/**
 * A `mailto:` link (tapped in a message, or another app's) as a new message. False when it is
 * not one, or there is no account to write from yet. Its `from=` picks From only when it is one
 * of the user's own accounts that is on, or an alias of one ([AppState.ownSender]): a link is
 * anyone's, so any other address leaves From as it would be.
 */
fun AppModel.openMailto(link: String): Boolean {
    val state = _state.value
    if (state.phase != Phase.SignedIn) return false
    val default = state.defaultFrom ?: return false
    val mailto = functions.parseMailto(link) ?: return false
    val asked = state.ownSender(mailto.from)
    val from = asked?.first ?: default
    val composer = Composer.mailto(mailto, from, functions)
    val alias = if (asked != null) asked.second else state.account(from)?.newMessageAlias
    composer.alias = alias
    composer.applyAlwaysBcc(state.alwaysBcc(from))
    present(composer)
    work.launch {
        val signature = startingSignature(from, alias)
        if (composer.signature == null && composer.from == from && composer.alias == alias) composer.signature = signature
        startProtected(composer)
    }
    return true
}

/**
 * The account, and its alias, that sends from [address] ("Name <address>" too): an account's own
 * address first, then an alias, the default account's before another's. Null when it is none of
 * the accounts that are on.
 */
fun AppState.ownSender(address: String?): Pair<String, Alias?>? {
    val asked = address?.let(Recipients::address)?.takeIf { it.isNotEmpty() } ?: return null
    accounts.firstOrNull { it.email.equals(asked, ignoreCase = true) }?.let { return it.id to null }
    return accounts.sortedByDescending { it.id == defaultFrom }.firstNotNullOfOrNull { account -> account.alias(asked)?.let { account.id to it } }
}

/**
 * Leaving a mailing list by mail, as the Mac does: a prepared message to the list's address,
 * from the account the mail came to, with exactly the subject and text the list asked for and
 * no signature (a program reads it). It opens in the composer for the person to send; never
 * into a message being written, which would gain the list as a recipient.
 */
fun AppModel.startUnsubscribe(to: String, subject: String, body: String, accountId: String) {
    if (_state.value.composer != null) {
        show(Toast(Toast.What.FinishWriting, durationMs = Toast.TELLING_MS))
        return
    }
    val composer = Composer(Composer.Kind.New, accountId, functions)
    composer.to = Recipients.chips(to, functions::isEmailAddress)
    composer.subject = subject
    composer.text = body
    composer.written = if (body.isEmpty()) "<div><br></div>" else functions.textToHtml(body)
    composer.signature = null
    composer.applyAlwaysBcc(_state.value.alwaysBcc(accountId))
    // Exactly what the list asked for: no key with it.
    composer.wantsKey = false
    present(composer)
    work.launch { startProtected(composer) }
}

// The outbox, for the background work

/**
 * Catches every account up: what an earlier run left (`unsent`), Send later that is due
 * (`sendDueWithReport`), then what waited for the connection (`catchUp`). Messages closed
 * unsaved are saved first ([saveHeldDrafts]). Safe to call often:
 * from the front (`stayOnTime`) and from a background refresh (`runBackgroundRefresh`,
 * [inBackground]).
 */
suspend fun AppModel.catchUpOutbox(inBackground: Boolean = false) {
    // Signed in, or a background refresh's model, which lists the accounts without starting.
    if (_state.value.accounts.isEmpty()) return
    if (!inBackground) {
        restoreHeldDrafts()
        offerKept()
    }
    for (account in _state.value.accounts.map { it.id }) {
        saveHeldDrafts(account, inBackground)
        pickUpUnsent(account)
        // Never while one of them is being taken off to be opened (openHeldSend).
        val reports = sendLaterLock.withLock { sendDue(account) } ?: emptyList()
        scheduledReported(reports)
        loadPendingWork(account)
        loadScheduled(account)
        checkHeldSends(account, inBackground)
        val state = _state.value
        if ((state.waitingMessages[account] ?: 0) <= 0 && (state.queuedChanges[account] ?: 0) <= 0) continue
        val done = engine(account) { it.catchUp(account) } ?: continue
        reached(account)
        loadPendingWork(account)
        if (done.done || done.sent > 0u || done.movedToDrafts.isNotEmpty()) {
            // `done.sentCopy`, when not in Sent yet, is a quiet note in the same toast.
            show(Toast(Toast.What.BackOnline(done), durationMs = Toast.TELLING_MS))
        }
    }
}

/**
 * What became of the send-later messages that left the list, in one toast, what asks for a look
 * first. One whose draft is gone is never said to be sent. One whose server never answered may
 * have gone: it is never sent again by itself and stays in Drafts, so the toast asks to check
 * Sent first, once (it is off the list after). Those sent have a note when a copy is not in
 * Sent yet.
 */
internal fun AppModel.scheduledReported(reports: List<ScheduledReport>) {
    val gone = reports.filter { it.outcome is ScheduledOutcome.Gone }
    val unknown = reports.filter { it.outcome is ScheduledOutcome.Unknown }
    val sent = reports.mapNotNull { it.outcome as? ScheduledOutcome.Sent }
    val copy = mostWorthTelling(sent.map { it.sentCopy })
    val parts = buildList {
        gone.forEach { add(Toast.What.ScheduledGone(it.subject)) }
        if (unknown.size == 1) add(Toast.What.MaybeSent(unknown[0].subject, inDrafts = true))
        if (unknown.size > 1) add(Toast.What.ScheduledMaybeSent(unknown.size))
        if (sent.isNotEmpty()) add(Toast.What.ScheduledSent(sent.size, copy))
    }
    when {
        parts.isEmpty() -> Unit
        gone.isEmpty() && unknown.isEmpty() -> show(sentToast(parts[0], copy))
        else -> show(Toast(parts.singleOrNull() ?: Toast.What.ScheduledOutcomes(parts), durationMs = Toast.TELLING_MS))
    }
}

/**
 * The soonest time anything waits for (ms since 1970): a send later, or the next retry while a
 * message waits for the connection. For background work's earliest start.
 */
suspend fun AppModel.outboxDeadline(): Long? {
    var soonest: Long? = null
    for (account in _state.value.accounts.map { it.id }) {
        val next = engine(account) { it.pendingWork(account) }?.nextDeadlineMs ?: continue
        soonest = minOf(soonest ?: next, next)
    }
    return soonest
}
