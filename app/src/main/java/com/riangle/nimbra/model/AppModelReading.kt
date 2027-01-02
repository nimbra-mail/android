package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.ActionOutcome
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.EncryptionState
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MessageBin
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.EngineFunctions
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// Reading: a thread's messages, from the device when it keeps them, else from the server;
// when it counts as read; its files and remote images; the thread's own actions (Done,
// Trash, Move to Inbox) with their Undo. (iOS: AppModel+Reading.swift.)

/** The engine's free functions: the engine's own, or the sample's and the tests'. */
val AppModel.functions: EngineFunctions get() = host?.functions ?: EngineFunctions.Live

/**
 * Opens a thread: Preferences again, its messages (then its neighbours'), and marking it read
 * when `markReadAfterMs` says. Cancelled with the screen: a thread left before then is not
 * marked read.
 */
suspend fun AppModel.open(key: ThreadKey) {
    keptUnread.remove(key)
    noteRead(key)
    loadReadingOptions()
    coroutineScope {
        launch {
            loadMessages(key)
            prepareNeighbours(key)
        }
        markReadWhenDue(key)
    }
}

// Neighbours

/**
 * The threads just above and below [key] in the list it was opened from: the last mailbox
 * shown when it lists the thread, else the inbox, another listing, Search's results or the
 * account's snoozed ones.
 */
fun AppState.neighbours(key: ThreadKey): List<ThreadKey> {
    fun keys(listingKey: ListingKey): List<ThreadKey>? =
        listings[listingKey]?.threads?.map { ThreadKey(it.accountId ?: listingKey.accountId, it.id) }
    val lists = sequence {
        lastShown?.let { yield(keys(it)) }
        inboxKey?.let { yield(keys(it)) }
        for (listingKey in listings.keys) yield(keys(listingKey))
        yield(search.results.map { ThreadKey(it.accountId ?: key.accountId, it.id) })
        yield(snoozes[key.accountId]?.map { ThreadKey(it.accountId ?: key.accountId, it.threadId) })
    }
    val list = lists.filterNotNull().firstOrNull { key in it } ?: return emptyList()
    val index = list.indexOf(key)
    return listOf(index + 1, index - 1).filter { it in list.indices }.map { list[it] }
}

/**
 * A list came in front (the inbox, or a list in Mailboxes): an opened thread's neighbours are
 * read ahead from it first (iOS sets `lastShown` where it shows a list).
 */
fun AppModel.listShown(key: ListingKey?) {
    if (key != null && key != _state.value.lastShown) _state.update { it.copy(lastShown = key) }
}

/**
 * Reads the neighbours of an opened thread ahead, as the Mac fetches the threads on screen:
 * each one the device does not keep yet is read from the server and kept, so opening it next
 * is instant, also offline. They are not marked read, and nothing shown changes. One at a
 * time, one thread's worth; opening another thread cancels what is left.
 */
fun AppModel.prepareNeighbours(key: ThreadKey) {
    preparing?.cancel()
    preparing = keepAhead(_state.value.neighbours(key))
}

/**
 * Reads ahead the newest threads of the inbox shown, after a refresh: what came in is kept on
 * the device before it is opened, so opening it does not wait on the network. A refresh starts
 * it over.
 */
fun AppModel.readInboxAhead() {
    readingAhead?.cancel()
    val state = _state.value
    val inbox = state.inboxKey
    val newest = state.inboxListing?.threads.orEmpty().take(INBOX_READ_AHEAD)
        .map { ThreadKey(it.accountId ?: inbox?.accountId.orEmpty(), it.id) }
    readingAhead = keepAhead(newest)
}

/** How many of the inbox's newest threads are read ahead. */
internal const val INBOX_READ_AHEAD = 10

/**
 * Reads each thread the device does not keep yet from the server and keeps it, one at a time.
 * Not marked read, and nothing shown changes. A message listed on its own has nowhere to be kept,
 * and is left out. Null when there is nothing.
 */
