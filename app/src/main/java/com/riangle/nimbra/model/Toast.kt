package com.riangle.nimbra.model

import com.riangle.nimbra.core.CatchUpResult
import com.riangle.nimbra.core.CategoryStyle
import com.riangle.nimbra.core.InboxCategory
import com.riangle.nimbra.core.MovedToDrafts
import com.riangle.nimbra.core.SentCopy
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
    /**
     * Stop, before Undo, while an action on many conversations runs: the id of what the model
     * keeps for it (`show`). It stops what has not been sent yet; the toast stays up.
     */
    val cancel: Long? = null,
    /**
     * How much of an action on many conversations has gone out (0 to 1): a ring takes the
     * icon's place while it runs.
     */
    val progress: Float? = null,
    val id: Long = ids.incrementAndGet(),
) {
    /** Whether it offers Undo. */
    val hasUndo: Boolean get() = undo != null || undoSend != null

    /** What the toast tells. */
    sealed interface What {
        /** "Always show in…": [name]'s mail goes to [category] (null: Automatic), which Gmail is only asked to do ([onGmail]). */
        data class SenderSorted(val name: String, val category: InboxCategory?, val onGmail: Boolean, val style: CategoryStyle?) : What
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
        /** A label, tag or folder deleted, with what became of its mail. */
        data class LabelDeleted(val deletion: LabelDeletion) : What
        /** An account turned off, by its address. */
        data class AccountTurnedOff(val email: String) : What
        /** A sender blocked, by their name or address. */
        data class Blocked(val name: String) : What
        /** Gatekeeper: a new sender accepted, or blocked, by their name or address. */
        data class SenderAccepted(val name: String) : What
        data class SenderRefused(val name: String) : What
        /** Gatekeeper: [count] senders answered in a row, with one Undo for all of them. */
        data class SendersAnswered(val count: Int, val anyAccepted: Boolean) : What
        /** Gatekeeper: Undo of a block, offline: they are still blocked. */
        data object UnblockNeedsConnection : What
        /** Gatekeeper: Block, offline: they wait again. */
        data object BlockNeedsConnection : What
        /** A sender unblocked, by their name or address. */
        data class Unblocked(val name: String) : What

        // Writing and sending (iOS: AppModel+Sending.swift's toasts). [subject] is the
        // message's as it was written; the screen quotes it. A [SentCopy] given is what became
        // of a sent message's copy in Sent when it is not there yet (`SAVED_LOCALLY`, filed
        // later, or `UNCONFIRMED`): the screen adds a quiet note. Null says nothing more.

        /** Held for the undo time ("Sending…"). */
        data object Sending : What
        data class MessageSent(val copy: SentCopy? = null) : What
        /** Offline: it waits for the connection ([kept]: on the device, so quitting cannot lose it). */
        data class WaitingForConnection(val kept: Boolean) : What
        /** The answer never came: it may have gone, and it is in Drafts or kept here. */
        data class MaybeSent(val subject: String, val inDrafts: Boolean) : What
        /** The server refused it: it is in Drafts or kept here. */
        data class NotSent(val subject: String, val inDrafts: Boolean) : What
        /** Its account was signed out: it goes once it is signed in again. */
        data class SignedOutNotSent(val subject: String) : What
        /** A message an earlier run left was sent. */
        data class SentWaiting(val subject: String, val copy: SentCopy? = null) : What
        /** What an earlier run left went to Drafts, and why. */
        data class LeftBehind(val moved: MovedToDrafts) : What
        /** Back online: what waited went, or went to Drafts. */
        data class BackOnline(val done: CatchUpResult) : What
        /** Send later that was due was sent. */
        data class ScheduledSent(val count: Int, val copy: SentCopy? = null) : What
        /**
         * Send later whose server never answered, more than one: they may have gone, so they are
         * not sent again by themselves and are in Drafts. One is [MaybeSent], by its subject.
         */
        data class ScheduledMaybeSent(val count: Int) : What
        /** Send later whose draft is not there any more: sent from elsewhere, or deleted. Which is not known, so it is never said to be sent. */
        data class ScheduledGone(val subject: String) : What
        /** What became of several, not all the same, said in one toast: a second would take the first's place. */
        data class ScheduledOutcomes(val parts: List<What>) : What
        /** Send later took it, for [atMs]. */
        data class Scheduled(val atMs: Long) : What
        /** A scheduled message goes at [atMs] now. */
        data class Rescheduled(val atMs: Long) : What
        /** Taken off Send later: it is in Drafts. */
        data object ScheduleCancelled : What
        /** It had left Send later meanwhile. */
        data object NoLongerScheduled : What
        /** It is on its way: too late to change it. */
        data object BeingSent : What
        /** Send now could not send it: it stays scheduled. */
        data class StaysScheduled(val subject: String) : What
        /** Offline, a new time could not be saved. */
        data object ScheduleNotSaved : What
        /** Changed so that it cannot go by itself (no one to send it to, say): it is only in Drafts. */
        data class NotScheduled(val subject: String) : What
        /**
         * A closed message that could not be saved to Drafts is kept until it can be: offline, or
         * for [why]; [kept] on the phone, so quitting cannot lose it.
         */
        data class DraftHeld(val why: Words?, val kept: Boolean) : What
        /** A draft opened from Drafts is no longer there. */
        data object DraftGone : What
        /** Unsubscribe by mail while a message is being written. */
        data object FinishWriting : What

        /** People's OpenPGP keys imported. */
        data class KeysAdded(val count: Int) : What
        /** The key attached to a message added, for [address]. */
        data class KeyAdded(val address: String) : What
        /** A key's file written where the person picked, as [name]. */
        data class KeyFileSaved(val name: String) : What

        // Links to an email (`nimbra://message/…`).

        data object LinkCopied : What
        /** No account has the email a link names. */
        data object LinkNotFound : What
        /** A Nimbra link this version does not read. */
        data object LinkNotUnderstood : What

        // Empty Trash and Empty Spam (iOS: AppModel+EmptyBin.swift). [spam]: Spam, else Trash.

        /** Emptying, until it is done. */
        data class EmptyingBin(val spam: Boolean) : What
        /** Nothing was in it. */
        data class BinAlreadyEmpty(val spam: Boolean) : What
        /** [count] messages deleted for good. */
        data class BinEmptied(val count: Int, val spam: Boolean) : What
        /** Refused or offline (the alert says why). */
        data class BinNotEmptied(val spam: Boolean) : What

        // Mail filters (AppModelFilters).

        /** Saved; [applying]: it is being done to the mail already there. */
        data class FilterSaved(val isNew: Boolean, val applying: Boolean = false) : What
        /** Done to [count] messages already there. */
        data class FilterDone(val count: Int) : What
        /** Saved, but not done to the mail already there. */
        data object FilterNotApplied : What
        data object FilterDeleted : What
        /** Undo could not put a deleted one back. */
        data object FilterNotSaved : What

        // Many conversations at once (iOS: BulkWords.swift), worded by the screen.

        /** [action] on [count] going out ("Moving 600 to trash…"), or ([undoing]) their Undo. */
        data class BulkRunning(val action: BulkAction, val count: Int, val undoing: Boolean) : What

        /**
         * How [action] went: [made] made (an Undo: [undoing], all of it when [whole]), [stopped]
         * stopped by Stop before they went out, [failed] refused, the first for [reason].
         * [onlyFirst]: Mark all as read stopped before the end of a long list.
         */
        data class BulkDone(
            val action: BulkAction,
            val made: Int,
            val undoing: Boolean,
            val whole: Boolean,
            val stopped: Int,
            val failed: Int,
            val reason: Words?,
            val onlyFirst: Boolean = false,
        ) : What

        /** Many deleted for good: [deleted] deleted, [failed] refused, the first for [reason]. */
        data class DeletedManyForever(val deleted: Int, val failed: Int, val reason: Words?) : What

        /** Select all stopped at [count]. */
        data class SelectedFirst(val count: Int) : What
    }

    companion object {
        private val ids = AtomicLong()

        /** What a notice that says what happened to someone's mail stays for. */
        const val TELLING_MS = 8_000L
    }
}
