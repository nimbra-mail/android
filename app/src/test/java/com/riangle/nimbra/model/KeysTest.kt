package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.background.MailNotification
import com.riangle.nimbra.background.NoteText
import com.riangle.nimbra.core.AccountSecurity
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.EncryptionState
import com.riangle.nimbra.core.KeyImportProblem
import com.riangle.nimbra.core.MessageProtection
import com.riangle.nimbra.core.MessageSecurity
import com.riangle.nimbra.core.MessageSignature
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.OpenPgpKeyTrust
import com.riangle.nimbra.core.SecurityCertificate
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.core.SignatureVerdict
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.features.settings.isArmoredKey
import com.riangle.nimbra.features.settings.readKeyFile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Seals, the accounts' keys and certificates, people's keys, and what of encrypted mail leaves the engine. No network. */
@OptIn(ExperimentalCoroutinesApi::class)
class KeysTest {
    private val gmail = FakeEngine.gmail
    private val key = ThreadKey("g1", "t1")

    // Seals

    private fun security(
        verdict: SignatureVerdict?,
        encryption: EncryptionState = EncryptionState.NONE,
        scheme: SecurityScheme = SecurityScheme.OPEN_PGP,
        changed: Boolean = false,
        signer: SecurityCertificate? = SecurityFixture.certificate,
    ) = MessageSecurity(scheme, verdict?.let { MessageSignature(it, signer) }, encryption, changed)

    @Test fun eachVerdictHasItsSeal() {
        assertEquals(listOf(Seal.Signed), security(SignatureVerdict.TRUSTED).seals)
        assertEquals(listOf(Seal.SignedAndEncrypted), security(SignatureVerdict.TRUSTED, EncryptionState.DECRYPTED).seals)
        assertEquals(listOf(Seal.KeyNotVerified), security(SignatureVerdict.UNTRUSTED).seals)
        assertEquals(listOf(Seal.NotVerified), security(SignatureVerdict.UNTRUSTED, scheme = SecurityScheme.SMIME).seals)
        assertEquals(listOf(Seal.KeyNotVerified, Seal.Encrypted), security(SignatureVerdict.UNTRUSTED, EncryptionState.DECRYPTED).seals)
        assertEquals(listOf(Seal.SignerMismatch), security(SignatureVerdict.MISMATCH).seals)
        assertEquals(listOf(Seal.Invalid, Seal.Encrypted), security(SignatureVerdict.INVALID, EncryptionState.DECRYPTED).seals)
        assertEquals(listOf(Seal.Encrypted), security(null, EncryptionState.DECRYPTED).seals)
        assertEquals(listOf(Seal.Locked), security(null, EncryptionState.LOCKED).seals)
        assertTrue(security(null).seals.isEmpty())
    }

    @Test fun onlyATrustedSignatureLooksAndReadsLikeOne() {
        val trusted = setOf(Seal.Signed, Seal.SignedAndEncrypted)
        assertEquals(trusted, Seal.entries.filter { it.tone == SealTone.Verified }.toSet())
        for (verdict in SignatureVerdict.entries) for (encryption in EncryptionState.entries) for (scheme in SecurityScheme.entries) for (changed in listOf(false, true)) {
            val seals = security(verdict, encryption, scheme, changed).seals
            val reads = seals.any { it in trusted }
            assertEquals(verdict == SignatureVerdict.TRUSTED && !changed && encryption != EncryptionState.LOCKED, reads)
        }
        // Trusted by whom is not known: not trusted.
        assertEquals(listOf(Seal.KeyNotVerified), security(SignatureVerdict.TRUSTED, signer = null).seals)
        // TalkBack reads the words: no two seals share them.
        assertEquals(Seal.entries.size, Seal.entries.map { it.title }.toSet().size)
    }

    // Importing

