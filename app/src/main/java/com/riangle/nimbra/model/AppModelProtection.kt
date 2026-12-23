package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.AccountSecurity
import com.riangle.nimbra.core.EncryptionState
import com.riangle.nimbra.core.MessageProtection
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.OutgoingFile
import com.riangle.nimbra.core.OutgoingMessage
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Signing and encrypting what is written (OpenPGP and S/MIME), as the Mac does. The rule all of
// it keeps: a message asks for protection (`Composer.protection`: its account's defaults, what
// was picked, what its draft was saved with) and goes out with all of it, or stays here. Nothing
// is saved or sent before the account's defaults are read (`ensureProtection`), every Send asks
// the engine first (`sealable`), and the engine checks once more as it takes the message. Less
// is only ever what the person taps: the menu, or Send unencrypted for that one sending
// (`SendWithout`, never kept).

/** What an account signs and encrypts with, and its public key as a file (null without one, or when it cannot be read). */
private fun MailEngine.securityFor(accountId: String): Pair<AccountSecurity, OutgoingFile?> {
    val security = accountSecurity(accountId)
    val key = if (!security.hasOpenpgpKey) null else try {
        openpgpPublicKeyFile(accountId)
    } catch (_: NimbraException) {
        null
    }
    return security to key
}

/**
 * Adds what the new messages of the account in From ask for to [composer], once per account:
 * what it asked before stays ([joined]). Returns why it could not be read (the Keystore refused):
 * the message is then neither saved nor sent. Keystore, disk.
 */
internal suspend fun AppModel.ensureProtection(composer: Composer): MailError? {
    while (composer.defaultsOf != composer.from) {
        val account = composer.from
        val (security, key) = try {
            (host ?: throw MailError.NotFound).call { it.securityFor(account) }
        } catch (error: MailError) {
            return error
        }
        // From changed while it was read, or another caller was first.
        if (composer.from != account || composer.defaultsOf == account) continue
        composer.security = security
        composer.ownKey = key
        composer.protection = joined(composer.protection, security)
        composer.defaultsOf = account
        dropStaleBlock(composer)
        val attaches = composer.wantsKey ?: (security.hasOpenpgpKey && device.settings.attachesOwnKey(account))
        if (attaches && !composer.attachKey() && security.hasOpenpgpKey) {
            composer.notice = Words.Resource(R.string.own_key_not_attached)
        }
    }
    return null
}

/** What the account in From has, read again for the menu; what the message asks for stays. Keystore. */
internal suspend fun AppModel.loadSecurity(composer: Composer) {
    val account = composer.from
    val (security, key) = engine(account) { it.securityFor(account) } ?: return
    if (composer.from != account) return
    composer.security = security
    composer.ownKey = key
}

/** From changes to another account: its defaults are still to be read, and the old account's public key does not go with it. */
internal fun Composer.leaveSecurityBehind() {
    // Asked for on the message, or kept in its draft: the new account's goes instead.
    if (kind == Composer.Kind.Draft && wantsKey == null) wantsKey = attachesKey
    detachKey()
    security = null
    ownKey = null
}

/** A block raised for the message as it was says nothing about it once that changed. */
internal fun dropStaleBlock(composer: Composer) {
    if (composer.block?.about?.let { it != composer.about } == true) composer.block = null
}

/** Compose's menu: signs and encrypts the message, or neither ("Off"). The person's choice, kept with the message. */
fun AppModel.setProtection(sign: Boolean, encrypt: Boolean, composer: Composer) {
    if (composer.defaultsOf != composer.from || composer.isSending) return
    val asked = composer.protection
    val security = composer.security
    val scheme = asked?.scheme?.takeIf { security == null || security.holds(it) } ?: security?.scheme ?: asked?.scheme ?: return
    composer.protection = MessageProtection(sign, encrypt, scheme).orNone()
    composerChanged(composer)
}

/** Compose's Attach my public key. */
fun AppModel.setAttachesKey(on: Boolean, composer: Composer) {
    composer.wantsKey = on
    if (!on) composer.detachKey()
    val attached = !on || composer.attachKey()
    composerChanged(composer)
    if (!attached) composer.notice = Words.Resource(R.string.own_key_not_attached)
}

/**
 * The account and the message to hand the engine, as [composer] asks for it, less only what the
 * person allowed for this sending ([without], while the message is still the one they said it
 * of). Null when it cannot go: the card or the notice says why. Keystore, disk.
 */
internal suspend fun AppModel.sealable(composer: Composer, sendAtMs: Long?, without: SendWithout?): Pair<String, OutgoingMessage>? {
    ensureProtection(composer)?.let { error ->
        composer.notice = refusal(error, composer.from)
        return null
    }
    val allowed = without?.takeIf { it.about == composer.about }
    val account = composer.from
    val message = composer.outgoing.let { if (allowed == null) it else it.copy(protection = allowed.of(it.protection)) }
    if (message.protection == null) return account to message
    val about = composer.about
    val problem = try {
        (host ?: throw MailError.NotFound).call { it.protectionProblem(account, message) }
    } catch (error: MailError) {
        composer.notice = refusal(error, account)
        return null
    } ?: return account to message
    composer.block = ProtectionBlock(problem, about, sendAtMs, allowed)
    return null
}

