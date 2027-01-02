package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.background.NotificationButton
import com.riangle.nimbra.core.BackupReview
import com.riangle.nimbra.engine.MailError
import java.io.InputStream
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

// Settings › Backup, as the Mac's (iOS: AppModel+Backup.swift): Export writes the engine's
// backup file, Import reads one (this app's, an iPhone's or a Mac's), says what it would do,
// and does it once confirmed. The file is untrusted: it is read up to the engine's limit only,
// and the engine checks every value. The settings this phone keeps itself ride in the same
// file under `app.android` ([PhoneSettings]), checked here one by one.

/** A settings backup made for the system's file picker: the engine's bytes (JSON, with no password, token or mail) and the name it is offered under. */
class SettingsBackup(val bytes: ByteArray, val name: String)

/** A backup file picked to import, read and reviewed: waiting for the person to confirm. */
class PendingBackupImport(
    /** The file's name, as the sentences say it ("Nimbra Settings.json"). */
    val name: String,
    val bytes: ByteArray,
    /** What importing it does: accounts here, added signed out, missing. */
    val review: BackupReview,
)

/** The largest file the engine reads as a backup (`backup::MAX_BYTES`). */
const val BACKUP_MAX_BYTES = 8 * 1024 * 1024

/** The name a backup is offered under ("Nimbra Settings.json"); empty until the engine is open. */
fun AppModel.settingsBackupFileName(): String = host?.functions?.settingsBackupFileName().orEmpty()

/** The backup's bytes and name, or null (the alert says why): the engine's, with this phone's own settings. Memory only. */
suspend fun AppModel.makeSettingsBackup(): SettingsBackup? = backingUp {
    val bytes = engine(null, report = true) { it.exportSettings() } ?: return@backingUp null
    SettingsBackup(withPhoneSettings(bytes, phoneSettings()), settingsBackupFileName())
}

/**
 * Reads the picked file [name] from [open] (no more than the engine's limit) and has the
 * engine say what importing it would do, changing nothing. Null when it cannot be used: the
 * alert says why, in the engine's words for a file that is not a backup. Disk, on an engine thread.
 */
suspend fun AppModel.reviewSettingsBackup(name: String, open: () -> InputStream): PendingBackupImport? = backingUp {
    val read = engine(null, report = true) { engine ->
        val bytes = readBackupFile(open)
        bytes to engine.reviewSettingsBackup(bytes)
    } ?: return@backingUp null
    PendingBackupImport(name, read.first, read.second)
}

/**
 * Imports a reviewed backup, then reads the accounts, preferences and signatures again. An
 * account it added is signed out until it is signed in to, as any other signed-out account.
 * What it did ([importedSentence] says it), or null when it was refused (the alert says why).
 */
suspend fun AppModel.importSettingsBackup(pending: PendingBackupImport): BackupReview? = backingUp {
    val done = engine(null, report = true) { it.importSettingsBackup(pending.bytes) } ?: return@backingUp null
    reloadAccounts()
    loadPreferences()
    loadTemplates()
    val added = done.added.map { it.lowercase() }.toSet()
    for (account in _state.value.accounts) {
        if (account.email.lowercase() in added) _state.update { it.copy(signedOut = it.signedOut + account.id) }
        loadSignatures(account.id)
    }
    loadNotificationSettings()
    loadFilters()
    // The colours picked for avatars come with it.
    avatarColors.readAgain()
    phoneSettingsIn(pending.bytes)?.let { kept ->
        applyPhoneSettings(phoneSettings().updated(kept))
        // An earlier Nimbra for Android's backup, from before the engine kept the mutes.
        val muted = PhoneSettings.mutedAddresses(kept)
        for (account in _state.value.allAccounts) if (account.email.lowercase() in muted) setNotifies(false, account.id)
    }
    // Its Spaces replace the phone's: the Space it shows opens where it was left, or as a new one does.
    if (done.spaces > 0u) {
        landInSpace()
    } else if (_state.value.accountId != null) {
        showInbox()
    }
    done
}

/** What this phone keeps itself, as it is now ([PhoneSettings]). */
internal fun AppModel.phoneSettings(): PhoneSettings = PhoneSettings(
    appearance = device.settings.appearance,
    themeColors = device.settings.themeColors,
    swipes = device.settings.swipes,
    inboxType = device.settings.inboxType,
    zeroLook = device.settings.zeroLook,
    accountColors = device.settings.accountColors,
    spaceButtonSide = device.settings.spaceButtonSide,
    contacts = device.settings.contactsOn,
    usageCounts = device.settings.usageCounts,
    notificationButtons = upkeep.store.buttons,
    notificationSound = upkeep.store.sound,
)

/**
 * Puts [settings] in place through Settings' own setters, so each takes effect at once as if
 * changed there. Only what differs is set: the Contacts switch, turned on, may ask Android.
 */
