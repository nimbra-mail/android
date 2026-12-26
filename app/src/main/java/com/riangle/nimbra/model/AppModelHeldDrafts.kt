package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Closed messages that could not be saved to Drafts (iOS: AppModel+HeldDrafts.swift). Offline,
// one is kept on this phone, said once, and saved when Nimbra can. For any other reason it comes
// back to be fixed, once: closed again without being saved it is kept the same way, never
// reopened over and over. All of them are on disk too, sealed ([HeldDraftStore]), until saved,
// sent or discarded, so none is lost when Nimbra closes.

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

private val Composer.isUnsaved: Boolean get() = isDirty && hasContent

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
private suspend fun AppModel.keepOnDisk(composer: Composer): Boolean {
    val store = heldDraftStore ?: return false
    val id = composer.heldAs ?: HeldDraftStore.newId().also { composer.heldAs = it }
    val draft = HeldDraft.of(composer, id)
    return withContext(NonCancellable) {
        val isKept = withContext(store.dispatcher) { store.keep(draft) }
        // Saved, sent or discarded meanwhile: nothing of it stays.
        if (composer.heldAs != id) store.remove(id)
        isKept
    }
}

/** It was saved, sent or discarded: nothing of it stays on disk. */
internal fun AppModel.forgetHeld(composer: Composer) {
    heldDrafts.removeAll { it.id == composer.id }
    composer.hasComeBack = false
    val id = composer.heldAs ?: return
    composer.heldAs = null
    heldDraftStore?.remove(id)
}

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
    for (draft in read.drafts.filter { it.id !in known }) {
        val account = state.allAccounts.firstOrNull { it.id == draft.account }
        when {
            account == null -> store.remove(draft.id)
            !account.off -> heldDrafts += draft.composer(account.alias(draft.alias), functions)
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