/** What the composer says when the engine would not take the message: the card for its protection, else a notice. */
internal fun AppModel.refused(error: MailError, composer: Composer, account: String, sendAtMs: Long?, without: SendWithout?) {
    if (error is MailError.Protection) {
        val allowed = without?.takeIf { it.about == composer.about }
        composer.block = ProtectionBlock(error.problem, composer.about, sendAtMs, allowed)
    } else {
        composer.notice = refusal(error, account)
    }
}

/**
 * The card's Send unencrypted (or Send unsigned, once it does not ask to be encrypted): sends the
 * message without that, this once, at the time it was to go. Whatever else it asks for is still
 * checked. A message changed since the card came up is sent as Send does.
 */
fun AppModel.sendWithout(composer: Composer) {
    val block = composer.block ?: return
    if (composer.isSending || block.isLooking) return
    composer.block = null
    val before = block.without
    val without = SendWithout(
        block.about,
        encryption = before?.encryption == true || block.isEncrypting,
        signature = before?.signature == true || !block.isEncrypting,
    )
    work.launch {
        val at = block.sendAtMs
        if (at == null) send(composer, without) else scheduleSend(composer, at, without)
    }
}

/**
 * Find key: looks for the missing keys where their owners' own domains publish them, or with
 * [onServer] (only ever the person's own tap) on keys.openpgp.org, which learns whom they write
 * to. The message is not sent by itself after. Network.
 */
fun AppModel.findKeys(composer: Composer, onServer: Boolean) {
    val block = composer.block ?: return
    if (!block.canFind || block.isLooking || composer.isSending) return
    val looking = block.copy(step = if (onServer) ProtectionBlock.Step.Searching else ProtectionBlock.Step.Finding)
    composer.block = looking
    work.launch {
        val account = block.about.from
        var failure: MailError? = null
        for (address in block.missing) {
            // The message changed, or was put away: nobody asked about these any more.
            if (composer.block !== looking) return@launch
            try {
                (host ?: throw MailError.NotFound).call { if (onServer) it.searchOpenpgpKeyserver(address) else it.discoverOpenpgpKey(account, address) }
            } catch (error: MailError) {
                handle(error, account, report = false)
                failure = failure ?: error
            }
        }
        // The key book says who is still missing, not what the search brought.
        val missing = try {
            (host ?: throw MailError.NotFound).call { it.missingOpenpgpKeys(block.missing) }
        } catch (error: MailError) {
            failure = failure ?: error
            block.missing
        }
        if (composer.block !== looking) return@launch
        if (missing.isEmpty()) {
            composer.block = null
            composer.notice = Words.Resource(R.string.keys_found)
            return@launch
        }
        composer.block = block.copy(
            problem = com.riangle.nimbra.core.ProtectionProblem.MissingKeys(block.scheme, missing),
            step = when {
                failure != null -> ProtectionBlock.Step.Failed(failure.words, onServer)
                onServer -> ProtectionBlock.Step.NoneOnServer
                else -> ProtectionBlock.Step.NoneOnDomain
            },
        )
    }
}

/**
 * What an answer to a conversation asks for from the start: encryption when the message it
 * answers came encrypted (its text is quoted in the answer), in that message's standard. The
 * account's defaults come on top.
 */
internal fun answerProtection(messages: List<com.riangle.nimbra.core.MailMessage>): MessageProtection? {
    // The latest, and under a draft or one in Trash the one it answers.
    val answered = listOfNotNull(messages.lastOrNull(), messages.lastOrNull { !it.draft }, messages.lastOrNull { !it.draft && it.bin == null })
    val security = answered.firstNotNullOfOrNull { message -> message.security?.takeIf { it.encryption != EncryptionState.NONE } } ?: return null
    return MessageProtection(sign = false, encrypt = true, scheme = security.scheme)
}

// What could not be saved

/** A composer closed with what it could not protect is brought back, or kept until nothing else is written. */
internal fun AppModel.keepUnsaved(composer: Composer) {
    val refused = composer.saveRefused ?: return
    // Turning the account off keeps it itself (`putAwayComposers`).
    if (composer.from in _state.value.switchingAccounts) return
    val state = _state.value
    if (state.composer == null && !state.showsSettings) {
        _state.update { it.copy(composer = composer) }
        return
    }
    if (unsavedComposers.none { it.id == composer.id }) unsavedComposers += composer
    _state.update { it.copy(alert = refused) }
}

/** The next message that could not be saved is shown again, once nothing else is written. */
internal fun AppModel.showUnsaved() {
    val state = _state.value
    if (state.composer != null || state.showsSettings) return
    val unsaved = unsavedComposers.firstOrNull { composer -> state.accounts.any { it.id == composer.from } } ?: return
    unsavedComposers -= unsaved
    present(unsaved)
}