private fun AppModel.keepAhead(keys: List<ThreadKey>): Job? {
    val ahead = keys.filter { it.accountId.isNotEmpty() && !it.isMessage && _state.value.opened[it]?.messages.isNullOrEmpty() }
    val host = host ?: return null
    if (ahead.isEmpty()) return null
    return work.launch {
        for (next in ahead) {
            if (!isActive) return@launch
            // Quietly: a failure (offline, gone) is for when it is opened.
            try {
                host.call { engine ->
                    if (engine.cachedThread(next.accountId, next.threadId) == null) engine.readThread(next.accountId, next.threadId)
                }
            } catch (error: MailError) {
                continue
            }
        }
    }
}

/** Preferences as reading follows them. Disk. */
internal suspend fun AppModel.loadReadingOptions() {
    val read = engine(null) { it.preferences() to it.markReadAfterMs() } ?: return
    keepPreferences(read.first) { it.copy(readingOptions = ReadingOptions.of(read.first, read.second)) }
}

/**
 * Marks an opened thread read at once, after the delay, or never, as Preferences say; not
 * when it was left (cancelled) or marked unread meanwhile.
 */
internal suspend fun AppModel.markReadWhenDue(key: ThreadKey) {
    val after = _state.value.readingOptions.markReadAfterMs ?: return
    if (after > 0) readingSleep(after)
    if (key in keptUnread) return
    markRead(key)
}

/** Mark as unread from the open thread: it stays unread while it is open. */
fun AppModel.keepUnread(key: ThreadKey) {
    keptUnread += key
    work.launch { markUnread(key) }
}

/**
 * Reads a thread's messages into `opened`: what the device keeps at once, else from the
 * server. Network when they are not kept. Offline, it waits for the network (at most
 * [READ_NETWORK_WAIT_MS]) and is read once more before saying so. A failure is shown in the
 * thread (`unreadable`, with the engine's words when it was not the connection:
 * `unreadableReasons`), not as a notice, and is read again once the connection is back
 * ([retryUnreadable]).
 */
suspend fun AppModel.loadMessages(key: ThreadKey) {
    val host = host ?: return
    if (_state.value.thread(key) == null) return
    _state.update { state ->
        // An open group's older one stays, also once the group is closed and forgotten.
        val older = if (state.opened[key] == null) state.foundCopies(key).values.firstOrNull() else null
        state.copy(
            unreadable = state.unreadable - key,
            unreadableReasons = state.unreadableReasons - key,
            opened = if (older == null) state.opened else state.opened + (key to OpenedThread(older)),
        )
    }
    // One already read stays as it is: a message's own is not kept, so offline it is still here.
    if (key.isMessage && _state.value.opened[key]?.messages?.isNotEmpty() == true) return
    val work: (MailEngine) -> MailThread = { it.threadOf(key) }
    // Why it failed, to show in place; none for the connection, which the thread says itself.
    var reason: Words? = null
    val read = try {
        host.call(work)
    } catch (error: MailError) {
        if (error == MailError.Offline) {
            // The network may be coming back (at launch, back in front): wait for it a while.
            withTimeoutOrNull(READ_NETWORK_WAIT_MS) { upkeep.network.available() }
            engine(key.accountId, work = work)
        } else {
            handle(error, key.accountId, report = false)
            reason = error.words
            null
        }
    }
    if (read == null || read.messages.isEmpty()) {
        _state.update { state ->
            if (!state.opened[key]?.messages.isNullOrEmpty()) return@update state
            state.copy(
                unreadable = state.unreadable + key,
                unreadableReasons = reason?.let { state.unreadableReasons + (key to it) } ?: (state.unreadableReasons - key),
            )
        }
        return
    }
    val bin = _state.value.bin(openedIn = key)
    _state.update { state ->
        val summary = state.opened[key] ?: state.thread(key)?.let { OpenedThread(it) } ?: return@update state
        val arranged = summary.arranged(read.messages, bin)
        val latest = arranged.messages.last()
        val row = arranged.row.copy(
            subject = protectedSubject(arranged.messages, arranged.row.subject),
            messageCount = arranged.messages.size.toUInt(),
            sender = latest.from.name,
            senderAddress = latest.from.address,
        )
        state.copy(opened = state.opened + (key to arranged.copy(row = row)))
    }
}

