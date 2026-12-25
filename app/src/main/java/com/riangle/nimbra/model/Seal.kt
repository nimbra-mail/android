package com.riangle.nimbra.model

import androidx.annotation.StringRes
import com.riangle.nimbra.R
import com.riangle.nimbra.core.EncryptionState
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.MessageSecurity
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.core.SignatureVerdict

/** How a seal reads at a glance (the kit's iOS/Seal): only [Verified] says the sender is who they say. [Accent] is what a message being written asks for. */
enum class SealTone { Verified, Encrypted, Warning, Danger, Accent, Neutral }

/** What a message's protection came to, as its seal says it: its words, and the sentence under it in Security. */
enum class Seal(val tone: SealTone, @param:StringRes val title: Int) {
    Signed(SealTone.Verified, R.string.seal_signed),
    SignedAndEncrypted(SealTone.Verified, R.string.seal_signed_encrypted),
    Encrypted(SealTone.Encrypted, R.string.seal_encrypted),
    /** OpenPGP: the signature is right, and nobody compared the key. */
    KeyNotVerified(SealTone.Warning, R.string.seal_key_not_verified),
    /** S/MIME: the certificate comes from an authority this phone does not trust. */
    NotVerified(SealTone.Warning, R.string.seal_not_verified),
    SignerMismatch(SealTone.Warning, R.string.seal_mismatch),
    Invalid(SealTone.Danger, R.string.seal_invalid),
    Locked(SealTone.Danger, R.string.seal_locked);

    /** The sentence that explains it. */
    @StringRes
    fun detail(scheme: SecurityScheme): Int {
        val openpgp = scheme == SecurityScheme.OPEN_PGP
        return when (this) {
            Signed, SignedAndEncrypted -> if (openpgp) R.string.seal_trusted_detail_openpgp else R.string.seal_trusted_detail_smime
            Encrypted -> R.string.seal_encrypted_detail
            KeyNotVerified -> R.string.seal_unverified_detail_openpgp
            NotVerified -> R.string.seal_unverified_detail_smime
            SignerMismatch -> if (openpgp) R.string.seal_mismatch_detail_openpgp else R.string.seal_mismatch_detail_smime
            Invalid -> R.string.seal_invalid_detail
            Locked -> if (openpgp) R.string.seal_locked_detail_openpgp else R.string.seal_locked_detail_smime
        }
    }
}

/**
 * The seals of a message, the signature's first. A signature reads as trusted only when the
 * engine trusts it, says whose it is, and their key is not one that changed since: anything
 * short of that is a warning, with the encryption in a seal of its own.
 */
val MessageSecurity.seals: List<Seal>
    get() {
        if (encryption == EncryptionState.LOCKED) return listOf(Seal.Locked)
        val decrypted = encryption == EncryptionState.DECRYPTED
        val signed = signature ?: return if (decrypted) listOf(Seal.Encrypted) else emptyList()
        val untrusted = if (scheme == SecurityScheme.OPEN_PGP) Seal.KeyNotVerified else Seal.NotVerified
        val seal = when (signed.verdict) {
            SignatureVerdict.TRUSTED -> when {
                signerKeyChanged || signed.signer == null -> untrusted
                decrypted -> return listOf(Seal.SignedAndEncrypted)
                else -> return listOf(Seal.Signed)
            }
            SignatureVerdict.UNTRUSTED -> untrusted
            SignatureVerdict.MISMATCH -> Seal.SignerMismatch
            SignatureVerdict.INVALID -> Seal.Invalid
        }
        return if (decrypted) listOf(seal, Seal.Encrypted) else listOf(seal)
    }

/** The Subject to show of a conversation: the newest its messages' encryption hid, else what the list says. */
internal fun protectedSubject(messages: List<com.riangle.nimbra.core.MailMessage>, listed: String): String =
    messages.lastOrNull { !it.protectedSubject.isNullOrBlank() }?.protectedSubject ?: listed

/**
 * S/MIME decrypted it, and its encryption does not show that it was changed on the way: an
 * image put around the secret text would send it to whoever changed it (EFAIL). OpenPGP mail
 * that was changed is never decrypted.
 */
val MailMessage.isChangeable: Boolean
    get() = security?.let { it.scheme == SecurityScheme.SMIME && it.encryption == EncryptionState.DECRYPTED } == true
