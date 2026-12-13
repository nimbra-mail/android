package com.riangle.nimbra.model

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import com.riangle.nimbra.core.AccountPhoto
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.AvatarSource
import com.riangle.nimbra.core.ContactEmail
import com.riangle.nimbra.core.ImageKind
import com.riangle.nimbra.core.MailHeld
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.OwnPicture
import com.riangle.nimbra.core.SenderPicture
import com.riangle.nimbra.core.SenderPictureRequest
import com.riangle.nimbra.core.SystemContact
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.OAuthConfig
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/**
 * [FakeEngine] with what Settings asks, as iOS's FakeEngine answers it: senders' pictures (kept
 * and from the network), the sources, the accounts' pictures, contacts and Clear. What is asked
 * goes to the base's `calls` ("cachedSenderPictures 3", "senderPicture ana@example.com",
 * "setAvatarSources", "setSystemContacts 1", "clearSystemContacts", "clearAvatarCache").
 */
class SettingsEngine(val base: FakeEngine) : MailEngine by base {
    /** What the device keeps, by address. */
    val keptPictures = mutableMapOf<String, SenderPicture>()
    /** What the network finds, by address. */
    val pictures = mutableMapOf<String, SenderPicture>()
    /** Every `senderPicture` asked, in order. */
    val pictureRequests = java.util.Collections.synchronizedList(mutableListOf<SenderPictureRequest>())
    /** Holds each `senderPicture` until released, when set. */
    var pictureGate: Semaphore? = null
    /** Told each address `senderPicture` starts on, once it counts as asking: a test that saw it can release the gate. */
    var pictureStarted: Channel<String>? = null
    private val asking = AtomicInteger()
    /** The most `senderPicture` calls under way at once. */
    val mostPicturesAsking = AtomicInteger()
    var sources = SampleData.avatarSources
    /** The accounts' pictures as the engine keeps them (chosen, else the provider's), by account. */
    val keptPhotos = mutableMapOf<String, ByteArray>()
    /** What `accountPhoto` answers, by account. */
    val photos = mutableMapOf<String, AccountPhoto>()
    val chosenPictures = mutableMapOf<String, ByteArray>()
    var systemContacts = listOf<SystemContact>()

    private fun record(call: String, method: String) = synchronized(base.calls) {
        base.calls += call
        base.failingOnce.remove(method)?.let { throw it }
        base.failing[method]?.let { throw it }
    }

    override fun cachedSenderPictures(requests: List<SenderPictureRequest>): List<SenderPicture?> {
        record("cachedSenderPictures ${requests.size}", "cachedSenderPictures")
        return requests.map { keptPictures[it.address] }
    }

    override fun senderPicture(address: String, authenticity: Authenticity, pixels: UInt): SenderPicture? {
        val now = asking.incrementAndGet()
        mostPicturesAsking.accumulateAndGet(now, ::maxOf)
        // Told only once counted, so no call released after it can end before this one counts.
        pictureStarted?.trySend(address)
        try {
            pictureGate?.acquire()
            pictureRequests += SenderPictureRequest(address, authenticity, pixels)
            record("senderPicture $address", "senderPicture")
            return if (authenticity == Authenticity.FAIL) null else pictures[address]
        } finally {
            asking.decrementAndGet()
        }
    }

    override fun ownPicture(address: String, held: MailHeld): OwnPicture? {
        val account = base.accountList.firstOrNull { it.email.equals(address, ignoreCase = true) } ?: return null
        if (held is MailHeld.Received && held.authenticity != Authenticity.PASS) return null
        val bytes = chosenPictures[account.id] ?: keptPhotos[account.id] ?: return null
        return OwnPicture(account.id, bytes, ImageKind.PNG)
    }

    override fun avatarSources(): List<AvatarSource> = sources

    override fun setAvatarSources(sources: List<AvatarSource>) {
        record("setAvatarSources", "setAvatarSources")
        this.sources = sources
    }

    override fun clearAvatarCache() {
        record("clearAvatarCache", "clearAvatarCache")
        keptPictures.clear()
    }

    override fun clearKeptMail() {
        record("clearKeptMail", "clearKeptMail")
    }

    override fun accountPhoto(accountId: String): AccountPhoto {
        record("accountPhoto $accountId", "accountPhoto")
        return photos[accountId] ?: AccountPhoto.NoPhoto
    }

    override fun keptAccountPhoto(accountId: String): ByteArray? = chosenPictures[accountId] ?: keptPhotos[accountId]

    override fun chosenAccountPicture(accountId: String): ByteArray? = chosenPictures[accountId]

    override fun setAccountPicture(accountId: String, bytes: ByteArray): ImageKind {
        record("setAccountPicture $accountId", "setAccountPicture")
        chosenPictures[accountId] = bytes
        return ImageKind.JPEG
    }

    override fun clearAccountPicture(accountId: String) {
        record("clearAccountPicture $accountId", "clearAccountPicture")
        chosenPictures.remove(accountId)
    }

    override fun setSystemContacts(contacts: List<SystemContact>): UInt {
        record("setSystemContacts ${contacts.size}", "setSystemContacts")
        systemContacts = contacts
        return contacts.size.toUInt()
    }

