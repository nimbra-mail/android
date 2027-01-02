package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Closed messages that could not be saved to Drafts (iOS: AppModel+HeldDrafts.swift). Offline,
// one is kept on this phone, said once, and saved when Nimbra can. For any other reason it comes
// back to be fixed, once: closed again without being saved it is kept the same way, never
// reopened over and over. All of them are on disk too, sealed ([HeldDraftStore]), until saved,
// sent or discarded, so none is lost when Nimbra closes.
//
// The message being written is written down there too, whenever Nimbra leaves the front and when
// a save of it is refused: Android may close Nimbra at any time after. The next launch holds it
// like the others, and offers once to open it.

/** A closed message whose save failed: what becomes of it. Disk. */
internal suspend fun AppModel.keepUnsaved(composer: Composer) {
    val error = composer.saveRefused ?: return
    if (!composer.isUnsaved || !composer.isClosed) return
    // Turning the account off keeps it itself (`putAwayComposers`); a removed one has no Drafts.
    val now = _state.value
    if (composer.from in now.switchingAccounts || now.accounts.none { it.id == composer.from }) return
    composer.notice = Words.Because(R.string.draft_not_saved_because, error.words)
    val isKept = keepOnDisk(composer)
    // Opened again, or saved, while it was written down.
    if (!composer.isUnsaved || !composer.isClosed) return
    if (composer.hasComeBack || (error == MailError.Offline && isKept)) {
        hold(composer, error, isKept)
        return
    }
    composer.hasComeBack = true
    val state = _state.value
    if (state.composer == null && !state.showsSettings) {
        present(composer)
        return
    }
    if (unsavedComposers.none { it.id == composer.id }) unsavedComposers += composer
    _state.update { it.copy(alert = error) }
}

/** Keeps it until it can be saved, and says so once, with Undo to go on writing it. */
private fun AppModel.hold(composer: Composer, error: MailError, isKept: Boolean) {
    unsavedComposers.removeAll { it.id == composer.id }
    if (isHeld(composer)) return
    heldDrafts += composer
    val what = Toast.What.DraftHeld(error.takeIf { it != MailError.Offline || !isKept }?.words, isKept)
    show(Toast(what, durationMs = Toast.TELLING_MS)) {
        // Saved meanwhile, it opens from Drafts.
        if (heldDrafts.removeAll { it.id == composer.id }) {
            present(composer)
            loadSecurity(composer)
        }
    }
}

internal val Composer.isUnsaved: Boolean get() = isDirty && hasContent

private fun AppModel.isHeld(composer: Composer) = heldDrafts.any { it.id == composer.id }

/**
 * Saves what is held of an account, as each asks to be. Offline, they stay for the next time.
 * Refused for another reason, one comes back once, unless [inBackground]. Network.
 */
internal suspend fun AppModel.saveHeldDrafts(accountId: String, inBackground: Boolean) {
    for (composer in heldDrafts.filter { it.from == accountId }) {
        if (!isHeld(composer) || composer.isSaving || accountId in _state.value.switchingAccounts) continue
        // Once begun, a save finishes: the engine's call cannot be taken back halfway.
        withContext(NonCancellable) { saveDraft(composer) }
        if (!composer.isUnsaved) {
            tellNotScheduled(composer)
            refreshDrafts(accountId)
            continue
        }
        // Opened or put away with its account meanwhile.
        if (!isHeld(composer)) continue
        if (composer.saveRefused == MailError.Offline) return
        if (!inBackground && !composer.hasComeBack) {
            heldDrafts.removeAll { it.id == composer.id }
            keepUnsaved(composer)
        }
    }
}

/** Back online: what is held is saved now rather than at the next look. Network. */
fun AppModel.saveHeldDrafts() {
    work.launch { for (account in _state.value.accounts.map { it.id }) saveHeldDrafts(account, inBackground = false) }
}

// On disk

