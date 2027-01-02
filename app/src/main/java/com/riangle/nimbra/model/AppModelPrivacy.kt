package com.riangle.nimbra.model

import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Settings › Privacy & Security (iOS: AppModel+Privacy.swift): clearing the mail kept on this
// phone.

/**
 * Clears what every account keeps on this phone, as the Mac's Privacy does: the lists and
 * threads, the blocked senders, the learnt addresses and senders' pictures. The server's mail,
 * the sign-ins and the settings stay, and so does what no server has: snoozes and reminders,
 * messages waiting to be sent or for their time, and changes waiting for the connection. What the app shows of them goes too, and the inbox downloads again.
 */
fun AppModel.clearKeptMail() {
    work.launch { clearKeptMailNow() }
}

internal suspend fun AppModel.clearKeptMailNow() {
    if (_state.value.settings.isClearingKeptMail) return
    _state.update { it.copy(settings = it.settings.copy(isClearingKeptMail = true)) }
    try {
        stopSearchHub()
        engine(null) { engine ->
            engine.clearKeptMail()
            engine.clearAvatarCache()
        }
        pictures.clear()
        // Nothing is kept now, so no inbox is known to be empty until it is listed again.
        for (account in _state.value.allAccounts) device.settings.setLoadedOnce(account.id, false)
        synchronized(remoteImages) { remoteImages.clear() }
        everyPerAccount.clear()
        everyMessagesNext.clear()
        // Learnt again from the mail as it downloads.
        contactsLearnt.clear()
        _state.update { state ->
            state.copy(
                listings = emptyMap(),
                opened = emptyMap(),
                blockedSenders = emptyMap(),
                unreadable = emptySet(),
                unreadableReasons = emptyMap(),
                search = SearchState(everyAccount = state.search.everyAccount, account = state.search.account),
                accountPictures = state.accountPictures.copy(photos = emptyMap()),
            ).withoutSenderGroups()
        }
        forgetRecentSearches()
        forgetReadMail()
        // What came from the contacts goes too, and the switch goes off, as on the Mac.
        systemContacts.reset()
        // A chosen picture is kept; the others come back as the engine has them.
        reloadAccountPhotos()
        showInbox()
    } finally {
        _state.update { it.copy(settings = it.settings.copy(isClearingKeptMail = false)) }
    }
}
