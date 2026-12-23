package com.riangle.nimbra.model

import java.io.File
import java.util.UUID

/** An attachment ready to be opened in, or shared with, another app. */
sealed interface HandedFile {
    val name: String

    /** Written for it in the app's cache, until its thread is left ([AttachmentFiles]). */
    data class OnDisk(val file: File) : HandedFile {
        override val name: String get() = file.name
    }

    /** From an encrypted message: decrypted in memory only, and served from there ([SealedFiles]). */
    class InMemory(val id: String, override val name: String, val bytes: ByteArray) : HandedFile
}

/**
 * The attachments of encrypted messages handed to other apps: what was decrypted is never
 * written to a file outside the engine's encrypted store, so it is kept here, in memory, and
 * `SealedAttachments` serves the one file its address was granted for. Gone when its thread is
 * left, when newer ones take its place, or with the app.
 */
object SealedFiles {
    private class Entry(val file: HandedFile.InMemory, val thread: ThreadKey)

    private val kept = ArrayDeque<Entry>()

    @Synchronized
    fun keep(data: ByteArray, name: String, fallbackName: String, thread: ThreadKey): HandedFile.InMemory {
        val file = HandedFile.InMemory(UUID.randomUUID().toString(), AttachmentFiles.safeName(name, fallbackName), data)
        kept.addLast(Entry(file, thread))
        while (kept.size > MOST_KEPT) kept.removeFirst()
        return file
    }

    @Synchronized
    fun of(id: String): HandedFile.InMemory? = kept.firstOrNull { it.file.id == id }?.file

    @Synchronized
    fun remove(thread: ThreadKey) {
        kept.removeAll { it.thread == thread }
    }

    /** Each may be as large as mail carries: a few, not a session's worth. */
    private const val MOST_KEPT = 3
}