    override fun clearSystemContacts() {
        record("clearSystemContacts", "clearSystemContacts")
        systemContacts = emptyList()
    }

    override fun systemContactsCount(): UInt = systemContacts.size.toUInt()

    companion object {
        /** A small drawn PNG, as the tests' pictures. */
        val png: ByteArray = SamplePicture(0x336699, SamplePicture.Mark.Dot).png(64)

        fun picture(source: com.riangle.nimbra.core.AvatarSourceId = com.riangle.nimbra.core.AvatarSourceId.GRAVATAR) =
            SenderPicture(png, ImageKind.PNG, source)

        fun card(identifier: String, vararg addresses: String, thumbnail: ByteArray? = null) = SystemContact(
            identifier = identifier, name = "Person $identifier", given = "Person", family = identifier, nickname = "", organization = "",
            emails = addresses.map { ContactEmail(it, "Work") }, thumbnail = thumbnail, isMe = false,
        )
    }
}

/** Fails the next [method] call with [error] (a call [SettingsEngine] answers itself too). */
fun SettingsEngine.fail(method: String, error: NimbraException) = base.fail(method, error)

/** A decoded picture as the tests see one: its side, no pixels (the JVM has no Android graphics). */
class TestBitmap(override val width: Int, override val height: Int = width) : ImageBitmap {
    override val colorSpace: ColorSpace get() = ColorSpaces.Srgb
    override val hasAlpha: Boolean get() = false
    override val config: ImageBitmapConfig get() = ImageBitmapConfig.Argb8888
    override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) {}
    override fun prepareToDraw() {}
}

/** Images as the tests make them: a PNG decodes (at the size asked), anything else does not; a chosen PNG is kept as it is. */
class FakeImages : Images {
    override fun avatar(bytes: ByteArray, pixels: Int): ImageBitmap? = if (isPng(bytes)) TestBitmap(pixels) else null
    override fun accountPicture(bytes: ByteArray): ByteArray? = bytes.takeIf(::isPng)
    override fun contactThumbnail(bytes: ByteArray): ByteArray? = bytes.takeIf { ContactThumbnail.isPngOrJpeg(it) }

    private fun isPng(bytes: ByteArray) = ContactThumbnail.isPngOrJpeg(bytes) && bytes[0] == 0x89.toByte()
}

/**
 * The phone's contacts as a test sets them: what Android allows, the cards, what asking answers,
 * a read that fails, access taken away during a read, and a read held until [release]d.
 */
class FakeContactSource(var access: ContactsAccess = ContactsAccess.Authorized, var cards: List<SystemContact> = emptyList()) : ContactSource {
    /** What asking answers, when never asked. */
    var answer = ContactsAccess.Authorized
    var failsReading = false
    /** What Android allows once a read has started. */
    var accessDuringRead: ContactsAccess? = null
    var reads = 0
    var requests = 0
    /** The addresses the last read was told mark the user's own card. */
    var myAddresses: Set<String>? = null
    /** Told each read that starts (its number). */
    var readStarted: Channel<Int>? = null
    private var held: CompletableDeferred<Unit>? = null
    /** The watcher of changes, while one is set. */
    var watcher: (() -> Unit)? = null

    /** Reads wait until [release]. */
    fun hold() {
        held = CompletableDeferred()
    }

    fun release() {
        held?.complete(Unit)
        held = null
    }

    override fun status() = access

    override suspend fun requestAccess(): Boolean {
        requests += 1
        if (access == ContactsAccess.NotDetermined) access = answer
        return access.canRead
    }

    override suspend fun cards(myAddresses: Set<String>): List<SystemContact> {
        reads += 1
        this.myAddresses = myAddresses
        readStarted?.trySend(reads)
        held?.await()
        accessDuringRead?.let { access = it }
        if (failsReading) throw IllegalStateException("The cards could not be read.")
        return cards.mapNotNull { card ->
            SystemContacts.card(
                card.identifier, card.name, card.given, card.family, card.nickname, card.organization, card.emails,
                card.thumbnail, myAddresses,
            )
        }
    }

    override fun watch(changed: () -> Unit): () -> Unit {
        watcher = changed
        return { watcher = null }
    }
}

/** A model over [engine] for Settings' tests: fake images, [contacts], the switch where asked, its waits the test's virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
fun settingsModel(
    engine: MailEngine,
    scope: TestScope,
    contacts: ContactSource = ContactSource.None,
    contactsOn: Boolean = false,
    settings: DeviceSettings = DeviceSettings(),
    notifier: FakeNotifier = FakeNotifier(),
    dispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
    sleep: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
    /** The model's work queued on the test's scheduler (run with `runCurrent`), as the main thread queues it, rather than run at once. */
    queued: Boolean = false,
): AppModel {
    if (contactsOn) settings.contactsOn = true
    return AppModel(
        open = { EngineHost(engine, OAuthConfig.make("", "", "x"), dispatcher, sleep = {}) },
        scope = TestScope(if (queued) StandardTestDispatcher(scope.testScheduler) else UnconfinedTestDispatcher(scope.testScheduler)),
        upkeep = Upkeep(notifier, com.riangle.nimbra.background.NotificationStore(), FakeScheduler(), now = { 1_800_000_000_000 }, sleep = sleep),
        device = Device(settings, contacts, FakeImages()),
    )
}
