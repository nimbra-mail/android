package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadRow

// How a mailbox reads in Mailboxes and at the top of its list (iOS: Mailbox+Display.swift):
// its kit icon and what it counts, as the Mac's sidebar draws them. Names are resources, in
// the screens (`features/mailboxes/MailboxTitles.kt`).

/** The inbox or one of its categories: Done takes a thread out of it. */
val Mailbox.isInboxLike: Boolean
    get() = this == Mailbox.Inbox || InboxSplit.of(this) != null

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
 * The label ids whose counts the row adds up, and whether it shows the unread threads or all
 * of them (Drafts), as the Mac does. Null: no count (Trash, Sent, All Mail).
 */
val Mailbox.countedLabels: Pair<List<String>, Boolean>?
    get() = when (this) {
        Mailbox.Inbox -> listOf("INBOX") to true
        is Mailbox.Split, Mailbox.Priority, Mailbox.Other -> InboxSplit.of(this)?.let { it.labelIds to true }
        Mailbox.Important -> listOf("IMPORTANT") to true
        // Spam's unread, so a real message caught as spam is seen, as on the Mac.
        Mailbox.Spam -> listOf("SPAM") to true
        Mailbox.Drafts -> listOf("DRAFT") to false
        is Mailbox.Label -> listOf(id) to true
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
        Mailbox.Priority -> "priority"
        Mailbox.Other -> "other"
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
        // A route kept from before Social's mail went to Updates opens Updates.
        SplitCategory.entries.firstOrNull { it.name.lowercase() == routeId.removePrefix("split:") }
            ?.let { Mailbox.Split(if (it == SplitCategory.SOCIAL) SplitCategory.UPDATES else it) }
    else -> listOf(
        Mailbox.Inbox, Mailbox.Priority, Mailbox.Other, Mailbox.Starred, Mailbox.Important, Mailbox.Snoozed, Mailbox.Reminders, Mailbox.Drafts,
        Mailbox.Sent, Mailbox.Done, Mailbox.AllMail, Mailbox.Spam, Mailbox.Trash,
    ).firstOrNull { it.routeId == routeId }
}

/**
 * The mailbox a search result is in, as the Mac's search shows it (desktop's
 * `list::mailbox_of`, iOS: `Mailbox.found(labels:)`), from the labels every account gives a
 * thread (an IMAP account's folders are given Gmail's): where it really is first (Trash, Spam),
 * then Inbox, Drafts, Sent, and otherwise Done. A thread with no labels at all is not guessed at.
 */
fun foundMailbox(labels: List<String>): Mailbox? = when {
    labels.isEmpty() -> null
    "TRASH" in labels -> Mailbox.Trash
    "SPAM" in labels -> Mailbox.Spam
    "INBOX" in labels -> Mailbox.Inbox
    "DRAFT" in labels -> Mailbox.Drafts
    "SENT" in labels -> Mailbox.Sent
    else -> Mailbox.Done
}

/** The mailbox the thread is in, from its row's labels ([foundMailbox]), for a search result's pill. Null when the row did not say. */
val ThreadRow.place: Mailbox? get() = foundMailbox(labels)
