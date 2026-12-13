package com.riangle.nimbra.model

import com.riangle.nimbra.core.SplitCategory
import kotlinx.coroutines.flow.update

// Where the inbox was left (iOS: AppModel+Place.swift): the account shown and its Split Inbox
// category, kept across launches as the Mac opens where it was. Not secret (an account id and
// a category), so in DeviceSettings. A notification's thread opens over it; search is never
// kept.

/** The account the inbox shows and its category (null: the whole Inbox). */
data class Place(val accountId: String, val split: SplitCategory?)

/** Keeps the account and category shown, once the launch has put back the last ones. */
internal fun AppModel.keepPlace() {
    if (!isPlaceRestored) return
    val state = _state.value
    device.settings.place = state.accountId?.let { Place(it, state.split) }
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

/** Its category, once the account's mailboxes say whether it has the split inbox. */
internal fun AppModel.restoreSplit(place: Place?) {
    val state = _state.value
    if (place != null && place.accountId == state.accountId && state.hasSplitInbox(state.accountId)) {
        _state.update { it.copy(split = place.split) }
    }
    isPlaceRestored = true
    keepPlace()
}
