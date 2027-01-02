package com.riangle.nimbra.model

import android.content.Context
import android.content.SharedPreferences
import com.riangle.nimbra.background.NotificationButton
import com.riangle.nimbra.background.NotificationSound
import com.riangle.nimbra.background.UsageCounts
import com.riangle.nimbra.design.ThemeColors
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * What the app keeps on this phone beside the engine's preferences (iOS: its `@AppStorage`
 * keys): the theme and its colors, the swipe actions, Inbox type, Inbox zero's look and the Spaces button's side, the Contacts switch, Anonymous usage counts, where the
 * inbox was left (an account id and a category), and which accounts' inboxes were listed once. Nothing about mail. [preferences] null keeps it all in memory (the tests and previews).
 *
 * Every setting a person changes in Settings goes in Settings › Backup too: a new one here is
 * added to [PhoneSettings] (and its test), or left out there with the reason.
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

    /** Settings › Lists and swipes, each place under its own key ([Swipes.read]). */
    var swipes: Swipes
        get() = Swipes.read(::string)
        set(value) {
            for ((key, choice) in value.kept) put(preferences, key, choice)
        }

    /** Settings › Lists and swipes › Starred first. */
    var inboxType: InboxType
        get() = InboxType.of(string(INBOX_TYPE))
        set(value) = put(preferences, INBOX_TYPE, value.key)

    /** Settings › Appearance › Inbox Zero: the sun and the moon, or Classic. */
    var zeroLook: ZeroLook
        get() = ZeroLook.of(string(ZERO_LOOK))
        set(value) = put(preferences, ZERO_LOOK, value.key)

    /**
     * Settings › Lists and swipes › Account colors: a bar in its account's colour at the left of
     * each row of a list of several accounts. Off until turned on, so the calm list stays the
     * default.
     */
    var accountColors: Boolean
        get() = flag(preferences, ACCOUNT_COLORS, false)
        set(value) = put(preferences, ACCOUNT_COLORS, value)

    /** Settings › Appearance › Spaces button: the side of the bar its round button is on. */
    var spaceButtonSide: SpaceButtonSide
        get() = SpaceButtonSide.of(string(SPACE_BUTTON_SIDE))
        set(value) = put(preferences, SPACE_BUTTON_SIDE, value.key)

    /** Settings › Privacy & Security › Contacts: off until turned on. */
    var contactsOn: Boolean
        get() = flag(preferences, CONTACTS, false)
        set(value) = put(preferences, CONTACTS, value)

    /** Settings › Privacy & Security › Anonymous usage counts: on unless turned off. */
    var usageCounts: Boolean
        get() = flag(usage, UsageCounts.ON_KEY, true)
        set(value) = put(usage, UsageCounts.ON_KEY, value)

    /**
     * Where the inbox was left: the account shown, its Split Inbox category and whether All
     * inboxes was picked (iOS: PlaceStore).
     */
    var place: Place?
        get() {
            val account = string(PLACE_ACCOUNT) ?: return null
            val split = string(PLACE_SPLIT)?.let(InboxSplit::saved)
            return Place(account, split, flag(preferences, PLACE_ALL_INBOXES, false))
        }
        set(value) {
            put(preferences, PLACE_ACCOUNT, value?.accountId)
            put(preferences, PLACE_SPLIT, value?.split?.saved)
            put(preferences, PLACE_ALL_INBOXES, value?.allInboxes)
        }

    /**
     * Where each Space was left, as [place] is for the app: the account shown in it, its
     * category and whether All inboxes was picked, so switching back opens it there
     * (AppModelSpaces). Device-only, keyed by the Space's id.
     */
    fun spacePlace(spaceId: String): Place? {
        val account = string(SPACE_PLACE + spaceId + ".account") ?: return null
        val split = string(SPACE_PLACE + spaceId + ".split")?.let(InboxSplit::saved)
        return Place(account, split, flag(preferences, SPACE_PLACE + spaceId + ".allInboxes", false))
    }

    fun setSpacePlace(spaceId: String, place: Place?) {
        put(preferences, SPACE_PLACE + spaceId + ".account", place?.accountId)
        put(preferences, SPACE_PLACE + spaceId + ".split", place?.split?.saved)
        put(preferences, SPACE_PLACE + spaceId + ".allInboxes", place?.allInboxes)
    }

    /**
     * Whether an account's inbox was listed on this phone at least once: its first sync is
     * over, and the first-sync card never shows for it again. Forgotten with the account.
     */
    fun loadedOnce(accountId: String): Boolean = flag(preferences, LOADED_ONCE + accountId, false)

    fun setLoadedOnce(accountId: String, loaded: Boolean) = put(preferences, LOADED_ONCE + accountId, if (loaded) true else null)

    /**
     * Security › Attach my public key: the account's new messages go with it. Off until turned on.
     * The account's, by its id on this phone, as its key is: not in a settings backup, which
     * carries no key either. Forgotten with the account.
     */
    fun attachesOwnKey(accountId: String): Boolean = flag(preferences, ATTACHES_KEY + accountId, false)

    fun setAttachesOwnKey(accountId: String, on: Boolean) = put(preferences, ATTACHES_KEY + accountId, if (on) true else null)

    private fun string(key: String): String? = synchronized(memory) {
        preferences?.getString(key, null) ?: memory[key] as String?
    }

    private fun flag(where: SharedPreferences?, key: String, default: Boolean): Boolean = synchronized(memory) {
        where?.getBoolean(key, default) ?: (memory[key] as Boolean? ?: default)
    }

    /** Keeps [value] at [key]; null takes it away. */
    private fun put(where: SharedPreferences?, key: String, value: Any?) = synchronized(memory) {
        if (where == null) {
            if (value == null) memory.remove(key) else memory[key] = value
            return@synchronized
        }
        where.edit().apply {
            when (value) {
                null -> remove(key)
                is String -> putString(key, value)
                is Boolean -> putBoolean(key, value)
            }
        }.apply()
    }

    companion object {
        internal const val APPEARANCE = "appearance"
        internal const val THEME_COLORS = "themeColors"
        internal const val CONTACTS = "contacts"
        /** iOS's `@AppStorage` key. */
        private const val INBOX_TYPE = "InboxType"
        private const val ZERO_LOOK = "InboxZeroLook"
        /** iOS's `@AppStorage` key. */
        private const val ACCOUNT_COLORS = "AccountColors"
        /** iOS's `@AppStorage` key. */
        private const val SPACE_BUTTON_SIDE = "SpaceButtonSide"
        private const val PLACE_ACCOUNT = "place.account"
        private const val PLACE_SPLIT = "place.split"
        private const val PLACE_ALL_INBOXES = "place.allInboxes"
        /** Followed by the account id. */
        private const val LOADED_ONCE = "loadedOnce."
        private const val ATTACHES_KEY = "attachesOwnKey."
        /** Followed by the Space's id and the part of its place. */
        private const val SPACE_PLACE = "spacePlace."

        /** This phone's. The demo keeps its own, away from a real install's. */
        fun live(context: Context, demo: Boolean = false) = DeviceSettings(
            preferences = context.getSharedPreferences(if (demo) "settings-demo" else "settings", Context.MODE_PRIVATE),
            usage = context.getSharedPreferences("usage", Context.MODE_PRIVATE),
        )
    }
}

