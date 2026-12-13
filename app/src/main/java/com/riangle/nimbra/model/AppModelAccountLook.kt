package com.riangle.nimbra.model

import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.core.PaletteColor
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// An account's name and colour, a label's colour, and what each account keeps on this phone
// (Settings › an account), as the Mac's account page and label sheet have them (iOS:
// AppModel+AccountLook.swift).

/** The colours an account or a label can be given, in the Mac's order (Gmail's own); none until the engine is open. */
fun AppModel.palette(): List<PaletteColor> = host?.functions?.colorPalette().orEmpty()

// Name and colour

/**
 * What the account is called where accounts are listed ("Work"); empty shows its domain
 * again. Shown at once, then as the engine kept it (one line, trimmed, held to a length); put
 * back when it is refused. Disk.
 */
suspend fun AppModel.setAccountNickname(id: String, nickname: String) {
    val trimmed = nickname.trim()
    val before = _state.value.account(id)?.nickname ?: return
    if (before == trimmed) return
    changeAccount(id) { it.copy(nickname = trimmed) }
    if (engine(id, report = true) { it.setAccountNickname(id, trimmed) } == null) {
        changeAccount(id) { it.copy(nickname = before) }
        return
    }
    rereadLook(id)
}

/** [setAccountNickname], for a screen: the Name field is done (Done, leaving the field or the page). */
fun AppModel.keepAccountNickname(id: String, nickname: String) {
    work.launch { setAccountNickname(id, nickname) }
}

/** The account's colour, one of [palette]'s, or null for the app's own. Disk. */
suspend fun AppModel.setAccountColor(id: String, color: String?) {
    val account = _state.value.account(id) ?: return
    if (account.color == color) return
    val before = account.color
    changeAccount(id) { it.copy(color = color) }
    if (engine(id, report = true) { it.setAccountColor(id, color) } == null) {
        changeAccount(id) { it.copy(color = before) }
        return
    }
    rereadLook(id)
}

/** [setAccountColor], for a screen: a swatch picked. */
fun AppModel.pickAccountColor(id: String, color: String?) {
    work.launch { setAccountColor(id, color) }
}

/** The account's nickname and colour as the engine kept them. */
private suspend fun AppModel.rereadLook(id: String) {
    val kept = engine(null) { engine -> engine.accounts().firstOrNull { it.id == id } } ?: return
    changeAccount(id) { it.copy(nickname = kept.nickname, color = kept.color) }
}

private fun AppModel.changeAccount(id: String, change: (com.riangle.nimbra.core.Account) -> com.riangle.nimbra.core.Account) =
    _state.update { state -> state.copy(accounts = state.accounts.map { if (it.id == id) change(it) else it }) }

// Label colours

/**
 * A label's colour, or null for none: in Gmail too where Gmail keeps label colours, else on
 * this phone. Shown at once, put back when refused. Whether it was kept. Network (Gmail),
 * else disk.
 */
suspend fun AppModel.setLabelColor(label: MailLabel, color: String?, accountId: String): Boolean {
    if (label.color == color) return true
    val before = _state.value.mailboxes[accountId]
    _state.update { state ->
        val entries = before?.map { entry ->
            if ((entry.mailbox as? Mailbox.Label)?.id == label.id) entry.copy(color = color) else entry
        }
        if (entries == null) state else state.copy(mailboxes = state.mailboxes + (accountId to entries))
    }
    if (engine(accountId, report = true) { it.setLabelColor(accountId, label.id, color) } == null) {
        _state.update { state -> if (before == null) state else state.copy(mailboxes = state.mailboxes + (accountId to before)) }
        return false
    }
    reached(accountId)
    loadMailboxes(accountId)
    return true
}

/** The colour of the account's label with this name (`#rrggbb`), for its pill's dot; null for none (the pill's accent). */
fun AppState.labelColor(name: String, accountId: String): String? =
    mailboxes[accountId].orEmpty().firstOrNull { it.section == MailboxSection.LABELS && it.name == name }?.color

// Storage

/** What each account takes on this phone, read again. Disk. */
suspend fun AppModel.loadStorage() {
    val list = engine(null) { it.storage() } ?: return
    val bytes = LinkedHashMap<String, ULong>()
    for (each in list) bytes.putIfAbsent(each.accountId, each.bytes)
    _state.update { it.copy(settings = it.settings.copy(accountStorage = bytes)) }
}

/**
 * Clears what one account keeps on this phone, as Privacy's Clear does for every account: its
 * lists and threads, snoozes and reminders kept here, what waits for the connection, its
 * blocked senders and learnt addresses. Its mail on the server, its sign-in and its settings
 * stay; its mailboxes download again as they are opened. Whether it was cleared. Disk.
 */
suspend fun AppModel.clearAccountMail(id: String): Boolean {
    if (id in _state.value.settings.clearingAccounts) return false
    _state.update { it.copy(settings = it.settings.copy(clearingAccounts = it.settings.clearingAccounts + id)) }
    try {
        engine(id, report = true) { it.clearAccountMail(id) } ?: return false
        _state.update { state ->
            val pictures = state.accountPictures
            state.copy(
                listings = state.listings.filterKeys { it.accountId != id },
                opened = state.opened.filterKeys { it.accountId != id },
                snoozes = state.snoozes - id,
                blockedSenders = state.blockedSenders - id,
                // A chosen picture stays; the provider's comes back as the engine has it.
                accountPictures = if (id in pictures.chosen) pictures else pictures.copy(photos = pictures.photos - id),
            )
        }
        loadStorage()
        val state = _state.value
        if (state.accountId == id || state.showsEveryAccount) showInbox()
        return true
    } finally {
        _state.update { it.copy(settings = it.settings.copy(clearingAccounts = it.settings.clearingAccounts - id)) }
    }
}

/** [clearAccountMail], for a screen, once confirmed. */
fun AppModel.clearAccountMailConfirmed(id: String) {
    work.launch { clearAccountMail(id) }
}

/** [loadStorage], for a screen as it opens. */
fun AppModel.showStorage() {
    work.launch { loadStorage() }
}