/** The longest an opened thread waits for the network to come back before it says it could not be loaded. */
internal const val READ_NETWORK_WAIT_MS = 10_000L

/** Reads again the threads that could not be loaded: the connection is back. */
suspend fun AppModel.retryUnreadable() {
    for (key in _state.value.unreadable) loadMessages(key)
}

// Showing a message

/** Whether a message shows its HTML in the web view (else the reader). */
fun AppState.showsOriginal(message: MailMessage): Boolean =
    message.html != null && readingOptions.originalView != (message.id in otherView)

/** Switches one message between its original formatting and the reader. */
fun AppModel.switchView(message: MailMessage) = _state.update {
    it.copy(otherView = if (message.id in it.otherView) it.otherView - message.id else it.otherView + message.id)
}

/**
 * Whether a message's remote images load: the original view follows Preferences (Load remote
 * images, or a sender whose images always load and whose message passed DMARC: the engine's
 * `imagesLoad`), the reader asks every time, as on the Mac. The user's own copies follow the
 * plain setting. "Load images" allows them for the session: the only way in Spam and Trash
 * ([isBinned]), and in a conversation with a message S/MIME decrypted ([isChangeable]) unless
 * its sender is listed and passed DMARC.
 */
fun AppState.loadsImages(message: MailMessage, thread: ThreadKey, functions: EngineFunctions): Boolean {
    if (message.id in imagesAllowed) return true
    if (!showsOriginal(message) || isBinned(message, thread)) return false
    val loadImages = readingOptions.loadImages && conversation(message, thread).none { it.isChangeable }
    if (message.ownCopy) return loadImages
    if (message.isChangeable && message.authenticity != Authenticity.PASS) return false
    val rule = (preferences ?: standardPreferences).copy(loadImages = loadImages, imagesFrom = readingOptions.imagesFrom)
    return functions.imagesLoad(rule, message.from.address, message.authenticity)
}

/**
 * Whether a message is in Spam or Trash, or its conversation in Spam, wherever it is open (a
 * search finds it too): an image loading there tells a spammer that someone reads the address.
 * Trash counts because spam is deleted into it. A conversation with only some message deleted
 * is not, but that message is.
 */
fun AppState.isBinned(message: MailMessage, thread: ThreadKey): Boolean =
    message.bin != null || conversation(message, thread).any { it.bin == MessageBin.SPAM } || isListedOnlyInBins(thread)

/** A message with the others of its conversation, those set aside too. */
private fun AppState.conversation(message: MailMessage, thread: ThreadKey): List<MailMessage> =
    listOf(message) + opened[thread]?.let { it.messages + it.aside }.orEmpty()

/**
 * Whether every list a thread is in is a Trash or a Spam: for messages that do not say where
 * they are (kept before they did, or a shared mailbox's, whose folders are its own).
 */
private fun AppState.isListedOnlyInBins(key: ThreadKey): Boolean {
    val lists = listingsOf(key)
    return lists.isNotEmpty() && lists.all { binOf(actsAs(it)) != null }
}

// Images in the reader

/**
 * Whether the reader shows a conversation's images: as its strip last chose, else as Settings
 * says (`readerImages`), as on the Mac.
 */
fun AppState.readerImagesShown(thread: ThreadKey): Boolean = readingOptions.readerImages != (thread in readerImagesFlipped)

/** Show images, or Hide images, for one conversation in the reader; back to Settings' way, nothing is kept. */
fun AppModel.flipReaderImages(thread: ThreadKey) = _state.update {
    it.copy(readerImagesFlipped = if (thread in it.readerImagesFlipped) it.readerImagesFlipped - thread else it.readerImagesFlipped + thread)
}

/**
 * Whether a message in the reader loads its remote images: as [loadsImages] says, and also
 * once its conversation's images were asked for with Settings' off (asking for them is asking
 * for them to load). Never while they are left out.
 */
fun AppState.readerLoadsImages(message: MailMessage, thread: ThreadKey, functions: EngineFunctions): Boolean {
    if (!readerImagesShown(thread)) return false
    return loadsImages(message, thread, functions) || !readingOptions.readerImages
}

