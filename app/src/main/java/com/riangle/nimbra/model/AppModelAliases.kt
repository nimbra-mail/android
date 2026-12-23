package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.Alias
import com.riangle.nimbra.core.AliasSignatureChoice
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.flow.update

// Send as (iOS: AppModel+Aliases.swift): the other addresses an account sends from, typed in
// for any account and listed by Gmail for a Gmail one (and a JMAP account's identities), as on
// the Mac. The composer's From picks one (`setFrom`); a reply starts from the one its message
// was sent to. Settings' Addresses adds and removes typed ones, and chooses each address's
// signature.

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
            allAccounts = state.allAccounts.map { account ->
                val now = kept[account.id] ?: return@map account
                account.copy(aliases = now.aliases, replyTo = now.replyTo, gmailSignature = now.gmailSignature)
            },
        )
    }
}

// Settings › Addresses

/** How adding an alias went. */
sealed interface AliasAdding {
    data object Added : AliasAdding

    /** The engine refused it, with the words to show under the field: not an address, the account's own, already there. */
    data class Refused(val reason: String) : AliasAdding

    /** Something else went wrong; an alert says what. */
    data object Failed : AliasAdding
}

/** Adds an address the account sends from, with the name it is sent with. */
suspend fun AppModel.addAlias(address: String, name: String, accountId: String): AliasAdding {
    val host = host ?: return AliasAdding.Failed
    val typed = address.trim()
    val named = name.trim()
    try {
        host.call { it.addAlias(accountId, typed, named) }
    } catch (error: MailError) {
        if (error is MailError.Invalid) return AliasAdding.Refused(error.reason)
        handle(error, accountId, report = true)
        return AliasAdding.Failed
    }
    reloadAliases()
    return AliasAdding.Added
}

/** Takes a typed alias off the account. A composer from it goes back to the account's own address. */
suspend fun AppModel.removeAlias(address: String, accountId: String) {
    engine(accountId, report = true) { it.removeAlias(accountId, address) } ?: return
    reloadAliases()
    val composer = _state.value.composer ?: return
    if (composer.from == accountId && composer.alias?.address.equals(address, ignoreCase = true)) {
        composer.alias = null
        composerChanged(composer)
    }
}

/** A Gmail alias or a JMAP identity: listed by the provider, removed there rather than here. */
val Alias.isListed: Boolean get() = fromGmail || fromServer

/** What mail from an address starts with (08 · Settings · Address › Signature). */
sealed interface AddressSignature {
    /** The account's default (an alias only). */
    data object AccountDefault : AddressSignature
    data object None : AddressSignature
    data class Signature(val id: String) : AddressSignature

    companion object {
        fun of(choice: AliasSignatureChoice): AddressSignature = when {
            choice.followsAccount -> AccountDefault
            else -> choice.signatureId?.let(::Signature) ?: None
        }
    }
}

/**
 * What the address starts with: for an alias its own choice, for the account's own address the
 * account's default (null: Settings has not read the signatures yet).
 */
suspend fun AppModel.addressSignature(address: String, account: Account): AddressSignature? {
    if (account.alias(address) == null) {
        val list = _state.value.signatures[account.id] ?: return null
        return list.firstOrNull { it.isDefault }?.let { AddressSignature.Signature(it.id) } ?: AddressSignature.None
    }
    val id = account.id
    return engine(id) { it.aliasSignature(id, address) }?.let(AddressSignature::of)
}

/**
 * Chooses what mail from the address starts with. For the account's own address it is the
 * account's default. Whether it was kept; a failure is in `alert`.
 */
suspend fun AppModel.setAddressSignature(choice: AddressSignature, address: String, account: Account): Boolean {
    val id = account.id
    val done = if (account.alias(address) == null) {
        val signature = (choice as? AddressSignature.Signature)?.id
        engine(id, report = true) { it.setDefaultSignature(id, signature) }.also { loadSignatures(id) }
    } else {
        val follows = choice == AddressSignature.AccountDefault
        val signature = (choice as? AddressSignature.Signature)?.id
        engine(id, report = true) { it.setAliasSignature(id, address, follows, signature) }
    }
    return done != null
}

/**
 * Makes the signature Gmail keeps for the address one of the account's, and what mail from the
 * address starts with. Whether it was taken; a failure is in `alert`.
 */
suspend fun AppModel.importGmailSignature(address: String, accountId: String): Boolean {
    val taken = engine(accountId, report = true) { it.importGmailSignature(accountId, address) }
    loadSignatures(accountId)
    reloadAliases()
    return taken != null
}
