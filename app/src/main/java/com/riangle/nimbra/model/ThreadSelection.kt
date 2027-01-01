package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.EngineFunctions

// Selecting many conversations and acting on them together (iOS: ThreadSelection.swift).

/**
 * Threads picked in one list to act on together (AppModelSelection): the list, what is picked,
 * and where a Shift-click extends from.
 */
data class ThreadSelection(
    /** The list being selected in: picking elsewhere starts again. */
    val key: ListingKey,
    val ids: Set<ThreadKey> = emptySet(),
    /** The last row picked or unpicked, where Shift extends from. */
    val anchor: ThreadKey? = null,
    /** Picking inside an open group: whose. */
    val sender: String? = null,
    /** Picked in the Inbox with its sections: Select all takes only what they list. */
    val sectioned: Boolean = false,
)

/**
 * What an action on many conversations does (AppModelBulkActions): one change, sent a batch at
 * a time, with one inverse for its Undo.
 */
sealed interface BulkAction {
    /** Read, unread, star, unstar, Done, Trash, Spam. */
    data class Apply(val action: ThreadAction) : BulkAction

    /** Back to the inbox from Done, Spam or Trash ([Mailbox.restoringAction]): out of that list. */
    data class Restore(val action: ThreadAction, val from: Mailbox) : BulkAction

    data class Label(val label: MailLabel) : BulkAction

    data class Unlabel(val label: MailLabel) : BulkAction

    /** Move to: the label on, then (from an inbox) out of the inbox, as on the Mac. */
    data class Move(val label: MailLabel, val leavesInbox: Boolean) : BulkAction

    /** Move to's Undo: back in the inbox, then the label off. */
    data class Unmove(val label: MailLabel, val leavesInbox: Boolean) : BulkAction

    data class Snooze(val untilMs: Long, val onlyIfNoReply: Boolean) : BulkAction

    /** Snooze's Undo. */
    data object Unsnooze : BulkAction

    /**
     * What reverses it, for Undo; null when nothing does. Read and star reverse each other;
     * the engine knows the rest ([functions]' `undoAction`: Done's is Move to inbox).
     */
    fun inverse(functions: EngineFunctions): BulkAction? = when (this) {
        is Apply -> when (action) {
            ThreadAction.MARK_READ -> Apply(ThreadAction.MARK_UNREAD)
            ThreadAction.MARK_UNREAD -> Apply(ThreadAction.MARK_READ)
            ThreadAction.STAR -> Apply(ThreadAction.UNSTAR)
            ThreadAction.UNSTAR -> Apply(ThreadAction.STAR)
            else -> functions.undoAction(action)?.let(::Apply)
        }
        is Restore -> functions.undoAction(action)?.let(::Apply)
        is Label -> Unlabel(label)
        is Unlabel -> Label(label)
        is Move -> Unmove(label, leavesInbox)
        is Unmove -> Move(label, leavesInbox)
        is Snooze -> Unsnooze
        Unsnooze -> null
    }

    /** The rows leave the lists they are in at once (Done, Trash, Spam, a snooze). */
    val removesEverywhere: Boolean
        get() = when (this) {
            is Apply -> action == ThreadAction.DONE || action == ThreadAction.TRASH || action == ThreadAction.SPAM
            is Snooze -> true
            else -> false
        }

    /** Out of the inbox (a move from it). */
    val takesOutOfInbox: Boolean get() = this is Move && leavesInbox
}

/**
 * What can be done to the threads picked in a mailbox, as the Mac's bar for a selection offers
 * it (desktop's `bulk_pane`) and as each single action's rules are.
 */
data class BulkOptions(
    /** Done in an inbox; the way back to the inbox in Done, Spam and Trash; null elsewhere. */
    val primary: BulkAction?,
    /** Mark as read while any is unread, else mark as unread. */
    val read: ThreadAction,
    /** Star while any is not starred, else remove the star. */
    val star: ThreadAction,
    /** The one account they all belong to: labels are an account's own, so Label and Move to need one. */
    val accountId: String?,
    /** Label (where labels are not folders: there it would only move them, as Move to does). */
    val canLabel: Boolean,
    /** Snooze, in an inbox only. */
    val canSnooze: Boolean,
    val canReportSpam: Boolean,
    /** In Trash, Delete forever takes Trash's place. */
    val deletesForever: Boolean,
) {
    companion object {
        /**
         * What the bar offers for [picked] (each thread with its row) in [mailbox]. [hasLabels]:
         * whether an account keeps labels (Gmail) rather than folders; null for an account not
         * known. [isShared]: the list is a shared mailbox's, whose mail does not snooze.
         */
        fun of(mailbox: Mailbox, picked: List<Pair<ThreadKey, ThreadRow>>, hasLabels: (String) -> Boolean?, isShared: Boolean = false): BulkOptions {
            val restoring = mailbox.restoringAction
            val accounts = picked.map { it.first.accountId }.toSet()
            val account = accounts.singleOrNull()
            return BulkOptions(
                primary = when {
                    mailbox.isInboxLike -> BulkAction.Apply(ThreadAction.DONE)
                    restoring != null -> BulkAction.Restore(restoring, mailbox)
                    else -> null
                },
                read = if (picked.any { it.second.unread }) ThreadAction.MARK_READ else ThreadAction.MARK_UNREAD,
                star = if (picked.isNotEmpty() && picked.all { it.second.starred }) ThreadAction.UNSTAR else ThreadAction.STAR,
                accountId = account,
                canLabel = account?.let(hasLabels) ?: false,
                canSnooze = mailbox.isInboxLike && !isShared,
                canReportSpam = mailbox != Mailbox.Spam && mailbox != Mailbox.Trash,
                deletesForever = mailbox == Mailbox.Trash,
            )
        }
    }
}

/**
 * A thread an action on many conversations takes in, as it was before: to put it back where it
 * was listed when it fails, is cancelled or is undone.
 */
data class BulkItem(
    val key: ThreadKey,
    val row: ThreadRow,
    /** The listings it was in, and where. */
    val places: Map<ListingKey, Int>,
    /** The open groups that found it beyond their list. */
    val found: List<SenderGroupRef> = emptyList(),
)

/** How an action on many conversations went. */
data class BulkResult(
    val action: BulkAction,
    /** Made, or waiting on the device for the connection (offline). */
    val went: List<BulkItem>,
    /** Refused, each with why; put back. */
    val failed: List<Pair<BulkItem, Words>>,
    /** Stopped by Cancel before they went out; put back, nothing sent for them. */
    val stopped: List<BulkItem>,
)

/** One thread's outcome in a batch: made, waiting for the connection, or refused with why. */
sealed interface BulkOutcome {
    data object Done : BulkOutcome
    /** Offline: it waits on the device and is made once the server can be reached. */
    data object Queued : BulkOutcome
    data class Failed(val reason: Words) : BulkOutcome
}