/**
 * The settings this phone keeps itself ([DeviceSettings], and the notification choices in
 * `NotificationStore`), as Settings › Backup carries them: the object under the backup's
 * `app.android` (core's `Backup.app`, each app's own part, kept by the engine as written and
 * read only by that app). The engine's own `Preferences` travel in the backup itself.
 *
 * Each value is kept as it is stored on this phone. Nothing secret and nothing about mail:
 * choices, and the addresses of accounts the backup already names.
 *
 * Left out on purpose, as they are not settings but what the app remembers: where the inbox
 * was left (`place.*`, and each Space's, `spacePlace.*`) and which inboxes were listed once (`loadedOnce.*`), which only mean
 * something for this phone's accounts and run; the notifications' cursors, the scheduled
 * returns and whether Ask or Android's prompt was shown; the label folds; the day of the last
 * open counted; and what Snooze remembers from its last use (Only if nobody replies and the
 * time last picked), which the snooze sheet sets on every use rather than Settings.
 */
data class PhoneSettings(
    val appearance: Appearance,
    val themeColors: ThemeColors,
    val swipes: Swipes,
    val inboxType: InboxType,
    val zeroLook: ZeroLook,
    val accountColors: Boolean,
    /** Settings › Appearance › Spaces button. */
    val spaceButtonSide: SpaceButtonSide,
    /**
     * Settings › Privacy & Security › Contacts. Imported on, it goes through the switch's own
     * way: Android is asked when it never was, and it stays off when access is refused.
     */
    val contacts: Boolean,
    val usageCounts: Boolean,
    /** Settings › Notifications › Notification buttons. */
    val notificationButtons: List<NotificationButton>,
    /** Settings › Notifications › Notification sound. */
    val notificationSound: NotificationSound = NotificationSound.NimbraChime,
) {
    /** The `app.android` object. */
    fun encoded(): JsonObject = buildJsonObject {
        put(Key.APPEARANCE, appearance.name)
        put(Key.THEME_COLORS, themeColors.key)
        put(Key.INBOX_TYPE, inboxType.key)
        put(Key.INBOX_ZERO, zeroLook.key)
        put(Key.ACCOUNT_COLORS, accountColors)
        put(Key.SPACE_BUTTON_SIDE, spaceButtonSide.key)
        putJsonObject(Key.SWIPES) {
            put(Key.SWIPE_RIGHT, swipes.right.key)
            put(Key.SWIPE_LEFT, swipes.left.key)
            put(Key.SWIPE_LEFT_FULL, swipes.leftFull.key)
        }
        put(Key.CONTACTS, contacts)
        put(Key.USAGE_COUNTS, usageCounts)
        putJsonArray(Key.NOTIFICATION_BUTTONS) { notificationButtons.forEach { add(JsonPrimitive(it.saved)) } }
        put(Key.NOTIFICATION_SOUND, notificationSound.saved)
    }

    /**
     * These settings with each one [backup] (an `app.android` object) holds in its place. A
     * value missing, of the wrong type or unknown to this version (a later one's) leaves the
     * setting as it is.
     */
    fun updated(backup: JsonObject): PhoneSettings {
        val swiped = backup[Key.SWIPES] as? JsonObject
        fun swipe(key: String, current: SwipeChoice) = SwipeChoice.of(swiped?.text(key)) ?: current
        return PhoneSettings(
            appearance = backup.text(Key.APPEARANCE)?.let { name -> Appearance.entries.firstOrNull { it.name == name } } ?: appearance,
            themeColors = backup.text(Key.THEME_COLORS)?.let { key -> ThemeColors.entries.firstOrNull { it.key == key } } ?: themeColors,
            swipes = Swipes(swipe(Key.SWIPE_RIGHT, swipes.right), swipe(Key.SWIPE_LEFT, swipes.left), swipe(Key.SWIPE_LEFT_FULL, swipes.leftFull)),
            inboxType = backup.text(Key.INBOX_TYPE)?.let { key -> InboxType.entries.firstOrNull { it.key == key } } ?: inboxType,
            zeroLook = backup.text(Key.INBOX_ZERO)?.let { key -> ZeroLook.entries.firstOrNull { it.key == key } } ?: zeroLook,
            accountColors = backup.flag(Key.ACCOUNT_COLORS) ?: accountColors,
            spaceButtonSide = backup.text(Key.SPACE_BUTTON_SIDE)?.let { key -> SpaceButtonSide.entries.firstOrNull { it.key == key } } ?: spaceButtonSide,
            contacts = backup.flag(Key.CONTACTS) ?: contacts,
            usageCounts = backup.flag(Key.USAGE_COUNTS) ?: usageCounts,
            notificationButtons = buttons(backup[Key.NOTIFICATION_BUTTONS]) ?: notificationButtons,
            notificationSound = NotificationSound.known(backup.text(Key.NOTIFICATION_SOUND)) ?: notificationSound,
        )
    }

    /** The keys of `app.android`: a file format, so never renamed. Those shared with [DeviceSettings] are its own. */
    object Key {
        const val APPEARANCE = DeviceSettings.APPEARANCE
        const val THEME_COLORS = DeviceSettings.THEME_COLORS
        const val INBOX_TYPE = "inboxType"
        const val INBOX_ZERO = "inboxZero"
        const val ACCOUNT_COLORS = "accountColors"
        const val SPACE_BUTTON_SIDE = "spaceButtonSide"
        const val SWIPES = "swipes"
        const val SWIPE_RIGHT = "right"
        const val SWIPE_LEFT = "left"
        const val SWIPE_LEFT_FULL = "leftFull"
        const val CONTACTS = DeviceSettings.CONTACTS
        const val USAGE_COUNTS = UsageCounts.ON_KEY
        const val NOTIFICATION_BUTTONS = "notificationButtons"
        const val NOTIFICATION_SOUND = "notificationSound"
        const val NOTIFIES = "notifies"
    }

    companion object {
        /**
         * The accounts an earlier version's backup muted, by their address in lower case: it kept
         * each one's switch here. The engine's own part of a backup has them now.
         */
        fun mutedAddresses(backup: JsonObject): Set<String> =
            (backup[Key.NOTIFIES] as? JsonObject)?.let { kept -> kept.keys.filter { kept.flag(it) == false }.map { it.lowercase() }.toSet() }.orEmpty()

        private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

        private fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

        /** A list of buttons, each one this version knows; null for anything else. */
        fun buttons(element: JsonElement?): List<NotificationButton>? {
            val names = (element as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { name -> name.isString }?.content ?: return null } ?: return null
            if (names.any { name -> NotificationButton.entries.none { it.saved == name } }) return null
            return NotificationButton.saved(names)
        }
    }
}
