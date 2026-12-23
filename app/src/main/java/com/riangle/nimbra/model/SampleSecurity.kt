package com.riangle.nimbra.model

import androidx.compose.runtime.key
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountSecurity
import com.riangle.nimbra.core.EncryptionState
import com.riangle.nimbra.core.KnownOpenPgpKey
import com.riangle.nimbra.core.MessageProtection
import com.riangle.nimbra.core.MessageSecurity
import com.riangle.nimbra.core.MessageSignature
import com.riangle.nimbra.core.OpenPgpKey
import com.riangle.nimbra.core.OpenPgpKeyOrigin
import com.riangle.nimbra.core.OpenPgpKeyTrust
import com.riangle.nimbra.core.OutgoingMessage
import com.riangle.nimbra.core.ProtectionProblem
import com.riangle.nimbra.core.SecurityCertificate
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.core.SignatureVerdict
import kotlin.math.sign

/**
 * The sample mail's keys (previews and the demo launch), as the Mac's sample data has them: the
 * work account's OpenPGP key and S/MIME certificate, the personal account without either, and
 * people's keys, one verified, one from their mail, and one that changed. No key is real, and
 * nothing is looked up anywhere: Find key finds nothing.
 */
class SampleSecurity(accounts: List<Account>) {
    private val own = mutableMapOf<String, OpenPgpKey>()
    private val certificates = mutableMapOf<String, SecurityCertificate>()
    private val asked = mutableMapOf<String, MessageProtection>()
    private var book = listOf(
        known("Daniel Osei", "daniel@example.com", DANIEL_KEY, OpenPgpKeyOrigin.IMPORTED, OpenPgpKeyTrust.VERIFIED),
        known("Jonah Reyes", "jonah@northwind.studio", JONAH_KEY, OpenPgpKeyOrigin.AUTOCRYPT, OpenPgpKeyTrust.UNVERIFIED),
        known("Ana Petrović", "ana@northwind.studio", ANA_KEY, OpenPgpKeyOrigin.WKD, OpenPgpKeyTrust.VERIFIED),
        known("Ana Petrović", "ana@northwind.studio", ANA_NEW_KEY, OpenPgpKeyOrigin.AUTOCRYPT, OpenPgpKeyTrust.CHANGED),
    )

    init {
        accounts.firstOrNull { it.id == SampleData.work.id }?.let {
            own[it.id] = key("Luan Gjokaj", it.email, OWN_KEY, secret = true)
            certificates[it.id] = SecurityCertificate("Luan Gjokaj", listOf(it.email), "Northwind Certificate Authority", 1_830_297_600_000, "9C:21:E4:07:B3:5A:18:6F")
        }
    }

    fun of(accountId: String): AccountSecurity {
        val key = accountId in own
        val certificate = accountId in certificates
        val scheme = when {
            key && certificate -> asked[accountId]?.scheme ?: SecurityScheme.OPEN_PGP
            key -> SecurityScheme.OPEN_PGP
            certificate -> SecurityScheme.SMIME
            else -> null
        }
        val protection = asked[accountId]?.takeIf { scheme != null }
        return AccountSecurity(key, certificate, scheme, MessageProtection(protection?.sign == true, protection?.encrypt == true, scheme ?: SecurityScheme.SMIME))
    }

    fun key(accountId: String): OpenPgpKey? = own[accountId]

    fun certificate(accountId: String): SecurityCertificate? = certificates[accountId]

    fun make(account: Account): OpenPgpKey = key("Luan Gjokaj", account.email, OWN_KEY, secret = true).also { own[account.id] = it }

    fun removeKey(accountId: String) {
        own -= accountId
    }

    fun removeCertificate(accountId: String) {
        certificates -= accountId
    }

    fun ask(accountId: String, sign: Boolean, encrypt: Boolean) {
        asked[accountId] = MessageProtection(sign, encrypt, of(accountId).scheme ?: return)
    }

    fun choose(accountId: String, scheme: SecurityScheme) {
        val before = of(accountId).protection
        asked[accountId] = before.copy(scheme = scheme)
    }

    fun book(): List<KnownOpenPgpKey> = book

    fun known(fingerprint: String): KnownOpenPgpKey? = book.firstOrNull { it.key.fingerprint == fingerprint }

    fun before(fingerprint: String): KnownOpenPgpKey? = known(fingerprint)?.let { changed ->
        book.firstOrNull { it.key.fingerprint != fingerprint && it.trust != OpenPgpKeyTrust.CHANGED && it.key.addresses.any(changed.key.addresses::contains) }
    }

