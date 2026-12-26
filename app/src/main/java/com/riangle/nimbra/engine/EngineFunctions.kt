package com.riangle.nimbra.engine

import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.DraftParts
import com.riangle.nimbra.core.DraftQuote
import com.riangle.nimbra.core.KeptSignaturePicture
import com.riangle.nimbra.core.MailtoDraft
import com.riangle.nimbra.core.PaletteColor
import com.riangle.nimbra.core.PhoneSetupInterface
import com.riangle.nimbra.core.Preferences
import com.riangle.nimbra.core.SendLaterTime
import com.riangle.nimbra.core.SignaturePicturePlacement
import com.riangle.nimbra.core.SignaturePictureSize
import com.riangle.nimbra.core.SnoozeGuess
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

    /** A snooze or send later time typed in words, from [nowMs]; null when it is not one still ahead. [monthFirst]: "3/4" is March 4. */
    fun parseSnoozeText(text: String, nowMs: Long, monthFirst: Boolean): SnoozeGuess? = null

    /** Forms [parseSnoozeText] reads, to show: English words only in [english]; a few when [brief]. */
    fun snoozeTextExamples(english: Boolean, brief: Boolean): String = ""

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

    /** The `nimbra://message/…` link to the email with this Message-ID; null when it is not one. */
    fun messageLink(messageId: String): String?

    /** The Message-ID a Nimbra link names; null for a link this version does not read. */
    fun parseMessageLink(link: String): String?

    /** The times Send later offers from now. */
    fun sendLaterTimes(): List<SendLaterTime>

    /** How long learning contacts pauses before each page, in seconds. */
    fun contactScanPauseSeconds(): UInt

    /**
     * Prepares a picture for signatures (PNG, JPEG, GIF or WebP, up to 10 MB) and keeps it in
     * the engine's folder: small, upright, and without what else the file carried (where a
     * photo was taken). Throws when it cannot. Disk, so on an engine thread.
     */
    fun addSignaturePicture(bytes: ByteArray): KeptSignaturePicture

    /** A signature's text (HTML, may be empty) with a kept picture put in, to save (`nimbra-sig:`). */
    fun signaturePictureHtml(
        text: String,
        picture: KeptSignaturePicture,
        alt: String,
        placement: SignaturePicturePlacement,
        size: SignaturePictureSize,
    ): String

    /** A kept picture's `nimbra-sig:` address as a `data:` image; null when it is no longer kept. Disk. */
    fun signaturePictureDataUri(src: String): String?

    /** A signature's HTML with its kept pictures as `data:` images. To show, never to save. Disk. */
    fun signatureHtmlShown(html: String): String

    /** The engine's version, for Settings › About; empty where there is no engine. */
    fun coreVersion(): String = ""

    /** The colours an account or a label can be given, in the Mac's order (Gmail's own). */
    fun colorPalette(): List<PaletteColor>

    /** The longest a Space's name is kept, in characters (the name field cuts it there). */
    fun spaceNameChars(): UInt = 40u

    /** The name a settings backup is offered under ("Nimbra Settings.json"). */
    fun settingsBackupFileName(): String

    /** Whether a scanned text is a code Nimbra shows on a computer: the camera passes over every other. */
    fun isPhoneSetupCode(text: String): Boolean

    /** One scan's fetch of the computer's settings (`receive`, on an engine thread: it blocks up to 30 s; `cancel` from any). */
    fun phoneSetup(): PhoneSetupInterface

    /** Whether an attachment's type is an OpenPGP key someone sent. */
    fun isOpenpgpKeyFile(mime: String): Boolean = mime.trim().equals("application/pgp-keys", ignoreCase = true)

    /** The engine's own. */
    object Live : EngineFunctions {
        override fun isOpenpgpKeyFile(mime: String) = com.riangle.nimbra.core.isOpenpgpKeyFile(mime)
        override fun undoAction(action: ThreadAction) = com.riangle.nimbra.core.undoAction(action)
        override fun imagesLoad(preferences: Preferences, address: String, authenticity: Authenticity) =
            com.riangle.nimbra.core.imagesLoad(preferences, address, authenticity)
        override fun imagesEntry(address: String, wholeDomain: Boolean) = com.riangle.nimbra.core.imagesEntry(address, wholeDomain)
        override fun imagesListed(imagesFrom: List<String>, address: String) = com.riangle.nimbra.core.imagesListed(imagesFrom, address)
        override fun snoozeTimes() = com.riangle.nimbra.core.snoozeTimes()
        override fun parseTime(text: String) = com.riangle.nimbra.core.parseTime(text)
        override fun dayTime(year: Int, month: UInt, day: UInt, time: TimeOfDay) = com.riangle.nimbra.core.dayTime(year, month, day, time)
        override fun parseSnoozeText(text: String, nowMs: Long, monthFirst: Boolean) =
            com.riangle.nimbra.core.parseSnoozeText(text, nowMs, monthFirst)
        override fun snoozeTextExamples(english: Boolean, brief: Boolean) = com.riangle.nimbra.core.snoozeTextExamples(english, brief)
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
        override fun messageLink(messageId: String) = com.riangle.nimbra.core.messageLink(messageId)
        override fun parseMessageLink(link: String) = com.riangle.nimbra.core.parseMessageLink(link)
        override fun sendLaterTimes() = com.riangle.nimbra.core.sendLaterTimes()
        override fun contactScanPauseSeconds() = com.riangle.nimbra.core.contactScanPauseSeconds()
        override fun addSignaturePicture(bytes: ByteArray) = com.riangle.nimbra.core.addSignaturePicture(bytes)
        override fun signaturePictureHtml(
            text: String,
            picture: KeptSignaturePicture,
            alt: String,
            placement: SignaturePicturePlacement,
            size: SignaturePictureSize,
        ) = com.riangle.nimbra.core.signaturePictureHtml(text, picture, alt, placement, size)
        override fun signaturePictureDataUri(src: String) = com.riangle.nimbra.core.signaturePictureDataUri(src)
        override fun signatureHtmlShown(html: String) = com.riangle.nimbra.core.signatureHtmlShown(html)
        override fun coreVersion() = com.riangle.nimbra.core.coreVersion()
        private val palette by lazy { com.riangle.nimbra.core.colorPalette() }
        override fun colorPalette() = palette
        override fun spaceNameChars() = com.riangle.nimbra.core.spaceNameChars()
        override fun settingsBackupFileName() = com.riangle.nimbra.core.settingsBackupFileName()
        override fun isPhoneSetupCode(text: String) = com.riangle.nimbra.core.isPhoneSetupCode(text)
        override fun phoneSetup(): PhoneSetupInterface = com.riangle.nimbra.core.PhoneSetup()
    }
}
