package com.riangle.nimbra.background

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.media.AudioAttributes
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.riangle.nimbra.MainActivity
import com.riangle.nimbra.R
import com.riangle.nimbra.model.AvatarImage
import com.riangle.nimbra.model.NOTIFICATION_PICTURE_PIXELS

/**
 * The system's notifications (iOS: `SystemNotifier`): the new mail channel of the sound chosen
 * in Settings ([NotificationSound]), new mail from a sender with a picture as a message from
 * them, a thread's buttons (Done, Mark as read and Delete, as Settings › Notifications chooses),
 * and a tap that opens the thread ([NotificationResponder]). Each is posted
 * with its [NotificationId] as its tag, so a thread's replaces its own and only alerts once,
 * and bundled by account under a summary. A snooze's return waits for its time ([SnoozeAlarms]).
 */
class SystemNotifier private constructor(private val context: Context, private val store: NotificationStore) : Notifier {
    private val manager = NotificationManagerCompat.from(context)

    /**
     * The system's prompt, while an activity is there to show it (Android 13 and later):
     * `MainActivity` sets it, as only an activity can ask.
     */
    @Volatile var prompt: (suspend () -> Boolean)? = null

    /** The unread count posted notifications carry, which launchers show on the icon. */
    @Volatile private var badge = 0

    /** The sound chosen in Settings: new mail posts on its channel. */
    @Volatile private var sound = store.sound

    override fun setSound(sound: NotificationSound) {
        this.sound = sound
        makeChannel(context, sound)
    }

    /** The chosen sound's channel, made again if it went (deleted by another sound's choice in another process). */
    private fun channel(): String {
        val sound = sound
        if (context.getSystemService(NotificationManager::class.java).getNotificationChannel(sound.channel) == null) makeChannel(context, sound)
        return sound.channel
    }

    override suspend fun permission(): NotificationPermission = when {
        manager.areNotificationsEnabled() && granted() -> NotificationPermission.Allowed
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || store.prompted -> NotificationPermission.Denied
        else -> NotificationPermission.NotAsked
    }

