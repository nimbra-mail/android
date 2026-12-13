package com.riangle.nimbra.features.thread

import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.model.firstName
import com.riangle.nimbra.model.id

/**
 * How a thread's messages show under its header: oldest first and the latest last, as the Mac
 * shows a conversation (or newest first, as Settings › Appearance may say); each folded to a
 * line or open. The latest is open until it is folded, and a conversation opens on what is
 * new: its unread messages open too (desktop 0.1.48, core's `MailMessage.unread`). (iOS:
 * Folding.swift.)
 */
object Folding {
    /** The messages (oldest first, as a thread keeps them) in the order shown. */
    fun ordered(messages: List<MailMessage>, newestFirst: Boolean): List<MailMessage> =
        if (newestFirst) messages.reversed() else messages

    /**
     * The messages shown open, by id: the ones opened by hand, and the latest unless it was
     * folded. A message alone is always open: only a conversation folds.
     */
    fun open(messages: List<MailMessage>, expanded: Set<String>, latestFolded: Boolean): Set<String> {
        val latest = messages.lastOrNull() ?: return expanded
        if (latestFolded && folds(messages)) return expanded
        return expanded + latest.id
    }

    /**
     * The earlier messages a conversation opens with, by id: the unread ones, as they were when
     * it opened (they stay open as they are read). The latest is open by itself.
     */
    fun opening(messages: List<MailMessage>): Set<String> {
        if (!folds(messages)) return emptySet()
        return messages.dropLast(1).filter { it.unread }.map { it.id }.toSet()
    }

    /** Whether its messages fold: a conversation of two or more. */
    fun folds(messages: List<MailMessage>): Boolean = messages.size > 1

    // A long conversation's middle

    /**
     * The messages (by place in [messages], oldest first) a conversation of five or more hides
     * behind one line ("3 hidden messages"), as the Mac does: all but the oldest, the latest
     * and the one before it, until they are shown ([revealed]). Those from the oldest open one
     * on ([open]: opened by hand, or open as they came) show. Empty when fewer than two would
     * hide.
     */
    fun hidden(messages: List<MailMessage>, open: Set<String>, revealed: Boolean): IntRange {
        // The one before the latest and the latest show.
        val end = maxOf(messages.size - 2, 1)
        val start = 1
        val firstOpen = (start until end).firstOrNull { messages[it].id in open } ?: end
        if (revealed || firstOpen - start < 2) return IntRange.EMPTY
        return start until firstOpen
    }

    /** Who sent the hidden messages, each once, oldest first: the line's faces and names. */
    fun senders(hidden: List<MailMessage>): List<Person> {
        val people = mutableListOf<Person>()
        for (message in hidden) {
            if (people.none { it.address.lowercase() == message.from.address.lowercase() }) people.add(message.from)
        }
        return people
    }

    /**
     * "Mira", "Mira and Jonah", "Mira, Jonah and Ada", "Mira, Jonah and 2 others": the senders
     * by first name, as the Mac words them ([words], the screen's resources).
     */
    fun names(senders: List<Person>, words: NameWords): String {
        // An address alone shows its part before the @.
        val first = senders.take(3).map { it.firstName.substringBefore('@') }
        return when {
            first.isEmpty() -> ""
            first.size == 1 -> first[0]
            first.size == 2 -> words.two(first[0], first[1])
            senders.size == 3 -> words.three(first[0], first[1], first[2])
            else -> words.others(first[0], first[1], senders.size - 2)
        }
    }

    /** How [names] joins first names: "%1$s and %2$s", "%1$s, %2$s and %3$s", "… and N others". */
    interface NameWords {
        fun two(a: String, b: String): String
        fun three(a: String, b: String, c: String): String
        fun others(a: String, b: String, count: Int): String
    }
}
