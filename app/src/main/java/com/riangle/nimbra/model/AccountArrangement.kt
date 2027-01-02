package com.riangle.nimbra.model

/**
 * The accounts under their Spaces, in order, as Settings › Accounts and Spaces lists them in
 * one list, and what dragging one of its rows changes (iOS: AccountArrangement). Without
 * Spaces, the accounts alone.
 */
data class AccountArrangement(val rows: List<Row>) {
    sealed interface Row {
        val key: String

        data class OfSpace(val id: String) : Row {
            override val key: String get() = "space:$id"
        }

        data class OfAccount(val id: String) : Row {
            override val key: String get() = "account:$id"
        }

        /** Under a Space with no account: an account can be dropped there. */
        data class Empty(val space: String) : Row {
            override val key: String get() = "empty:$space"
        }
    }

    /** What a drag asks of the engine. */
    sealed interface Change {
        data class MoveSpace(val id: String, val to: Int) : Change

        /** Into a Space (null without Spaces), before one of its accounts or last (null). */
        data class MoveAccount(val id: String, val space: String?, val before: String?) : Change
    }

    /** The change the row at [from] makes once it is at [at], its place after the move. Null when it changes nothing. */
    fun change(from: Int, at: Int): Change? {
        val row = rows.getOrNull(from) ?: return null
        if (at == from || at !in rows.indices) return null
        val moved = rows.toMutableList().apply { add(at, removeAt(from)) }
        return when (row) {
            is Row.OfSpace -> {
                // Its place among the Spaces: its accounts go along with it.
                val place = spaces(moved.subList(0, at)).size
                if (place == spaces(rows.subList(0, from)).size) null else Change.MoveSpace(row.id, place)
            }
            is Row.OfAccount -> {
                // Above the first Space, it goes first in that one.
                val space = spaces(moved.subList(0, at)).lastOrNull() ?: spaces(moved).firstOrNull()
                // Only above the first Space is there a Space's name to go past.
                val next = moved.drop(at + 1).dropWhile { it is Row.OfSpace && it.id == space }.firstOrNull()
                val change = Change.MoveAccount(row.id, space, (next as? Row.OfAccount)?.id)
                if (change == placeNow(row.id, from)) null else change
            }
            is Row.Empty -> null
        }
    }

    private fun placeNow(id: String, index: Int) =
        Change.MoveAccount(id, spaces(rows.subList(0, index)).lastOrNull(), (rows.getOrNull(index + 1) as? Row.OfAccount)?.id)

    /** The rows once [change] is made, to show until the engine has it. */
    fun applying(change: Change): AccountArrangement = when (change) {
        is Change.MoveSpace -> {
            val groups = groups(rows).toMutableList()
            val from = groups.indexOfFirst { it.first() == Row.OfSpace(change.id) }
            if (from < 0) {
                this
            } else {
                val group = groups.removeAt(from)
                groups.add(change.to.coerceAtMost(groups.size), group)
                AccountArrangement(groups.flatten())
            }
        }
        is Change.MoveAccount -> {
            val account = Row.OfAccount(change.id)
            val rest = rows - account
            fun MutableList<Row>.insert() {
                val place = change.before?.let { indexOf(Row.OfAccount(it)) } ?: -1
                add(if (place < 0) size else place, account)
            }
            if (change.space == null) {
                AccountArrangement(rest.toMutableList().apply { insert() })
            } else {
                AccountArrangement(
                    groups(rest).flatMap { rows ->
                        val space = (rows.first() as Row.OfSpace).id
                        val group = rows.filterNot { it is Row.Empty }.toMutableList()
                        if (space == change.space) group.insert()
                        if (group.size == 1) group.add(Row.Empty(space))
                        group
                    },
                )
            }
        }
    }

    companion object {
        /** [accounts] in every account's order, each with its Space. */
        fun of(spaces: List<String>, accounts: List<Pair<String, String>>): AccountArrangement {
            if (spaces.isEmpty()) return AccountArrangement(accounts.map { Row.OfAccount(it.first) })
            return AccountArrangement(
                spaces.flatMap { space ->
                    val members = accounts.filter { it.second == space }.map { Row.OfAccount(it.first) }
                    listOf(Row.OfSpace(space)) + members.ifEmpty { listOf(Row.Empty(space)) }
                },
            )
        }

        private fun spaces(rows: List<Row>): List<String> = rows.filterIsInstance<Row.OfSpace>().map { it.id }

        /** Each Space's row with the ones under it. */
        internal fun groups(rows: List<Row>): List<List<Row>> {
            val groups = mutableListOf<MutableList<Row>>()
            for (row in rows) if (row is Row.OfSpace) groups.add(mutableListOf(row)) else groups.lastOrNull()?.add(row)
            return groups
        }
    }
}