    override suspend fun requestPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return manager.areNotificationsEnabled()
        val ask = prompt ?: return false
        store.prompted = true
        return ask()
    }

    /** The snoozes' returns waiting for their time. */
    private val alarms = SnoozeAlarms(context, store)

    override suspend fun post(notification: MailNotification) {
        if (notification.fireAtMs != null) {
            alarms.schedule(notification)
            return
        }
        if (!manager.areNotificationsEnabled() || !granted()) return
        val resources = context.resources
        val title = notification.title.resolve(resources)
        val body = notification.body.resolve(resources)
        val text = notification.subtitle.ifEmpty { body }
        val builder = NotificationCompat.Builder(context, channel())
            .setSmallIcon(R.drawable.ic_mail)
            .setColor(ContextCompat.getColor(context, R.color.accent))
            .setContentTitle(title)
            .setContentText(text)
            // Expanded: the subject, then the first words.
            .setStyle(NotificationCompat.BigTextStyle().bigText(listOf(notification.subtitle, body).filter { it.isNotEmpty() }.joinToString("\n")))
            .setCategory(NotificationCompat.CATEGORY_EMAIL)
            .setGroup(notification.group)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setSilent(!notification.sound)
            .setNumber(badge)
            .setContentIntent(NotificationResponder.openIntent(context, notification))
            .addExtras(
                android.os.Bundle().apply {
                    putBoolean(RETURN, notification.isReturn)
                    if (notification.elsewhere) putBoolean(ELSEWHERE, true)
                },
            )
        // The sender's picture beside it, as Messages and Mail show theirs.
        notification.picture?.let(::largeIcon)?.let { picture -> fromSender(builder, notification, picture, title, body) }
        // The buttons chosen in Settings run without opening the app, after the device is
        // unlocked: they change mail.
        if (notification.hasActions) {
            for (button in store.buttons) {
                builder.addAction(action(button.icon.drawable, resources.getString(button.title), notification.id, button.action))
            }
        }
        try {
            manager.notify(notification.id, NOTE, builder.build())
            // Android bundles a group only under a summary of its own: one per account.
            manager.notify(notification.group, SUMMARY, summary(notification.group))
            pruneShortcuts()
        } catch (_: SecurityException) {
            // Turned off between the check and the post: nothing shows.
        }
    }

    /**
     * New mail from a sender with a picture as a message from them (iOS: `SenderIntent`): the
     * sender as its person with their picture, the subject leading the first words, in the
     * conversation of its thread, which a conversation shortcut of its own puts in Android's
     * Conversations (kept off the launcher, and taken away with the notification). Whatever
     * fails leaves the picture as the large icon, as before.
     */
    private fun fromSender(builder: NotificationCompat.Builder, notification: MailNotification, picture: Bitmap, title: String, body: String) {
        val from = notification.sender
        if (from == null || notification.thread == null) {
            builder.setLargeIcon(picture)
            return
        }
        val icon = IconCompat.createWithBitmap(picture)
        val sender = Person.Builder()
            .setName(title.ifEmpty { from.address })
            .setIcon(icon)
            .setKey(from.address.lowercase())
            .setUri("mailto:${from.address}")
            .build()
        // The person the conversation is with is the sender; "me" is only named, never shown.
        val me = Person.Builder().setName(context.getString(R.string.you)).build()
        val text = listOf(notification.subtitle, body).filter { it.isNotEmpty() }.joinToString("\n")
        builder.setStyle(NotificationCompat.MessagingStyle(me).addMessage(text, System.currentTimeMillis(), sender))
        val shortcut = try {
            ShortcutInfoCompat.Builder(context, notification.id)
                .setShortLabel(sender.name ?: from.address)
                .setLongLived(true)
                .setPerson(sender)
                .setIcon(icon)
                .setIntent(mainActivity(context).setAction(Intent.ACTION_VIEW))
                .setExcludedFromSurfaces(ShortcutInfoCompat.SURFACE_LAUNCHER)
                .build()
                .also { ShortcutManagerCompat.pushDynamicShortcut(context, it) }
        } catch (_: RuntimeException) {
            // Refused (rate-limited, or no shortcuts here): a message without its conversation.
            null
        }
        if (shortcut != null) builder.setShortcutInfo(shortcut) else builder.setLargeIcon(picture)
    }

    /**
     * Takes away the conversation shortcuts ([fromSender]) whose notification is gone, so no
     * sender's name or picture stays with the system after their mail was read or dismissed.
     */
    private fun pruneShortcuts() {
        val shown = context.getSystemService(NotificationManager::class.java).activeNotifications
            .filter { it.id == NOTE }.mapNotNull { it.tag }.toSet()
        val gone = try {
            ShortcutManagerCompat.getDynamicShortcuts(context).map { it.id }.filter { NotificationId.parse(it) != null && it !in shown }
        } catch (_: RuntimeException) {
            return
        }
        if (gone.isNotEmpty()) runCatching { ShortcutManagerCompat.removeLongLivedShortcuts(context, gone) }
    }

    /** A thread's action ([what]) on its notification, which asks for the device to be unlocked first. */
    private fun action(icon: Int, title: String, id: String, what: String) =
        NotificationCompat.Action.Builder(icon, title, NotificationResponder.actionIntent(context, id, what))
            .setAuthenticationRequired(true)
            .build()

    /**
     * The summary that bundles an account's notifications ([group]): silent (its threads'
     * notifications alert), and a tap opens the app. Android shows it only collapsed.
     */
    private fun summary(group: String) = NotificationCompat.Builder(context, channel())
        .setSmallIcon(R.drawable.ic_mail)
        .setColor(ContextCompat.getColor(context, R.color.accent))
        .setContentTitle(context.getString(R.string.app_name))
        .setContentText(context.getString(R.string.notification_channel_mail))
        .setCategory(NotificationCompat.CATEGORY_EMAIL)
        .setGroup(group)
        .setGroupSummary(true)
        .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
        .setSilent(true)
        .setAutoCancel(true)
        .setNumber(badge)
        .setContentIntent(PendingIntent.getActivity(context, group.hashCode(), mainActivity(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS))
        .build()

    override suspend fun pending(): List<String> = store.pendingReturns.toList()

    override fun cancel(pending: Collection<String>) = alarms.cancel(pending)

    override suspend fun delivered(): List<DeliveredNotification> =
        context.getSystemService(NotificationManager::class.java).activeNotifications
            .filter { it.id == NOTE && NotificationId.parse(it.tag.orEmpty()) != null }
            .map {
                val extras = it.notification.extras
                DeliveredNotification(it.tag, it.postTime, extras.getBoolean(RETURN), isElsewhere = extras.getBoolean(ELSEWHERE))
            }

    override fun withdraw(delivered: Collection<String>) {
        if (delivered.isEmpty()) return
        for (id in delivered) manager.cancel(id, NOTE)
        pruneShortcuts()
        // A summary left with nothing under it goes too.
        val active = context.getSystemService(NotificationManager::class.java).activeNotifications
        val bundling = active.filter { it.id == NOTE }.mapNotNull { it.notification.group }.toSet()
        for (summary in active.filter { it.id == SUMMARY && it.tag !in bundling }) manager.cancel(summary.tag, SUMMARY)
    }

    /**
     * Android has no number of its own on the icon: launchers show the count notifications
     * carry. New ones carry [count]; the accounts' summaries already showing take it at once,
     * silently, so a count that changed without new mail (read elsewhere, or Badge counts on All
     * folders) shows too.
     */
    override suspend fun setBadge(count: Int) {
        if (badge == count) return
        badge = count
        if (!manager.areNotificationsEnabled() || !granted()) return
        val active = context.getSystemService(NotificationManager::class.java).activeNotifications
        try {
            for (shown in active.filter { it.id == SUMMARY }) {
                val group = shown.tag ?: continue
                manager.notify(group, SUMMARY, summary(group))
            }
        } catch (_: SecurityException) {
            // Turned off meanwhile: nothing shows.
        }
    }

    /**
     * The picture as the system is given it: square, filled from the middle, on white so a logo
     * drawn for a light page stays readable. Null for bytes that are not an image.
     */
    private fun largeIcon(bytes: ByteArray): Bitmap? {
        val side = NOTIFICATION_PICTURE_PIXELS.toInt()
        val image = AvatarImage.decoded(bytes, side) ?: return null
        val square = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val scale = maxOf(side.toFloat() / image.width, side.toFloat() / image.height)
        val width = image.width * scale
        val height = image.height * scale
        Canvas(square).apply {
            drawColor(Color.WHITE)
            drawBitmap(image, null, RectF((side - width) / 2, (side - height) / 2, (side + width) / 2, (side + height) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return square
    }

    private fun granted() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    companion object {
        /**
         * The new mail channels made before: a channel's sound is fixed once it is made, so the
         * chime came with a new id (Nimbra's chime's, `new_mail`), and each other sound has a
         * channel of its own ([NotificationSound.channel]). These are deleted.
         */
        private val OLD_CHANNELS = listOf("mail")
        /** Every notification's number under its tag (the tag is what tells them apart). */
        private const val NOTE = 1
        /** Each account's summary's number, under the account's group as its tag. */
        private const val SUMMARY = 2
        private const val RETURN = "nimbra.return"

        /**
         * Set (true) on new mail filed in the user's own folders and labels (Notify about: All
         * folders): it is not in the inbox, so it goes only once read, trashed, spammed or deleted.
         */
        private const val ELSEWHERE = "nimbra.elsewhere"

        @Volatile private var live: SystemNotifier? = null

        /** The process's one, which the app, a background refresh and an answer share. */
        fun live(context: Context, store: NotificationStore = NotificationStore.live(context)): SystemNotifier =
            live ?: synchronized(this) {
                live ?: SystemNotifier(context.applicationContext, store).also { live = it }
            }

        /** The new mail channel at launch, for the sound chosen in Settings. */
        fun makeChannel(context: Context) = makeChannel(context, NotificationStore.live(context).sound)

        /**
         * [sound]'s new mail channel: its name and what it is for, as Settings shows them, and
         * the sound. Made for a newly chosen sound, it takes what the person changed in the
         * channel it replaces (importance, vibration, lights, the lock screen, the dot), and the
         * other sounds' channels are deleted, so Android's settings show the one that plays.
         */
        fun makeChannel(context: Context, sound: NotificationSound) {
            val manager = context.getSystemService(NotificationManager::class.java)
            for (old in OLD_CHANNELS) manager.deleteNotificationChannel(old)
            val others = NotificationSound.entries.filter { it != sound }
            if (manager.getNotificationChannel(sound.channel) == null) {
                val channel = NotificationChannel(sound.channel, context.getString(R.string.notification_channel_mail), NotificationManager.IMPORTANCE_DEFAULT)
                channel.description = context.getString(R.string.notification_channel_mail_about)
                channel.setShowBadge(true)
                others.firstNotNullOfOrNull { manager.getNotificationChannel(it.channel) }?.let { before ->
                    channel.importance = before.importance
                    channel.enableVibration(before.shouldVibrate())
                    channel.vibrationPattern = before.vibrationPattern
                    channel.enableLights(before.shouldShowLights())
                    channel.lightColor = before.lightColor
                    channel.lockscreenVisibility = before.lockscreenVisibility
                    channel.setShowBadge(before.canShowBadge())
                }
                val attributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                channel.setSound(sound.uri(context), attributes)
                manager.createNotificationChannel(channel)
            }
            for (other in others) manager.deleteNotificationChannel(other.channel)
        }

        /** A tap's intent for MainActivity. */
        internal fun mainActivity(context: Context) = Intent(context, MainActivity::class.java)

        internal const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}
