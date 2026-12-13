package com.riangle.nimbra.model

import com.riangle.nimbra.core.ContactEmail
import com.riangle.nimbra.core.SystemContact
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What Android lets Nimbra do with the phone's contacts (iOS: `ContactsAccess`). */
enum class ContactsAccess {
    /** Never asked: only something the person does asks (never the launch). */
    NotDetermined,
    Authorized,
    /** Refused: only the system's settings can allow it now. */
    Denied,
    /** The phone has no contacts to give (no contacts provider). */
    Unavailable;

    /** The cards can be read. */
    val canRead: Boolean get() = this == Authorized
}

/**
 * Where the contacts come from: the phone's ([com.riangle.nimbra.engine.DeviceContacts]), the
 * demo's ([SampleContactSource]) or a test's, so nothing but the app itself reads the person's
 * cards.
 */
interface ContactSource {
    /** What the person allowed, without asking. Never blocks. */
    fun status(): ContactsAccess

    /** Shows the system's question; later calls give the answer kept. Whether the cards can be read. */
    suspend fun requestAccess(): Boolean

    /**
     * Every card with an address, as the engine takes them (`setSystemContacts`), read off the
     * main thread. [myAddresses] (lowercased) marks the user's own card.
     */
    suspend fun cards(myAddresses: Set<String>): List<SystemContact>

    /** Calls [changed] whenever the cards change, until the returned closer is called. */
    fun watch(changed: () -> Unit): () -> Unit = {}

    /** No contacts at all (tests, previews). */
    object None : ContactSource {
        override fun status() = ContactsAccess.Unavailable
        override suspend fun requestAccess() = false
        override suspend fun cards(myAddresses: Set<String>): List<SystemContact> = emptyList()
    }
}

/** What Settings shows of the phone's contacts (iOS: `SystemContacts`' observed state). */
data class ContactsState(
    val access: ContactsAccess = ContactsAccess.Unavailable,
    /** Settings › Privacy & Security's switch, kept on this phone, off until turned on. */
    val isOn: Boolean = false,
    /** The last read of the cards failed: Settings offers Try Again. */
    val readFailed: Boolean = false,
    /** Android is showing its question. */
    val isAsking: Boolean = false,
    /** A read or a write to the engine is under way. */
    val isSyncing: Boolean = false,
    /** How many cards the engine kept after the last sync this run. */
    val kept: Int? = null,
) {
    /** What Settings says under Contacts, with the way to fix it, as on the Mac. */
    enum class Problem {
        /** Refused: Open Settings. */
        NotAllowed,
        /** The phone has none to give. */
        Unavailable,
        /** The cards could not be read: Try Again. */
        ReadFailed,
    }

    val problem: Problem?
        get() = when (access) {
            ContactsAccess.Denied -> Problem.NotAllowed
            ContactsAccess.Unavailable -> Problem.Unavailable
            else -> if (isOn && readFailed) Problem.ReadFailed else null
        }

    /** The switch can be turned on: Android has not refused. It can always be turned off. */
    val canTurnOn: Boolean get() = access != ContactsAccess.Denied && access != ContactsAccess.Unavailable

    /** The cards are read and handed to the engine: allowed, and switched on. */
    val isReading: Boolean get() = access.canRead && isOn
}

/**
 * The phone's contacts, handed to the engine for suggestions, search and pictures, as on the
 * Mac and iOS (`SystemContacts.swift`): off until the user turns it on in Settings › Privacy &
 * Security, which is the only time Android is asked for access. While it is on and allowed,
 * the cards are read at launch, when the app is back in front and once the cards have settled
 * after a change. Turned off, or access taken away, the engine forgets them. Nothing is sent
 * anywhere. Used on the main thread.
 */
