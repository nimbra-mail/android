package com.riangle.nimbra.model

import android.content.Context
import com.riangle.nimbra.core.Alias
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.MessageProtection
import com.riangle.nimbra.core.ReplyRef
import com.riangle.nimbra.core.SecretException
import com.riangle.nimbra.core.SecretStore
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.engine.AppSecrets
import com.riangle.nimbra.engine.EngineFunctions
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A message not saved to Drafts yet, open or closed, as it is kept on this phone until it is:
 * everything needed to go on writing it, or to save it as it asks. (iOS: HeldDraftStore.swift.)
 */
@Serializable
class HeldDraft(
    /** Names its file. Kept while it is held, however often it is written again. */
    val id: String,
    val kind: Composer.Kind,
    val account: String,
    val alias: String?,
    val to: List<String>,
    val cc: List<String>,
    val bcc: List<String>,
    val alwaysBcc: List<String>,
    val typingTo: String,
    val typingCc: String,
    val typingBcc: String,
    val subject: String,
    val written: String,
    val text: String,
    val signature: Signature?,
    val signatureText: String,
    val quoted: String?,
    val quoteHtml: String?,
    val files: List<Attached>,
    val kept: List<Kept>,
    val reply: Reply?,
    val draftId: String?,
    val protection: Protection?,
    /**
     * Its account's defaults were read, so [protection] is all it asks for. False: they are
     * still to be added before anything is saved ([ensureProtection]).
     */
    val hasDefaults: Boolean,
    val wantsKey: Boolean?,
    /** When it is to go by itself, and whether it was taken off the schedule until it can. */
    val scheduledAt: Long? = null,
    val isOffSchedule: Boolean = false,
    val listedRecipients: Set<String> = emptySet(),
    /** It was still being written: the next launch offers to open it. */
    val wasOpen: Boolean = false,
) {
    @Serializable
    class Signature(val id: String?, val html: String, val saved: String?)

    /** A file attached here; its bytes ([bytes]) follow the rest in the file it is kept in. */
    @Serializable
    class Attached(val name: String, val mime: String, val size: Int, val isOwnKey: Boolean)

    @Serializable
    class Kept(val messageId: String, val attachmentId: String, val name: String, val mime: String, val size: Long)

    @Serializable
    class Reply(val threadId: String, val messageId: String, val references: List<String>, val homeAccount: String?, val homeThread: String?)

    @Serializable
    class Protection(val sign: Boolean, val encrypt: Boolean, val isSmime: Boolean)

    /** What is in [files], in their order. */
    @kotlinx.serialization.Transient
    var bytes: List<ByteArray> = emptyList()

    /** The message again, still to be saved. [known]: the account's own alias of the address it was from. */
    internal fun composer(known: Alias?, functions: EngineFunctions): Composer {
        val composer = Composer(kind, account, functions)
        composer.alias = known
        composer.to = to
        composer.cc = cc
        composer.bcc = bcc
        composer.recognizeAlwaysBcc(alwaysBcc)
        composer.typingTo = typingTo
        composer.typingCc = typingCc
        composer.typingBcc = typingBcc
        composer.showsCcBcc = !composer.ccAndBccAreEmpty
        composer.subject = subject
        composer.written = written
        composer.text = text
        composer.signature = signature?.let { Composer.Signature(it.id, it.html, it.saved) }
        composer.signatureText = signatureText
        composer.quoted = quoted
        composer.quoteHtml = quoteHtml
        composer.files = files.zip(bytes) { file, bytes -> Composer.File(file.name, file.mime, bytes, file.isOwnKey) }
        composer.kept = kept.map { AttachmentInfo(it.messageId, it.attachmentId, it.name, it.mime, it.size.toULong()) }
        composer.reply = reply?.let { ReplyRef(it.threadId, it.messageId, it.references) }
        if (reply?.homeAccount != null && reply.homeThread != null) composer.replyHome = reply.homeAccount to reply.homeThread
        composer.draftId = draftId
        composer.isKeptDraft = draftId != null
        composer.scheduledAt = scheduledAt
        composer.isOffSchedule = isOffSchedule
        composer.listedRecipients = listedRecipients
        composer.protection = protection?.let {
            MessageProtection(it.sign, it.encrypt, if (it.isSmime) SecurityScheme.SMIME else SecurityScheme.OPEN_PGP)
        }
        composer.defaultsOf = account.takeIf { hasDefaults }
        composer.wantsKey = wantsKey
        composer.heldAs = id
        composer.isClosed = true
        composer.changed()
        return composer
    }

    companion object {
        internal fun of(composer: Composer, id: String): HeldDraft {
            val home = composer.replyHome
            val files = composer.files
            return HeldDraft(
                id = id,
                kind = composer.kind,
                account = composer.from,
                alias = composer.alias?.address,
                to = composer.to,
                cc = composer.cc,
                bcc = composer.bcc,
                alwaysBcc = composer.alwaysBcc,
                typingTo = composer.typingTo,
                typingCc = composer.typingCc,
                typingBcc = composer.typingBcc,
                subject = composer.subject,
                written = composer.written,
                text = composer.text,
                signature = composer.signature?.let { Signature(it.id, it.html, it.saved) },
                signatureText = composer.signatureText,
                quoted = composer.quoted,
                quoteHtml = composer.quoteHtml,
                files = files.map { Attached(it.name, it.mime, it.bytes.size, it.isOwnKey) },
                kept = composer.kept.map { Kept(it.messageId, it.attachmentId, it.name, it.mime, it.size.toLong()) },
                reply = composer.reply?.let { Reply(it.threadId, it.messageId, it.references, home?.first, home?.second) },
                draftId = composer.draftId,
                scheduledAt = composer.scheduledAt,
                isOffSchedule = composer.isOffSchedule,
                listedRecipients = composer.listedRecipients,
                protection = composer.protection?.let { Protection(it.sign, it.encrypt, it.scheme == SecurityScheme.SMIME) },
                hasDefaults = composer.defaultsOf == composer.from,
                wantsKey = composer.wantsKey,
                wasOpen = !composer.isClosed,
            ).also { draft -> draft.bytes = files.map { it.bytes } }
        }
    }
}

