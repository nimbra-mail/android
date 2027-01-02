package com.riangle.nimbra.model

import kotlin.math.abs

/** How often Nimbra checks for mail while it is open, as on the Mac (iOS: `SettingsChoices.swift`). */
enum class CheckInterval(val seconds: UInt) {
    TenSeconds(10u),
    ThirtySeconds(30u),
    OneMinute(60u),
    FiveMinutes(300u);

    companion object {
        /** The choice a stored number of seconds shows as, by range as the Mac reads it. */
        fun of(seconds: UInt): CheckInterval = when {
            seconds <= 20u -> TenSeconds
            seconds <= 45u -> ThirtySeconds
            seconds <= 150u -> OneMinute
            else -> FiveMinutes
        }
    }
}

/**
 * How long a sent message can still be taken back, as on the Mac: "5 seconds" keeps 6, so the
 * toast is up for five whole seconds.
 */
enum class UndoSendDelay(val seconds: UInt) {
    Off(0u),
    Five(6u),
    Ten(10u),
    Twenty(20u),
    Thirty(30u);

    companion object {
        /** The nearest choice to a stored number of seconds. */
        fun of(seconds: UInt): UndoSendDelay = entries.minBy { abs(it.seconds.toLong() - seconds.toLong()) }
    }
}

/**
 * The inboxes, or the user's own folders and labels too, as on the Mac: what new mail
 * notifies (`Preferences.notifyAllFolders`) and what the app icon's number counts
 * (`Preferences.badgeAllFolders`).
 */
enum class FoldersChoice {
    Inbox,
    AllFolders;

    val allFolders: Boolean get() = this == AllFolders

    companion object {
        fun of(allFolders: Boolean): FoldersChoice = if (allFolders) AllFolders else Inbox
    }
}

/**
 * After handling an email (Settings › Appearance › Reading): where an open conversation goes
 * once Done, Snooze, Move to trash or Report spam took it away (iOS: AfterHandling). Where the
 * list always picks the next one beside it (a tablet's three columns), that stays. Kept on this phone.
 */
enum class AfterHandling(val key: String) {
    List("list"),
    /** The one below in the list it was opened from; back to the list after the last. */
    Next("next");

    companion object {
        fun of(key: String?): AfterHandling = entries.firstOrNull { it.key == key } ?: List
    }
}

/**
 * What Inbox zero shows (Settings › Appearance › Inbox Zero), as on the Mac (`ZeroLook`): the
 * sun or the moon where the clock puts it, or the Classic "Inbox zero." headline in the serif
 * under the starry sky, with the line of the day in its italic. Kept on this phone.
 */
enum class ZeroLook(val key: String) {
    SunAndMoon("daylight"),
    Classic("classic");

    companion object {
        /** The look kept as [key]; the sun and the moon for nothing kept or a value this version does not know. */
        fun of(key: String?): ZeroLook = entries.firstOrNull { it.key == key } ?: SunAndMoon
    }
}
