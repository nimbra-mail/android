package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.Alias
import com.riangle.nimbra.core.DraftState
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.SavedDraft
import com.riangle.nimbra.core.SignatureInfo
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Writing (iOS: AppModel+Compose.swift): a new message, an answer (Reply, Reply all, Forward),
// a saved draft or a `mailto:` link opens the composer (`AppState.composer`, shown over the
// tabs by the root). Drafts save themselves once typing pauses, as on the Mac. Sending is
// AppModelSending; what other areas call is in AppModelComposeHooks.

/**
 * The account a new message is from: the one the inbox shows (always in the Space shown),
 * else the Space's default ([AppState.spaceDefaultAccount]), else the default.
 */
val AppState.defaultFrom: String?
    get() = accountId ?: spaceDefaultAccount ?: accounts.firstOrNull { it.isDefault }?.id ?: accounts.firstOrNull()?.id

// Opening

/** Shows a composer; one that was open is kept as a draft. */
fun AppModel.present(composer: Composer) {
    val open = _state.value.composer
    // One composer at a time: what was open is kept as a draft.
    if (open != null && open.id != composer.id) close(open)
    composer.isClosed = false
    composer.isOffered = false
    // On disk as closed, perhaps: written down again as open when Nimbra leaves the front.
    composer.keptEdits = null
    _state.update { it.copy(composer = composer) }
}

// Closing

/**
 * Closes the composer; what was written is still saved to Drafts, and Drafts shows it at once
 * (also when it was saved in the background while typing).
 */
fun AppModel.close(composer: Composer) {
    if (_state.value.composer?.id == composer.id) _state.update { it.copy(composer = null) }
    draftSaves.remove(composer.id)?.cancel()
    if (composer.isSending) return
    composer.isClosed = true
    closingComposers += composer
    work.launch {
        try {
            if (composer.isDirty) saveDraft(composer)
            // A save still out finishes first, so Drafts lists what it saved.
            while (composer.isSaving) composeSleep(200)
            forgetIfSaved(composer)
            // Not saved: it is kept until it can be, or comes back to be fixed (AppModelHeldDrafts).
            keepUnsaved(composer)
            tellNotScheduled(composer)
        } finally {
            closingComposers -= composer
        }
        showUnsaved()
        if (composer.draftId == null) return@launch
        refreshDrafts(composer.from)
    }
}

/** Lists the account's Drafts again where it is shown, so a draft's row has what was last saved. Network. */
internal suspend fun AppModel.refreshDrafts(accountId: String) {
    for (key in _state.value.listings.keys.filter { it.accountId == accountId && it.mailbox == Mailbox.Drafts }) {
        refresh(key)
    }
}

/** Closes the composer and deletes its draft. */
fun AppModel.discard(composer: Composer) {
    if (_state.value.composer?.id == composer.id) _state.update { it.copy(composer = null) }
    draftSaves.remove(composer.id)?.cancel()
    composer.resave = false
    unsavedComposers.removeAll { it.id == composer.id }
    forgetHeld(composer)
    // Until it is deleted it counts as being written: it does not go by itself meanwhile.
    closingComposers += composer
    work.launch {
        try {
            // A save that is out finishes first, so its draft is the one deleted.
            while (composer.isSaving) composeSleep(200)
            val draft = composer.draftId ?: return@launch
            forgetDraft(draft)
            deleteDraft(composer.from, draft, composer.isScheduled)
        } finally {
            closingComposers -= composer
        }
    }
    showUnsaved()
}

/** Forgets a draft saved here ([followDraft]) once it is sent or discarded: no row opens it by its id any more. */
fun AppModel.forgetDraft(draft: String) {
    savedDrafts.entries.removeAll { it.value == draft }
}

// Drafts that save themselves

/**
 * Something in the composer changed: its draft is saved once typing pauses (longer with
 * attachments, which make every save an upload), as on the Mac.
 */
