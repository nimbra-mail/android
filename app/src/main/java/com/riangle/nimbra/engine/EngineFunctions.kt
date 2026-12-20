package com.riangle.nimbra.engine

import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.DraftParts
import com.riangle.nimbra.core.DraftQuote
import com.riangle.nimbra.core.MailtoDraft
import com.riangle.nimbra.core.PaletteColor
import com.riangle.nimbra.core.Preferences
import com.riangle.nimbra.core.SendLaterTime
import com.riangle.nimbra.core.SnoozeTime
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.TimeOfDay
import com.riangle.nimbra.core.Unsubscribe

/**
 * The engine's free functions the app calls (outside [MailEngine]): what undoes an action,
 * whose remote images load, the snooze times, a typed time, an unsubscribe link, the search a
 * person picked in Search runs, the colours an account or label can be given, a settings
 * backup's file name, and fetching a remote image. The iOS app has `fetchRemoteImage` on its `MailEngine`; the rest it calls
 * from NimbraCore directly. Behind an interface here so the sample mail never reaches the web
 * and the JVM tests, which have no native engine, can answer them.
 *
 * All but [fetchRemoteImage] are memory only and may run anywhere; [fetchRemoteImage] goes to
 * the network, so it runs on an engine thread ([EngineHost.call]).
 *
 * Writing uses the rest: the HTML a message is sent and saved as, a saved draft taken apart
 * again, a `mailto:` link, the address check and Send later's times. The engine builds and
 * cleans that HTML, so quoted and forwarded mail only ever enters the editor through it.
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

    /** Whether the text is one email address. */
    fun isEmailAddress(text: String): Boolean

    /** A message's HTML: what was written, the signature, and the earlier message quoted as text. */
    fun messageHtml(written: String, signature: String?, quoted: String?): String

    /** A message's HTML over a saved draft's own quote block, kept exactly as it was. */
    fun messageHtmlQuoting(written: String, signature: String?, quote: String): String

    /** A saved draft's HTML cut into what was written and its quote block; null without one. */
    fun draftParts(html: String): DraftQuote?

    /** A saved draft's HTML cut into what was written and the signature it was saved with. */
    fun splitDraftHtml(html: String): DraftParts

    /** Text as the editor's HTML: a `<div>` per line, escaped. */
    fun textToHtml(text: String): String

    /** A `mailto:` link as a new message; null when it is not one. */
    fun parseMailto(link: String): MailtoDraft?

    /** The times Send later offers from now. */
    fun sendLaterTimes(): List<SendLaterTime>

    /** How long learning contacts pauses before each page, in seconds. */
    fun contactScanPauseSeconds(): UInt
    /** The engine's version, for Settings › About; empty where there is no engine. */
    fun coreVersion(): String = ""

    /** The colours an account or a label can be given, in the Mac's order (Gmail's own). */
    fun colorPalette(): List<PaletteColor>

    /** The longest a Space's name is kept, in characters (the name field cuts it there). */
    fun spaceNameChars(): UInt = 40u

    /** The name a settings backup is offered under ("Nimbra Settings.json"). */
    fun settingsBackupFileName(): String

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
        override fun isEmailAddress(text: String) = com.riangle.nimbra.core.isEmailAddress(text)
        override fun messageHtml(written: String, signature: String?, quoted: String?) =
            com.riangle.nimbra.core.messageHtml(written, signature, quoted)
        override fun messageHtmlQuoting(written: String, signature: String?, quote: String) =
            com.riangle.nimbra.core.messageHtmlQuoting(written, signature, quote)
        override fun draftParts(html: String) = com.riangle.nimbra.core.draftParts(html)
        override fun splitDraftHtml(html: String) = com.riangle.nimbra.core.splitDraftHtml(html)
        override fun textToHtml(text: String) = com.riangle.nimbra.core.textToHtml(text)
        override fun parseMailto(link: String) = com.riangle.nimbra.core.parseMailto(link)
        override fun sendLaterTimes() = com.riangle.nimbra.core.sendLaterTimes()
        override fun contactScanPauseSeconds() = com.riangle.nimbra.core.contactScanPauseSeconds()
        override fun coreVersion() = com.riangle.nimbra.core.coreVersion()
        private val palette by lazy { com.riangle.nimbra.core.colorPalette() }
        override fun colorPalette() = palette
        override fun spaceNameChars() = com.riangle.nimbra.core.spaceNameChars()
        override fun settingsBackupFileName() = com.riangle.nimbra.core.settingsBackupFileName()
    }
}
