package com.riangle.nimbra.engine

import androidx.annotation.StringRes
import com.riangle.nimbra.R
import com.riangle.nimbra.core.AppPasswordProvider
import com.riangle.nimbra.core.KeyImportProblem
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ProtectionProblem
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.core.TemplateException
import com.riangle.nimbra.model.Words
import com.riangle.nimbra.model.templateRefusal

/**
 * What went wrong, in the states the app shows, as the iOS app's `MailError`: the engine's
 * `NimbraException`, and what only the app knows (a sign-in this build has no client id for,
 * the app's own words). Never carries a secret.
 */
sealed class MailError : Exception() {
    /**
     * The account's sign-in is gone (revoked, expired, a password changed): sign in again.
     * Null when it is the address being added that did not take the password or sign-in.
     */
    data class SignedOut(val accountId: String?) : MailError()

    /**
     * As [SignedOut], for a password the provider takes only as an app password: a Google
     * account's own password once 2-Step Verification is on, and Yahoo's and AOL's always.
     */
    data class NeedsAppPassword(val accountId: String?, val provider: AppPasswordProvider) : MailError()

    /** No connection to the server. */
    data object Offline : MailError()

    /** The thread, message, draft or label is gone. */
    data object NotFound : MailError()

    /** The change feed is too old: the mailbox is listed afresh. */
    data object HistoryExpired : MailError()

    /** Deleting for good needs one more permission from Google. */
    data object NeedsFullAccess : MailError()

    /** The mail service asked to slow down, and kept asking. Nothing was changed. */
    data object Busy : MailError()

    /** The secret store (the Android Keystore) could not be read. Never "signed out". */
    data object SecretStore : MailError()

    /** What was asked is not valid. The engine's words, made to be shown. */
    data class Invalid(val reason: String) : MailError()

    /** Anything else. The engine's words, made to be shown. */
    data class Failed(val reason: String) : MailError()

    /**
     * What the app itself says went wrong, as a string resource ("Nimbra is still opening."),
     * with its arguments.
     */
    data class Worded(@param:StringRes val text: Int, val args: List<String> = emptyList()) : MailError()

    /** This build has no client id for the provider (`local.properties`). */
    data class NotConfigured(val provider: OAuthProvider) : MailError()

    /**
     * Push needs one more permission from the account's sign-in (made before Nimbra asked
     * for push): sign in again. The account itself still works.
     */
    data class NeedsConsent(val accountId: String?) : MailError()

    /** This kind of account cannot do it (push for an account with its own servers). */
    data object Unsupported : MailError()

    /** The push server does not know this device: register it again. */
    data object UnknownDevice : MailError()

    /** The push server refused this device's key: make a new device id and secret. */
    data object DeviceRejected : MailError()

    /**
     * Setting up an account with its own servers: the incoming (or outgoing) server [host]
     * showed a certificate that checks out for other [names]. Nothing was sent to it.
     * [suggested] is the name to offer (its server answers with its certificate checked), null
     * when none does: with a yes, it goes in that server's host and the same call is made again.
     */
    data class CertificateName(val incoming: Boolean, val host: String, val names: List<String>, val suggested: String?) : MailError()

    /**
     * The message asks to be signed or encrypted and cannot be ([problem]: a recipient without a
     * key, an account without one). Nothing was sent or saved.
     */
    data class Protection(val problem: ProtectionProblem) : MailError()

    /** A key or certificate file that cannot be used, and why. Nothing was kept. */
    data class KeyImport(val problem: KeyImportProblem) : MailError()

    /** The alert's title. */
    @get:StringRes
    val title: Int
        get() = when (this) {
            is SignedOut, is NeedsAppPassword -> R.string.error_title_signed_out
            is NotConfigured -> R.string.error_title_not_configured
            Offline -> R.string.error_title_offline
            else -> R.string.error_title_failed
        }

    /** One or two sentences for an alert or a notice row. */
    val words: Words
        get() = when (this) {
            is SignedOut, is NeedsAppPassword -> Words.Resource(R.string.error_signed_out)
            Offline -> Words.Resource(R.string.error_offline)
            NotFound -> Words.Resource(R.string.error_not_found)
            HistoryExpired -> Words.Resource(R.string.error_history_expired)
            NeedsFullAccess -> Words.Resource(R.string.error_needs_full_access)
            Busy -> Words.Resource(R.string.error_busy)
            SecretStore -> Words.Resource(R.string.error_secret_store)
            is Invalid -> Words.Verbatim(reason)
            is Failed -> Words.Verbatim(reason)
            is Worded -> Words.Resource(text, args)
            is NeedsConsent -> Words.Resource(R.string.error_needs_consent)
            Unsupported -> Words.Resource(R.string.error_unsupported)
            UnknownDevice, DeviceRejected -> Words.Resource(R.string.error_failed)
            is CertificateName -> certificateMessage(incoming, host, names, suggested)
            is Protection -> protectionMessage(problem)
            is KeyImport -> keyImportMessage(problem, SecurityScheme.OPEN_PGP)
            is NotConfigured -> when (provider) {
                OAuthProvider.Google -> Words.Resource(R.string.sign_in_google_not_set_up)
                OAuthProvider.Microsoft -> Words.Resource(R.string.sign_in_microsoft_not_set_up)
            }
        }

