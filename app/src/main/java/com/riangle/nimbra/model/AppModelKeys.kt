package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.AccountSecurity
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.KeyImportProblem
import com.riangle.nimbra.core.KnownOpenPgpKey
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.OpenPgpKey
import com.riangle.nimbra.core.OpenPgpKeyTrust
import com.riangle.nimbra.core.SecurityCertificate
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import java.io.IOException
import kotlinx.coroutines.flow.update

// The keys and certificates themselves (Settings › an account › Security, Settings › Privacy & Security › Keys, and
// Add key under a message), as the Mac's settings_openpgp.rs, settings_smime.rs and
// openpgp_keys.rs do. Secret keys live in the Keystore through the engine. A passphrase, a
// password, a secret key and a backup are only ever passed on to the engine, or from it to the
// file the person picked: never kept in the state, logged, or put in an error.

/** What an account signs and encrypts with (Settings › an account › Security). */
data class AccountKeys(
    val security: AccountSecurity,
    val openpgp: OpenPgpKey?,
    val certificate: SecurityCertificate?,
)

/** The largest key or certificate file read: a key with every signature on it is far smaller. */
const val KEY_FILE_LIMIT = 1024 * 1024

/** What became of a key or certificate being imported. */
sealed interface KeyImporting {
    data object Added : KeyImporting

    /** It is protected with a passphrase: asked for once, with the same file. */
    data object NeedsPassphrase : KeyImporting

    /** Not taken: [why], shown where it was picked. */
    data class Refused(val why: Words) : KeyImporting
}

private fun MailEngine.keysOf(accountId: String) = AccountKeys(accountSecurity(accountId), openpgpKey(accountId), smimeCertificate(accountId))

/**
 * Reads what the account has; null when the Keystore refused, which the page says: an account
 * whose key cannot be read is never shown as one without a key. Keystore.
 */
suspend fun AppModel.loadKeys(accountId: String): AccountKeys? {
    val keys = try {
        (host ?: return null).call {
            // One that was refused before (the phone locked) is asked for again.
            it.refreshOpenpgpKey(accountId)
            it.keysOf(accountId)
        }
    } catch (error: MailError) {
        handle(error, accountId, report = false)
        _state.update { it.copy(accountKeys = it.accountKeys - accountId, keysRefused = it.keysRefused + (accountId to error.words)) }
        return null
    }
    _state.update { it.copy(accountKeys = it.accountKeys + (accountId to keys), keysRefused = it.keysRefused - accountId) }
    return keys
}

/** Runs [work] on the account's keys and reads them again; whether it worked (an alert says why not). */
private suspend fun AppModel.changeKeys(accountId: String, work: (MailEngine) -> Unit): Boolean {
    val done = engine(accountId, report = true, work) != null
    loadKeys(accountId)
    return done
}

/** Make a key: only for an account without one, never in place of one. Keystore. */
suspend fun AppModel.makeKey(accountId: String): Boolean = changeKeys(accountId) {
    if (it.openpgpKey(accountId) == null) it.generateOpenpgpKey(accountId)
}

/** Imports the account's own secret key; [passphrase] unlocks it once. Keystore. */
suspend fun AppModel.importKey(accountId: String, bytes: ByteArray, passphrase: String?): KeyImporting =
    importing(SecurityScheme.OPEN_PGP, accountId) { it.importOpenpgpKey(accountId, bytes, passphrase?.takeIf(String::isNotEmpty)) }
        .also { if (it == KeyImporting.Added) loadKeys(accountId) }

/** Imports the account's S/MIME certificate with its private key. Keystore. */
suspend fun AppModel.importCertificate(accountId: String, p12: ByteArray, password: String): KeyImporting =
    importing(SecurityScheme.SMIME, accountId) { it.importSmimeCertificate(accountId, p12, password) }
        .also { if (it == KeyImporting.Added) loadKeys(accountId) }

private suspend fun AppModel.importing(scheme: SecurityScheme, accountId: String?, work: (MailEngine) -> Unit): KeyImporting {
    val host = host ?: return KeyImporting.Refused(MailError.NotFound.words)
    return try {
        host.call(work)
        KeyImporting.Added
    } catch (error: MailError) {
        when {
            error is MailError.KeyImport && error.problem == KeyImportProblem.NEEDS_PASSPHRASE -> KeyImporting.NeedsPassphrase
            error is MailError.KeyImport -> KeyImporting.Refused(MailError.keyImportMessage(error.problem, scheme))
            else -> {
                handle(error, accountId, report = false)
                KeyImporting.Refused(error.words)
            }
        }
    }
}

suspend fun AppModel.removeKey(accountId: String): Boolean = changeKeys(accountId) { it.removeOpenpgpKey(accountId) }

suspend fun AppModel.removeCertificate(accountId: String): Boolean = changeKeys(accountId) { it.removeSmimeCertificate(accountId) }

/** What the account's new messages ask for. Those being written keep what they ask. Disk. */
suspend fun AppModel.setDefaultProtection(accountId: String, sign: Boolean, encrypt: Boolean): Boolean =
    changeKeys(accountId) { it.setDefaultProtection(accountId, sign, encrypt) }

