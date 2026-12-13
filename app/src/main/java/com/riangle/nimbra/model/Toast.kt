package com.riangle.nimbra.model

import com.riangle.nimbra.core.CatchUpResult
import com.riangle.nimbra.core.MovedToDrafts
import java.util.concurrent.atomic.AtomicLong

/**
 * What the toast over the tab bar says (the kit's iOS/Toast, iOS: Toast.swift): what
 * happened, worded by the screen with its icon, and at most one action (Undo).
 */
data class Toast(
    val what: What,
    /** Undo, when there is one: the id of the undo the model keeps (`show`). */
    val undo: Long? = null,
    /** How long it stays, in milliseconds; null keeps it until something replaces it. */
    val durationMs: Long? = 4_000,
    /** Undo send: the held message's [OutboxItem] id, which Undo takes back. */
    val undoSend: Long? = null,
    /** The time its action has (Undo send's window, in ms since 1970): the toast shows it running out. */
    val countdown: LongRange? = null,
    val id: Long = ids.incrementAndGet(),
) {
    /** Whether it offers Undo. */
    val hasUndo: Boolean get() = undo != null || undoSend != null

    /** What the toast tells. */
    sealed interface What {
        data object MarkedDone : What
        data object MovedToTrash : What
        /** Reported as spam (Undo: Not spam). */
        data object ReportedSpam : What
        /** Back from Trash. */
        data object Restored : What
        data object MovedToInbox : What
        data object DeletedForever : What
        /** Snoozed until [untilMs], or with [onlyIfNoReply] a reminder then if nobody replies. */
        data class Snoozed(val untilMs: Long, val onlyIfNoReply: Boolean) : What
        /** A label made (New label). */
        data class LabelCreated(val name: String) : What
        /** A thread moved to a label (Move to). */
        data class MovedToLabel(val name: String) : What
        /** A label deleted, or on an account with folders a folder; the mail it was on stays. */
        data class LabelDeleted(val folder: Boolean) : What
        /** A sender blocked, by their name or address. */
        data class Blocked(val name: String) : What
        /** A sender unblocked, by their name or address. */
        data class Unblocked(val name: String) : What

        // Writing and sending (iOS: AppModel+Sending.swift's toasts). [subject] is the
        // message's as it was written; the screen quotes it.

        /** Held for the undo time ("Sending…"). */
        data object Sending : What
        data object MessageSent : What
        /** Offline: it waits for the connection ([kept]: on the device, so quitting cannot lose it). */
        data class WaitingForConnection(val kept: Boolean) : What
        /** The answer never came: it may have gone, and it is in Drafts or kept here. */
        data class MaybeSent(val subject: String, val inDrafts: Boolean) : What
        /** The server refused it: it is in Drafts or kept here. */
        data class NotSent(val subject: String, val inDrafts: Boolean) : What
        /** Its account was signed out: it goes once it is signed in again. */
        data class SignedOutNotSent(val subject: String) : What
        /** A message an earlier run left was sent. */
        data class SentWaiting(val subject: String) : What
        /** What an earlier run left went to Drafts, and why. */
        data class LeftBehind(val moved: MovedToDrafts) : What
        /** Back online: what waited went, or went to Drafts. */
        data class BackOnline(val done: CatchUpResult) : What
        /** Send later that was due was sent. */
        data class ScheduledSent(val count: Int) : What
        /** Send later took it, for [atMs]. */
        data class Scheduled(val atMs: Long) : What
        /** A draft opened from Drafts is no longer there. */
        data object DraftGone : What
        /** Unsubscribe by mail while a message is being written. */
        data object FinishWriting : What

        // Empty Trash and Empty Spam (iOS: AppModel+EmptyBin.swift). [spam]: Spam, else Trash.

        /** Emptying, until it is done. */
        data class EmptyingBin(val spam: Boolean) : What
        /** Nothing was in it. */
        data class BinAlreadyEmpty(val spam: Boolean) : What
        /** [count] messages deleted for good. */
        data class BinEmptied(val count: Int, val spam: Boolean) : What
        /** Refused or offline (the alert says why). */
        data class BinNotEmptied(val spam: Boolean) : What
    }

    companion object {
        private val ids = AtomicLong()

        /** What a notice that says what happened to someone's mail stays for. */
        const val TELLING_MS = 8_000L
    }
}
