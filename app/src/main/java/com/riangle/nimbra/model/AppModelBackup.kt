package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.BackupReview
import com.riangle.nimbra.engine.MailError
import java.io.InputStream
import kotlinx.coroutines.flow.update

// Settings › Backup, as the Mac's (iOS: AppModel+Backup.swift): Export writes the engine's
// backup file, Import reads one (this app's, an iPhone's or a Mac's), says what it would do,
// and does it once confirmed. The file is untrusted: it is read up to the engine's limit only,
// and the engine checks every value.

/** A settings backup made for the system's file picker: the engine's bytes (JSON, with no password, token or mail) and the name it is offered under. */
class SettingsBackup(val bytes: ByteArray, val name: String)

/** A backup file picked to import, read and reviewed: waiting for the person to confirm. */
class PendingBackupImport(
    /** The file's name, as the sentences say it ("Nimbra Settings.json"). */
    val name: String,
    val bytes: ByteArray,
    /** What importing it does: accounts here, added signed out, missing. */
    val review: BackupReview,
)

/** The largest file the engine reads as a backup (`backup::MAX_BYTES`). */
const val BACKUP_MAX_BYTES = 8 * 1024 * 1024

/** The name a backup is offered under ("Nimbra Settings.json"); empty until the engine is open. */
fun AppModel.settingsBackupFileName(): String = host?.functions?.settingsBackupFileName().orEmpty()

/** The backup's bytes and name, or null (the alert says why). Memory only. */
suspend fun AppModel.makeSettingsBackup(): SettingsBackup? = backingUp {
    val bytes = engine(null, report = true) { it.exportSettings() } ?: return@backingUp null
    SettingsBackup(bytes, settingsBackupFileName())
}

/**
 * Reads the picked file [name] from [open] (no more than the engine's limit) and has the
 * engine say what importing it would do, changing nothing. Null when it cannot be used: the
 * alert says why, in the engine's words for a file that is not a backup. Disk, on an engine thread.
 */
suspend fun AppModel.reviewSettingsBackup(name: String, open: () -> InputStream): PendingBackupImport? = backingUp {
    val read = engine(null, report = true) { engine ->
        val bytes = readBackupFile(open)
        bytes to engine.reviewSettingsBackup(bytes)
    } ?: return@backingUp null
    PendingBackupImport(name, read.first, read.second)
}

/**
 * Imports a reviewed backup, then reads the accounts, preferences and signatures again. An
 * account it added is signed out until it is signed in to, as any other signed-out account.
 * What it did ([importedSentence] says it), or null when it was refused (the alert says why).
 */
suspend fun AppModel.importSettingsBackup(pending: PendingBackupImport): BackupReview? = backingUp {
    val done = engine(null, report = true) { it.importSettingsBackup(pending.bytes) } ?: return@backingUp null
    reloadAccounts()
    loadPreferences()
    val added = done.added.map { it.lowercase() }.toSet()
    for (account in _state.value.accounts) {
        if (account.email.lowercase() in added) _state.update { it.copy(signedOut = it.signedOut + account.id) }
        loadSignatures(account.id)
    }
    if (_state.value.accountId != null) showInbox()
    done
}

/** Runs one backup step at a time (`isBackingUp`); null while another is under way. */
private suspend fun <T> AppModel.backingUp(work: suspend () -> T?): T? {
    if (_state.value.settings.isBackingUp) return null
    _state.update { it.copy(settings = it.settings.copy(isBackingUp = true)) }
    try {
        return work()
    } finally {
        _state.update { it.copy(settings = it.settings.copy(isBackingUp = false)) }
    }
}

/**
 * The file's bytes, no more than the engine takes. A larger file is refused before it is read
 * whole; one that cannot be read says why.
 */
internal fun readBackupFile(open: () -> InputStream): ByteArray {
    val bytes = try {
        open().use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (out.size() <= BACKUP_MAX_BYTES) {
                val read = input.read(buffer, 0, minOf(buffer.size, BACKUP_MAX_BYTES + 1 - out.size()))
                if (read < 0) break
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    } catch (error: Exception) {
        throw MailError.Worded(R.string.backup_could_not_open, listOf(error.localizedMessage ?: error.javaClass.simpleName))
    }
    if (bytes.size > BACKUP_MAX_BYTES) throw MailError.Worded(R.string.backup_too_large)
    return bytes
}

/**
 * What Settings › Backup says after importing, as on the Mac: one sentence or two, each words
 * to show, the addresses in them [listed] as a sentence lists them ("a, b and c").
 */
fun importedSentence(name: String, review: BackupReview, listed: (List<String>) -> String): List<Words> {
    val sentence = mutableListOf<Words>()
    sentence += when {
        review.missing.isEmpty() -> Words.Resource(R.string.backup_imported, listOf(name))
        review.missing.size == 1 -> Words.Resource(R.string.backup_imported_add_one, listOf(name, listed(review.missing)))
        else -> Words.Resource(R.string.backup_imported_add_many, listOf(name, listed(review.missing)))
    }
    if (review.added.isNotEmpty()) sentence += Words.Resource(R.string.backup_sign_in_to, listOf(listed(review.added)))
    return sentence
}