fun AppModel.composerChanged(composer: Composer) {
    composer.changed()
    composer.notice = null
    dropStaleBlock(composer)
    // Its page's last words came after it closed: saved now, not after a pause.
    if (composer.isClosed) return close(composer)
    // They came after Nimbra left the front, where Android may stop it at any time.
    if (inBackground) work.launch { keepAsWritten(composer) }
    val pause = if (composer.files.isEmpty() && composer.kept.isEmpty()) 2_500L else 10_000L
    draftSaves.remove(composer.id)?.cancel()
    // A scheduled one must not go to someone taken out, whatever happens to Nimbra: at once.
    val isUrgent = composer.scheduledAt != null && (composer.hasLostRecipient || composer.chips != composer.savedChips)
    draftSaves[composer.id] = work.launch {
        if (!isUrgent) composeSleep(pause)
        // Once begun, a save finishes: the engine's call cannot be taken back halfway.
        withContext(NonCancellable) { saveDraft(composer) }
    }
}

/**
 * Saves the composer's message to its account's Drafts, new or over its draft. [explicit]
 * saves even what has not changed. One that asks to be signed or encrypted is saved so (the
 * engine encrypts it for its writer alone) or not at all, and the composer says why.
 */
suspend fun AppModel.saveDraft(composer: Composer, explicit: Boolean = false) {
    saveDraftNow(composer, explicit)
    keepAfterSave(composer)
}

private suspend fun AppModel.saveDraftNow(composer: Composer, explicit: Boolean = false) {
    if (composer.isSending) return
    // Before all else, also a save still out: what is on the schedule goes to someone taken out.
    if (composer.hasLostRecipient) takeOffSchedule(composer)
    if (composer.isSending) return
    if (composer.isSaving) {
        composer.resave = true
        return
    }
    if (!explicit && !(composer.isDirty && composer.hasContent)) return
    composer.isSaving = true
    composer.resave = false
    composer.saveRefused = null
    composer.savedChips = composer.chips
    ensureProtection(composer)?.let { error ->
        handle(error, composer.from, report = false)
        if (composer.isScheduled && (error is MailError.Protection || error == MailError.SecretStore)) takeOffSchedule(composer)
        draftNotSaved(error, composer)
        return
    }
    val account = composer.from
    val message = composer.outgoing
    val draftId = composer.draftId
    val edits = composer.edits
    val saved = try {
        saveKeepingTime(composer, account, draftId, message)
    } catch (error: MailError) {
        handle(error, account, report = false)
        if (error is MailError.Protection || (error == MailError.SecretStore && message.protection != null)) {
            draftNotSaved(error, composer)
            return
        }
        if (composer.scheduledAt != null) loadScheduled(account)
        // Tried again as it changes, and said if it closes unsaved ([keepUnsaved]).
        composer.saveRefused = error
        null
    }
    composer.isSaving = false
    if (saved != null) {
        reached(account)
        if (composer.from != account) {
            // From changed while it was saving: that draft is in the other account's Drafts.
            // Delete it there; the next save is from the account picked.
            val wasScheduled = composer.scheduledAt != null
            work.launch { deleteDraft(account, saved.id, wasScheduled) }
            composer.scheduledAt = null
            composer.isOffSchedule = false
            composer.draftId = null
            composer.resave = true
        } else {
            composer.draftId = saved.id
            composer.savedEdits = maxOf(composer.savedEdits, edits)
            composer.inDraftsAt = now()
            followDraft(saved, composer)
            if (!composer.isDirty) forgetHeld(composer)
            if (composer.scheduledAt != null) {
                forgetScheduledDraft(account, saved.id)
                loadScheduled(account)
            }
        }
        // Changed since: what is on disk may name no draft, or another. Said there now, or a
        // launch after this would save it as one more.
        if (composer.heldAs != null && composer.isUnsaved) startKeeping(composer)
    }
    if (composer.resave && !composer.isSending) saveDraftNow(composer)
}

/** A draft that cannot be protected as it asks: never saved with less. */
private fun draftNotSaved(error: MailError, composer: Composer) {
    composer.isSaving = false
    composer.saveRefused = error
    composer.notice = Words.Because(R.string.draft_not_saved_because, error.words)
}