/** New mail uses: OpenPGP or S/MIME, for an account with both. Disk. */
suspend fun AppModel.chooseScheme(accountId: String, scheme: SecurityScheme): Boolean =
    changeKeys(accountId) { it.chooseSecurityScheme(accountId, scheme) }

/**
 * Hands the account's public key, or with [backup] its secret key locked with [passphrase], to
 * [write], which puts it in the file the person picked. The file is made only once it was picked,
 * and what it is made of is wiped after. Whether it was written; why not is in the alert.
 */
suspend fun AppModel.exportKey(accountId: String, backup: Boolean, passphrase: String?, write: (ByteArray) -> Unit): Boolean {
    val done = engine(accountId, report = true) { engine ->
        val armored = (if (backup) engine.exportOpenpgpBackup(accountId, passphrase?.takeIf(String::isNotEmpty)) else engine.exportOpenpgpPublicKey(accountId))
            ?: throw MailError.Protection(com.riangle.nimbra.core.ProtectionProblem.NoKey(SecurityScheme.OPEN_PGP))
        val bytes = armored.toByteArray()
        try {
            write(bytes)
        } catch (_: IOException) {
            throw MailError.Worded(R.string.key_file_not_saved)
        } catch (_: SecurityException) {
            throw MailError.Worded(R.string.key_file_not_saved)
        } finally {
            bytes.fill(0)
        }
    }
    return done != null
}

/** The file picked for a backup came back after its passphrase was gone. */
fun AppModel.keyFileNotSaved() = _state.update { it.copy(alert = MailError.Worded(R.string.key_file_not_saved)) }

// People's keys (Settings › Privacy & Security › Keys)

private fun MailEngine.ownFingerprints(accounts: List<String>): Set<String> = accounts.mapNotNull { id ->
    try {
        openpgpKey(id)?.fingerprint
    } catch (_: NimbraException) {
        null
    }
}.toSet()

/** Reads the key book, the accounts' own keys aside. Disk. */
suspend fun AppModel.loadKeyBook() {
    val accounts = _state.value.allAccounts.map { it.id }
    val book = engine(null) { engine ->
        val own = engine.ownFingerprints(accounts)
        engine.openpgpBook().filter { it.key.fingerprint !in own }
    } ?: return
    _state.update { it.copy(keyBook = book) }
}

/** A key of the book and, when it took another's place, the one it had before. */
data class BookKey(val known: KnownOpenPgpKey, val before: KnownOpenPgpKey?, /** One of the accounts' own. */ val isOwn: Boolean = false)

/** The book's entry for a fingerprint; null when it has none. Disk. */
suspend fun AppModel.bookKey(fingerprint: String): BookKey? {
    val accounts = _state.value.allAccounts.map { it.id }
    return engine(null) { engine ->
        engine.openpgpKnownKey(fingerprint)?.let { known ->
            BookKey(
                known,
                before = if (known.trust == OpenPgpKeyTrust.CHANGED) engine.openpgpKeyBefore(fingerprint) else null,
                isOwn = known.key.fingerprint in engine.ownFingerprints(accounts),
            )
        }
    }
}

/** Import a public key: other people's, from a file or pasted. The keys added, or why not. Disk. */
suspend fun AppModel.importPublicKeys(bytes: ByteArray): Pair<KeyImporting, Int> {
    var count = 0
    val done = importing(SecurityScheme.OPEN_PGP, null) { count = it.importOpenpgpPublicKeys(bytes).size }
    if (done == KeyImporting.Added) {
        loadKeyBook()
        show(Toast(Toast.What.KeysAdded(count)))
    }
    return done to count
}

/** The person compared the fingerprint (or accepts a changed key): it is verified. Disk. */
suspend fun AppModel.verifyKey(fingerprint: String): Boolean = changeBook { it.verifyOpenpgpKey(fingerprint) }

/** Takes a key out of the book: Remove key, and Keep old key for one that changed. Disk. */
suspend fun AppModel.removeBookKey(fingerprint: String): Boolean = changeBook { it.removeOpenpgpBookKey(fingerprint) }

private suspend fun AppModel.changeBook(work: (MailEngine) -> Unit): Boolean {
    val done = engine(null, report = true, work) != null
    loadKeyBook()
    if (done) rereadSealed()
    return done
}

/** The open conversations with a signature are read again: what the book says of its key changed. */
private suspend fun AppModel.rereadSealed() {
    val sealed = _state.value.opened.filterValues { thread -> thread.withAside.messages.any { it.security?.signature != null } }.keys
    for (key in sealed) loadMessages(key)
}

/** Add key, under a message with one attached: into the book, not verified. Network. */
suspend fun AppModel.addAttachedKey(attachment: AttachmentInfo, accountId: String): Boolean {
    val host = host ?: return false
    val added = try {
        host.call { it.addAttachedOpenpgpKey(accountId, attachment.messageId, attachment.attachmentId) }
    } catch (error: MailError) {
        handle(error, accountId, report = false)
        val why = if (error is MailError.KeyImport) MailError.Worded(R.string.attached_key_not_added) else error
        _state.update { it.copy(alert = why) }
        return false
    }
    reached(accountId)
    loadKeyBook()
    show(Toast(Toast.What.KeyAdded(added.firstNotNullOfOrNull { it.addresses.firstOrNull() }.orEmpty())))
    return added.isNotEmpty()
}