/** "Load images": this message's remote images, for the session. */
fun AppModel.allowImages(message: MailMessage) = _state.update { it.copy(imagesAllowed = it.imagesAllowed + message.id) }

/**
 * What "Always from" adds to the senders whose images always load for this message: its
 * address, and its domain. Empty unless the message passed DMARC (a forged sender is never
 * trusted), is someone else's, is not in Spam or Trash (where the list loads nothing), and its
 * sender is not listed already.
 */
fun AppState.alwaysLoadChoices(message: MailMessage, thread: ThreadKey, functions: EngineFunctions): List<ImagesSource> {
    if (message.authenticity != Authenticity.PASS || message.ownCopy || isBinned(message, thread) ||
        functions.imagesListed(readingOptions.imagesFrom, message.from.address)
    ) {
        return emptyList()
    }
    return listOf(false, true).mapNotNull { wholeDomain ->
        functions.imagesEntry(message.from.address, wholeDomain)?.let { ImagesSource(it, wholeDomain) }
    }
}

/**
 * Always loads remote images from the message's sender or their domain: added to Preferences
 * (read again first, so nothing else changes), and the message's load at once.
 */
fun AppModel.alwaysLoadImages(source: ImagesSource, message: MailMessage, thread: ThreadKey) {
    if (source !in _state.value.alwaysLoadChoices(message, thread, functions)) return
    allowImages(message)
    work.launch {
        val preferences = loadPreferences() ?: return@launch
        if (source.entry in preferences.imagesFrom) return@launch
        val kept = setPreferences(preferences.copy(imagesFrom = preferences.imagesFrom + source.entry)) ?: return@launch
        _state.update { it.copy(readingOptions = it.readingOptions.copy(imagesFrom = kept.imagesFrom)) }
    }
}

/**
 * One remote image, through the engine (https on a public host only), kept for the session.
 * Network. Null when it cannot be had. Safe from any thread (the mail view asks from its own).
 */
suspend fun AppModel.remoteImage(url: String): ByteArray? {
    synchronized(remoteImages) { remoteImages[url] }?.let { return it }
    val data = engine(null) { functions.fetchRemoteImage(url) } ?: return null
    synchronized(remoteImages) {
        // A session's worth: an inbox of newsletters, not every image ever shown.
        if (remoteImages.size >= REMOTE_IMAGES_KEPT) remoteImages.clear()
        remoteImages[url] = data
    }
    return data
}

private const val REMOTE_IMAGES_KEPT = 200

// Files

/**
 * Downloads an attachment for opening and sharing: into a protected file of its own
 * ([AttachmentFiles]), or for an encrypted message kept in memory only ([SealedFiles]). Network. Null when it failed (said in a notice).
 */
suspend fun AppModel.attachmentFile(attachment: AttachmentInfo, key: ThreadKey): HandedFile? {
    val data = engine(key.accountId, report = true) {
        it.downloadAttachment(key.accountId, attachment.messageId, attachment.attachmentId)
    } ?: return null
    reached(key.accountId)
    val files = files ?: return null
    // Anything but a message known to have come in the clear stays off the disk.
    val message = _state.value.opened[key]?.withAside?.messages?.firstOrNull { it.messageId == attachment.messageId }
    if (message == null || (message.security?.encryption ?: EncryptionState.NONE) != EncryptionState.NONE) {
        return SealedFiles.keep(data, attachment.name, files.fallbackName, key)
    }
    return try {
        HandedFile.OnDisk(withContext(Dispatchers.IO) { files.write(data, attachment.name, key) })
    } catch (error: IOException) {
        _state.update { it.copy(alert = MailError.Worded(R.string.attachment_not_opened)) }
        null
    }
}

/** Removes the files written for a thread: it was left. */
fun AppModel.removeAttachmentFiles(key: ThreadKey) {
    SealedFiles.remove(key)
    val files = files ?: return
    work.launch(Dispatchers.IO) { files.remove(key) }
}

// Actions from the thread

