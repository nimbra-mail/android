package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.Alias
import kotlinx.coroutines.flow.update

// Send as (iOS: AppModel+Aliases.swift): the other addresses an account sends from, typed in
// for any account and listed by Gmail for a Gmail one (and a JMAP account's identities), as on
// the Mac. The composer's From picks one (`setFrom`); a reply starts from the one its message
// was sent to. Adding and removing them comes with Settings' Addresses.

/** The alias a new message on the account starts from: Gmail's default "Send mail as", if any. */
val Account.newMessageAlias: Alias? get() = aliases.firstOrNull { it.gmailDefault }

/** The alias with this address (any case); null for the account's own and for others. */
fun Account.alias(address: String?): Alias? {
    if (address == null) return null
    return aliases.firstOrNull { it.address.equals(address, ignoreCase = true) }
}

/**
 * Asks the providers that list them for the addresses an account sends from: Gmail's "Send
 * mail as" addresses and a JMAP account's identities, at launch and when From shows them.
 * Network; quiet when it fails.
 */
suspend fun AppModel.refreshListedAliases() {
    val listing = _state.value.accounts.filter { it.kind == AccountKind.GMAIL || it.kind == AccountKind.JMAP }.map { it.id }
    if (listing.isEmpty()) return
    var reachedAny = false
    for (account in listing) {
        engine(account) { it.refreshAliases(account) } ?: continue
        reached(account)
        reachedAny = true
    }
    // Gmail's reply-to and signature for the account's own address come with the listing too,
    // so it is read again even when no alias changed.
    if (reachedAny) reloadAliases()
}

/** The accounts' aliases as the engine keeps them now, in place, without listing their mailboxes again. */
suspend fun AppModel.reloadAliases() {
    val list = engine(null) { it.accounts() } ?: return
    val kept = list.associateBy { it.id }
    _state.update { state ->
        state.copy(
            accounts = state.accounts.map { account ->
                val now = kept[account.id] ?: return@map account
                account.copy(aliases = now.aliases, replyTo = now.replyTo, gmailSignature = now.gmailSignature)
            },
        )
    }
}
