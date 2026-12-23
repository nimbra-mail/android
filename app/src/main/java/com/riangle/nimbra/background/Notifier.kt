package com.riangle.nimbra.background

/** Whether Android lets Nimbra notify. */
enum class NotificationPermission {
    /** Never asked (Android 13 and later): 16 · Ask comes first, at the first new mail. */
    NotAsked,
    Denied,
    Allowed,
}

/** A notification still showing. */
data class DeliveredNotification(
    /** The `acct:` id it is about ([NotificationId]). */
    val id: String,
    /** When it showed, in ms since 1970. */
    val postedAtMs: Long,
    /** A snooze's return: it stays when its thread is read, as the thread was snoozed read. */
    val isReturn: Boolean,
    /** New mail filed outside the inbox ([MailNotification.elsewhere]). */
    val isElsewhere: Boolean = false,
)

/**
 * What the app asks of the system's notifications (iOS: `Notifier`). The app uses
 * [SystemNotifier]; tests a fake that records what would have shown.
 */
interface Notifier {
    suspend fun permission(): NotificationPermission

    /** The system's prompt. Whether it was allowed. */
    suspend fun requestPermission(): Boolean

    /**
     * Shows it now, or schedules it for its `fireAtMs` (a snooze's return). Same id: replaces
     * the one before, without sounding again.
     */
    suspend fun post(notification: MailNotification)

    /** Ids of the notifications scheduled and not shown yet (the snoozes' returns). */
    suspend fun pending(): List<String>

    /** Takes back scheduled notifications before they show. */
    fun cancel(pending: Collection<String>)

    /** The notifications shown and still there. */
    suspend fun delivered(): List<DeliveredNotification>

    fun withdraw(delivered: Collection<String>)

    /** The unread count new notifications carry, for the launcher's badge. */
    suspend fun setBadge(count: Int)

    /** New mail and snoozes' returns play [sound] from now on (Settings › Notifications). */
    fun setSound(sound: NotificationSound) = Unit

    /** No notifications: previews, and the tests that are not about them. */
    object None : Notifier {
        override suspend fun permission() = NotificationPermission.Denied
        override suspend fun requestPermission() = false
        override suspend fun post(notification: MailNotification) = Unit
        override suspend fun pending() = emptyList<String>()
        override fun cancel(pending: Collection<String>) = Unit
        override suspend fun delivered() = emptyList<DeliveredNotification>()
        override fun withdraw(delivered: Collection<String>) = Unit
        override suspend fun setBadge(count: Int) = Unit
    }
}
