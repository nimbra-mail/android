package com.riangle.nimbra.features.mailboxes

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.role
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.SharedRole
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.features.inbox.title
import com.riangle.nimbra.model.InboxSplit
import com.riangle.nimbra.model.SharedFolder

// How a mailbox reads in Mailboxes and at the top of its list (iOS: Mailbox+Display.swift):
// its name and kit icon, as the Mac's sidebar names and draws them.

/** The mailbox's name: its own, or for a label, [labelName]; an inbox category's as Gmail names it with [asGmail] ([namesAsGmail]). */
@Composable
fun Mailbox.title(labelName: String? = null, asGmail: Boolean = true): String = when (this) {
    Mailbox.Inbox -> stringResource(R.string.inbox)
    is Mailbox.Split, Mailbox.Priority, Mailbox.Other -> stringResource(InboxSplit.of(this).title(asGmail))
    Mailbox.Starred -> stringResource(R.string.mailbox_starred)
    Mailbox.Important -> stringResource(R.string.mailbox_important)
    Mailbox.Snoozed -> stringResource(R.string.mailbox_snoozed)
    Mailbox.Reminders -> stringResource(R.string.mailbox_reminders)
    Mailbox.Drafts -> stringResource(R.string.mailbox_drafts)
    Mailbox.Sent -> stringResource(R.string.mailbox_sent)
    Mailbox.Done -> stringResource(R.string.mailbox_done)
    Mailbox.AllMail -> stringResource(R.string.mailbox_all_mail)
    Mailbox.Spam -> stringResource(R.string.mailbox_spam)
    Mailbox.Trash -> stringResource(R.string.mailbox_trash)
    is Mailbox.Label -> labelName.orEmpty()
}

/** The kit's glyph for the mailbox. */
val Mailbox.icon: NimbraIcon
    get() = when (this) {
        Mailbox.Inbox -> NimbraIcon.Inbox
        is Mailbox.Split, Mailbox.Priority, Mailbox.Other -> InboxSplit.of(this).icon
        Mailbox.Starred -> NimbraIcon.Star
        Mailbox.Important -> NimbraIcon.Activity
        Mailbox.Snoozed -> NimbraIcon.Clock
        Mailbox.Reminders -> NimbraIcon.Bell
        Mailbox.Drafts -> NimbraIcon.Draft
        Mailbox.Sent -> NimbraIcon.Send
        Mailbox.Done -> NimbraIcon.Done
        Mailbox.AllMail -> NimbraIcon.Archive
        Mailbox.Spam -> NimbraIcon.Ban
        Mailbox.Trash -> NimbraIcon.Trash
        is Mailbox.Label -> NimbraIcon.Tag
    }

/** An inbox category's glyph, or the inbox's own (null). */
private val InboxSplit?.icon: NimbraIcon
    get() = when (this) {
        null -> NimbraIcon.Inbox
        InboxSplit.IMPORTANT -> NimbraIcon.Zap
        InboxSplit.PRIMARY -> NimbraIcon.Users
        InboxSplit.UPDATES -> NimbraIcon.Bell
        InboxSplit.PROMOTIONS -> NimbraIcon.Tag
        InboxSplit.OTHER -> NimbraIcon.Archive
    }

/** A shared mailbox's folder's icon: its job's, else a folder's. */
val SharedFolder.icon: NimbraIcon
    get() = when (role) {
        SharedRole.INBOX -> NimbraIcon.Inbox
        SharedRole.SENT -> Mailbox.Sent.icon
        SharedRole.DRAFTS -> Mailbox.Drafts.icon
        SharedRole.TRASH -> Mailbox.Trash.icon
        SharedRole.SPAM -> Mailbox.Spam.icon
        SharedRole.ARCHIVE -> NimbraIcon.Archive
        null -> NimbraIcon.Folder
    }