/** Writes it down as it is now. Whether it is kept. Disk. */
private suspend fun AppModel.keepOnDisk(composer: Composer): Boolean = withContext(NonCancellable) { startKeeping(composer).await() }

/** [keepOnDisk], begun at once, for a caller that does not wait. Disk. */
internal fun AppModel.startKeeping(composer: Composer): Deferred<Boolean> {
    val store = heldDraftStore ?: return CompletableDeferred(false)
    val id = composer.heldAs ?: HeldDraftStore.newId().also { composer.heldAs = it }
    val draft = HeldDraft.of(composer, id)
    val before = composer.keeping
    val edits = composer.edits
    composer.keptEdits = edits
    composer.keptAt = now()
    // Begun before this returns, and finished even when the screen goes meanwhile.
    return work.async(start = CoroutineStart.UNDISPATCHED) {
        val isKept = withContext(NonCancellable + store.dispatcher) {
            // After the one before it: the last written is the last asked.
            before?.join()
            store.keep(draft).also {
                // Saved, sent or discarded meanwhile: nothing of it stays.
                if (composer.heldAs != id) store.remove(id)
            }
        }
        if (!isKept && composer.keptEdits == edits) composer.keptEdits = null
        isKept
    }.also { composer.keeping = it }
}

/** It was saved, sent or discarded: nothing of it stays on disk. */
internal fun AppModel.forgetHeld(composer: Composer) {
    heldDrafts.removeAll { it.id == composer.id }
    composer.hasComeBack = false
    val id = composer.heldAs ?: return
    composer.heldAs = null
    composer.keptEdits = null
    composer.keptAt = null
    heldDraftStore?.remove(id)
}

// Still being written

/** The least time between two writings of an open message whose saves are refused, in ms. */
internal const val KEEP_INTERVAL_MS = 5_000L

/**
 * Nimbra leaves the front: what is being written, or closing and not saved yet, is written down
 * as it is now. Disk.
 */
suspend fun AppModel.keepOpenMessages() {
    // Those being discarded are closing too, without having been closed.
    for (composer in listOfNotNull(_state.value.composer) + closingComposers.filter { it.isClosed }) keepAsWritten(composer)
}

/** Then its draft is saved too, while Android still lets the app run. Network. */
internal suspend fun AppModel.saveOpenMessage() {
    val composer = _state.value.composer?.takeIf { it.isUnsaved } ?: return
    draftSaves.remove(composer.id)?.cancel()
    withContext(NonCancellable) { saveDraft(composer) }
}

/**
 * After a save of the open message: refused, it is written down, and so is one with an older copy
 * there and more to save. At most every [KEEP_INTERVAL_MS]. Emptied, its copy goes at once.
 */
internal fun AppModel.keepAfterSave(composer: Composer) {
    if (heldDraftStore == null || !isOpen(composer)) return
    if (!composer.isUnsaved) return forgetIfSaved(composer)
    if (composer.saveRefused == null && composer.heldAs == null) return
    work.launch {
        composer.keptAt?.let { last ->
            val wait = KEEP_INTERVAL_MS - (now() - last)
            if (wait > 0) composeSleep(wait)
        }
        // Sent, closed or discarded meanwhile.
        if (isOpen(composer)) keepAsWritten(composer)
    }
}

/** Writes down what is still to be saved, unless it is there already; with nothing left to save, takes it away. Disk. */
internal suspend fun AppModel.keepAsWritten(composer: Composer) {
    if (!composer.isUnsaved) return forgetIfSaved(composer)
    // Being written now, say: over before Android may stop Nimbra, and again if it failed.
    if (composer.heldAs != null && composer.keptEdits == composer.edits && composer.keeping?.await() == true) return
    // Sent, saved or discarded while that was waited for: never written down again.
    if (!isOpen(composer) && closingComposers.none { it.id == composer.id && it.isClosed }) return
    if (!composer.isUnsaved) return forgetIfSaved(composer)
    if (_state.value.accounts.none { it.id == composer.from }) return
    keepOnDisk(composer)
}