/** A thread taken out of the listings by an action, and how to put it back. */
data class Removal(
    val key: ThreadKey,
    /** The engine's inverse (`undoAction`): Undo after Done is Move to Inbox. */
    val inverse: ThreadAction,
    /** Where it was listed, to show it there again at once. */
    val places: List<Place>,
    /** It waited for an answer in Gatekeeper: back, it does again once looked up. */
    val waited: Boolean = false,
    /** The groups whose search had it. */
    val found: Map<SenderGroupRef, ThreadRow> = emptyMap(),
) {
    data class Place(val listing: ListingKey, val index: Int, val row: ThreadRow)
}

/** Done from the open thread or a swipe: archived, with Undo. */
suspend fun AppModel.markDoneFromThread(key: ThreadKey): Removal? = removeUndoably(key, ThreadAction.DONE, Toast.What.MarkedDone)

/** Moves a thread to Trash, with Undo; it leaves the open mailbox. */
suspend fun AppModel.trash(key: ThreadKey): Removal? = removeUndoably(key, ThreadAction.TRASH, Toast.What.MovedToTrash)

/** Reports a thread as spam, with Undo (Not spam); it leaves the open mailbox. Network. */
suspend fun AppModel.reportSpam(key: ThreadKey): Removal? = removeUndoably(key, ThreadAction.SPAM, Toast.What.ReportedSpam)

/** Whether a thread can be reported as spam where it is: not from Spam or Trash. */
fun AppState.canReportSpam(key: ThreadKey): Boolean {
    val place = outsideInbox(key)
    return place != Mailbox.Spam && place != Mailbox.Trash
}

/**
 * Whether a row is [key]'s thread: a merged listing's rows and Search's results carry their
 * account; another listing's rows are its account's ([listing]).
 */
internal fun ThreadRow.isThread(key: ThreadKey, listing: ListingKey?): Boolean =
    id == key.threadId && (accountId ?: listing?.accountId) == key.accountId

/** The lists the thread is shown in: those that have it, and those where a sender's group found it. */
internal fun AppState.listingsOf(key: ThreadKey): List<ListingKey> {
    val listed = listings.filter { (listing, value) -> value.threads.any { it.isThread(key, listing) } }.keys
    return (listed + foundCopies(key).keys.map { it.key }).toList()
}

/** Whether the thread is listed in an inbox (its account's, a split category, or every account's). */
fun AppState.isListedInInbox(key: ThreadKey): Boolean = listingsOf(key).any { actsAs(it).isInboxLike }

/**
 * Which messages a thread shows where it is open: in Trash only those in Trash, in Spam only
 * those in Spam, anywhere else neither ([OpenedThread.arranged]).
 */
fun AppState.bin(openedIn: ThreadKey): MessageBin? {
    // None of a shared mailbox's messages is binned, in its own Trash and Spam either.
    if (sharedGroup(openedIn) != null) return null
    return when (outsideInbox(openedIn)) {
        Mailbox.Trash -> MessageBin.TRASH
        Mailbox.Spam -> MessageBin.SPAM
        else -> null
    }
}

/**
 * The mailbox a thread is listed in, other than an inbox, Starred or a split category:
 * where Move to Inbox applies. Null when it is in an inbox.
 */
fun AppState.outsideInbox(key: ThreadKey): Mailbox? {
    val boxes = listingsOf(key).map(::actsAs)
    if (boxes.any { it.isInboxLike }) return null
    return boxes.firstOrNull { it != Mailbox.Starred && it != Mailbox.Important }
}

/**
 * Back into the inbox with the engine's own move, as the Mac does: restored from Trash, not
 * spam from Spam, else out of the archive. The thread leaves only the list it was moved out of
 * (Trash, Spam or Done); an inbox, Starred or a label keeps it. Undo puts it back there.
 */