    @Test fun importErrorsSayWhatToDo() = runTest {
        val (model, engine) = started()
        val openpgp = mapOf(
            KeyImportProblem.UNREADABLE to R.string.key_unreadable,
            KeyImportProblem.WRONG_PASSPHRASE to R.string.key_wrong_passphrase,
        )
        for ((problem, words) in openpgp) {
            engine.fail("importKey", NimbraException.KeyImport(problem))
            assertEquals(KeyImporting.Refused(Words.Resource(words)), model.importKey("g1", byteArrayOf(1), "secret"))
        }
        val smime = mapOf(
            KeyImportProblem.UNREADABLE to R.string.certificate_unreadable,
            KeyImportProblem.WRONG_PASSPHRASE to R.string.certificate_wrong_password,
        )
        for ((problem, words) in smime) {
            engine.fail("importCertificate", NimbraException.KeyImport(problem))
            assertEquals(KeyImporting.Refused(Words.Resource(words)), model.importCertificate("g1", byteArrayOf(1), "secret"))
        }
        // Every problem has words of its own for both, never the general error.
        for (problem in KeyImportProblem.entries) for (scheme in SecurityScheme.entries) {
            assertTrue(MailError.keyImportMessage(problem, scheme) is Words.Resource)
        }
    }

    @Test fun aLockedKeyAsksForItsPassphraseOnce() = runTest {
        val (model, engine) = started()
        engine.fail("importKey", NimbraException.KeyImport(KeyImportProblem.NEEDS_PASSPHRASE))
        assertEquals(KeyImporting.NeedsPassphrase, model.importKey("g1", byteArrayOf(1), ""))
        assertEquals(KeyImporting.Added, model.importKey("g1", byteArrayOf(1), "secret"))
        // None typed is none, not an empty one; and what was typed is nowhere in the state.
        assertEquals(listOf("importKey g1 locked", "importKey g1 unlocked"), engine.calls.filter { it.startsWith("importKey") })
        assertFalse("secret" in model.state.value.toString())
    }

    @Test fun aFileTooLargeIsNotReadToItsEnd() {
        var read = 0
        val endless = object : java.io.InputStream() {
            override fun read(): Int = 0.also { read++ }
            override fun read(b: ByteArray, off: Int, len: Int): Int = len.also { read += len }
        }
        assertNull(readKeyFile(endless, limit = 1_000))
        assertTrue(read <= 1_001)
        assertArrayEquals(ByteArray(1_000), readKeyFile(ByteArray(1_000).inputStream(), limit = 1_000))
        assertNull(readKeyFile(ByteArray(1_001).inputStream(), limit = 1_000))
        assertArrayEquals(ByteArray(0), readKeyFile(ByteArray(0).inputStream(), limit = 1_000))
    }

    @Test fun onlyAKeyIsTakenFromTheClipboard() {
        assertTrue(isArmoredKey("x\n-----BEGIN PGP PRIVATE KEY BLOCK-----\n…"))
        assertFalse(isArmoredKey("hunter2"))
        assertFalse(isArmoredKey("-----BEGIN PGP PUBLIC KEY BLOCK-----" + "x".repeat(KEY_FILE_LIMIT)))
    }

    // The account's

    @Test fun makingAKeyNeverReplacesOne() = runTest {
        val (model, engine) = started()
        assertTrue(model.makeKey("g1"))
        assertTrue(model.makeKey("g1"))
        assertEquals(1, engine.calls.count { it.startsWith("generateKey") })
    }

    @Test fun aRefusedKeystoreIsSaidNotShownAsNoKey() = runTest {
        val (model, engine) = started()
        engine.failing["accountSecurity"] = NimbraException.Keychain("locked")
        assertNull(model.loadKeys("g1"))
        assertNull(model.state.value.accountKeys["g1"])
        assertNotNull(model.state.value.keysRefused["g1"])
    }

    @Test fun theStandardIsPickedForNewMail() = runTest {
        val (model, engine) = started()
        engine.securities["g1"] = AccountSecurity(true, true, SecurityScheme.OPEN_PGP, MessageProtection(true, false, SecurityScheme.OPEN_PGP))
        model.chooseScheme("g1", SecurityScheme.SMIME)
        assertEquals(SecurityScheme.SMIME, model.state.value.accountKeys["g1"]?.security?.scheme)
        assertTrue(model.state.value.accountKeys["g1"]!!.security.protection.sign)
    }