// A draft changed elsewhere

/** How often an open composer's draft is asked about, as on the Mac, in ms. */
const val DRAFT_CHECK_INTERVAL_MS = 15_000L

/**
 * Asks now and then, while the composer is open, whether its draft is still in Drafts
 * ([checkDraft]). Ends when its coroutine is cancelled.
 */
suspend fun AppModel.watchDraft(composer: Composer) {
    while (true) {
        composeSleep(DRAFT_CHECK_INTERVAL_MS)
        checkDraft(composer)
    }
}

/**
 * Whether the composer's draft is still in Drafts, as the Mac asks while a draft is open: at
 * most every 15 seconds after its last save, never while it saves or sends. Deleted or sent
 * from another device since, it says so, and what is written from then on is saved as a new
 * draft. Unknown (offline) says nothing: asked again later. Network.
 */
suspend fun AppModel.checkDraft(composer: Composer) {
    val now = now()
    if (composer.isSaving || composer.isSending) return
    val draft = composer.draftId ?: return
    val last = maxOf(composer.inDraftsAt ?: Long.MIN_VALUE, composer.checkedAt ?: Long.MIN_VALUE)
    if (last != Long.MIN_VALUE && now - last < DRAFT_CHECK_INTERVAL_MS) return
    composer.checkedAt = now
    val account = composer.from
    val thread = composer.listedAs?.takeIf { it.accountId == account }?.threadId
    val savedAt = composer.inDraftsAt ?: now
    val host = host ?: return
    val state = try {
        host.call { it.draftState(account, draft, thread, savedAt) }
    } catch (_: MailError) {
        return
    }
    // Saved since (a new draft, or the same again): that save knows better.
    if (state == DraftState.SAVED || composer.isSaving || composer.draftId != draft || composer.from != account) return
    composer.draftId = null
    composer.listedAs = null
    composer.scheduledAt = null
    forgetDraft(draft)
    // Not saved any more: closing or the next edit saves it as a new draft.
    composer.savedEdits = composer.edits - 1
    composer.notice = Words.Resource(
        if (state == DraftState.SENT_ELSEWHERE) R.string.draft_sent_elsewhere else R.string.draft_deleted_elsewhere,
    )
}

/**
 * Where a save put the draft: Gmail gives a draft that is not a reply a new thread at every
 * save, so its row in Drafts (the one listed now, and the one listed once Drafts is listed
 * again) opens it by its draft id, as on the Mac.
 */
fun AppModel.followDraft(saved: SavedDraft, composer: Composer) {
    if (saved.threadId.isEmpty()) {
        // Where it is now is not known, only that the row it was opened from has this draft.
        composer.listedAs?.let { listed -> if (listed.accountId == composer.from && composer.scheduledAt != null) savedDrafts[listed] = saved.id }
        return
    }
    val thread = ThreadKey(composer.from, saved.threadId)
    composer.listedAs?.let { listed -> if (listed.accountId == composer.from) savedDrafts[listed] = saved.id }
    savedDrafts[thread] = saved.id
    composer.listedAs = thread
}

// From and the signature

/**
 * Sends the message from another account or one of its aliases (From), with the signature the
 * new address starts with when it had the one the old address starts with (or none). One
 * edited for this message stays, as on the Mac: only choosing another signature replaces it.
 * Another address of the same account keeps the draft where it is.
 */
