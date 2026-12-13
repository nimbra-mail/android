package com.riangle.nimbra.model

/**
 * What a thread's related mail is found by, as the Mac's Find Related (desktop's
 * `finder::Related`, iOS: RelatedMail.swift): the other person's mail, everything with them,
 * or the subject.
 */
enum class RelatedMail {
    /** Mail the other person sent (`from:`). */
    From,

    /** Everything exchanged with them, both ways (`with:`). */
    With,

    /** Mail whose subject has the same words, Re: and Fwd: aside. */
    Subject;

    /**
     * The search for this about [person] (from [RelatedMail.person]) or [subject], in the
     * engine's words (Gmail's, which every account understands). Null when the thread has no
     * one else or no subject to go by.
     */
    fun query(person: String?, subject: String): String? {
        val who = person?.trim()?.takeIf { it.isNotEmpty() }
        return when (this) {
            From -> who?.let { "from:$it" }
            With -> who?.let { "with:$it" }
            Subject -> subjectQuery(subject)
        }
    }

    companion object {
        /** The most words of a subject a subject search takes: enough to find the conversation, short of a search providers refuse. */
        const val SUBJECT_WORDS = 8

        /** The longest address a menu item shows whole, in characters. */
        const val SHOWN_LENGTH = 32

        /**
         * The person a thread's related mail is about: whoever sent its newest message, or when
         * that was the user ([isOwn]), the first other person it went to ([others]).
         */
        fun person(sender: String?, others: List<String>, isOwn: (String) -> Boolean): String? {
            val from = sender?.trim().orEmpty()
            if (from.isNotEmpty() && !isOwn(from)) return from
            return others.map { it.trim() }.firstOrNull { it.isNotEmpty() && !isOwn(it) }
        }

        /**
         * Each word of the subject as a `subject:` of its own: every provider takes those (IMAP
         * and JMAP split a search at its spaces), and a reply's subject with words around the
         * original's is still found.
         */
        fun subjectQuery(subject: String): String? {
            val words = topic(subject)
                .split(Regex("\\s+"))
                .map { word -> word.filter { it != '"' }.trim { !it.isLetterOrDigit() } }
                .filter { it.isNotEmpty() }
                .take(SUBJECT_WORDS)
            if (words.isEmpty()) return null
            return words.joinToString(" ") { "subject:$it" }
        }

        /** The reply and forward marks mail commonly puts before a subject, in its languages. */
        private val marks = setOf(
            "re", "fw", "fwd", "aw", "wg", "sv", "vs", "vb", "tr", "rv", "antw", "odp", "res", "enc",
            "ynt", "ilt", "rif", "doorst",
        )

        /** A reply's number after its mark ("RE[2]", "Re(3)"), as some clients write it. */
        private val numbered = Regex("[0-9\\[\\]()]+$")

        /** A subject without the reply and forward marks before it ("Re:", "Fwd:", "AW:", "RE[2]:", repeated). */
        fun topic(subject: String): String {
            var rest = subject.trim()
            while (true) {
                val colon = rest.indexOf(':')
                if (colon < 0) break
                val mark = rest.substring(0, colon).trim().replace(numbered, "").lowercase()
                if (mark !in marks) break
                rest = rest.substring(colon + 1).trim()
            }
            return rest
        }

        /**
         * [address] as a menu item shows it: whole up to [SHOWN_LENGTH] characters, else cut
         * with "…" from the end of the name before "@", so the domain stays (and from the end
         * of a domain too long by itself). The search always takes the whole address.
         */
        fun shown(address: String): String {
            if (address.length <= SHOWN_LENGTH) return address
            val at = address.lastIndexOf('@')
            if (at >= 0) {
                val domain = address.substring(at + 1)
                if (domain.length + 4 < SHOWN_LENGTH) {
                    return address.take(SHOWN_LENGTH - 2 - domain.length) + "…@" + domain
                }
            }
            return address.take(SHOWN_LENGTH - 1) + "…"
        }
    }
}

/**
 * The search's "Trash and Spam" switch (iOS: SearchAnywhere): the engine's `in:anywhere`
 * (core 0.1.65), which every account understands.
 */
object SearchAnywhere {
    const val WORD = "in:anywhere"

    /** Whether a search looks in Trash and Spam too: it has `in:anywhere`, in any case. */
    fun isIn(query: String): Boolean = query.split(Regex("\\s+")).any { it.lowercase() == WORD }

    /** The search the account is asked for [typed]: with `in:anywhere` added when the switch is on (unless typed already). */
    fun query(typed: String, anywhere: Boolean): String = if (anywhere && !isIn(typed)) "$typed $WORD" else typed
}
