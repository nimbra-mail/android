package com.riangle.nimbra.model

import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.MessageBin
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.ThreadRow

/**
 * A thread open in 03 · Thread (iOS: the opened `MailThread`): its row as it was listed, kept
 * up to date by the actions, and its messages once read, oldest first. [aside] holds the
 * messages it sets aside where it is open: in Trash or Spam when it is open elsewhere, the
 * others when it is open in Trash or Spam ("1 deleted message", shown on asking).
 */
data class OpenedThread(
    val row: ThreadRow,
    val messages: List<MailMessage> = emptyList(),
    val aside: List<MailMessage> = emptyList(),
) {
    val latest: MailMessage? get() = messages.lastOrNull()

    /** The thread with the messages it sets aside shown among the others. */
    val withAside: OpenedThread
        get() = copy(messages = (messages + aside).sortedBy { it.timestampMs }, aside = emptyList())

    /**
     * Lays out [all] (oldest first) for where the thread is open: Trash or Spam ([bin]) shows
     * only its messages there, anywhere else (null) sets those aside. When none would show
     * (messages kept before they said where they are), all do.
     */
    fun arranged(all: List<MailMessage>, bin: MessageBin?): OpenedThread {
        val shown = all.filter { it.bin == bin }
        return copy(
            messages = shown.ifEmpty { all },
            aside = if (shown.isEmpty()) emptyList() else all.filter { it.bin != bin },
        )
    }

    /**
     * Whether [person]'s latest message here was vouched for: what their picture may be.
     * Someone it was only sent to is `UNKNOWN`.
     */
    fun senderAuthenticity(person: Person): Authenticity {
        if (messages.isEmpty()) return if (person.address == row.senderAddress) row.authenticity else Authenticity.UNKNOWN
        val address = person.address.lowercase()
        return messages.lastOrNull { it.from.address.lowercase() == address }?.authenticity ?: Authenticity.UNKNOWN
    }

    /** Whether [person] wrote one of the account's own copies here (the user's replies). */
    fun wroteOwnCopy(person: Person): Boolean {
        val address = person.address.lowercase()
        return messages.any { it.ownCopy && it.from.address.lowercase() == address }
    }

    /** Everyone on the thread, senders first, once each; the sender alone until it is read. */
    val participants: List<Person>
        get() {
            if (messages.isEmpty()) return listOf(Person(row.sender, row.senderAddress.orEmpty()))
            val seen = mutableSetOf<String>()
            return (messages.map { it.from } + messages.flatMap { it.recipients }).filter { seen.add(it.address) }
        }
}

/** A message's id in the app: the engine's, else its key, else its time and sender. */
val MailMessage.id: String
    get() = messageId.ifEmpty { key.ifEmpty { "$timestampMs:${from.address}" } }

/** Everyone it went to that the others could see: To, then Cc. */
val MailMessage.recipients: List<Person> get() = to + cc

/** The first line with words in it, for a folded message. */
val MailMessage.preview: String get() = lines.firstOrNull().orEmpty()

private val MailMessage.lines: List<String>
    get() = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.endsWith(",") }

/** Nothing in it to show (an empty draft): the reader says so rather than a blank. */
val MailMessage.hasNoContent: Boolean
    get() {
        if (text.isNotBlank() || blocks.isNotEmpty()) return false
        val html = html ?: return true
        if (html.contains("<img", ignoreCase = true)) return false
        val words = html
            .replace(Regex("<(?:style|script|head)\\b[^>]*>[\\s\\S]*?</(?:style|script|head)\\s*>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<[^>]*>"), "")
            .replace(Regex("&nbsp;|&#160;|&zwnj;|&#8204;", RegexOption.IGNORE_CASE), "")
        return words.isBlank()
    }

/** A person's first name, for "to Mira, Jonah and 1 more": the name's first word, else the address. */
val Person.firstName: String
    get() = name.split(Regex("\\s+")).firstOrNull { it.isNotEmpty() } ?: address
