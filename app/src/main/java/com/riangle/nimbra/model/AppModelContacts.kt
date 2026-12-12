package com.riangle.nimbra.model

import com.riangle.nimbra.engine.MailError

// Address suggestions learnt from mail, as the Mac learns them (iOS: AppModel+Contacts.swift):
// the engine reads the people of each account's newest sent and received mail a page at a time,
// with a pause before each page (the provider's quota is the user's). Only while Nimbra is in
// front: it stops when the app leaves, and carries on from where it got to the next time (the
// engine keeps what it learnt).

/**
 * Learns each account's contacts in turn until the engine has no more, a pause before every
 * step. Run it while the app is in front; it ends when cancelled. An account that is done, or
 * whose step failed other than offline, is left for this run of the app; offline, the next time
 * in front tries again.
 */
suspend fun AppModel.learnContacts() {
    if (_state.value.phase != Phase.SignedIn) return
    val seconds = functions.contactScanPauseSeconds()
    val pause = maxOf(seconds.toLong(), 1L) * 1000
    for (account in _state.value.accounts.map { it.id }.filter { it !in contactsLearnt }) {
        while (true) {
            // Also before the first step: the mail being opened goes first.
            composeSleep(pause)
            val host = host ?: break
            val state = _state.value
            if (state.accounts.none { it.id == account } || account in state.signedOut) break
            val more = try {
                host.call { it.learnContacts(account) }
            } catch (error: MailError) {
                if (error == MailError.Offline) return
                contactsLearnt += account
                break
            }
            if (!more) {
                contactsLearnt += account
                break
            }
        }
    }
}