/** Nothing of it is to be saved any more (emptied, say): nothing of it stays on disk. */
internal fun AppModel.forgetIfSaved(composer: Composer) {
    if (composer.heldAs != null && !composer.isUnsaved) forgetHeld(composer)
}

private fun AppModel.isOpen(composer: Composer) = _state.value.composer?.id == composer.id

/**
 * Offers to open the message an earlier run was still writing, once, unless something else is
 * being written or Settings hides it: it is saved to Drafts like any other held. One of another
 * Space waits for it to be shown.
 */
internal fun AppModel.offerKept() {
    keptOpen.removeAll { !isHeld(it) }
    val state = _state.value
    if (inBackground || state.phase != Phase.SignedIn || state.composer != null || state.showsSettings) return
    val kept = keptOpen.firstOrNull { draft -> state.spaceAccounts.any { it.id == draft.from } } ?: return
    keptOpen -= kept
    kept.isOffered = true
    show(Toast(Toast.What.MessageKept, durationMs = Toast.TELLING_MS), open = { openKept(kept) })
}

private suspend fun AppModel.openKept(kept: Composer) {
    // It came back by itself meanwhile, and may be deleted since; or its account is gone.
    if (!kept.isOffered || _state.value.accounts.none { it.id == kept.from }) return
    kept.isOffered = false
    // Another Space shown since: its own comes back first, so it is not written among another's.
    showSpaceOf(kept.from)
    val draft = kept.draftId
    // Saved meanwhile, a scheduled one may go by itself, or be gone already.
    if (!isHeld(kept) && kept.scheduledAt != null && draft != null) return openScheduledDraft(kept.from, draft)
    // Opened from Drafts meanwhile.
    if (draft != null && _state.value.composer?.draftId == draft) return
    heldDrafts.removeAll { it.id == kept.id }
    unsavedComposers.removeAll { it.id == kept.id }
    present(kept)
    loadSecurity(kept)
}

// From earlier runs

/**
 * What earlier runs kept, held again for the accounts on this phone (one turned off keeps its
 * own until it is on), and removed for the ones that are not. Again until all of it could be
 * read. Disk, Keystore.
 */
internal suspend fun AppModel.restoreHeldDrafts() {
    val store = heldDraftStore ?: return
    // No account at all: they could not be listed, which says nothing of these.
    if (areHeldDraftsRestored || _state.value.allAccounts.isEmpty()) return
    val read = withContext(store.dispatcher) { store.load() }
    if (areHeldDraftsRestored) return
    areHeldDraftsRestored = read.isWhole
    val state = _state.value
    val known = (heldDrafts + unsavedComposers + closingComposers + listOfNotNull(state.composer) + state.outbox.map { it.composer })
        .mapNotNull { it.heldAs }.toSet()
    // One saved, sent or discarded while they were read is not there any more.
    for (draft in read.drafts.filter { it.id !in known && store.isKept(it.id) }) {
        val account = state.allAccounts.firstOrNull { it.id == draft.account }
        when {
            account == null -> store.remove(draft.id)
            !account.off -> {
                val composer = draft.composer(account.alias(draft.alias), functions)
                heldDrafts += composer
                if (draft.wasOpen) keptOpen += composer
            }
        }
    }
}

/** The account was removed: nothing kept of its unsaved messages stays. Disk, Keystore. */
internal suspend fun AppModel.forgetHeldDrafts(accountId: String) {
    for (composer in (heldDrafts + unsavedComposers).filter { it.from == accountId }) forgetHeld(composer)
    unsavedComposers.removeAll { it.from == accountId }
    val store = heldDraftStore ?: return
    val isLast = _state.value.allAccounts.none { it.id != accountId }
    withContext(store.dispatcher) {
        if (isLast) store.clear() else store.load().drafts.filter { it.account == accountId }.forEach { store.remove(it.id) }
    }
}
