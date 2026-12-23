package com.riangle.nimbra.background

import android.content.res.Resources
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Authenticity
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
    /** When it shows, in ms since 1970: now when null (new mail), else the snooze's return. */
    val fireAtMs: Long? = null,
    /** Who new mail is from, for their picture; null for the summary and a snooze's return. */
    val sender: From? = null,
    /** The sender's picture as found ([com.riangle.nimbra.model.withPictures]); null shows the app's icon. */
    val picture: ByteArray? = null,
    /**
     * New mail filed in the user's own folders and labels, not the inbox
     * (`newUnreadElsewhere`): it goes once read, trashed, spammed or deleted, never for not
     * being in the inbox ([com.riangle.nimbra.model.withdrawReadNotifications]).
     */
    val elsewhere: Boolean = false,
) {
    /** Who a thread's notification is from, and what their mail earned for their picture. */
    data class From(val name: String, val address: String, val authenticity: Authenticity)

    /** A thread's notification has Done and Mark as read; the summary has none. */
    val hasActions: Boolean get() = thread != null

    /** Grouped by account, as on the Mac. */
    val group: String get() = NotificationId.group(account)

    /**
     * The same for an encrypted message: who it is from, and none of what was decrypted, neither
     * its words nor the subject that came inside (a notification shows on the lock screen, and
     * the system keeps it).
     */
    fun withheld(): MailNotification = copy(subtitle = "", body = NoteText.EncryptedMessage)

    companion object {
        fun id(account: String, thread: String) = NotificationId.thread(account, thread)

        /**
         * A Send later message that was due and cannot be protected as it asks. It names neither
         * its subject nor who it is to: either may be what was to be encrypted.
         */
        fun heldSend(account: String, draft: String, sound: Boolean) = MailNotification(
            id = NotificationId.heldSend(account, draft), account = account, thread = null,
            title = NoteText.HeldSend, body = NoteText.HeldSendWhy, sound = sound,
        )

        /**
         * New mail from `check_for_changes`, as the Mac shows it: nothing when notifications are
         * off (`notify`) or the account's switch is off; one notification for each thread the
         * engine names (the first few, blocked senders already left out), then one that counts
         * the rest. Sender, subject and the first words.
         */
        fun newMail(result: SyncResult, account: String, muted: Boolean, sound: Boolean): List<MailNotification> {
            if (!result.notify || muted) return emptyList()
            val filed = result.newUnreadElsewhere.toSet()
            val notes = result.named.map { thread(it, account, sound).copy(elsewhere = it.id in filed) }
            if (result.moreNew == 0u) return notes
            return notes + MailNotification(
                id = NotificationId.summary(account), account = account, thread = null,
                title = NoteText.AppName, body = NoteText.MoreNew(result.moreNew.toInt()), sound = sound,
            )
        }

        /** One new thread: sender, subject and the first words. */
        fun thread(row: ThreadRow, account: String, sound: Boolean): MailNotification {
            val owner = row.accountId ?: account
            val address = row.senderAddress?.trim().orEmpty()
            return MailNotification(
                id = id(owner, row.id), account = owner, thread = row.id,
                title = NoteText.Verbatim(row.sender), subtitle = row.subject, body = NoteText.Verbatim(row.snippet), sound = sound,
                sender = if ('@' in address) From(row.sender, address, row.authenticity) else null,
            )
        }

        /**
         * A snooze or a reminder coming back: "Back from snooze", or "No reply yet" for a
         * reminder, over the subject. [atMs] schedules it for its time.
         */
        fun snoozeReturn(snoozed: SnoozedThread, account: String, sound: Boolean, atMs: Long? = null): MailNotification {
            val owner = snoozed.accountId ?: account
            return MailNotification(
                id = id(owner, snoozed.threadId), account = owner, thread = snoozed.threadId,
                title = if (snoozed.onlyIfNoReply) NoteText.NoReplyYet else NoteText.BackFromSnooze,
                body = NoteText.Verbatim(snoozed.subject), sound = sound, isReturn = true, fireAtMs = atMs,
            )
        }

        /**
         * The snoozes' returns to schedule now: those still ahead, of accounts whose switch is
         * on, the soonest first and at most [limit] of them (as iOS keeps 64 waiting).
         */
        fun returns(
            snoozed: List<Pair<String, SnoozedThread>>,
            nowMs: Long,
            muted: Set<String>,
            sound: Boolean,
            limit: Int = RETURNS_LIMIT,
        ): List<MailNotification> = snoozed
            .filter { (account, thread) -> thread.untilMs > nowMs && (thread.accountId ?: account) !in muted }
            .sortedBy { it.second.untilMs }
            .take(limit)
            .map { (account, thread) -> snoozeReturn(thread, account, sound, atMs = thread.untilMs) }

        /** How many snooze returns wait scheduled at most. */
        const val RETURNS_LIMIT = 64
    }
}

/** A notification's words: mail as it came, or Nimbra's own (resolved by the notifier). */
sealed interface NoteText {
    data class Verbatim(val text: String) : NoteText
    data object AppName : NoteText
    data class MoreNew(val count: Int) : NoteText
    data object BackFromSnooze : NoteText
    data object NoReplyYet : NoteText
    data object EncryptedMessage : NoteText
    data object HeldSend : NoteText
    data object HeldSendWhy : NoteText

    fun resolve(resources: Resources): String = when (this) {
        is Verbatim -> text
        AppName -> resources.getString(R.string.app_name)
        is MoreNew -> resources.getQuantityString(R.plurals.more_new_messages, count, count)
        BackFromSnooze -> resources.getString(R.string.back_from_snooze)
        NoReplyYet -> resources.getString(R.string.no_reply_yet)
        EncryptedMessage -> resources.getString(R.string.encrypted_message)
        HeldSend -> resources.getString(R.string.held_send_title)
        HeldSendWhy -> resources.getString(R.string.held_send_body)
    }
}
