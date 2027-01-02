package com.riangle.nimbra.model

/**
 * The conversations of the list an open one came from, in the order the list shows them, to go
 * to the one above or below (iOS: ReadingOrder). It keeps those that have left the list since:
 * reading the first of the unread ones takes it off that list, and Previous still goes back to it.
 */
data class ReadingOrder(val keys: List<ThreadKey> = emptyList()) {
    /** With what the list shows now: new mail above what was there, a next page below. */
    fun updated(listed: List<ThreadKey>): ReadingOrder {
        val known = keys.toSet()
        val above = listed.takeWhile { it !in known }
        // Nothing in common: a list just opened.
        if (above.size == listed.size) return if (listed.isEmpty()) this else ReadingOrder(listed)
        return ReadingOrder(above + keys + listed.drop(above.size).filter { it !in known })
    }

    /** The nearest ones above and below [key] that are still there; null where there is none. */
    fun neighbours(key: ThreadKey, isThere: (ThreadKey) -> Boolean): Pair<ThreadKey?, ThreadKey?> {
        val index = keys.indexOf(key)
        if (index < 0) return null to null
        return keys.subList(0, index).lastOrNull(isThere) to keys.subList(index + 1, keys.size).firstOrNull(isThere)
    }

    /** How many are below [key]. */
    fun remaining(key: ThreadKey): Int = keys.indexOf(key).let { if (it < 0) 0 else keys.size - 1 - it }

    /** Those around [key] alone, [reach] either side: what is worth keeping while the app is closed. */
    fun around(key: ThreadKey, reach: Int): ReadingOrder {
        val index = keys.indexOf(key)
        if (index < 0) return ReadingOrder()
        return ReadingOrder(keys.subList(maxOf(0, index - reach), minOf(keys.size, index + reach + 1)).toList())
    }
}
