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
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.riangle.nimbra.MainActivity
import com.riangle.nimbra.R
import com.riangle.nimbra.model.AvatarImage
import com.riangle.nimbra.model.NOTIFICATION_PICTURE_PIXELS

/**
 * The system's notifications (iOS: `SystemNotifier`): the new mail channel, a thread's Done
 * and Mark as read, and a tap that opens the thread ([NotificationResponder]). Each is posted
 * with its [NotificationId] as its tag, so a thread's replaces its own and only alerts once.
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

    override suspend fun post(notification: MailNotification) {
        if (!manager.areNotificationsEnabled() || !granted()) return
        val resources = context.resources
        val title = notification.title.resolve(resources)
        val body = notification.body.resolve(resources)
        val text = notification.subtitle.ifEmpty { body }
        val builder = NotificationCompat.Builder(context, CHANNEL)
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
            .addExtras(android.os.Bundle().apply { putBoolean(RETURN, notification.isReturn) })
        // The sender's picture beside it, as Messages and Mail show theirs.
        notification.picture?.let(::largeIcon)?.let { builder.setLargeIcon(it) }
        if (notification.hasActions) {
            builder.addAction(R.drawable.ic_done, resources.getString(R.string.notification_done), NotificationResponder.actionIntent(context, notification.id, NotificationResponder.DONE))
            builder.addAction(R.drawable.ic_mail, resources.getString(R.string.notification_mark_read), NotificationResponder.actionIntent(context, notification.id, NotificationResponder.MARK_READ))
        }
        try {
            manager.notify(notification.id, NOTE, builder.build())
        } catch (_: SecurityException) {
            // Turned off between the check and the post: nothing shows.
        }
    }

    override suspend fun delivered(): List<DeliveredNotification> =
        context.getSystemService(NotificationManager::class.java).activeNotifications
            .filter { it.id == NOTE && NotificationId.parse(it.tag.orEmpty()) != null }
            .map { DeliveredNotification(it.tag, it.postTime, it.notification.extras.getBoolean(RETURN)) }

    override fun withdraw(delivered: Collection<String>) {
        for (id in delivered) manager.cancel(id, NOTE)
    }

    override suspend fun setBadge(count: Int) {
        badge = count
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
        /** The new mail channel. */
        const val CHANNEL = "mail"
        /** Every notification's number under its tag (the tag is what tells them apart). */
        private const val NOTE = 1
        private const val RETURN = "nimbra.return"

        @Volatile private var live: SystemNotifier? = null

        /** The process's one, which the app, a background refresh and an answer share. */
        fun live(context: Context, store: NotificationStore = NotificationStore.live(context)): SystemNotifier =
            live ?: synchronized(this) {
                live ?: SystemNotifier(context.applicationContext, store).also { live = it }
            }

        /** The new mail channel, made once at launch: its name and what it is for, as Settings shows them. */
        fun makeChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL, context.getString(R.string.notification_channel_mail), NotificationManager.IMPORTANCE_DEFAULT)
            channel.description = context.getString(R.string.notification_channel_mail_about)
            channel.setShowBadge(true)
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        /** A tap's intent for MainActivity. */
        internal fun mainActivity(context: Context) = Intent(context, MainActivity::class.java)

        internal const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}
