package com.riangle.nimbra.model

import com.riangle.nimbra.core.ThreadRow
import kotlinx.serialization.Serializable

/**
 * What Search is narrowed to by the chips under its field, so nobody has to know the search
 * words: who the mail is from, how old it is, files, unread, Trash and Spam (iOS:
 * SearchFilters.swift). The server is asked with the search words they stand for; the field
 * keeps only what was typed.
 */
@Serializable
data class SearchFilters(
    val who: Who? = null,
    val age: Age? = null,
    val hasFile: Boolean = false,
    val isUnread: Boolean = false,
    /** Trash and Spam are searched too (the Mac's switch of that name). */
    val anywhere: Boolean = false,
) {
    /** Whose mail: from them, or all the mail exchanged with them (a person picked in People). */
    @Serializable
    data class Who(
        val name: String,
        /** Their address, or the words typed for them. */
        val address: String,
        val isAnyDirection: Boolean,
        /** The search for them. */
        val query: String,
    ) {
        /** The name, or the address of someone without one. */
        val shown: String get() = name.ifEmpty { address }

        /** Whether a listed thread is theirs, from what its row says. */
        fun matches(row: ThreadRow): Boolean {
            val from = listOf(row.sender to row.senderAddress.orEmpty()) + row.senders.map { it.name to it.address }
            val people = if (isAnyDirection) from + row.recipients.map { it.name to it.address } else from
            val wanted = folded(address)
            return people.any { (name, email) -> wanted in folded(email) || (!isAnyDirection && wanted in folded(name)) }
        }

        companion object {
            /** Mail from what was typed, or from a person. */
            fun from(address: String, name: String = "") =
                Who(name, address, isAnyDirection = false, query = "from:" + FilterSearch.quoted(address))
        }
    }

    /** How far back. */
    @Serializable
    enum class Age(val days: Int) {
        Week(7), Month(30), Year(365);

        val query: String get() = "newer_than:${days}d"
    }

    /** Whether they ask for nothing by themselves: looking in Trash and Spam does not. */
    val isEmpty: Boolean get() = who == null && age == null && !hasFile && !isUnread

    /** The search the server is asked: what was typed, then the words of each filter. */
    fun query(typed: String): String {
        val words = listOf(
            closed(typed), who?.query.orEmpty(), age?.query.orEmpty(),
            if (hasFile) "has:attachment" else "", if (isUnread) "is:unread" else "",
        )
        return SearchAnywhere.query(words.filter { it.isNotEmpty() }.joinToString(" "), anywhere)
    }

    /**
     * Whether a thread listed on the phone passes, so what shows before the server answers is
     * never something the filters leave out.
     */
    fun allows(row: ThreadRow, now: Long): Boolean = when {
        who != null && !who.matches(row) -> false
        age != null && row.timestampMs < now - age.days * DAY_MS -> false
        hasFile && row.hasAttachments != true -> false
        else -> !isUnread || row.unread
    }

    private companion object {
        const val DAY_MS = 86_400_000L

        /**
         * What was typed with the phrase still open in it closed, so the words added after are
         * not read as part of it. A quote inside a word (5") opens none, as the engine reads it.
         */
        fun closed(typed: String): String {
            var isOpen = false
            var before = ' '
            for (character in typed) {
                if (character == '"') isOpen = !isOpen && (before.isWhitespace() || before in "-:({")
                before = character
            }
            return if (isOpen) typed + "\"" else typed
        }
    }
}

/** What search words typed by hand (`from:`, `is:unread`) mean for the search (iOS: SearchWords). */
object SearchWords {
    private val valued = setOf("from:", "to:", "cc:", "bcc:", "with:", "subject:")

    /**
     * Whether what is typed ends in a search word still without its value (`from:`): there is
     * nothing to look for yet.
     */
    fun awaitsValue(typed: String): Boolean = typed.trim().split(Regex("\\s+")).last().lowercase() in valued

    /**
     * Whether there is enough to ask the server: one letter is too little by itself, and so is
     * a search word without its value.
     */
    fun asksServer(typed: String, filters: SearchFilters): Boolean =
        !awaitsValue(typed) && (typed.trim().length >= 2 || !filters.isEmpty)
}
