package com.riangle.nimbra.engine

import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.Preferences
import com.riangle.nimbra.core.SnoozeTime
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.TimeOfDay
import com.riangle.nimbra.core.Unsubscribe

/**
 * The engine's free functions the app calls (outside [MailEngine]): what undoes an action,
 * whose remote images load, the snooze times, a typed time, an unsubscribe link, the search a
 * person picked in Search runs, and fetching a remote image. The iOS app has `fetchRemoteImage` on its `MailEngine`; the rest it calls
 * from NimbraCore directly. Behind an interface here so the sample mail never reaches the web
 * and the JVM tests, which have no native engine, can answer them.
 *
 * All but [fetchRemoteImage] are memory only and may run anywhere; [fetchRemoteImage] goes to
 * the network, so it runs on an engine thread ([EngineHost.call]).
 */
interface EngineFunctions {
    fun undoAction(action: ThreadAction): ThreadAction?
    fun imagesLoad(preferences: Preferences, address: String, authenticity: Authenticity): Boolean
    fun imagesEntry(address: String, wholeDomain: Boolean): String?
    fun imagesListed(imagesFrom: List<String>, address: String): Boolean
    fun snoozeTimes(): List<SnoozeTime>
    fun parseTime(text: String): TimeOfDay?
    fun dayTime(year: Int, month: UInt, day: UInt, time: TimeOfDay): Long?
    fun unsubscribeAction(link: String): Unsubscribe?

    /** Search's `with:` words for all the mail exchanged with [address]; null for one that cannot be searched for. */
    fun peopleSearchQuery(address: String): String?

    /** One remote image: https on a public host only, size-capped. Network. */
    fun fetchRemoteImage(url: String): ByteArray

    /** The engine's own. */
    object Live : EngineFunctions {
        override fun undoAction(action: ThreadAction) = com.riangle.nimbra.core.undoAction(action)
        override fun imagesLoad(preferences: Preferences, address: String, authenticity: Authenticity) =
            com.riangle.nimbra.core.imagesLoad(preferences, address, authenticity)
        override fun imagesEntry(address: String, wholeDomain: Boolean) = com.riangle.nimbra.core.imagesEntry(address, wholeDomain)
        override fun imagesListed(imagesFrom: List<String>, address: String) = com.riangle.nimbra.core.imagesListed(imagesFrom, address)
        override fun snoozeTimes() = com.riangle.nimbra.core.snoozeTimes()
        override fun parseTime(text: String) = com.riangle.nimbra.core.parseTime(text)
        override fun dayTime(year: Int, month: UInt, day: UInt, time: TimeOfDay) = com.riangle.nimbra.core.dayTime(year, month, day, time)
        override fun unsubscribeAction(link: String) = com.riangle.nimbra.core.unsubscribeAction(link)
        override fun peopleSearchQuery(address: String) = com.riangle.nimbra.core.peopleSearchQuery(address)
        override fun fetchRemoteImage(url: String) = com.riangle.nimbra.core.fetchRemoteImage(url)
    }
}
