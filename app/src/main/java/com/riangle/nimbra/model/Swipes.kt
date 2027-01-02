package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox

/**
 * What a swipe on a thread's row does, as Settings › Swipe Actions offers it: the Mac's own
 * swipe actions (iOS: Swipes.swift). [key] is how it is kept on this phone.
 */
enum class SwipeChoice(val key: String) {
    /** No button in that place. */
    None("none"),
    /** Out of the inbox (back to it from Done, Spam and Trash). */
    Done("done"),
    Snooze("snooze"),
    /** To Trash (in Trash, Delete forever, asked first). */
    Trash("trash"),
    /** Read or unread, whichever it is not. */
    Read("read"),
    /** Starred or not. */
    Star("star");

    companion object {
        /** The choice kept as [key]; null for nothing kept or a value this version does not know. */
        fun of(key: String?): SwipeChoice? = entries.firstOrNull { it.key == key }
    }
}

/**
 * A button behind a swiped row, as the row shows it: a choice read for the mailbox it is in
 * and the thread's state.
 */
enum class SwipeButtonKind {
    Done, MoveToInbox, Snooze, Trash, DeleteForever, Read, Unread, Star, Unstar;

    /** It takes the thread out of the list at once: the row leaves the way it was swiped. The two that ask first stay. */
    val leaves: Boolean get() = this == Done || this == MoveToInbox || this == Trash
}

/**
 * The swipes' actions, as on the Mac. Right: one button, which a full swipe runs. Left: the
 * button beside the row ([left]) and the one at the edge ([leftFull]), which a full swipe
 * runs. Done to the right and Snooze then Trash to the left unless chosen. Kept on this phone
 * ([DeviceSettings.swipes]).
 */
data class Swipes(val right: SwipeChoice, val left: SwipeChoice, val leftFull: SwipeChoice) {
    /**
     * The buttons to the right of a row swiped left, from the row out (the outermost last):
     * no None, and one button where both places have the same action.
     */
    val leftChoices: List<SwipeChoice>
        get() = listOf(left, leftFull).filter { it != SwipeChoice.None }.distinct()

    /** The button to the left of a row swiped right. */
    val rightChoices: List<SwipeChoice>
        get() = if (right == SwipeChoice.None) emptyList() else listOf(right)

    /**
     * The buttons a row in [mailbox] shows, swiped right ([towardsRight]) or left: Done where
     * it takes the thread out (an inbox) or back in (Done, Spam, Trash) and nowhere else;
     * Snooze in an inbox only; Trash as Delete forever in Trash; Read and Star as what they
     * would change the thread to. [canSnooze]: not for a shared mailbox's mail.
     */
    fun buttons(towardsRight: Boolean, mailbox: Mailbox, isUnread: Boolean, isStarred: Boolean, canSnooze: Boolean = true): List<SwipeButtonKind> =
        (if (towardsRight) rightChoices else leftChoices).mapNotNull { choice ->
            when (choice) {
                SwipeChoice.None -> null
                SwipeChoice.Done -> when {
                    mailbox.isInboxLike -> SwipeButtonKind.Done
                    mailbox.restoringAction != null -> SwipeButtonKind.MoveToInbox
                    else -> null
                }
                SwipeChoice.Snooze -> if (mailbox.isInboxLike && canSnooze) SwipeButtonKind.Snooze else null
                SwipeChoice.Trash -> if (mailbox == Mailbox.Trash) SwipeButtonKind.DeleteForever else SwipeButtonKind.Trash
                SwipeChoice.Read -> if (isUnread) SwipeButtonKind.Read else SwipeButtonKind.Unread
                SwipeChoice.Star -> if (isStarred) SwipeButtonKind.Unstar else SwipeButtonKind.Star
            }
        }

    /** Each place's choice under its key, as kept on this phone. */
    val kept: Map<String, String>
        get() = mapOf(Key.RIGHT to right.key, Key.LEFT to left.key, Key.LEFT_FULL to leftFull.key)

    /** The keys each place is kept under (iOS's `@AppStorage` keys). */
    object Key {
        const val RIGHT = "Swipe.Right"
        const val LEFT = "Swipe.Left"
        const val LEFT_FULL = "Swipe.LeftFull"
    }

    companion object {
        val standard = Swipes(right = SwipeChoice.Done, left = SwipeChoice.Snooze, leftFull = SwipeChoice.Trash)

        /**
         * As kept ([kept] reads a key); the default in a place with nothing kept, or a value
         * this version does not know (a newer one's).
         */
        fun read(kept: (String) -> String?): Swipes = Swipes(
            right = SwipeChoice.of(kept(Key.RIGHT)) ?: standard.right,
            left = SwipeChoice.of(kept(Key.LEFT)) ?: standard.left,
            leftFull = SwipeChoice.of(kept(Key.LEFT_FULL)) ?: standard.leftFull,
        )

        /**
         * Whether a full swipe runs the outermost of [buttons]: never Delete forever, which
         * asks first.
         */
        fun fullSwipes(buttons: List<SwipeButtonKind>, towardsRight: Boolean): Boolean {
            val outer = (if (towardsRight) buttons.firstOrNull() else buttons.lastOrNull()) ?: return false
            return outer != SwipeButtonKind.DeleteForever
        }
    }
}

/**
 * Inbox type (Settings › Appearance), as on the Mac: the Inbox as it comes, or its starred
 * threads in a section of their own above the rest (in each account's inbox, its split
 * categories and All inboxes). Kept on this phone. (iOS: SettingsChoices.swift.)
 */
enum class InboxType(val key: String) {
    Standard("default"),
    StarredFirst("starred-first");

    companion object {
        /** The type kept as [key]; Default for nothing kept or a value this version does not know. */
        fun of(key: String?): InboxType = entries.firstOrNull { it.key == key } ?: Standard
    }
}