    @Test fun aBackupIsLockedWithWhatWasTypedAndWipedAfter() = runTest {
        val (model, engine) = started()
        engine.ownKeys["g1"] = SecurityFixture.key("own")
        var handed: ByteArray? = null
        var written = ""
        assertTrue(model.exportKey("g1", backup = true, passphrase = "secret") { handed = it; written = String(it) })
        assertEquals("secret g1", written)
        assertTrue(handed!!.all { it == 0.toByte() })
        assertTrue("backup g1 locked" in engine.calls)
        // A file that cannot be written is said, and is not a success.
        assertFalse(model.exportKey("g1", backup = true, passphrase = "") { throw java.io.IOException("full") })
        assertTrue("backup g1 open" in engine.calls)
        assertEquals(MailError.Worded(R.string.key_file_not_saved), model.state.value.alert)
    }

    // People's

    @Test fun theKeyBookLeavesOutTheAccountsOwn() = runTest {
        val (model, engine) = started()
        engine.ownKeys["g1"] = SecurityFixture.key("own")
        engine.book += SecurityFixture.known("own", OpenPgpKeyTrust.VERIFIED)
        engine.book += SecurityFixture.known("ben", OpenPgpKeyTrust.UNVERIFIED)
        model.loadKeyBook()
        assertEquals(listOf("ben"), model.state.value.keyBook?.map { it.key.fingerprint })
        assertTrue(model.bookKey("own")!!.isOwn)
        assertFalse(model.bookKey("ben")!!.isOwn)
    }

    @Test fun aChangedKeyShowsTheOneBeforeAndIsAcceptedOrRemoved() = runTest {
        val (model, engine) = started()
        engine.book += SecurityFixture.known("old", OpenPgpKeyTrust.VERIFIED)
        engine.book += SecurityFixture.known("new", OpenPgpKeyTrust.CHANGED)
        assertEquals("old", model.bookKey("new")?.before?.key?.fingerprint)
        assertNull(model.bookKey("old")?.before)
        assertTrue(model.verifyKey("new"))
        assertEquals(OpenPgpKeyTrust.VERIFIED, model.bookKey("new")?.known?.trust)
        assertTrue(model.removeBookKey("new"))
        assertEquals(listOf("old"), model.state.value.keyBook?.map { it.key.fingerprint })
    }

    // What leaves the engine

    @Test fun anEncryptedMessagesFileStaysOffTheDisk() = runTest {
        val root = java.nio.file.Files.createTempDirectory("sealed").toFile()
        val files = AttachmentFiles(java.io.File(root, "attachments"), "Attachment")
        val engine = FakeEngine(listOf(gmail))
        val model = FakeEngine.model(engine, this, files = files)
        model.start()
        val attachment = AttachmentInfo("m1", "a1", "Plan.pdf", "application/pdf", 4u)
        engine.files["a1"] = "%PDF".toByteArray()
        val message = FakeEngine.message("m1", attachments = listOf(attachment)).copy(security = security(null, EncryptionState.DECRYPTED))
        model._state.update { it.copy(opened = mapOf(key to OpenedThread(FakeEngine.row("t1"), listOf(message)))) }
        val file = model.attachmentFile(attachment, key) as HandedFile.InMemory
        assertEquals("Plan.pdf", file.name)
        assertFalse(files.root.exists())
        assertNotNull(SealedFiles.of(file.id))
        model.removeAttachmentFiles(key)
        assertNull(SealedFiles.of(file.id))
        root.deleteRecursively()
    }

    @Test fun aNotificationKeepsBackWhatWasDecrypted() {
        val note = MailNotification.thread(FakeEngine.row("t1").copy(subject = "Offer", snippet = "The number is 9"), "g1", sound = true).withheld()
        assertEquals("", note.subtitle)
        assertEquals(NoteText.EncryptedMessage, note.body)
        assertFalse("Offer" in note.toString() || "number" in note.toString())
    }

    private fun TestScope.started(): Pair<AppModel, FakeEngine> {
        val engine = FakeEngine(listOf(gmail))
        val model = FakeEngine.model(engine, this)
        model.start()
        return model to engine
    }
}
