package com.riangle.nimbra.background

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.atomic.AtomicBoolean

/**
 * What the app keeps about notifications on this device, in its own preferences (iOS:
 * `NotificationStore.swift`). No mail in it: account ids and the engine's opaque cursors.
 *
 * Which accounts are muted is the engine's (`muteAccount`); a muted one still has its changes
 * checked, so turning it back on does not bring a backlog of notifications. [preferences] null keeps it all in
 * memory (the demo, tests).
 */
class NotificationStore(private val preferences: SharedPreferences? = null) {
    private val memory = mutableMapOf<String, Any?>()

    /**
     * A check for new mail is under way in this process (the app's or a background
     * refresh's): another waits its turn by skipping, so the same cursor is never read twice.
     */
    val checking = AtomicBoolean(false)

    /**
     * The accounts muted before the engine kept them (up to Nimbra 0.1 on core 0.1.117): moved
     * into it once (`adoptKeptMutes`), then null, and never written again.
     */
    var keptMutes: Set<String>?
        get() = strings(MUTED).takeIf { it.isNotEmpty() }
        set(value) = put(MUTED, value?.takeIf { it.isNotEmpty() })

    /** 16 · Ask was shown once (turned on or "Not now"): it does not come back by itself. */
    var asked: Boolean
        get() = flag(ASKED)
        set(value) = put(ASKED, value)

    /** The system's prompt was shown: not allowed since means turned down. */
    var prompted: Boolean
        get() = flag(PROMPTED)
        set(value) = put(PROMPTED, value)

    /**
     * The snooze returns scheduled as timed notifications (their ids), until `wake_due` brings
     * the thread back: those that showed are not shown a second time.
     */
    var scheduledReturns: Set<String>
        get() = strings(SCHEDULED)
        set(value) = put(SCHEDULED, value)

    /** The returns whose alarm is set and has not gone off yet ([SnoozeAlarms]). */
    val pendingReturns: Set<String> get() = strings(PENDING)

    /** Changes [pendingReturns] in one step: the app and an alarm going off may both change it. */
    fun changePendingReturns(change: (Set<String>) -> Set<String>) = synchronized(memory) {
        put(PENDING, change(strings(PENDING)))
    }

    /**
     * The buttons new-mail notifications show (Settings › Notifications), Done and Mark as read
     * until chosen. Kept here: the engine's `Preferences` do not carry them.
     */
    var buttons: List<NotificationButton>
        get() = string(BUTTONS)?.let { saved -> NotificationButton.saved(saved.split(',').filter { it.isNotEmpty() }) }
            ?: NotificationButton.standard
        set(value) = put(BUTTONS, value.joinToString(",") { it.saved })

    /** The notification sound chosen in Settings, Nimbra's chime until one is. */
    var sound: NotificationSound
        get() = NotificationSound.of(string(SOUND))
        set(value) = put(SOUND, value.saved)

    /**
     * The Send later messages held back that the person was told of in the app, and those a
     * notification was shown for (AppModelHeldSends): ids and times, nothing of the messages.
     */
    var toldHeldSends: Set<String>
        get() = strings(HELD_TOLD)
        set(value) = put(HELD_TOLD, value)

    var notifiedHeldSends: Set<String>
        get() = strings(HELD_NOTIFIED)
        set(value) = put(HELD_NOTIFIED, value)

    /** Where `check_for_changes` reads from next for an account. */
    fun cursor(account: String): String? = string(CURSOR + account)

    fun setCursor(cursor: String?, account: String) = put(CURSOR + account, cursor)

    /** An account removed from the device: nothing of it stays. */
    fun forget(account: String) {
        setCursor(null, account)
        keptMutes = keptMutes?.minus(account)
        val its = NotificationId.group(account) + ":"
        scheduledReturns = scheduledReturns.filterNot { it.startsWith(its) }.toSet()
    }

    private fun string(key: String): String? = synchronized(memory) {
        preferences?.getString(key, null) ?: memory[key] as String?
    }

    private fun flag(key: String): Boolean = synchronized(memory) {
        preferences?.getBoolean(key, false) ?: (memory[key] as Boolean? ?: false)
    }

    @Suppress("UNCHECKED_CAST")
    private fun strings(key: String): Set<String> = synchronized(memory) {
        preferences?.getStringSet(key, null)?.toSet() ?: (memory[key] as Set<String>? ?: emptySet())
    }

    private fun put(key: String, value: Any?) {
        synchronized(memory) {
            val preferences = preferences
            if (preferences == null) {
                memory[key] = value
                return
            }
            preferences.edit().apply {
                when (value) {
                    null -> remove(key)
                    is String -> putString(key, value)
                    is Boolean -> putBoolean(key, value)
                    is Set<*> -> putStringSet(key, value.map { it.toString() }.toSet())
                }
            }.apply()
        }
    }

    companion object {
        private const val MUTED = "mutedAccounts"
        private const val ASKED = "asked"
        private const val PROMPTED = "prompted"
        private const val CURSOR = "cursor."
        private const val SCHEDULED = "scheduledReturns"
        private const val PENDING = "pendingReturns"
        private const val HELD_TOLD = "heldSendsTold"
        private const val HELD_NOTIFIED = "heldSendsNotified"
        private const val BUTTONS = "buttons"
        private const val SOUND = "sound"

        @Volatile private var live: NotificationStore? = null

        /**
         * This device's, one per process, so the app and a background refresh share its
         * cursors and its [checking]. The demo's is its own file, away from real accounts'.
         */
        fun live(context: Context, demo: Boolean = false): NotificationStore {
            if (demo) return demoStore ?: synchronized(this) {
                demoStore ?: NotificationStore(context.getSharedPreferences("notifications-demo", Context.MODE_PRIVATE)).also { demoStore = it }
            }
            return live ?: synchronized(this) {
                live ?: NotificationStore(context.getSharedPreferences("notifications", Context.MODE_PRIVATE)).also { live = it }
            }
        }

        @Volatile private var demoStore: NotificationStore? = null
    }
}
