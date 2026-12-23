package com.riangle.nimbra.model

import kotlinx.coroutines.flow.update

// Where the inbox was left (iOS: AppModel+Place.swift): the account shown, its Split Inbox
// category and whether All inboxes was picked, kept across launches as the Mac opens where it
// was. Not secret (an account id, a category and a choice), so in DeviceSettings. A
// notification's thread opens over it; search is never kept.

/**
 * The account the inbox shows and its category (null: the whole Inbox), and whether All
 * inboxes was picked (Mailboxes, the sidebar).
 */
data class Place(val accountId: String, val split: InboxSplit?, val allInboxes: Boolean = false)

/**
 * Keeps the account, category and All inboxes shown, once the launch has put back the last
 * ones; with Spaces, as the Space shown's place too, where switching back to it opens.
 */
internal fun AppModel.keepPlace() {
    if (!isPlaceRestored) return
    val state = _state.value
    val place = state.accountId?.let { Place(it, state.split, state.showsEveryAccount) }
    device.settings.place = place
    if (place != null && state.activeSpace.isNotEmpty()) device.settings.setSpacePlace(state.activeSpace, place)
}

/**
 * The account kept from the last run, before the accounts are listed: shown when it is still
 * on this device (`reloadAccounts` keeps it), else the default.
 */
internal fun AppModel.restoreAccount(): Place? {
    val place = device.settings.place
    if (place != null && _state.value.accountId == null) _state.update { it.copy(accountId = place.accountId) }
    return place
}

/**
 * Its category, once the account's mailboxes say whether it has the split inbox, and All
 * inboxes while there is more than one account to show.
 */
internal fun AppModel.restoreSplit(place: Place?) {
    val state = _state.value
    if (place != null && place.accountId == state.accountId) {
        // One the account no longer has (another style) opens the whole inbox.
        _state.update { it.copy(split = place.split?.takeIf { split -> split in it.splits(place.accountId) }) }
    }
    if (place != null && place.allInboxes && state.spaceAccounts.size > 1) {
        _state.update { it.copy(showsEveryAccount = true) }
    }
    isPlaceRestored = true
    keepPlace()
}
