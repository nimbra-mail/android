package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountSecurity
import com.riangle.nimbra.core.MessageProtection
import com.riangle.nimbra.core.ProtectionProblem
import com.riangle.nimbra.core.SecurityScheme

// What a message being written asks for, signed or encrypted. A message goes out as it asks or
// not at all: only what the person taps in Compose's menu, or Send unencrypted on the card that
// says why it cannot be, asks for less.

/** Whether the account has what [scheme] signs and decrypts with. */
fun AccountSecurity.holds(scheme: SecurityScheme): Boolean = when (scheme) {
    SecurityScheme.OPEN_PGP -> hasOpenpgpKey
    SecurityScheme.SMIME -> hasSmimeCertificate
}

/** The protection, or null when it asks for nothing. */
fun MessageProtection.orNone(): MessageProtection? = takeIf { it.sign || it.encrypt }

/**
 * What a message asks for once it is sent from an account with [security]: what it asked before
 * ([asked]) and what the account's new messages ask, together, so changing From never takes
 * protection away. In the standard it was in while the account has that, else in the account's; an
 * account with neither keeps what was asked, which stops Send until the person decides.
 */
fun joined(asked: MessageProtection?, security: AccountSecurity): MessageProtection? {
    val defaults = security.protection
    return MessageProtection(
        sign = asked?.sign == true || defaults.sign,
        encrypt = asked?.encrypt == true || defaults.encrypt,
        scheme = asked?.scheme?.takeIf { security.holds(it) } ?: security.scheme ?: asked?.scheme ?: defaults.scheme,
    ).orNone()
}

/** What decides whether a message can be protected as it asks: whatever changes of it, a [ProtectionBlock] raised before says nothing any more. */
data class ProtectionAbout(
    val from: String,
    val alias: String?,
    val recipients: List<String>,
    val protection: MessageProtection?,
)

/**
 * What the person said this one sending may go without ("Send unencrypted", "Send unsigned"), for
 * the message exactly as [about] has it. Never kept in the message: Undo, a refusal and the next
 * Send ask for everything again.
 */
data class SendWithout(val about: ProtectionAbout, val encryption: Boolean, val signature: Boolean) {
    /** What is left of [asked]. */
    fun of(asked: MessageProtection?): MessageProtection? =
        asked?.copy(sign = asked.sign && !signature, encrypt = asked.encrypt && !encryption)?.orNone()
}

/** Why a message was not sent as it asks, shown on a card in Compose until the person decides. */
data class ProtectionBlock(
    val problem: ProtectionProblem,
    val about: ProtectionAbout,
    /** When it was to be sent (Send later); null for Send. */
    val sendAtMs: Long?,
    /** What it was already allowed to go without. */
    val without: SendWithout? = null,
    val step: Step = Step.Ask,
) {
    /** Looking for the keys that are missing (OpenPGP). */
    sealed interface Step {
        data object Ask : Step
        /** In the recipients' own domains. */
        data object Finding : Step
        data object NoneOnDomain : Step
        /** On keys.openpgp.org, once the person asked. */
        data object Searching : Step
        data object NoneOnServer : Step
        /** Neither found nor known not to be there: [why]. */
        data class Failed(val why: Words, val onServer: Boolean) : Step
    }

    /** The message still asks to be encrypted: Send unencrypted is what the card offers, else Send unsigned. */
    val isEncrypting: Boolean get() = (if (without != null) without.of(about.protection) else about.protection)?.encrypt == true

    /** Whose keys are missing. */
    val missing: List<String> get() = (problem as? ProtectionProblem.MissingKeys)?.addresses.orEmpty()

    val scheme: SecurityScheme
        get() = when (problem) {
            is ProtectionProblem.MissingKeys -> problem.scheme
            is ProtectionProblem.NoKey -> problem.scheme
            is ProtectionProblem.NotForAddress -> problem.scheme
            is ProtectionProblem.Expired -> problem.scheme
        }

    /** Whether keys can be looked for: OpenPGP's, S/MIME certificates come with signed mail. */
    val canFind: Boolean get() = missing.isNotEmpty() && scheme == SecurityScheme.OPEN_PGP

    /** What the button looks in next: keys.openpgp.org only once their own domains have none. */
    val asksServer: Boolean
        get() = when (val step = step) {
            Step.NoneOnDomain, Step.Searching, Step.NoneOnServer -> true
            is Step.Failed -> step.onServer
            Step.Ask, Step.Finding -> false
        }

    val isLooking: Boolean get() = step == Step.Finding || step == Step.Searching
}
