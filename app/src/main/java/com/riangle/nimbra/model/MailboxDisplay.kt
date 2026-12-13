package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.core.ThreadAction

// How a mailbox reads in Mailboxes and at the top of its list (iOS: Mailbox+Display.swift):
// its kit icon and what it counts, as the Mac's sidebar draws them. Names are resources, in
// the screens (`features/mailboxes/MailboxTitles.kt`).

/** The inbox or a Split Inbox category: Done takes a thread out of it. */
val Mailbox.isInboxLike: Boolean
    get() = this == Mailbox.Inbox || this is Mailbox.Split

/**
 * What takes a thread out of this mailbox and back to the inbox, where the Mac's Done does
 * that instead of archiving: Done, Spam, Trash. Null elsewhere.
 */
val Mailbox.restoringAction: ThreadAction?
    get() = when (this) {
        Mailbox.Done -> ThreadAction.MOVE_TO_INBOX
        Mailbox.Spam -> ThreadAction.NOT_SPAM
        Mailbox.Trash -> ThreadAction.UNTRASH
        else -> null
    }

/**
 * The label id whose counts the row shows, and whether it shows the unread threads or all
 * of them (Drafts), as the Mac does. Null: no count (Trash, Sent, All Mail).
 */
val Mailbox.countedLabel: Pair<String, Boolean>?
    get() = when (this) {
        Mailbox.Inbox -> "INBOX" to true
        is Mailbox.Split -> category.labelId to true
        Mailbox.Important -> "IMPORTANT" to true
        // Spam's unread, so a real message caught as spam is seen, as on the Mac.
        Mailbox.Spam -> "SPAM" to true
        Mailbox.Drafts -> "DRAFT" to false
        is Mailbox.Label -> id to true
        else -> null
    }

/**
 * The mailbox as a route's argument ("inbox", "split:updates", "label:Label_7"), and back
 * ([mailboxOf]).
 */
val Mailbox.routeId: String
    get() = when (this) {
        Mailbox.Inbox -> "inbox"
        is Mailbox.Split -> "split:" + category.name.lowercase()
        Mailbox.Starred -> "starred"
        Mailbox.Important -> "important"
        Mailbox.Snoozed -> "snoozed"
        Mailbox.Reminders -> "reminders"
        Mailbox.Drafts -> "drafts"
        Mailbox.Sent -> "sent"
        Mailbox.Done -> "done"
        Mailbox.AllMail -> "all-mail"
        Mailbox.Spam -> "spam"
        Mailbox.Trash -> "trash"
        is Mailbox.Label -> "label:$id"
    }

/** The mailbox a [routeId] names; null for one it does not. */
fun mailboxOf(routeId: String): Mailbox? = when {
    routeId.startsWith("label:") -> Mailbox.Label(routeId.removePrefix("label:"))
    routeId.startsWith("split:") ->
        SplitCategory.entries.firstOrNull { it.name.lowercase() == routeId.removePrefix("split:") }?.let { Mailbox.Split(it) }
    else -> listOf(
        Mailbox.Inbox, Mailbox.Starred, Mailbox.Important, Mailbox.Snoozed, Mailbox.Reminders, Mailbox.Drafts,
        Mailbox.Sent, Mailbox.Done, Mailbox.AllMail, Mailbox.Spam, Mailbox.Trash,
    ).firstOrNull { it.routeId == routeId }
}