    fun verify(fingerprint: String) {
        val replaced = before(fingerprint)?.key?.fingerprint
        book = book.filter { it.key.fingerprint != replaced }.map { if (it.key.fingerprint == fingerprint) it.copy(trust = OpenPgpKeyTrust.VERIFIED) else it }
    }

    fun remove(fingerprint: String) {
        book = book.filter { it.key.fingerprint != fingerprint }
    }

    fun attached(): List<OpenPgpKey> {
        val added = known("Elena Brooks", "elena@northwind.studio", ELENA_KEY, OpenPgpKeyOrigin.ATTACHED, OpenPgpKeyTrust.UNVERIFIED)
        if (known(ELENA_KEY) == null) book = book + added
        return listOf(added.key)
    }

    fun missing(addresses: List<String>): List<String> = addresses.filter { address -> book.none { known -> known.key.addresses.any { it.equals(address, ignoreCase = true) } } }

    /** Why [message] cannot be protected as it asks. */
    fun problem(accountId: String, message: OutgoingMessage): ProtectionProblem? {
        val protection = message.protection ?: return null
        val scheme = protection.scheme
        if (!of(accountId).holds(scheme)) return ProtectionProblem.NoKey(scheme)
        if (!protection.encrypt) return null
        val missing = missing(listOf(message.to, message.cc, message.bcc).flatMap { it.split(',') }.map { it.substringAfter('<').substringBefore('>').trim() }.filter(String::isNotEmpty))
        return if (missing.isEmpty()) null else ProtectionProblem.MissingKeys(scheme, missing)
    }

    companion object {
        const val JONAH_KEY = "4E92 C7B1 06AD 3F58 E2C1 94B7 0D6F A835 1C2E 7B94"
        const val ANA_NEW_KEY = "91D4 5A0C E73B 28F6 0B9E 6C17 A25F D380 47E1 9B2C"
        private const val OWN_KEY = "7B1E 94C2 0D5A 3F86 E417 2C9B 51A0 D8E3 6F42 9C1D"
        private const val DANIEL_KEY = "A3F0 2E71 9BC4 58D6 1E0F 7A2C 4D93 B6E1 08C5 F27A"
        private const val ANA_KEY = "D17C 0B4E 92F3 6A85 C1D2 E038 5C8E 1F27 A94D 03B6"
        private const val ELENA_KEY = "2F8B D640 73CE 915A E80D 3B72 C49F 06A1 5DE7 B813"

        /** What "Attach my public key" attaches and Export public key writes: not a real key. */
        const val PUBLIC_KEY = "-----BEGIN PGP PUBLIC KEY BLOCK-----\nComment: Nimbra sample mail, not a real key\n\n-----END PGP PUBLIC KEY BLOCK-----\n"

        private fun key(name: String, address: String, fingerprint: String, secret: Boolean = false) = OpenPgpKey(
            fingerprint = fingerprint, userIds = listOf("$name <$address>"), addresses = listOf(address),
            createdMs = 1_764_547_200_000, expiresMs = 1_859_241_600_000, algorithm = "Ed25519", canSign = true, canEncrypt = true, hasSecret = secret,
        )

        private fun known(name: String, address: String, fingerprint: String, origin: OpenPgpKeyOrigin, trust: OpenPgpKeyTrust) =
            KnownOpenPgpKey(key(name, address, fingerprint), origin, trust, firstSeenMs = 1_764_547_200_000, lastSeenMs = 1_766_361_600_000)

        /** Jonah's Component audit: signed by a key nobody compared, and encrypted. */
        val jonahs = MessageSecurity(
            SecurityScheme.OPEN_PGP,
            MessageSignature(SignatureVerdict.UNTRUSTED, SecurityCertificate("Jonah Reyes", listOf("jonah@northwind.studio"), "", 1_859_241_600_000, JONAH_KEY)),
            EncryptionState.DECRYPTED, signerKeyChanged = false,
        )

        /** Mira's: signed with a certificate the phone trusts. */
        val miras = MessageSecurity(
            SecurityScheme.SMIME,
            MessageSignature(
                SignatureVerdict.TRUSTED,
                SecurityCertificate("Mira Kovač", listOf("mira@northwind.studio"), "Northwind Certificate Authority", 1_830_297_600_000, "3A:7F:0C:91:5E:D2:44:B8"),
            ),
            EncryptionState.NONE, signerKeyChanged = false,
        )
    }
}
