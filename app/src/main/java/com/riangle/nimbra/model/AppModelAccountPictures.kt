package com.riangle.nimbra.model

import androidx.compose.ui.graphics.ImageBitmap
import com.riangle.nimbra.R
import com.riangle.nimbra.core.AccountPhoto
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Account pictures (iOS: AppModel+AccountPictures.swift), as on the Mac: the one the user
// chose, else the provider's photo (Gmail's profile, Microsoft Graph's), else the photo on the
// user's own contact card, else their Gravatar while that source is on. The engine decides
// which; `accountPictures.photos` shows what `keptAccountPhoto` gives, decoded once on an
// engine thread.

/** Account pictures are decoded once at this size: the largest account avatar (64 dp) at 3x. */
const val ACCOUNT_PHOTO_PIXELS = 192

private fun AppModel.updatePictures(change: (AccountPictures) -> AccountPictures) =
    _state.update { it.copy(accountPictures = change(it.accountPictures)) }

/** Each account's picture as kept, at once, then the provider asked once a run. Disk, then network. */
suspend fun AppModel.loadAccountPhotos() {
    val accounts = _state.value.accounts.map { it.id }
    for (id in accounts) if (id !in _state.value.accountPictures.photos) showKeptPhoto(id)
    for (id in accounts) if (id !in photosAsked) askAccountPhoto(id)
}

/** Signed in again for the Microsoft photo: the provider is asked again. */
fun AppModel.askAccountPhotoAgain(id: String) {
    work.launch { askAccountPhoto(id) }
}

/** Asks the provider for the account's photo now, then shows the picture as the engine keeps it (a chosen one stays first). Network. */
suspend fun AppModel.askAccountPhoto(id: String) {
    photosAsked += id
    val photo = engine(id) { it.accountPhoto(id) }
    if (photo == null) {
        // Offline: asked again on the next run.
        photosAsked -= id
        return
    }
    if (_state.value.accounts.none { it.id == id }) return
    // Signed in before Nimbra asked for the photo: signing in again adds it.
    updatePictures { it.copy(notAllowed = if (photo is AccountPhoto.NotAllowed) it.notAllowed + id else it.notAllowed - id) }
    showKeptPhoto(id)
}

/**
 * Keeps [bytes] as the account's picture: scaled down first to what the engine takes (at most
 * 1 MB, 1024 px a side, [AccountPicture]). The picture is never sent anywhere. A refusal says
 * why in the alert. Disk.
 */
fun AppModel.chooseAccountPicture(id: String, bytes: ByteArray) {
    work.launch { keepAccountPicture(id, bytes) }
}

internal suspend fun AppModel.keepAccountPicture(id: String, bytes: ByteArray) {
    if (_state.value.accountPictures.isChanging) return
    updatePictures { it.copy(isChanging = true) }
    try {
        val images = device.images
        val kept = engine(id, report = true) { engine ->
            val prepared = images.accountPicture(bytes) ?: throw MailError.Worded(R.string.picture_unreadable)
            engine.setAccountPicture(id, prepared)
            true
        }
        if (kept == true) showKeptPhoto(id)
    } finally {
        updatePictures { it.copy(isChanging = false) }
    }
}

/** A picked file that could not be opened: the alert says so. */
fun AppModel.pictureUnopened() =
    _state.update { it.copy(alert = MailError.Worded(R.string.picture_unopened)) }

/** Forgets the picture the user chose: the provider's (or the initials) shows again. Disk. */
fun AppModel.removeAccountPicture(id: String) {
    work.launch {
        if (_state.value.accountPictures.isChanging) return@launch
        updatePictures { it.copy(isChanging = true) }
        try {
            engine(id, report = true) { it.clearAccountPicture(id) } ?: return@launch
            showKeptPhoto(id)
        } finally {
            updatePictures { it.copy(isChanging = false) }
        }
    }
}

/** Every account's picture read again: Gravatar or Contacts went on or off. */
suspend fun AppModel.reloadAccountPhotos() {
    for (account in _state.value.accounts) showKeptPhoto(account.id)
}

/** Shows the account's picture as the engine keeps it now, and whether one was chosen. The user's own mail on screen follows it. Disk. */
private suspend fun AppModel.showKeptPhoto(id: String) {
    val images = device.images
    val kept: Pair<ImageBitmap?, Boolean> = engine(id) { engine ->
        val image = engine.keptAccountPhoto(id)?.let { images.avatar(it, ACCOUNT_PHOTO_PIXELS) }
        image to (engine.chosenAccountPicture(id) != null)
    } ?: return
    if (_state.value.accounts.none { it.id == id }) return
    val (image, chosen) = kept
    val before = _state.value.accountPictures.photos[id]
    updatePictures { pictures ->
        pictures.copy(
            photos = if (image != null) pictures.photos + (id to image) else pictures.photos - id,
            chosen = if (chosen) pictures.chosen + id else pictures.chosen - id,
        )
    }
    if (before !== image) pictures.accountPicturesChanged()
}
