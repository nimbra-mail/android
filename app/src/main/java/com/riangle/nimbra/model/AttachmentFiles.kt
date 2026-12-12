package com.riangle.nimbra.model

import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Attachments written for opening and sharing (iOS: AttachmentFiles.swift): one folder per
 * thread under [root] (the app's cache, `attachments/`, which no backup takes and which is
 * encrypted with the device's credentials), readable by this app only, and removed when the
 * thread is left. Other apps reach a file only through the FileProvider's grant for that one
 * file (`res/xml/attachment_paths.xml`). [fallbackName] names a file that came with none.
 */
class AttachmentFiles(val root: File, private val fallbackName: String) {
    /** What an earlier launch left (it quit before the thread was left) goes before the first file of this one. */
    private var cleared = false

    /**
     * Writes [data] as [name] in the thread's folder, in a folder of its own (two files with
     * the same name never meet), and returns the file. Disk.
     */
    @Synchronized
    fun write(data: ByteArray, name: String, thread: ThreadKey): File {
        if (!cleared) {
            removeAll()
            cleared = true
        }
        val folder = File(folder(thread), UUID.randomUUID().toString())
        if (!folder.mkdirs()) throw IOException("No folder for the attachment.")
        ownerOnly(folder, directory = true)
        val file = File(folder, safeName(name, fallbackName))
        if (!file.createNewFile()) throw IOException("The attachment is there already.")
        ownerOnly(file, directory = false)
        file.writeBytes(data)
        return file
    }

    /** Removes the files written for a thread. */
    fun remove(thread: ThreadKey) {
        folder(thread).deleteRecursively()
    }

    /** Removes every file written. */
    fun removeAll() {
        root.deleteRecursively()
    }

    /**
     * A thread's folder: named by a digest of its ids, never by them (they are the provider's,
     * and may hold anything).
     */
    fun folder(thread: ThreadKey): File {
        var hash = 0xcbf29ce484222325uL
        for (byte in "${thread.accountId}\u0000${thread.threadId}".toByteArray()) {
            hash = (hash xor byte.toUByte().toULong()) * 0x100000001b3uL
        }
        return File(root, hash.toString(16))
    }

    private fun ownerOnly(file: File, directory: Boolean) {
        file.setReadable(false, false)
        file.setWritable(false, false)
        file.setExecutable(false, false)
        file.setReadable(true, true)
        file.setWritable(true, true)
        if (directory) file.setExecutable(true, true)
    }

    companion object {
        /**
         * The engine already makes names safe; this keeps a file in its folder whatever it is
         * given: the last path component, no leading dots, never empty.
         */
        fun safeName(name: String, fallback: String): String {
            val last = name.split('/', '\\', ':').lastOrNull().orEmpty()
            val trimmed = last.dropWhile { it == '.' || it.isWhitespace() }.filter { it != '\n' && it != '\r' && it != '\u0000' }
            return if (trimmed.isEmpty()) fallback else trimmed.take(200)
        }
    }
}
