package com.riangle.nimbra.model

import com.riangle.nimbra.background.MailNotification
import com.riangle.nimbra.core.Authenticity
import kotlinx.coroutines.async
import kotlinx.coroutines.selects.select

// The sender's picture on a new-mail notification (iOS: AppModel+NotificationPictures.swift),
// found as an avatar's is (SenderPictures): the user's own account picture for their own
// address, else what the device keeps, else the sources on in Settings › Appearance › Profile
// Pictures, in their order and with their rule (none for mail whose authentication failed; a
// brand logo only for mail that passed DMARC). Nothing found: the notification shows as before.

/** How long a notification waits for its sender's picture from the network, in ms: the notification must be posted first. */
const val PICTURE_WAIT_MS = 3_000L

/** The side of the picture a notification is given, in pixels: the largest a launcher draws one at. */
const val NOTIFICATION_PICTURE_PIXELS = 256u

/** [notes], each with its sender's picture when there is one. */
internal suspend fun AppModel.withPictures(notes: List<MailNotification>): List<MailNotification> = notes.map { withPicture(it) }

/** [note] with its sender's picture when there is one. */
internal suspend fun AppModel.withPicture(note: MailNotification): MailNotification {
    val sender = note.sender ?: return note
    if (note.picture != null || sender.authenticity == Authenticity.FAIL) return note
    return note.copy(picture = notificationPicture(sender))
}

/** The sender's picture's bytes. Disk, then the network for the sources that are on, for at most [PICTURE_WAIT_MS]. */
private suspend fun AppModel.notificationPicture(sender: MailNotification.From): ByteArray? {
    val key = SenderPictureKey(sender.address.lowercase(), sender.authenticity, NOTIFICATION_PICTURE_PIXELS)
    val kept = engine(null) { engine ->
        engine.ownPicture(key.address, key.held)?.bytes ?: engine.cachedSenderPictures(listOf(key.request)).firstOrNull()?.bytes
    }
    if (kept != null) return kept
    // A failure (offline, a server error) only means no picture: it is not the mail's, so it
    // says nothing about the account. A picture found after the wait is kept for the next.
    val lookup = work.async {
        engine(null) { engine ->
            try {
                engine.senderPicture(key.address, key.authenticity, key.pixels)?.bytes
            } catch (_: Exception) {
                null
            }
        }
    }
    val timer = work.async { upkeep.sleep(PICTURE_WAIT_MS) }
    val found = select {
        lookup.onAwait { it }
        timer.onAwait { null }
    }
    timer.cancel()
    return found
}