/**
 * Where they are kept: a file each in [folder], in the app's no-backup storage, sealed with
 * AES-256-GCM under a key kept among the app's [secrets] (itself sealed by the Android Keystore),
 * and removed as soon as the message is saved, sent or discarded, or its account is removed.
 * Nothing here logs, and a file's name says nothing of the message.
 */
class HeldDraftStore(
    private val folder: () -> File,
    private val secrets: () -> SecretStore,
    internal val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** Names their key among the secrets. */
    private val service: String = "nimbra-$FOLDER",
) {
    /** What was read, and whether every one could be. */
    class Read(val drafts: List<HeldDraft>, val isWhole: Boolean)

    /** Writes one, over what was kept of it. Whether it is kept. Disk, Keystore. */
    fun keep(draft: HeldDraft): Boolean = synchronized(lock) {
        try {
            val header = json.encodeToString(HeldDraft.serializer(), draft).toByteArray()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val iv = ByteArray(IV_BYTES).also(SecureRandom()::nextBytes)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key(), "AES"), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(draft.id.toByteArray())
            val plain = ByteBuffer.allocate(Int.SIZE_BYTES + header.size + draft.bytes.sumOf { it.size })
            plain.putInt(header.size).put(header)
            draft.bytes.forEach(plain::put)
            val sealed = cipher.doFinal(plain.array())
            val file = file(draft.id)
            file.parentFile?.mkdirs()
            val part = File(file.path + PART)
            FileOutputStream(part).use {
                it.write(iv)
                it.write(sealed)
                it.fd.sync()
            }
            part.renameTo(file).also { moved -> if (!moved) part.delete() }
        } catch (_: Exception) {
            false
        } catch (_: OutOfMemoryError) {
            // Too much is attached for what the phone has left: it stays open instead.
            false
        }
    }

    /**
     * All of them. One that cannot be read now (the Keystore does not answer) stays where it is;
     * one that never can be (its key is gone, or it is damaged) goes. Disk, Keystore.
     */
    fun load(): Read = synchronized(lock) {
        val files = files()
        files.filter { it.name.endsWith(PART) }.forEach { it.delete() }
        val named = files.filter { it.name.endsWith(KIND) }.sortedBy { it.name }
        if (named.isEmpty()) return Read(emptyList(), true)
        val key = try {
            secrets().get(service, KEY)
        } catch (_: SecretException.NotFound) {
            named.forEach { it.delete() }
            return Read(emptyList(), true)
        } catch (_: Exception) {
            return Read(emptyList(), false)
        }
        var isWhole = true
        val drafts = named.mapNotNull { file ->
            try {
                open(file, key)
            } catch (_: AEADBadTagException) {
                file.delete()
                null
            } catch (_: Exception) {
                isWhole = false
                null
            } catch (_: OutOfMemoryError) {
                isWhole = false
                null
            }
        }
        Read(drafts, isWhole)
    }

    private fun open(file: File, key: ByteArray): HeldDraft {
        val sealed = file.readBytes()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
        cipher.updateAAD(file.name.removeSuffix(KIND).toByteArray())
        val plain = ByteBuffer.wrap(cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES))
        val header = ByteArray(plain.getInt()).also { plain.get(it) }
        val draft = json.decodeFromString(HeldDraft.serializer(), String(header))
        draft.bytes = draft.files.map { file -> ByteArray(file.size).also { plain.get(it) } }
        return draft
    }

    /** Whether one is still there, readable now or not. Disk. */
    fun isKept(id: String): Boolean = file(id).exists()

    /** Never waits for a write that is out. Disk. */
    fun remove(id: String) {
        file(id).delete()
    }

    /** No account is left: nothing of any of them stays, nor the key. Disk. */
    fun clear() = synchronized(lock) {
        files().forEach { it.delete() }
        try {
            secrets().delete(service, KEY)
        } catch (_: SecretException) {
            // There was none, or it opens nothing any more.
        }
    }

    private fun key(): ByteArray = try {
        secrets().get(service, KEY)
    } catch (_: SecretException.NotFound) {
        ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes).also { secrets().set(service, KEY, it) }
    }

    private fun file(id: String) = File(folder(), id + KIND)

    private fun files(): List<File> = folder().listFiles().orEmpty().toList()

    companion object {
        /** The app's, or the sample mail's own ([demo]). Disk only once it is used. */
        fun live(context: Context, demo: Boolean = false): HeldDraftStore {
            val app = context.applicationContext
            val name = if (demo) "$FOLDER-demo" else FOLDER
            return HeldDraftStore({ File(app.noBackupFilesDir, name) }, { AppSecrets.of(app) }, service = "nimbra-$name")
        }

        internal fun newId(): String = UUID.randomUUID().toString()

        /** One for the process, as the files are: a screen made again has a store of its own. */
        private val lock = Any()
        private val json = Json { ignoreUnknownKeys = true }
        private const val FOLDER = "held-drafts"
        private const val KEY = "key"
        private const val KIND = ".draft"
        private const val PART = ".part"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_BYTES = 32
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
    }
}
