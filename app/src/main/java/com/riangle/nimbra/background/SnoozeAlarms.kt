package com.riangle.nimbra.background

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The snoozes' returns shown at their time (iOS: a `UNCalendarNotificationTrigger` per return):
 * an alarm for each, which posts the notification when it goes off ([SnoozeReturnReceiver]).
 * The ids of those set are kept in [NotificationStore.pendingReturns], as the system does not
 * list alarms.
 *
 * Exact when Android lets Nimbra set exact alarms (granted at install on Android 12 and 13,
 * allowed in Settings after that); otherwise allowed while idle but inexact, so a return may
 * show a few minutes late while the phone dozes (the system holds it at most about an hour).
 * Nimbra never asks for the exact alarm permission: a late return is not worth a prompt. Alarms
 * do not outlive a restart; the next refresh (WorkManager's, which does) sets them again, and a
 * return whose alarm never went off shows when `wake_due` brings the thread back.
 */
internal class SnoozeAlarms(private val context: Context, private val store: NotificationStore) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    /** Sets [notification]'s alarm for its `fireAtMs`, replacing the one it had. */
    fun schedule(notification: MailNotification) {
        val at = notification.fireAtMs ?: return
        val intent = intent(notification.id)
            .putExtra(ACCOUNT, notification.account)
            .putExtra(THREAD, notification.thread)
            .putExtra(REMINDER, notification.title == NoteText.NoReplyYet)
            .putExtra(SUBJECT, (notification.body as? NoteText.Verbatim)?.text.orEmpty())
            .putExtra(ENCRYPTED, notification.body == NoteText.EncryptedMessage)
            .putExtra(SOUND, notification.sound)
        val pending = PendingIntent.getBroadcast(context, notification.id.hashCode(), intent, SystemNotifier.FLAGS)
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        } catch (_: SecurityException) {
            // Exact alarms taken back between the check and the call: an inexact one instead.
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
        store.changePendingReturns { it + notification.id }
    }

    /** Takes back the alarms of [ids], before they go off. */
    fun cancel(ids: Collection<String>) {
        if (ids.isEmpty()) return
        for (id in ids) {
            val pending = PendingIntent.getBroadcast(context, id.hashCode(), intent(id), SystemNotifier.FLAGS or PendingIntent.FLAG_NO_CREATE)
            if (pending != null) {
                alarms.cancel(pending)
                pending.cancel()
            }
        }
        store.changePendingReturns { it - ids.toSet() }
    }

    private fun intent(id: String) = Intent(context, SnoozeReturnReceiver::class.java)
        .setAction(ACTION)
        .setIdentifier(id)
        .putExtra(ID, id)

    companion object {
        private const val ACTION = "com.riangle.nimbra.SNOOZE_RETURN"
        private const val ID = "nimbra.id"
        private const val ACCOUNT = "nimbra.account"
        private const val THREAD = "nimbra.thread"
        private const val REMINDER = "nimbra.reminder"
        private const val SUBJECT = "nimbra.subject"
        private const val ENCRYPTED = "nimbra.encrypted"
        private const val SOUND = "nimbra.sound"

        /** The return an alarm stands for, to show now; null for an intent that is not one. */
        internal fun returnOf(intent: Intent): MailNotification? {
            if (intent.action != ACTION) return null
            val id = intent.getStringExtra(ID) ?: return null
            val about = NotificationId.parse(id) ?: return null
            val thread = about.thread ?: return null
            return MailNotification(
                id = id, account = about.account, thread = thread,
                title = if (intent.getBooleanExtra(REMINDER, false)) NoteText.NoReplyYet else NoteText.BackFromSnooze,
                body = if (intent.getBooleanExtra(ENCRYPTED, false)) NoteText.EncryptedMessage else NoteText.Verbatim(intent.getStringExtra(SUBJECT).orEmpty()),
                sound = intent.getBooleanExtra(SOUND, true), isReturn = true,
            )
        }
    }
}

/** A snooze's return whose time came: shown now, and no longer waiting. */
class SnoozeReturnReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val note = SnoozeAlarms.returnOf(intent) ?: return
        val store = NotificationStore.live(context)
        store.changePendingReturns { it - note.id }
        val pending = goAsync()
        scope.launch(Dispatchers.Main) {
            try {
                SystemNotifier.live(context, store).post(note)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob())
    }
}