class SystemContacts(
    private val source: ContactSource,
    /** Where the switch is kept. */
    private val settings: DeviceSettings,
    /** Where a sync and the wait after a change run: the model's. */
    private val scope: () -> CoroutineScope,
    /** Waits [Long] ms; a test's waits on its own clock. */
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    /** Starts the switch where a demo or a test wants it; otherwise it is what [settings] keep. */
    isOn: Boolean? = null,
) {
    private val _state = MutableStateFlow(ContactsState(access = source.status(), isOn = isOn ?: settings.contactsOn))
    val state: StateFlow<ContactsState> = _state.asStateFlow()

    /** Told every change of [state] (the model mirrors it). */
    var published: (ContactsState) -> Unit = {}

    /** After a sync that changed the cards the engine keeps; `forgotten` when it has none now. */
    var changed: (forgotten: Boolean) -> Unit = {}

    private var host: EngineHost? = null
    private var myAddresses: Set<String> = emptySet()
    private var syncing: Job? = null
    /** Asked for while a sync ran: one more follows it, however many asked. */
    var syncAgain = false
        private set
    private var settling: Job? = null
    /** The engine forgot the cards since access went away, so it is not asked again. */
    private var isCleared = false
    /** The last set handed over, to tell whether a sync changed anything. */
    private var lastHanded: Int? = null

    private fun change(transform: (ContactsState) -> ContactsState) {
        _state.update(transform)
        published(_state.value)
    }

    /** The engine the cards go to, once it is open. */
    fun attach(host: EngineHost) {
        this.host = host
    }

    /** The accounts' addresses, which mark the user's own card. */
    fun use(myAddresses: List<String>) {
        this.myAddresses = myAddresses.map(::normalized).toSet()
    }

    /** Reads again what Android allows: it changes in the system's settings while the app is away. */
    fun refreshAccess() {
        val access = source.status()
        if (access != _state.value.access) change { it.copy(access = access) }
    }

    /**
     * The switch. On asks Android for access the first time (its question, nothing before),
     * and stays off when access is refused; off forgets the cards in the engine.
     */
    suspend fun setOn(on: Boolean) {
        if (on == _state.value.isOn) return
        refreshAccess()
        if (on) {
            if (!_state.value.canTurnOn) return
            if (_state.value.access == ContactsAccess.NotDetermined) {
                change { it.copy(isAsking = true) }
                try {
                    source.requestAccess()
                } finally {
                    change { it.copy(isAsking = false) }
                }
                refreshAccess()
                if (!_state.value.access.canRead) return
            }
        }
        change { it.copy(isOn = on, readFailed = false) }
        settings.contactsOn = on
        sync()
    }

    /** Try Again, after a read that failed. */
    suspend fun retry() {
        change { it.copy(readFailed = false) }
        sync()
    }

    /** Clear in Privacy & Security, or signing out of the last account: the engine forgets the cards and the switch goes off. */
    suspend fun reset() {
        change { it.copy(isOn = false, readFailed = false) }
        settings.contactsOn = false
        isCleared = false
        sync()
    }

    /** How many cards the engine keeps, when no sync this run has said yet. Disk. */
    suspend fun loadKept() {
        val host = host ?: return
        if (_state.value.kept != null) return
        val count = try {
            host.call { it.systemContactsCount() }
        } catch (_: MailError) {
            return
        }
        if (_state.value.kept == null) change { it.copy(kept = count.toInt()) }
    }

    /** Hands the engine the cards as they are now, or has it forget them when access is gone. A sync asked for while one runs follows it once. */
    suspend fun sync() {
        syncAgain = true
        (syncing ?: startSyncing()).join()
    }

    /** The cards changed: they are read once they have been quiet for [SETTLE_MS]. */
    fun storeChanged() {
        settling?.cancel()
        settling = scope().launch {
            sleep(SETTLE_MS)
            sync()
        }
    }

    /** Syncs, then follows the cards' changes until cancelled. Off, nothing is read and nothing is written. */
    suspend fun keepCurrent() {
        if (!_state.value.isOn) return
        val stop = source.watch { storeChanged() }
        try {
            sync()
            kotlinx.coroutines.awaitCancellation()
        } finally {
            stop()
            settling?.cancel()
        }
    }

    /** Returns once nothing waits or runs. */
    suspend fun settled() {
        while (true) {
            val waiting = settling?.takeIf { it.isActive }
            when {
                waiting != null -> waiting.join()
                syncing != null -> syncing?.join()
                else -> return
            }
        }
    }

    // Syncing

    private fun startSyncing(): Job {
        val job = scope().launch(start = CoroutineStart.LAZY) {
            change { it.copy(isSyncing = true) }
            try {
                while (syncAgain) {
                    syncAgain = false
                    syncOnce()
                }
            } finally {
                change { it.copy(isSyncing = false) }
                syncing = null
            }
        }
        syncing = job
        job.start()
        return job
    }

    private suspend fun syncOnce() {
        refreshAccess()
        val host = host ?: return
        if (!_state.value.isReading) {
            forget(host)
            return
        }
        val cards = try {
            source.cards(myAddresses).also { change { state -> state.copy(readFailed = false) } }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            change { it.copy(readFailed = true) }
            return
        }
        // Taken away or switched off during the read: these cards are no longer the app's to keep.
        refreshAccess()
        if (!_state.value.isReading) {
            forget(host)
            return
        }
        val count = try {
            host.call { it.setSystemContacts(cards) }
        } catch (_: MailError) {
            return
        }
        isCleared = false
        change { it.copy(kept = count.toInt()) }
        val handed = contentHash(cards)
        if (handed != lastHanded) {
            lastHanded = handed
            changed(false)
        }
    }

    private suspend fun forget(host: EngineHost) {
        if (isCleared) return
        try {
            host.call { it.clearSystemContacts() }
        } catch (_: MailError) {
            return
        }
        isCleared = true
        change { it.copy(kept = 0) }
        lastHanded = null
        changed(true)
    }

    companion object {
        /** How long the cards stay quiet after a change before they are read: changes come in bursts. */
        const val SETTLE_MS = 2_000L
        /** The engine keeps this many addresses of a card, in the card's order. */
        const val MOST_ADDRESSES = 10
        /** The engine keeps this many cards, and this many bytes of thumbnails in all. */
        const val MOST_CARDS = 50_000
        const val MOST_THUMBNAIL_BYTES = 64 * 1024 * 1024

        /** The cards' content as one number (their thumbnails by their bytes, not their arrays). */
        fun contentHash(cards: List<SystemContact>): Int = cards.fold(17) { hash, card ->
            31 * hash + listOf(card.identifier, card.name, card.given, card.family, card.nickname, card.organization, card.emails, card.isMe)
                .hashCode() + (card.thumbnail?.contentHashCode() ?: 0)
        }

        /** An address as the accounts' are compared with a card's. */
        fun normalized(address: String): String = address.trim().lowercase()

        /**
         * The card with its addresses trimmed, empty ones left out and the rest cut to
         * [MOST_ADDRESSES]; null when no address is left, as the engine has no use for it. The
         * user's own card is the one that has one of their accounts' addresses.
         */
        fun card(
            identifier: String,
            name: String,
            given: String,
            family: String,
            nickname: String,
            organization: String,
            emails: List<ContactEmail>,
            thumbnail: ByteArray?,
            myAddresses: Set<String>,
        ): SystemContact? {
            val addresses = emails.map { ContactEmail(it.address.trim(), it.label) }.filter { it.address.isNotEmpty() }.take(MOST_ADDRESSES)
            if (addresses.isEmpty()) return null
            return SystemContact(
                identifier = identifier, name = name, given = given, family = family, nickname = nickname,
                organization = organization, emails = addresses, thumbnail = thumbnail,
                isMe = addresses.any { normalized(it.address) in myAddresses },
            )
        }
    }
}
