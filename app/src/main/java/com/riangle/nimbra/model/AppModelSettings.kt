package com.riangle.nimbra.model

import com.riangle.nimbra.core.Preferences
import com.riangle.nimbra.design.ThemeColors
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Settings (iOS: AppModel+Settings.swift and PreferenceBinding.swift): the engine's
// preferences, Settings opening and closing, removing an account from it, and what Settings
// keeps on this phone (the theme and its colors, usage counts).

/** Reads the engine's preferences. Disk. Null when they could not be read. */
internal suspend fun AppModel.loadPreferences(): Preferences? {
    val read = engine(null) { it.preferences() } ?: return null
    keepPreferences(read)
    return read
}

/** The preferences as the engine has them (with [also]); lists follow when they group otherwise than shown. */
internal fun AppModel.keepPreferences(read: Preferences, also: (AppState) -> AppState = { it }) {
    val before = _state.value.preferences
    _state.update { also(it.copy(preferences = read)) }
    if (before != null && before.conversations != read.conversations) work.launch { rowsChanged() }
}

/**
 * Changes the preferences: shown at once, kept by the engine, and put back when the engine
 * refuses (the notice says why). What was kept, or null when refused.
 */
internal suspend fun AppModel.setPreferences(changed: Preferences): Preferences? {
    val before = _state.value.preferences
    if (before == changed) return changed
    _state.update { it.copy(preferences = changed) }
    // Turned off: no group stays open, and nothing they found is kept.
    if (before?.groupBySender == true && !changed.groupBySender) {
        _state.update { state -> state.withoutSenderGroups().copy(selection = state.selection?.takeIf { it.sender == null }) }
    }
    if (engine(null, report = true) { it.setPreferences(changed) } == null) {
        _state.update { it.copy(preferences = before) }
        return null
    }
    return changed
}

/**
 * Changes one preference, as Settings' switches and menus do (iOS: `preference(_:)`'s
 * binding): shown at once, kept by the engine, and put back when the engine refuses it (the
 * alert says why). Kept, reading follows it, and Notifications brings the badge in line.
 */
fun AppModel.setPreference(change: (Preferences) -> Preferences) {
    work.launch { updatePreference(change) }
}

internal suspend fun AppModel.updatePreference(change: (Preferences) -> Preferences) {
    val before = _state.value.preferences ?: loadPreferences() ?: return
    val changed = change(before)
    if (changed == before) return
    setPreferences(changed) ?: return
    if (changed.readerImages != before.readerImages) {
        // Images in the reader on or off: everywhere at once, no conversation kept otherwise.
        _state.update { it.copy(readerImagesFlipped = emptySet()) }
    }
    if (changed.conversations != before.conversations) rowsChanged()
    if (changed.notifyAllFolders != before.notifyAllFolders) {
        // Every pushed account's push is made again for the folders it now covers.
        syncPush(renewing = _state.value.accounts.map { it.id }.toSet())
    }
    if (changed.badgeAllFolders && !before.badgeAllFolders) {
        // Counted at once, so the badge has them before the next check for mail.
        for (account in _state.value.accounts.map { it.id }) countUnreadElsewhere(account)
    }
    preferencesKept()
}

/**
 * A preference was kept: reading follows it (the original view, images, the text size, marking
 * read), and the badge and the snoozes' returns.
 */
private suspend fun AppModel.preferencesKept() {
    loadReadingOptions()
    notificationPreferencesChanged()
}

/** Settings › Reading › Always load images from: [entries] no longer load by themselves. */
fun AppModel.removeImagesFrom(entries: List<String>) {
    work.launch {
        val preferences = loadPreferences() ?: return@launch
        updatePreference { it.copy(imagesFrom = preferences.imagesFrom.filter { entry -> entry !in entries }) }
        _state.update { it.copy(readingOptions = it.readingOptions.copy(imagesFrom = it.preferences?.imagesFrom.orEmpty())) }
    }
}

// Signatures

/** Reads an account's signatures. Disk. */
suspend fun AppModel.loadSignatures(accountId: String) {
    val read = engine(accountId) { it.signatures(accountId) } ?: return
    _state.update { it.copy(signatures = it.signatures + (accountId to read)) }
}

/**
 * Keeps a signature: a new one ([id] null) is added first. Whether it was kept; a failure is
 * in `alert`. [isDefault] makes it the account's default, or takes that away (then new
 * messages start without one). The id it is kept under, or null when refused.
 */
suspend fun AppModel.saveSignature(id: String?, accountId: String, name: String, html: String, isDefault: Boolean): String? {
    val saved = engine(accountId, report = true) { engine ->
        val kept = id ?: engine.addSignature(accountId)
        engine.updateSignature(kept, name, html)
        val wasDefault = engine.signatures(accountId).firstOrNull { it.id == kept }?.isDefault ?: false
        if (isDefault != wasDefault) engine.setDefaultSignature(accountId, if (isDefault) kept else null)
        kept
    }
    loadSignatures(accountId)
    return saved
}

