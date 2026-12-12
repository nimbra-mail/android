package com.riangle.nimbra.model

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
    val id: Long = ids.incrementAndGet(),
) {
    /** What the toast tells. */
    sealed interface What {
        data object MarkedDone : What
        data object MovedToTrash : What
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
    }

    private companion object {
        val ids = AtomicLong()
    }
}
