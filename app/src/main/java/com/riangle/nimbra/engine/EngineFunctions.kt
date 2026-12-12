package com.riangle.nimbra.engine

/**
 * The engine's free functions the app calls (outside [MailEngine]): the search a person
 * picked in Search runs. The iOS app calls them from NimbraCore directly. Behind an interface
 * here so the JVM tests, which have no native engine, can answer them. Memory only: they may
 * run anywhere.
 */
interface EngineFunctions {
    /** Search's `with:` words for all the mail exchanged with [address]; null for one that cannot be searched for. */
    fun peopleSearchQuery(address: String): String?

    /** The engine's own. */
    object Live : EngineFunctions {
        override fun peopleSearchQuery(address: String) = com.riangle.nimbra.core.peopleSearchQuery(address)
    }
}
