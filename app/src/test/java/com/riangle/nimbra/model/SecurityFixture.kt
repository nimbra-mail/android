package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountSecurity
import com.riangle.nimbra.core.KnownOpenPgpKey
import com.riangle.nimbra.core.MessageProtection
import com.riangle.nimbra.core.OpenPgpKey
import com.riangle.nimbra.core.OpenPgpKeyOrigin
import com.riangle.nimbra.core.OpenPgpKeyTrust
import com.riangle.nimbra.core.SecurityCertificate
import com.riangle.nimbra.core.SecurityScheme

/** Keys, certificates and accounts with them, for the tests. */
object SecurityFixture {
    fun key(fingerprint: String, address: String = "ben@example.com") =
        OpenPgpKey(fingerprint, listOf("Ben <$address>"), listOf(address), 0, null, "Ed25519", true, true, false)

    fun known(fingerprint: String, trust: OpenPgpKeyTrust) = KnownOpenPgpKey(key(fingerprint), OpenPgpKeyOrigin.AUTOCRYPT, trust, 0, 0)

    val certificate = SecurityCertificate("Ben", listOf("ben@example.com"), "Authority", 0, "AA:BB")

    fun openpgp(sign: Boolean = false, encrypt: Boolean = false) =
        AccountSecurity(true, false, SecurityScheme.OPEN_PGP, MessageProtection(sign, encrypt, SecurityScheme.OPEN_PGP))

    fun smime(sign: Boolean = false, encrypt: Boolean = false) =
        AccountSecurity(false, true, SecurityScheme.SMIME, MessageProtection(sign, encrypt, SecurityScheme.SMIME))
}
