package com.riangle.nimbra.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.core.CatchUpResult
import com.riangle.nimbra.core.LeftBehind
import com.riangle.nimbra.core.MovedToDrafts
import com.riangle.nimbra.core.SentCopy
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.ToastView
import com.riangle.nimbra.design.text
import com.riangle.nimbra.features.labels.done
import com.riangle.nimbra.features.mailboxes.title
import com.riangle.nimbra.features.selection.bulkRunning
import com.riangle.nimbra.features.selection.bulkSummary
import com.riangle.nimbra.features.selection.deletedManyForever
import com.riangle.nimbra.features.selection.icon
import com.riangle.nimbra.model.SnoozeTimeText
import com.riangle.nimbra.model.Toast
import com.riangle.nimbra.model.Words

/**
 * The toast the model shows, in words and with its glyph, and Undo when it offers one; Cancel
 * before it while an action on many conversations runs ([onCancel]).
 */
@Composable
fun ToastHost(toast: Toast, onUndo: () -> Unit, modifier: Modifier = Modifier, onCancel: () -> Unit = {}) {
    val (icon, text) = when (val what = toast.what) {
        is Toast.What.SenderSorted -> NimbraIcon.Inbox to when (val category = what.category) {
            null -> stringResource(R.string.sender_sorted_automatic, what.name)
            else -> stringResource(if (what.onGmail) R.string.sender_sorted_gmail else R.string.sender_sorted, what.name, stringResource(category.title(what.style)))
        }
        is Toast.What.LabelCreated -> NimbraIcon.Tag to stringResource(R.string.label_created, what.name)
        is Toast.What.MovedToLabel -> NimbraIcon.Folder to stringResource(R.string.moved_to_label, what.name)
        is Toast.What.AccountTurnedOff -> NimbraIcon.Power to stringResource(R.string.account_turned_off, what.email)
        is Toast.What.LabelDeleted -> NimbraIcon.Tag to stringResource(what.deletion.done)
        is Toast.What.Blocked -> NimbraIcon.Ban to stringResource(R.string.sender_blocked, what.name)
        is Toast.What.SenderAccepted -> NimbraIcon.Check to stringResource(R.string.gatekeeper_accepted, what.name)
        is Toast.What.SenderRefused -> NimbraIcon.Ban to stringResource(R.string.gatekeeper_blocked, what.name)
        is Toast.What.SendersAnswered -> (if (what.anyAccepted) NimbraIcon.Check else NimbraIcon.Ban) to
            pluralStringResource(R.plurals.gatekeeper_answered, what.count, what.count)
        Toast.What.UnblockNeedsConnection -> NimbraIcon.WifiOff to stringResource(R.string.gatekeeper_undo_offline)
        Toast.What.BlockNeedsConnection -> NimbraIcon.WifiOff to stringResource(R.string.gatekeeper_offline)
        is Toast.What.Unblocked -> NimbraIcon.Ban to stringResource(R.string.sender_unblocked, what.name)
        Toast.What.MarkedDone -> NimbraIcon.Done to stringResource(R.string.marked_done)
        Toast.What.MovedToTrash -> NimbraIcon.Trash to stringResource(R.string.moved_to_trash)
        Toast.What.ReportedSpam -> NimbraIcon.Ban to stringResource(R.string.reported_as_spam)
        Toast.What.Restored -> NimbraIcon.Done to stringResource(R.string.restored)
        Toast.What.MovedToInbox -> NimbraIcon.Done to stringResource(R.string.moved_to_inbox)
        Toast.What.DeletedForever -> NimbraIcon.Trash to stringResource(R.string.deleted_forever)
        is Toast.What.Snoozed -> (if (what.onlyIfNoReply) NimbraIcon.Bell else NimbraIcon.Clock) to stringResource(
            if (what.onlyIfNoReply) R.string.reminder_if_nobody_replies else R.string.snoozed_until,
            SnoozeTimeText.hint(what.untilMs),
        )
        Toast.What.Sending -> NimbraIcon.Send to stringResource(R.string.sending)
        is Toast.What.MessageSent -> NimbraIcon.Send to withCopyNote(stringResource(R.string.message_sent), what.copy)
        is Toast.What.WaitingForConnection -> NimbraIcon.WifiOff to stringResource(
            if (what.kept) R.string.offline_sent_when_back else R.string.offline_keep_open,
        )
        is Toast.What.MaybeSent -> NimbraIcon.Alert to maybeSent(what)
        is Toast.What.NotSent -> NimbraIcon.Alert to
            stringResource(R.string.was_not_sent, quoted(what.subject)) + " " + whereNow(what.inDrafts)
        is Toast.What.SignedOutNotSent -> NimbraIcon.Alert to stringResource(R.string.not_sent_signed_out, quoted(what.subject))
        is Toast.What.SentWaiting -> NimbraIcon.Send to
            withCopyNote(stringResource(R.string.sent_which_was_waiting, quoted(what.subject)), what.copy)
        is Toast.What.LeftBehind -> NimbraIcon.Alert to leftBehind(what.moved)
        is Toast.What.BackOnline -> NimbraIcon.Send to backOnline(what.done)
        is Toast.What.ScheduledSent -> NimbraIcon.Send to scheduledOutcome(what)
        is Toast.What.ScheduledMaybeSent, is Toast.What.ScheduledGone -> NimbraIcon.Alert to scheduledOutcome(what)
        is Toast.What.ScheduledOutcomes -> NimbraIcon.Alert to what.parts.map { scheduledOutcome(it) }.joinToString(" ")
        is Toast.What.Scheduled -> NimbraIcon.Clock to stringResource(R.string.scheduled_for, Words.time(what.atMs))
        is Toast.What.Rescheduled -> NimbraIcon.Clock to stringResource(R.string.rescheduled_for, Words.time(what.atMs))
        Toast.What.ScheduleCancelled -> NimbraIcon.Clock to stringResource(R.string.schedule_cancelled)
        Toast.What.NoLongerScheduled -> NimbraIcon.Alert to stringResource(R.string.no_longer_scheduled)
        Toast.What.BeingSent -> NimbraIcon.Send to stringResource(R.string.being_sent_now)
        is Toast.What.StaysScheduled -> NimbraIcon.Alert to stringResource(R.string.not_sent_stays_scheduled, quoted(what.subject))
        Toast.What.ScheduleNotSaved -> NimbraIcon.WifiOff to stringResource(R.string.schedule_not_saved)
        is Toast.What.NotScheduled -> NimbraIcon.Alert to stringResource(R.string.not_scheduled, quoted(what.subject))
        is Toast.What.DraftHeld -> if (what.why == null) {
            NimbraIcon.WifiOff to stringResource(R.string.draft_held_offline)
        } else {
            NimbraIcon.Alert to stringResource(R.string.draft_not_saved_because, what.why.text()) +
                if (what.kept) " " + whereNow(inDrafts = false) else ""
        }
        Toast.What.DraftGone -> NimbraIcon.Alert to stringResource(R.string.draft_gone)
        Toast.What.FinishWriting -> NimbraIcon.Alert to stringResource(R.string.finish_writing_first)
        is Toast.What.KeysAdded -> NimbraIcon.Key to pluralStringResource(R.plurals.keys_added, what.count, what.count)
        is Toast.What.KeyAdded -> NimbraIcon.Key to stringResource(R.string.key_added_for, what.address)
        is Toast.What.KeyFileSaved -> NimbraIcon.Key to stringResource(R.string.key_file_saved, what.name)
        Toast.What.LinkCopied -> NimbraIcon.Copy to stringResource(R.string.link_copied)
        Toast.What.LinkNotFound -> NimbraIcon.Alert to stringResource(R.string.link_not_found)
        Toast.What.LinkNotUnderstood -> NimbraIcon.Alert to stringResource(R.string.link_not_understood)
        is Toast.What.EmptyingBin -> NimbraIcon.Trash to stringResource(R.string.emptying_bin, binName(what.spam))
        is Toast.What.BinAlreadyEmpty -> NimbraIcon.Trash to stringResource(R.string.bin_already_empty, binName(what.spam))
        is Toast.What.BinEmptied -> NimbraIcon.Trash to pluralStringResource(R.plurals.bin_emptied, what.count, what.count, binName(what.spam))
        is Toast.What.BinNotEmptied -> NimbraIcon.Alert to stringResource(R.string.bin_not_emptied, binName(what.spam))
        is Toast.What.FilterSaved -> NimbraIcon.Sort to stringResource(if (what.isNew) R.string.filters_created else R.string.filters_saved)
        is Toast.What.FilterDone -> NimbraIcon.Sort to pluralStringResource(R.plurals.filters_done, what.count, what.count)
        Toast.What.FilterNotApplied -> NimbraIcon.Alert to stringResource(R.string.filters_not_applied)
        Toast.What.FilterDeleted -> NimbraIcon.Trash to stringResource(R.string.filters_deleted)
        Toast.What.FilterNotSaved -> NimbraIcon.Alert to stringResource(R.string.filters_not_saved)
        is Toast.What.BulkRunning -> what.action.icon to bulkRunning(what)
        is Toast.What.BulkDone -> when {
            what.failed > 0 -> NimbraIcon.Alert
            what.undoing -> NimbraIcon.Undo
            else -> what.action.icon
        } to bulkSummary(what)
        is Toast.What.DeletedManyForever -> (if (what.failed > 0) NimbraIcon.Alert else NimbraIcon.Trash) to deletedManyForever(what)
        is Toast.What.SelectedFirst -> NimbraIcon.Check to pluralStringResource(R.plurals.selected_the_first, what.count, what.count)
    }
    ToastView(
        icon,
        text,
        modifier,
        iconTint = if (icon == NimbraIcon.WifiOff) NimbraTheme.colors.accentAmber else NimbraTheme.colors.textSecondary,
        // While an action on many conversations runs, Undo stands beside Stop and has words of
        // its own: several languages say "Cancel" and "Undo" with one word.
        action = if (toast.hasUndo) stringResource(if (toast.progress != null) R.string.toast_undo_all else R.string.undo) else null,
        onAction = onUndo,
        countdown = toast.countdown,
        cancel = if (toast.cancel != null) stringResource(R.string.toast_stop) else null,
        onCancel = onCancel,
        progress = toast.progress,
        isWorking = (toast.what as? Toast.What.FilterSaved)?.applying == true,
    )
}

