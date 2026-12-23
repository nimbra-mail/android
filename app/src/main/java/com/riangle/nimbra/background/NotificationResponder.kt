package com.riangle.nimbra.background

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.riangle.nimbra.model.answerNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Takes the answers to Nimbra's notifications (iOS: `NotificationResponder.swift`): a tap
 * opens the thread in the Inbox (`MainActivity` reads [opened]), and Done, Mark as read and
 * Delete run without opening the app ([NotificationActionReceiver]).
 */
object NotificationResponder {
    /** A tap: MainActivity opens the thread. */
    const val OPEN = "com.riangle.nimbra.OPEN_NOTIFICATION"
    const val DONE = "com.riangle.nimbra.NOTIFICATION_DONE"
    const val MARK_READ = "com.riangle.nimbra.NOTIFICATION_READ"
    const val TRASH = "com.riangle.nimbra.NOTIFICATION_TRASH"
    private const val ID = "nimbra.id"
    private const val SUBJECT = "nimbra.subject"

    /** A tapped notification: its `acct:` id, and the thread's subject as it showed it. */
    data class Opened(val id: String, val subject: String)

    /** What a tap on [notification] opens. */
    fun openIntent(context: Context, notification: MailNotification): PendingIntent {
        // The subject as the notification showed it (new mail: the subtitle; a snooze back:
        // the body), for a thread opened before it is listed.
        val subject = notification.subtitle.ifEmpty { (notification.body as? NoteText.Verbatim)?.text.orEmpty() }
        val intent = SystemNotifier.mainActivity(context)
            .setAction(OPEN)
            .setIdentifier(notification.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(ID, notification.id)
            .putExtra(SUBJECT, subject)
        return PendingIntent.getActivity(context, notification.id.hashCode(), intent, SystemNotifier.FLAGS)
    }

    /** A button ([NotificationButton]) on the notification [id]. */
    fun actionIntent(context: Context, id: String, action: String): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(action)
            .setIdentifier(id)
            .putExtra(ID, id)
        return PendingIntent.getBroadcast(context, (id + action).hashCode(), intent, SystemNotifier.FLAGS)
    }

    /** The notification a tap opened the app with, if it did. */
    fun opened(intent: Intent?): Opened? {
        if (intent?.action != OPEN) return null
        val id = intent.getStringExtra(ID) ?: return null
        if (NotificationId.parse(id) == null && NotificationId.heldSendAccount(id) == null) return null
        return Opened(id, intent.getStringExtra(SUBJECT).orEmpty())
    }

    internal fun id(intent: Intent): String? = intent.getStringExtra(ID)?.takeIf { NotificationId.parse(it) != null }
}

/**
 * Done, Mark as read and Delete on a thread's notification, without opening the app: the model in
 * front, or one of its own over the shared engine ([BackgroundModel]), changes the thread and
 * takes the notification away.
 */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = NotificationButton.of(intent.action)?.action ?: return
        val id = NotificationResponder.id(intent) ?: return
        val pending = goAsync()
        scope.launch(Dispatchers.Main) {
            try {
                BackgroundModel.of(context).answerNotification(id, action)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob())
    }
}