internal fun AppModel.applyPhoneSettings(settings: PhoneSettings) {
    val now = phoneSettings()
    if (settings.appearance != now.appearance) setAppearance(settings.appearance)
    if (settings.themeColors != now.themeColors) setThemeColors(settings.themeColors)
    if (settings.swipes != now.swipes) setSwipes(settings.swipes)
    if (settings.inboxType != now.inboxType) setInboxType(settings.inboxType)
    if (settings.zeroLook != now.zeroLook) setZeroLook(settings.zeroLook)
    if (settings.accountColors != now.accountColors) setAccountColors(settings.accountColors)
    if (settings.spaceButtonSide != now.spaceButtonSide) setSpaceButtonSide(settings.spaceButtonSide)
    if (settings.usageCounts != now.usageCounts) setUsageCounts(settings.usageCounts)
    for (button in NotificationButton.entries) {
        val on = button in settings.notificationButtons
        if (on != (button in now.notificationButtons)) setNotificationButton(button, on)
    }
    if (settings.notificationSound != now.notificationSound) setNotificationSound(settings.notificationSound)
    if (settings.contacts != now.contacts) setSystemContactsOn(settings.contacts)
}

/** The backup's JSON, written back as the engine wrote it, with [settings] as `app.android`. */
private val backupJson = Json { prettyPrint = true }

/**
 * The engine's backup [bytes] with [settings] under `app.android`, the other apps' parts kept
 * as they are. Bytes that are not a JSON object (never the engine's) go out as they came.
 */
internal fun withPhoneSettings(bytes: ByteArray, settings: PhoneSettings): ByteArray {
    val backup = runCatching { Json.parseToJsonElement(bytes.decodeToString()) as? JsonObject }.getOrNull() ?: return bytes
    val app = backup[APP] as? JsonObject ?: JsonObject(emptyMap())
    val written = JsonObject(backup + (APP to JsonObject(app + (ANDROID to settings.encoded()))))
    return backupJson.encodeToString(JsonObject.serializer(), written).encodeToByteArray()
}

/**
 * This phone's settings in a backup's [bytes] (`app.android`), or null: a backup from the Mac
 * or an iPhone has none, and the other apps' parts are never read.
 */
internal fun phoneSettingsIn(bytes: ByteArray): JsonObject? = runCatching {
    val backup = Json.parseToJsonElement(bytes.decodeToString()) as? JsonObject
    (backup?.get(APP) as? JsonObject)?.get(ANDROID) as? JsonObject
}.getOrNull()

/** The backup's part for each app's own settings (core's `Backup.app`), and this app's key in it. */
private const val APP = "app"
private const val ANDROID = "android"

/** Runs one backup step at a time (`isBackingUp`); null while another is under way. */
private suspend fun <T> AppModel.backingUp(work: suspend () -> T?): T? {
    if (_state.value.settings.isBackingUp) return null
    _state.update { it.copy(settings = it.settings.copy(isBackingUp = true)) }
    try {
        return work()
    } finally {
        _state.update { it.copy(settings = it.settings.copy(isBackingUp = false)) }
    }
}

/**
 * The file's bytes, no more than the engine takes. A larger file is refused before it is read
 * whole; one that cannot be read says why.
 */
internal fun readBackupFile(open: () -> InputStream): ByteArray {
    val bytes = try {
        open().use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (out.size() <= BACKUP_MAX_BYTES) {
                val read = input.read(buffer, 0, minOf(buffer.size, BACKUP_MAX_BYTES + 1 - out.size()))
                if (read < 0) break
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    } catch (error: Exception) {
        throw MailError.Worded(R.string.backup_could_not_open, listOf(error.localizedMessage ?: error.javaClass.simpleName))
    }
    if (bytes.size > BACKUP_MAX_BYTES) throw MailError.Worded(R.string.backup_too_large)
    return bytes
}

/** What an import does to the templates here, before it is done: they stay, and the file's others are added. */
fun addedTemplatesSentence(review: BackupReview): List<Words> = buildList {
    if (review.templates > 0u) add(Words.Number(R.plurals.backup_replace_templates, review.templates.toInt()))
}

/**
 * What Settings › Backup says after importing, as on the Mac: up to three sentences, each words
 * to show, the addresses in them [listed] as a sentence lists them ("a, b and c").
 */
fun importedSentence(name: String, review: BackupReview, listed: (List<String>) -> String): List<Words> {
    val sentence = mutableListOf<Words>()
    sentence += when {
        review.missing.isEmpty() -> Words.Resource(R.string.backup_imported, listOf(name))
        review.missing.size == 1 -> Words.Resource(R.string.backup_imported_add_one, listOf(name, listed(review.missing)))
        else -> Words.Resource(R.string.backup_imported_add_many, listOf(name, listed(review.missing)))
    }
    if (review.added.isNotEmpty()) sentence += Words.Resource(R.string.backup_sign_in_to, listOf(listed(review.added)))
    if (review.templatesLeftOut > 0u) sentence += Words.Number(R.plurals.backup_templates_skipped, review.templatesLeftOut.toInt())
    if (review.filtersLeftOut > 0u) sentence += Words.Number(R.plurals.backup_filters_skipped, review.filtersLeftOut.toInt())
    return sentence
}

/** What an import does to the filters here, before it is done: nothing it replaces, only what it adds, and how much of that throws mail away. */
fun addedFiltersSentence(review: BackupReview): List<Words> = buildList {
    if (review.filters > 0u) add(Words.Number(R.plurals.backup_replace_filters, review.filters.toInt()))
    if (review.trashFilters > 0u) add(Words.Number(R.plurals.backup_replace_filters_trash, review.trashFilters.toInt()))
}