/** Trash or Spam, as Empty Trash's and Empty Spam's toasts name it. */
@Composable
private fun binName(spam: Boolean): String = stringResource(if (spam) R.string.mailbox_spam else R.string.mailbox_trash)

/** What became of due messages, of one kind. */
@Composable
private fun scheduledOutcome(what: Toast.What): String = when (what) {
    is Toast.What.ScheduledSent -> withCopyNote(pluralStringResource(R.plurals.scheduled_sent, what.count, what.count), what.copy)
    is Toast.What.ScheduledMaybeSent -> pluralStringResource(R.plurals.scheduled_maybe_sent, what.count, what.count)
    is Toast.What.ScheduledGone -> stringResource(R.string.scheduled_gone, quoted(what.subject))
    is Toast.What.MaybeSent -> maybeSent(what)
    else -> ""
}

@Composable
private fun maybeSent(what: Toast.What.MaybeSent): String =
    stringResource(R.string.may_already_be_sent, quoted(what.subject)) + " " + whereNow(what.inDrafts)

/** A subject in quotes, shortened as the Mac shortens it; "A message" without one. */
@Composable
private fun quoted(subject: String): String {
    val trimmed = subject.trim()
    if (trimmed.isEmpty()) return stringResource(R.string.a_message)
    val short = if (trimmed.codePointCount(0, trimmed.length) > 40) {
        trimmed.substring(0, trimmed.offsetByCodePoints(0, 39)) + "…"
    } else {
        trimmed
    }
    return stringResource(R.string.quoted_subject, short)
}

