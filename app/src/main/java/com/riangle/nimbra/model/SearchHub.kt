package com.riangle.nimbra.model

import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.EncryptionState
import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.EngineFunctions
import kotlinx.serialization.Serializable

/**
 * What Search has at hand before anything is typed: the people written to last, the files that
 * came last, the drafts to finish and the mail read last, all from what this phone keeps (iOS:
 * SearchHub.swift).
 */
data class SearchHub(
    /** Whose they are. */
    val accounts: List<String> = emptyList(),
    val people: List<FoundPerson> = emptyList(),
    val files: List<FoundFile> = emptyList(),
    /** Each row names its account. */
    val drafts: List<ThreadRow> = emptyList(),
    val read: List<ReadThread> = emptyList(),
) {
    val isEmpty: Boolean get() = people.isEmpty() && files.isEmpty() && drafts.isEmpty() && read.isEmpty()

    /** Without a thread that left the lists (Trash, Delete). */
    internal fun without(gone: Set<ThreadKey>): SearchHub = copy(
        files = files.filterNot { it.thread in gone },
        drafts = drafts.filterNot { it.key in gone },
        read = read.filterNot { it.key in gone },
    )
}

/** One of Search's shelves, opened in full: the field then looks in it alone. */
enum class SearchShelf {
    People, Files, Drafts, Read,

    /** The people again, to choose who the mail is from (the From filter). */
    Senders,
}

/** A file in mail kept on the phone, and the mail it came in. */
data class FoundFile(
    val attachment: AttachmentInfo,
    val thread: ThreadKey,
    val subject: String,
    val from: Person,
    val timestampMs: Long,
) {
    /** With its thread: a copy of one message can be in two. */
    val id: String get() = listOf(thread.accountId, thread.threadId, attachment.messageId, attachment.attachmentId, attachment.name).joinToString("\u001F")

    /**
     * Its name without the extension, which its badge says; its mail's subject for one named
     * by a machine ("image001").
     */
    val title: String
        get() {
            val name = attachment.name.substringBeforeLast('.')
            if (name.isEmpty()) return attachment.name
            val bare = name.lowercase().filter { !it.isDigit() && it !in " -_()" }
            return if (bare in machineNames && subject.isNotEmpty()) subject else name
        }

    val isImage: Boolean get() = attachment.mime.startsWith("image/", ignoreCase = true)

    /** Whether its name, its sender or its mail's subject has every word. */
    fun matches(words: String): Boolean = hasWords(words, listOf(attachment.name, from.name, from.address, subject))

    companion object {
        private val machineNames = setOf("image", "img", "unnamed", "noname", "attachment")

        /** A picture smaller than this is a signature's logo. */
        private const val LOGO_BYTES = 15_000uL

        /**
         * The files of a thread's messages. Not those of an encrypted message, whose names the
         * phone shows only where it is open, nor keys, signatures, invitations (a file in every
         * meeting's mail) and a signature's logo.
         */
        internal fun of(messages: List<MailMessage>, thread: ThreadKey, subject: String, functions: EngineFunctions): List<FoundFile> =
            messages.filter { it.bin == null && (it.security?.encryption ?: EncryptionState.NONE) == EncryptionState.NONE }.flatMap { message ->
                message.attachments
                    .filterNot { functions.isOpenpgpKeyFile(it.mime) || isKeptOut(it) }
                    .map { FoundFile(it, thread, subject, message.from, message.timestampMs) }
            }

        private fun isKeptOut(file: AttachmentInfo): Boolean {
            val mime = file.mime.lowercase()
            return (mime.startsWith("image/") && file.size < LOGO_BYTES) || mime.endsWith("-signature") ||
                mime == "text/calendar" || mime == "application/ics"
        }
    }
}

/** A thread opened on this phone: which, and when. Never its words, which stay in the mail. */
@Serializable
data class ReadMail(val account: String, val thread: String, val at: Long) {
    val key: ThreadKey get() = ThreadKey(account, thread)
}

/** The same with its row, which names its account, to show. */
data class ReadThread(val row: ThreadRow, val at: Long) {
    val key: ThreadKey get() = row.key
}

/** The thread of a row that names its account. */
internal val ThreadRow.key: ThreadKey get() = ThreadKey(accountId.orEmpty(), id)

/** Whether the texts have every word typed. */
internal fun hasWords(words: String, texts: List<String>): Boolean {
    val text = folded(texts.joinToString(" "))
    return words.split(Regex("\\s+")).filter { it.isNotEmpty() }.all { folded(it) in text }
}

/** Whether a row (who, subject, start of the message) has every word typed. */
fun ThreadRow.matches(words: String): Boolean = hasWords(words, texts)

/** What a row says of its thread: its people, its subject, how it starts. */
internal val ThreadRow.texts: List<String>
    get() = listOf(sender, senderAddress.orEmpty()) + (senders + recipients).flatMap { listOf(it.name, it.address) } + listOf(subject, snippet)
