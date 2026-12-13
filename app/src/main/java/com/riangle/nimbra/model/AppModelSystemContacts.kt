package com.riangle.nimbra.model

import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// The phone's contacts (SystemContacts; iOS: AppModel+SystemContacts.swift), as on the Mac:
// one switch in Settings › Privacy & Security, off until turned on, read on this phone only
// and never sent anywhere. Kept current while the app is in front; Clear and signing out of
// the last account forget the cards and turn it off.

/**
 * Reads the cards once the launch has shown the accounts, then again after each change to
 * them, until cancelled (the app leaves the front). Never asks for access, and does nothing
 * while the switch is off.
 */
suspend fun AppModel.keepSystemContactsCurrent() {
    if (_state.value.phase == Phase.Starting) return
    systemContacts.refreshAccess()
    systemContacts.use(_state.value.ownAddresses)
    systemContacts.keepCurrent()
}

/** The switch: on asks Android the first time, then reads the cards; off forgets them in the engine. */
fun AppModel.setSystemContactsOn(on: Boolean) {
    work.launch { switchSystemContacts(on) }
}

internal suspend fun AppModel.switchSystemContacts(on: Boolean) {
    systemContacts.use(_state.value.ownAddresses)
    systemContacts.setOn(on)
}

/** Try Again, after the cards could not be read. */
fun AppModel.retrySystemContacts() {
    work.launch {
        systemContacts.use(_state.value.ownAddresses)
        systemContacts.retry()
    }
}

/** Settings › Privacy & Security is up: how many cards the engine keeps, and whether access changed in the system's settings. */
fun AppModel.showContactsSettings() {
    systemContacts.refreshAccess()
    work.launch { systemContacts.loadKept() }
}

/** Contacts is on and allowed, so its source can show pictures. */
val AppState.contactsAreOn: Boolean get() = contacts.isReading

/** Has the pictures follow the cards the engine keeps. Once, from the model's start. */
internal fun AppModel.followSystemContacts() {
    systemContacts.changed = { forgotten ->
        if (forgotten) systemContactsForgotten() else work.launch { systemContactsChanged() }
    }
}

/**
 * The cards the engine keeps changed: the pictures on screen are looked up again, so a new
 * photo shows and a removed one goes; the user's own card may give an account its picture.
 */
internal suspend fun AppModel.systemContactsChanged() {
    loadAvatarSources()
    val sources = _state.value.settings.avatarSources
    if (sources.isNotEmpty()) pictures.sourcesChanged(sources)
    reloadAccountPhotos()
}

/** The engine forgot every card (switched off, access gone, cleared): their photos go at once, and so do the people Search offers. */
internal fun AppModel.systemContactsForgotten() {
    _state.update { it.copy(search = it.search.copy(people = emptyList())) }
    pictures.systemContactsForgotten()
    work.launch { reloadAccountPhotos() }
}
