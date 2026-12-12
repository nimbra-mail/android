package com.riangle.nimbra.background

import android.content.res.Resources
import com.riangle.nimbra.R
import com.riangle.nimbra.core.SnoozedThread
import com.riangle.nimbra.core.SyncResult
import com.riangle.nimbra.core.ThreadRow

/**
 * A local notification as Nimbra shows it, before it becomes the system's (iOS:
 * `MailNotification.swift`): what it says, decided here so the rules are tested without the
 * system.
 *
 * Ids follow the Mac's ([NotificationId]): `acct:<account>:<thread>`, and `acct:<account>:more`
 * for the summary of the rest. A thread therefore never stacks up twice, and a snooze's
 * return replaces the new-mail notification of the same thread.
 */
data class MailNotification(
    val id: String,
    val account: String,
    /** The thread it opens; null for the summary. */
    val thread: String?,
    val title: NoteText,
    val subtitle: String = "",
    val body: NoteText,
    /** Plays the new mail sound (Preferences). */
    val sound: Boolean,
    /** A snooze or a reminder coming back, rather than new mail: it stays when its thread is read. */
    val isReturn: Boolean = false,
) {
    /** A thread's notification has Done and Mark as read; the summary has none. */
    val hasActions: Boolean get() = thread != null

    /** Grouped by account, as on the Mac. */
    val group: String get() = NotificationId.group(account)

    companion object {
        fun id(account: String, thread: String) = NotificationId.thread(account, thread)

        /**
         * New mail from `check_for_changes`, as the Mac shows it: nothing when notifications are
         * off (`notify`) or the account's switch is off; one notification for each thread the
         * engine names (the first few, blocked senders already left out), then one that counts
         * the rest. Sender, subject and the first words.
         */
        fun newMail(result: SyncResult, account: String, muted: Boolean, sound: Boolean): List<MailNotification> {
            if (!result.notify || muted) return emptyList()
            val notes = result.named.map { thread(it, account, sound) }
            if (result.moreNew == 0u) return notes
            return notes + MailNotification(
                id = NotificationId.summary(account), account = account, thread = null,
                title = NoteText.AppName, body = NoteText.MoreNew(result.moreNew.toInt()), sound = sound,
            )
        }

        /** One new thread: sender, subject and the first words. */
        fun thread(row: ThreadRow, account: String, sound: Boolean): MailNotification {
            val owner = row.accountId ?: account
            return MailNotification(
                id = id(owner, row.id), account = owner, thread = row.id,
                title = NoteText.Verbatim(row.sender), subtitle = row.subject, body = NoteText.Verbatim(row.snippet), sound = sound,
            )
        }

        /** A snooze or a reminder coming back: "Back from snooze", or "No reply yet" for a reminder, over the subject. */
        fun snoozeReturn(snoozed: SnoozedThread, account: String, sound: Boolean): MailNotification {
            val owner = snoozed.accountId ?: account
            return MailNotification(
                id = id(owner, snoozed.threadId), account = owner, thread = snoozed.threadId,
                title = if (snoozed.onlyIfNoReply) NoteText.NoReplyYet else NoteText.BackFromSnooze,
                body = NoteText.Verbatim(snoozed.subject), sound = sound, isReturn = true,
            )
        }
    }
}

/** A notification's words: mail as it came, or Nimbra's own (resolved by the notifier). */
sealed interface NoteText {
    data class Verbatim(val text: String) : NoteText
    data object AppName : NoteText
    data class MoreNew(val count: Int) : NoteText
    data object BackFromSnooze : NoteText
    data object NoReplyYet : NoteText

    fun resolve(resources: Resources): String = when (this) {
        is Verbatim -> text
        AppName -> resources.getString(R.string.app_name)
        is MoreNew -> resources.getQuantityString(R.plurals.more_new_messages, count, count)
        BackFromSnooze -> resources.getString(R.string.back_from_snooze)
        NoReplyYet -> resources.getString(R.string.no_reply_yet)
    }
}