    /** Where making an app password is explained, for the provider that asked for one. */
    val appPasswordHelp: String?
        get() = (this as? NeedsAppPassword)?.provider?.helpUrl

    companion object {
        /** Maps what an engine call threw. Engine messages never carry a secret. */
        fun from(error: Throwable): MailError = when (error) {
            is MailError -> error
            is TemplateException -> templateRefusal(error)
            is NimbraException.SignedOut -> SignedOut(error.accountId)
            is NimbraException.NeedsAppPassword -> NeedsAppPassword(error.accountId, error.provider)
            is NimbraException.Offline -> Offline
            is NimbraException.NotFound -> NotFound
            is NimbraException.HistoryExpired -> HistoryExpired
            is NimbraException.NeedsFullAccess -> NeedsFullAccess
            is NimbraException.Busy -> Busy
            is NimbraException.Keychain -> SecretStore
            is NimbraException.Invalid -> Invalid(error.reason)
            is NimbraException.Failed -> Failed(error.reason)
            is NimbraException.NeedsConsent -> NeedsConsent(error.accountId)
            is NimbraException.Unsupported -> Unsupported
            is NimbraException.UnknownDevice -> UnknownDevice
            is NimbraException.DeviceRejected -> DeviceRejected
            is NimbraException.CertificateName -> CertificateName(error.incoming, error.host, error.names, error.suggested)
            is NimbraException.Protection -> Protection(error.problem)
            is NimbraException.KeyImport -> KeyImport(error.problem)
            else -> Worded(R.string.error_failed)
        }

        /** Why a message cannot be signed or encrypted as it asks, with who it is about and what to do. */
        fun protectionMessage(problem: ProtectionProblem): Words = when (problem) {
            is ProtectionProblem.MissingKeys -> Words.Counted(
                if (problem.scheme == SecurityScheme.OPEN_PGP) R.plurals.openpgp_missing_keys else R.plurals.smime_missing_certificates,
                problem.addresses,
            )
            is ProtectionProblem.NoKey ->
                Words.Resource(if (problem.scheme == SecurityScheme.OPEN_PGP) R.string.openpgp_no_key else R.string.smime_no_certificate)
            is ProtectionProblem.NotForAddress -> Words.Resource(R.string.protection_not_for_address, listOf(problem.address))
            is ProtectionProblem.Expired ->
                Words.Resource(if (problem.scheme == SecurityScheme.OPEN_PGP) R.string.key_unusable else R.string.certificate_expired)
        }

        /** Why a key or certificate file was not taken, as the Mac says it. */
        fun keyImportMessage(problem: KeyImportProblem, scheme: SecurityScheme): Words = Words.Resource(
            when (scheme) {
                SecurityScheme.OPEN_PGP -> when (problem) {
                    KeyImportProblem.NEEDS_PASSPHRASE -> R.string.passphrase_footnote
                    KeyImportProblem.WRONG_PASSPHRASE -> R.string.key_wrong_passphrase
                    KeyImportProblem.UNREADABLE -> R.string.key_unreadable
                    KeyImportProblem.NO_SECRET_KEY -> R.string.key_no_secret
                    KeyImportProblem.NOT_FOR_ADDRESS -> R.string.key_not_for_address
                    KeyImportProblem.UNUSABLE, KeyImportProblem.NOT_FOR_MAIL, KeyImportProblem.EXPIRED -> R.string.key_unusable
                }
                SecurityScheme.SMIME -> when (problem) {
                    KeyImportProblem.NEEDS_PASSPHRASE, KeyImportProblem.WRONG_PASSPHRASE -> R.string.certificate_wrong_password
                    KeyImportProblem.UNREADABLE -> R.string.certificate_unreadable
                    KeyImportProblem.NO_SECRET_KEY -> R.string.certificate_no_key
                    KeyImportProblem.NOT_FOR_ADDRESS -> R.string.certificate_not_for_address
                    KeyImportProblem.UNUSABLE, KeyImportProblem.NOT_FOR_MAIL -> R.string.certificate_not_for_mail
                    KeyImportProblem.EXPIRED -> R.string.certificate_expired
                }
            },
        )

        /**
         * A certificate for other names, as the Mac says it: with a name to use, the offer
         * ([suggested] is the name its button puts in); else the names it is for.
         */
        fun certificateMessage(incoming: Boolean, host: String, names: List<String>, suggested: String?): Words = when {
            suggested != null && incoming -> Words.Resource(R.string.certificate_offer_incoming, listOf(suggested))
            suggested != null -> Words.Resource(R.string.certificate_offer_outgoing, listOf(suggested))
            else -> certificateNames(host, names)
        }

        /** Which names a server's certificate is for, with no name to offer. */
        fun certificateNames(host: String, names: List<String>): Words =
            Words.Listing(R.string.certificate_names, listOf(host), names)
    }
}