suspend fun AppModel.moveToInbox(key: ThreadKey): Removal? {
    val state = _state.value
    val from = state.outsideInbox(key) ?: state.source(key)
    val action = when (from) {
        Mailbox.Trash -> ThreadAction.UNTRASH
        Mailbox.Spam -> ThreadAction.NOT_SPAM
        else -> ThreadAction.MOVE_TO_INBOX
    }
    val leaves = from.takeIf { it == Mailbox.Trash || it == Mailbox.Spam || it == Mailbox.Done }
    fun isLeft(listing: ListingKey) = listing.accountId == key.accountId && state.actsAs(listing) == leaves
    val places = state.listings.mapNotNull { (listing, value) ->
        if (!isLeft(listing)) return@mapNotNull null
        val index = value.threads.indexOfFirst { it.isThread(key, listing) }
        if (index < 0) null else Removal.Place(listing, index, value.threads[index])
    }
    val found = state.foundCopies(key).filterKeys { isLeft(it.key) }
    val before = state.listings
    // Back in the inbox: no longer kept out of it, only out of where it now left.
    forgetLeft(key)
    _state.update { now ->
        now.copy(
            listings = places.fold(now.listings) { listings, place ->
                val listing = listings[place.listing] ?: return@fold listings
                listings + (place.listing to listing.copy(threads = listing.threads.filterNot { it.isThread(key, place.listing) }))
            },
            // A result found in Trash or Spam stays in Search, and says where it is now.
            search = now.search.copy(results = now.search.results.map { row ->
                if (row.isThread(key, null)) row.copy(labels = (row.labels - "TRASH" - "SPAM" + "INBOX").distinct()) else row
            }),
        )
    }
    noteLeft(key, places.map { it.listing } + leaveFound(setOf(key), ::isLeft)[key].orEmpty())
    val outcome = engine(key.accountId, report = true) { it.moveToInbox(key.accountId, key.threadId, from) }
    when (outcome) {
        null -> {
            _state.update { now ->
                val result = state.search.results.firstOrNull { it.isThread(key, null) }
                now.givingBack(key, found).copy(
                    listings = before,
                    search = now.search.copy(results = now.search.results.map { if (result != null && it.isThread(key, null)) result else it }),
                )
            }
            forgetLeft(key)
            return null
        }
        ActionOutcome.DONE -> reached(key.accountId)
        // Offline: it waits on the device and is made once the server can be reached.
        ActionOutcome.QUEUED -> _state.update { it.copy(isOffline = true) }
    }
    if (outcome == ActionOutcome.DONE) loadCachedCounts(key.accountId)
    val inverse = functions.undoAction(action) ?: return null
    val removal = Removal(key, inverse, places, found = found)
    show(Toast(if (from == Mailbox.Trash) Toast.What.Restored else Toast.What.MovedToInbox)) { undo(removal) }
    return removal
}

/**
 * Applies an action that takes the thread out, then offers Undo in a toast, as the Mac does.
 * Null when the engine refused it or it has no inverse.
 */
private suspend fun AppModel.removeUndoably(key: ThreadKey, action: ThreadAction, what: Toast.What): Removal? {
    val places = _state.value.listings.mapNotNull { (listing, value) ->
        val index = value.threads.indexOfFirst { it.isThread(key, listing) }
        if (index < 0) null else Removal.Place(listing, index, value.threads[index])
    }
    val waited = _state.value.waitingRow(key) != null
    val found = _state.value.foundCopies(key)
    act(key, action, removes = true) ?: return null
    val inverse = functions.undoAction(action) ?: return null
    val removal = Removal(key, inverse, places, waited, found)
    show(Toast(what)) { undo(removal) }
    return removal
}

/**
 * Undo: the thread is listed where it was at once, and the engine makes the inverse (queued
 * while offline). Refused, it is taken out again.
 */
suspend fun AppModel.undo(removal: Removal) {
    // Back where it was: no longer kept out of there, whatever the inverse is (AppModelLeft).
    forgetLeft(removal.key)
    _state.update { state ->
        state.givingBack(removal.key, removal.found).copy(listings = removal.places.fold(state.listings) { listings, place ->
            val listing = listings[place.listing] ?: return@fold listings
            if (listing.threads.any { it.isThread(removal.key, place.listing) }) return@fold listings
            val threads = listing.threads.toMutableList().apply { add(minOf(place.index, size), place.row) }
            listings + (place.listing to listing.copy(threads = threads))
        })
    }
    if (act(removal.key, removal.inverse) == null) remove(removal.key) else if (removal.waited) checkWaiting(removal.key.accountId)
}
