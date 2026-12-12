package com.riangle.nimbra.model

import android.content.Context
import com.riangle.nimbra.background.NotificationStore
import com.riangle.nimbra.background.Notifier
import com.riangle.nimbra.background.RefreshScheduler
import com.riangle.nimbra.background.SystemNotifier
import com.riangle.nimbra.background.SystemRefreshScheduler
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.delay

/**
 * What keeps the app current and notifies, beside its state (iOS: AppModel's `notifier`,
 * `notificationStore`, `refreshScheduler` and `clock`): the system's in the app, fakes in
 * tests, nothing in previews.
 */
class Upkeep(
    val notifier: Notifier = Notifier.None,
    val store: NotificationStore = NotificationStore(),
    val scheduler: RefreshScheduler = RefreshScheduler.None,
    /** Now, in ms since 1970. */
    val now: () -> Long = System::currentTimeMillis,
    /** Waits [Long] ms; a test's returns at once. */
    val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    /**
     * When each account's inbox was last brought up to date (the start of that refresh): a
     * notification shown before it whose thread the inbox lists read was read elsewhere.
     */
    val inboxCurrentSince = ConcurrentHashMap<String, Long>()

    companion object {
        /** The system's, shared by the app and the background work. */
        fun live(context: Context, demo: Boolean = false): Upkeep {
            val store = NotificationStore.live(context, demo)
            return Upkeep(
                notifier = SystemNotifier.live(context, NotificationStore.live(context)),
                store = store,
                scheduler = if (demo) RefreshScheduler.None else SystemRefreshScheduler(context.applicationContext),
            )
        }
    }
}