suspend fun AppModel.setFrom(accountId: String, alias: Alias? = null, composer: Composer) {
    val old = composer.from
    val oldAlias = composer.alias
    if (old == accountId && oldAlias == alias) return
    // Another account's draft is another one: this one is not to go by itself any more.
    val wasScheduled = old != accountId && composer.scheduledAt != null
    if (wasScheduled && !composer.isSaving && (!unschedule(composer) || composer.from != old)) return
    val oldStart = startingSignature(old, oldAlias)
    composer.alias = alias
    composer.from = accountId
    if (composer.signature?.isEdited != true && (composer.signature == null || composer.signature?.id == oldStart?.id)) {
        composer.signature = startingSignature(accountId, alias)
    }
    if (old == accountId) {
        composerChanged(composer)
        return
    }
    composer.leaveSecurityBehind()
    // Always Bcc is the account's: the old one's addresses go, the new one's come.
    composer.applyAlwaysBcc(_state.value.alwaysBcc(accountId))
    composer.followReplyHome(old)
    val draft = composer.draftId
    if (draft != null && !composer.isSaving) {
        // Its draft moves with it: out of the old account's Drafts.
        composer.draftId = null
        composer.listedAs = null
        forgetDraft(draft)
        work.launch { deleteDraft(old, draft, isScheduled = false) }
    }
    composerChanged(composer)
    if (wasScheduled) composer.notice = Words.Resource(R.string.no_longer_scheduled)
    // What it asked stays; the new account's defaults come on top. Send and saving wait for them too.
    ensureProtection(composer)?.let { composer.notice = refusal(it, accountId) }
}

/** The account's signatures (Settings makes them). Disk. */
suspend fun AppModel.signatures(accountId: String): List<SignatureInfo> =
    engine(accountId) { it.signatures(accountId) } ?: emptyList()

/** Signs the message with [signature], or with none. */
fun AppModel.setSignature(signature: SignatureInfo?, composer: Composer) {
    composer.signature = signature?.let { Composer.Signature(it) }
    if (signature == null) composer.signatureText = ""
    composerChanged(composer)
}

/**
 * The signature as edited in the message for it alone ([html] as the editor's page kept it),
 * the saved one unchanged.
 */
fun AppModel.editSignature(html: String, composer: Composer) {
    val signature = composer.signature ?: return
    if (signature.html == html) return
    composer.signature = signature.copy(html = html)
    composerChanged(composer)
}

/** The saved signature again, in place of the one edited for this message. */
fun AppModel.resetSignature(composer: Composer) {
    val signature = composer.signature ?: return
    if (!signature.isEdited) return
    composer.signature = signature.reset
    composerChanged(composer)
}

/**
 * The signature a message from the account, or from its alias, starts with: the alias's own
 * when one was chosen, else the account's default. Memory.
 */
suspend fun AppModel.startingSignature(accountId: String, alias: Alias?): Composer.Signature? {
    val from = alias?.address
    return engine(accountId) { it.signatureFor(accountId, from) }?.let { Composer.Signature(it) }
}

// Addresses

/**
 * Who to suggest for what is typed in a field, best first: never the user's own addresses nor
 * anyone already in the message. Disk.
 */
suspend fun AppModel.suggestions(query: String, composer: Composer): List<Person> {
    val typed = query.trim()
    if (typed.isEmpty()) return emptyList()
    val account = composer.from
    val present = composer.present
    val found = engine(account) { it.suggestContacts(account, typed, present) } ?: emptyList()
    return found.take(5)
}

// Attachments

/**
 * Attachments can be 25 MB in total (the engine refuses more when sending: its
 * `ATTACHMENT_LIMIT`, which the FFI does not export).
 */
const val ATTACHMENT_LIMIT: Long = 25L * 1024 * 1024

/** Attaches files, unless they would go over the limit: then nothing is attached and the composer says so. */
fun AppModel.attach(files: List<Composer.File>, composer: Composer) {
    val adding = files.sumOf { it.bytes.size.toLong() }
    if (composer.attachmentBytes + adding > ATTACHMENT_LIMIT) {
        composer.notice = Words.Resource(R.string.attachments_limit)
        return
    }
    composer.files += files
    composerChanged(composer)
}

fun AppModel.removeFile(id: Long, composer: Composer) {
    composer.files = composer.files.filter { it.id != id }
    composerChanged(composer)
}

fun AppModel.removeKept(attachment: AttachmentInfo, composer: Composer) {
    composer.kept = composer.kept.filter { it != attachment }
    composerChanged(composer)
}
