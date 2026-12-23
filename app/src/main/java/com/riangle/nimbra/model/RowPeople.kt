package com.riangle.nimbra.model

import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.ThreadRow

/**
 * Who a list's row names, as the Mac's rows do (`row_people.rs`): up to two people, and how
 * many more there are ("Ana, Ben +2"). They are the conversation's senders, newest first, or
 * in Sent and Drafts its recipients. The user comes after everyone else, so the row is about
 * who they write with; alone, they are "Me".
 */
data class RowPeople(val named: List<Named>, val more: Int) {
    /** Someone the row names, and whether it is the user (one of the account's addresses). */
    data class Named(val person: Person, val isOwn: Boolean)

    /** One person's whole name, or the first names of two ("Ana, Me"). Without the count of [more]. */
    fun names(me: String): String = named.joinToString(", ") { one ->
        val name = one.person.name.trim()
        when {
            one.isOwn -> me
            named.size < 2 -> name.ifEmpty { one.person.address.trim() }
            // An address alone: what is before the @.
            name.isEmpty() -> one.person.address.trim().substringBefore('@')
            // "Lima, Ana" is Ana.
            else -> name.substringAfter(',').trim().ifEmpty { name }.split(Regex("\\s+")).first()
        }
    }

    /** Whose faces the avatar shows: the user's own only when no one else is named. */
    val faces: List<Named> get() = if (named.size > 1) named.filter { !it.isOwn } else named

    companion object {
        /** How many people a row names and shows the faces of; the rest are counted. */
        private const val NAMED = 2

        /**
         * Who [row] names; [recipients] in Sent and Drafts, [own] the addresses its account
         * sends from. Null for a row that does not know them yet (kept by an earlier version),
         * or that has none (a draft to no one), which names its sender as before.
         */
        fun of(row: ThreadRow, recipients: Boolean, own: Collection<String>): RowPeople? {
            val people = (if (recipients) row.recipients else row.senders)
                .filter { it.name.isNotBlank() || it.address.isNotBlank() }
            if (people.isEmpty()) return null
            val (mine, others) = people.partition { person -> own.any { it.equals(person.address.trim(), ignoreCase = true) } }
            val all = others.map { Named(it, false) } + mine.take(1).map { Named(it, true) }
            return RowPeople(all.take(NAMED), all.size - minOf(all.size, NAMED))
        }
    }
}

/** The addresses each account sends from, by its id: its own and its aliases. */
val AppState.ownAddressesByAccount: Map<String, List<String>>
    get() = allAccounts.associate { account -> account.id to listOf(account.email) + account.aliases.map { it.address } }
