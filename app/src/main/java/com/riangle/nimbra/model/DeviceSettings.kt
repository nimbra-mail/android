package com.riangle.nimbra.model

import android.content.Context
import android.content.SharedPreferences
import com.riangle.nimbra.background.UsageCounts
import com.riangle.nimbra.design.ThemeColors

/**
 * What the app keeps on this phone beside the engine's preferences (iOS: its `@AppStorage`
 * keys): the theme and its colors, the Contacts switch, and Anonymous usage counts. Nothing
 * about mail. [preferences] null keeps it all in memory (the tests and previews).
 */
class DeviceSettings(
    private val preferences: SharedPreferences? = null,
    /** Where [UsageCounts] reads its switch. */
    private val usage: SharedPreferences? = null,
) {
    private val memory = mutableMapOf<String, Any>()

    /** Settings › Appearance › Theme. */
    var appearance: Appearance
        get() = Appearance.entries.firstOrNull { it.name == string(APPEARANCE) } ?: Appearance.System
        set(value) = put(preferences, APPEARANCE, value.name)

    /** Settings › Appearance › Colors. */
    var themeColors: ThemeColors
        get() = ThemeColors.of(string(THEME_COLORS))
        set(value) = put(preferences, THEME_COLORS, value.key)

    /** Settings › Privacy & Security › Contacts: off until turned on. */
    var contactsOn: Boolean
        get() = flag(preferences, CONTACTS, false)
        set(value) = put(preferences, CONTACTS, value)

    /** Settings › Privacy & Security › Anonymous usage counts: on unless turned off. */
    var usageCounts: Boolean
        get() = flag(usage, UsageCounts.ON_KEY, true)
        set(value) = put(usage, UsageCounts.ON_KEY, value)

    private fun string(key: String): String? = synchronized(memory) {
        preferences?.getString(key, null) ?: memory[key] as String?
    }

    private fun flag(where: SharedPreferences?, key: String, default: Boolean): Boolean = synchronized(memory) {
        where?.getBoolean(key, default) ?: (memory[key] as Boolean? ?: default)
    }

    private fun put(where: SharedPreferences?, key: String, value: Any) = synchronized(memory) {
        if (where == null) {
            memory[key] = value
            return@synchronized
        }
        where.edit().apply {
            when (value) {
                is String -> putString(key, value)
                is Boolean -> putBoolean(key, value)
            }
        }.apply()
    }

    companion object {
        private const val APPEARANCE = "appearance"
        private const val THEME_COLORS = "themeColors"
        private const val CONTACTS = "contacts"

        /** This phone's. The demo keeps its own, away from a real install's. */
        fun live(context: Context, demo: Boolean = false) = DeviceSettings(
            preferences = context.getSharedPreferences(if (demo) "settings-demo" else "settings", Context.MODE_PRIVATE),
            usage = context.getSharedPreferences("usage", Context.MODE_PRIVATE),
        )
    }
}