/** Where a message that was not sent is now. */
@Composable
private fun whereNow(inDrafts: Boolean): String = stringResource(if (inDrafts) R.string.it_is_in_drafts else R.string.it_is_kept_here)

/** What an earlier run left, and where it is now. */
@Composable
private fun leftBehind(moved: MovedToDrafts): String {
    val subject = quoted(moved.subject)
    val why = when (moved.why) {
        LeftBehind.MAYBE_SENT -> stringResource(R.string.may_already_be_sent, subject)
        LeftBehind.REFUSED -> stringResource(R.string.was_not_sent, subject)
        LeftBehind.WRITING -> stringResource(R.string.still_being_written, subject)
        LeftBehind.UNSCHEDULED -> stringResource(R.string.quit_before_keeping, subject)
    }
    return why + " " + whereNow(moved.inDrafts)
}

/** Back online: what waited went, or what went to Drafts instead. */
@Composable
private fun backOnline(done: CatchUpResult): String {
    done.movedToDrafts.firstOrNull()?.let { first ->
        val subject = quoted(first.subject)
        val what = if (first.why == LeftBehind.MAYBE_SENT) {
            stringResource(R.string.back_online_may_be_sent, subject)
        } else {
            stringResource(R.string.back_online_not_sent, subject)
        }
        return what + " " + whereNow(first.inDrafts)
    }
    val sent = done.sent.toInt()
    if (sent <= 0) return stringResource(R.string.back_online)
    return withCopyNote(pluralStringResource(R.plurals.back_online_sent, sent, sent), done.sentCopy)
}

/**
 * [said] (that mail went), and a quiet note when its copy is not in Sent yet: kept on this
 * phone to be filed later, or not confirmed. Nothing more where the provider files it (Gmail,
 * Microsoft, JMAP) or the copy is there. As the Mac's `with_copy_note`.
 */
@Composable
private fun withCopyNote(said: String, copy: SentCopy?): String = when (copy) {
    SentCopy.SAVED_LOCALLY -> said + " " + stringResource(R.string.sent_copy_later)
    SentCopy.UNCONFIRMED -> said + " " + stringResource(R.string.sent_copy_unconfirmed)
    SentCopy.PROVIDER_MANAGED, SentCopy.CONFIRMED, null -> said
}
