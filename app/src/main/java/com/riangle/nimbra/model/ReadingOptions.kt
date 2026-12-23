package com.riangle.nimbra.model

import com.riangle.nimbra.core.MarkReadChoice
import com.riangle.nimbra.core.Preferences
import com.riangle.nimbra.core.TextSize

/**
 * The Preferences reading follows, as the Mac reads them (iOS: ReadingOptions.swift): the
 * original view or the reader, remote images, darkened emails, the mail's text size, and when
 * an opened thread counts as read.
 */
data class ReadingOptions(
    /** Mail with HTML opens in its original formatting (the web view), else in the reader. */
    val originalView: Boolean = true,
    /** Remote images load in the original view without asking. */
    val loadImages: Boolean = true,
    /**
     * Senders and domains whose remote images load although [loadImages] is off, when their
     * message passed DMARC (`Preferences.imagesFrom`).
     */
    val imagesFrom: List<String> = emptyList(),
    /** In dark mode, light emails get a dark page. */
    val darkEmails: Boolean = true,
    /**
     * The reader shows the images in mail; off, it leaves them out and fetches none, for plain
     * reading (a conversation can still show its own).
     */
    val readerImages: Boolean = true,
    /** How much larger than the reading size mail text is drawn (Settings › Text size). */
    val textScale: Float = 1f,
    /** Newest message first in a conversation (Settings › Appearance). */
    val newestFirst: Boolean = false,
    /** A message's files show above its text, else below it (Settings › Appearance). */
    val attachmentsAbove: Boolean = false,
    /** How long a thread stays open before it counts as read; null: only when the person says so. */
    val markReadAfterMs: Long? = 0,
) {
    companion object {
        fun of(preferences: Preferences, markReadAfterMs: UInt?) = ReadingOptions(
            originalView = preferences.originalView,
            loadImages = preferences.loadImages,
            imagesFrom = preferences.imagesFrom,
            darkEmails = preferences.darkEmails,
            readerImages = preferences.readerImages,
            textScale = preferences.textSize.scale,
            newestFirst = preferences.newestFirst,
            attachmentsAbove = preferences.attachmentsAbove,
            markReadAfterMs = markReadAfterMs?.toLong(),
        )
    }
}

/**
 * How much larger than the reading size mail text is drawn. The Mac draws mail at 13.5, 15,
 * 17 and 19 points; the phone keeps those steps around its own reading size.
 */
val TextSize.scale: Float
    get() = when (this) {
        TextSize.SMALL -> 13.5f / 15f
        TextSize.DEFAULT -> 1f
        TextSize.LARGE -> 17f / 15f
        TextSize.EXTRA_LARGE -> 19f / 15f
    }

/** What the engine starts with (`nimbra-core`'s `settings.rs`), as on the Mac. */
val standardPreferences = Preferences(
    notifications = true, originalView = true, loadImages = true, imagesFrom = emptyList(), darkEmails = true,
    markRead = MarkReadChoice.OPEN, checkEverySeconds = 30u, undoSendSeconds = 6u, quoteReplies = true,
    doneAfterAnswer = false, badge = true, notificationSound = true, newestFirst = false, subjectOwnLine = true,
    textSize = TextSize.DEFAULT, secureDns = true,
)
