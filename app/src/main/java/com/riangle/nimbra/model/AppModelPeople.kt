package com.riangle.nimbra.model

import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.FoundPerson
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update

// People in Search (iOS: AppModel+People.swift), as on the Mac: the people the accounts write
// with, at most three, for what is typed; picking one searches all the mail exchanged with
// them (`with:`).

/** The most people Search offers, as on the Mac. */
const val PEOPLE_SHOWN = 3u

/** The people to offer for what is typed in Search. None for a search of its own (`from:`). Disk. */
suspend fun AppModel.findPeople(query: String) {
    if (!PersonSearch.offersPeople(query)) {
        _state.update { it.copy(search = it.search.copy(people = emptyList())) }
        return
    }
    val trimmed = query.trim()
    val found = engine(null) { it.searchPeople(trimmed, PEOPLE_SHOWN) } ?: emptyList()
    coroutineContext.ensureActive()
    _state.update { it.copy(search = it.search.copy(people = found)) }
}

/**
 * The people Search shows before anyone was written to: those the mail listed here is from
 * most, in [accounts]. The engine says which are people it knows, so no shop or robot is among
 * them. Disk.
 */
internal suspend fun AppModel.familiarPeople(accounts: List<String>, limit: Int = 8): List<FoundPerson> {
    val state = _state.value
    val often = state.listings.entries.filter { !state.isBin(it.key) }
        .flatMap { (key, listing) -> listing.threads.map { ThreadKey(it.accountId ?: key.accountId, it.id) to it.senderAddress?.lowercase().orEmpty() } }
        .filter { (key, address) -> key.accountId in accounts && address.isNotEmpty() && !state.isOwnAddress(address) }
        .distinctBy { it.first }
        .groupingBy { it.second }.eachCount().entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        // A few more than are shown, as some are left out.
        .take(limit * 3).map { it.key }
    if (often.isEmpty()) return emptyList()
    return engine(null) { engine ->
        often.asSequence()
            .mapNotNull { address -> engine.searchPeople(address, 3u).firstOrNull { it.address.equals(address, ignoreCase = true) } }
            .take(limit).toList()
    }.orEmpty()
}

/**
 * What Search runs for a person picked from People: their mail, from, to or copied to them,
 * the same on every account. Null for an address that cannot be searched for. Memory.
 */
suspend fun AppModel.searchQuery(person: FoundPerson): String? {
    val functions = host?.functions ?: return null
    return engine(null) { functions.peopleSearchQuery(person.address) }
}

/**
 * What a person's picture in People may show: [Authenticity.PASS] only when mail from them
 * listed on this phone passed DMARC, as the Mac asks, so a contact never wears a picture their
 * own mail did not earn.
 */
fun AppState.vouched(address: String): Authenticity {
    val wanted = address.lowercase()
    val passed = listings.values.any { listing ->
        listing.threads.any { it.authenticity == Authenticity.PASS && it.senderAddress?.lowercase() == wanted }
    }
    return if (passed) Authenticity.PASS else Authenticity.UNKNOWN
}

/** When Search offers People. Picking one runs the engine's `with:` search ([searchQuery]). */
object PersonSearch {
    /** What is typed is a search of its own (`from:`, `is:unread`): no people for it. */
    fun offersPeople(query: String): Boolean {
        val trimmed = query.trim()
        return trimmed.isNotEmpty() && ':' !in trimmed
    }
}