/** Deletes a signature. Mail already sent and drafts keep it. Whether it was deleted. */
suspend fun AppModel.deleteSignature(signature: com.riangle.nimbra.core.SignatureInfo): Boolean {
    val deleted = engine(signature.accountId, report = true) { it.deleteSignature(signature.id) }
    loadSignatures(signature.accountId)
    return deleted != null
}

// Opening and closing

/**
 * Where Settings opens: its first page, or (from the composer) on its own the account's
 * Addresses (From › Edit addresses…) or a new signature (the signature menu's New signature).
 */
sealed interface SettingsOpening {
    data object Home : SettingsOpening
    data class Addresses(val accountId: String) : SettingsOpening
    data class NewSignature(val accountId: String) : SettingsOpening
    /** A key in the key book (a message's seal, Compare fingerprint). */
    data class Key(val fingerprint: String) : SettingsOpening
    /** An account's Security (a locked message, a message its account has no key for). */
    data class Security(val accountId: String) : SettingsOpening
}

/** Opens 08 · Settings ([opening] says where): what it lists is read again as it opens. */
fun AppModel.openSettings(opening: SettingsOpening = SettingsOpening.Home) {
    _state.update { it.copy(showsSettings = true, settingsOpening = opening) }
    work.launch {
        systemContacts.refreshAccess()
        loadPreferences()
        loadAvatarSources()
        loadAllBlocked()
    }
}

/** Closes Settings (its sheet dismissed). */
fun AppModel.closeSettings() = _state.update { it.copy(showsSettings = false) }

/**
 * Settings' sheet went away: Add account opens then, when it was asked for (one sheet cannot open
 * over the other). Else a message that could not be saved there ([AppModel.unsavedComposers]) is
 * shown again.
 */
fun AppModel.settingsClosed() {
    if (_state.value.showsSettings) return
    if (!addsAccountAfterSettings) {
        // A key or certificate may have come or gone: the menu of what is written follows.
        _state.value.composer?.let { open -> work.launch { loadSecurity(open) } }
        showUnsaved()
        return
    }
    addsAccountAfterSettings = false
    addAccount(AddAccountStart.Providers)
}

/** Add account from Settings: Settings closes, then the add-account sheet opens ([settingsClosed]). */
fun AppModel.addAccountFromSettings() {
    addsAccountAfterSettings = true
    _state.update { it.copy(showsSettings = false) }
}

/**
 * Removes an account from Settings: as [removeAccount], and Settings closes after the last one
 * (Welcome is next). Whether it was removed.
 */
internal suspend fun AppModel.removeAccountInSettings(id: String): Boolean {
    removeAccountNow(id)
    val removed = _state.value.allAccounts.none { it.id == id }
    if (removed) {
        _state.update { it.copy(signatures = it.signatures - id) }
        if (_state.value.allAccounts.isEmpty()) _state.update { it.copy(showsSettings = false) }
    }
    return removed
}

// Kept on this phone

/** The app's theme (Settings › Appearance, Mailboxes' sun button), kept on this phone. */
fun AppModel.setAppearance(appearance: Appearance) {
    device.settings.appearance = appearance
    _state.update { it.copy(appearance = appearance) }
}

/** The theme's colors (Settings › Appearance › Colors), kept on this phone: the whole app follows. */
fun AppModel.setThemeColors(colors: ThemeColors) {
    device.settings.themeColors = colors
    _state.update { it.copy(themeColors = colors) }
}

/** Settings › Lists and swipes, kept on this phone: every list's rows swipe so at once. */
fun AppModel.setSwipes(swipes: Swipes) {
    device.settings.swipes = swipes
    _state.update { it.copy(swipes = swipes) }
}

/** Settings › Lists and swipes › Starred first, kept on this phone. */
fun AppModel.setInboxType(type: InboxType) {
    device.settings.inboxType = type
    _state.update { it.copy(inboxType = type) }
}

/** Settings › Appearance › Inbox Zero, kept on this phone. */
fun AppModel.setZeroLook(look: ZeroLook) {
    device.settings.zeroLook = look
    _state.update { it.copy(zeroLook = look) }
}

/** Settings › Appearance › Spaces button, kept on this phone: the bar moves it at once. */
fun AppModel.setSpaceButtonSide(side: SpaceButtonSide) {
    device.settings.spaceButtonSide = side
    _state.update { it.copy(spaceButtonSide = side) }
}

/** Settings › Lists and swipes › Account colors, kept on this phone. */
fun AppModel.setAccountColors(on: Boolean) {
    device.settings.accountColors = on
    _state.update { it.copy(accountColors = on) }
}

/** Settings › Privacy & Security › Anonymous usage counts. */
fun AppModel.setUsageCounts(on: Boolean) {
    device.settings.usageCounts = on
    _state.update { it.copy(settings = it.settings.copy(usageCounts = on)) }
}

/** The engine's version, for About; empty until the engine is open. */
fun AppModel.coreVersion(): String = host?.functions?.coreVersion().orEmpty()
