package com.riangle.nimbra.model

import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

// What Search shows before anything is typed (SearchHub), from the lists and the threads this
// phone keeps, then the little it is missing from the server (iOS: AppModel+SearchHub.swift).

/** The most of each shelf. */
internal const val HUB_PEOPLE = 24
internal const val HUB_CROWD = 6
internal const val HUB_FILES = 60
internal const val HUB_DRAFTS = 20
internal const val READ_MAIL_KEPT = 20

/** How many of the newest threads with files are looked into, and how many of those not kept yet are read ahead. */
internal const val HUB_FILE_THREADS = 40
internal const val HUB_READ_AHEAD = 6

/** The shelves of the accounts searched; none while they are still another's. */
val AppState.shownHub: SearchHub get() = if (searchHub.accounts == searchedAccounts) searchHub else SearchHub()

/**
 * Fills the hub as Search opens, for the accounts searched: from the phone at once, then what
 * it lacked. Disk, then network.
 */
suspend fun AppModel.loadSearchHub() {
    val accounts = _state.value.searchedAccounts
    // Another account's shelves never show while its own are read.
    if (_state.value.searchHub.accounts != accounts) _state.update { it.copy(searchHub = SearchHub(accounts)) }
    val epoch = hubEpoch
    // The same accounts, and no mail cleared since.
    fun isCurrent() = epoch == hubEpoch && _state.value.searchHub.accounts == accounts
    loadReadMail()
    val (hub, missing) = coroutineScope {
        val people = async { hubPeople(accounts) }
        val drafts = async { hubDrafts(accounts) }
        val kept = async { keptFiles(accounts) }
        val read = async { readThreads(accounts) }
        val (files, missing) = kept.await()
        SearchHub(accounts, people.await(), files, drafts.await(), read.await()) to missing
    }
    if (!isCurrent()) return
    _state.update { it.copy(searchHub = hub) }
    val (more, wrote) = coroutineScope {
        launch { loadReadRows(accounts, epoch) }
        val ahead = async { readFilesAhead(missing, epoch) }
        val sent = async { refreshSentAndDone(accounts, epoch) }
        ahead.await() to sent.await()
    }
    if (!isCurrent()) return
    val people = if (wrote) hubPeople(accounts) else null
    val files = if (more) keptFiles(accounts).first else null
    val read = readThreads(accounts)
    if (!isCurrent()) return
    _state.update { state ->
        val now = state.searchHub
        state.copy(searchHub = now.copy(people = people ?: now.people, files = files ?: now.files, read = read))
    }
}

/**
 * Asks a server for the hub, quietly: a failure is for when the mail itself is opened. Null
 * when it failed, or when there is no reason left to ask. Network.
 */
private suspend fun <T : Any> AppModel.askForHub(epoch: Int, ask: (MailEngine) -> T): T? {
    val host = host ?: return null
    val state = _state.value
    if (epoch != hubEpoch || state.isOffline || !state.hasNetwork) return null
    // On its own, so clearing the mail can wait for what is already asked (stopSearchHub).
    val call: Deferred<T?> = work.async {
        try {
            host.call(ask)
        } catch (_: MailError) {
            null
        }
    }
    hubCalls += call
    call.invokeOnCompletion { work.launch { hubCalls -= call } }
    return try {
        call.await()
    } catch (cancelled: CancellationException) {
        // Its mail is being cleared, or Search closed.
        currentCoroutineContext().ensureActive()
        null
    }
}

/**
 * Before mail kept here is erased: nothing more is asked, and what was asked has ended, so
 * none of it is written again after.
 */
internal suspend fun AppModel.stopSearchHub() {
    hubEpoch++
    _state.update { it.copy(searchHub = SearchHub()) }
    // Cancelled, a call waiting for a busy server gives up; one under way is waited for.
    val calls = hubCalls.toList()
    calls.forEach { it.cancel() }
    calls.joinAll()
}

/** Whether a list is Trash or Spam, a shared mailbox's too. */
internal fun AppState.isBin(key: ListingKey): Boolean = binOf(actsAs(key)) != null

/** Mail the shelves never show: in Trash or Spam, or waiting in Gatekeeper. */
private fun AppState.isHeldBack(row: ThreadRow): Boolean = row.isInBin || waitingRow(row.key) != null

/** Whether the row says its thread is in Trash or Spam. */
internal val ThreadRow.isInBin: Boolean get() = place == Mailbox.Trash || place == Mailbox.Spam

/** The rows of the lists [picks] picks, each with its account, those of [accounts] only. */
private fun AppState.listedRows(accounts: List<String>, picks: (ListingKey) -> Boolean): List<ThreadRow> =
    listings.entries.filter { picks(it.key) }
        .flatMap { (key, listing) -> listing.threads.map { if (it.accountId == null) it.copy(accountId = key.accountId) else it } }
        .filter { it.accountId in accounts }

/** A mailbox's threads, as listed or as the phone keeps them. Disk. */
private suspend fun AppModel.listed(mailbox: Mailbox, accountId: String): List<ThreadRow> {
    val rows = _state.value.listings[ListingKey(accountId, mailbox)]?.threads
        ?: engine(null) { it.cachedThreads(accountId, mailbox) }.orEmpty()
    return rows.map { it.copy(accountId = accountId) }
}

// People

/**
 * The people the user writes to, whoever they exchanged mail with last first: a shop or a robot
 * is never answered. Before any mail was sent, those the mail is from most. Disk.
 */
private suspend fun AppModel.hubPeople(accounts: List<String>): List<FoundPerson> {
    val met = mutableMapOf<String, Pair<String, Long>>()
    val sent = accounts.flatMap { listed(Mailbox.Sent, it) }
    val state = _state.value
    for (row in sent) {
        val people = row.recipients.map { it.name to it.address }.ifEmpty { listOf(row.sender to row.senderAddress.orEmpty()) }
        // A mail to a crowd says little about each.
        if (people.size > HUB_CROWD) continue
        for ((name, address) in people) {
            if (address.isEmpty() || state.isOwnAddress(address) || isMachine(address)) continue
            val known = met[address.lowercase()]
            met[address.lowercase()] = (known?.first?.ifEmpty { null } ?: name) to maxOf(known?.second ?: 0, row.timestampMs)
        }
    }
    if (met.isEmpty()) return familiarPeople(accounts, HUB_PEOPLE)
    for (row in state.listedRows(accounts) { !state.isBin(it) }) {
        val address = row.senderAddress?.lowercase() ?: continue
        val (name, last) = met[address] ?: continue
        met[address] = name.ifEmpty { row.sender } to maxOf(last, row.timestampMs)
    }
    return met.entries.sortedWith(compareByDescending<Map.Entry<String, Pair<String, Long>>> { it.value.second }.thenBy { it.key })
        .take(HUB_PEOPLE)
        .map { (address, person) -> FoundPerson(person.first, address, "", false) }
}

/**
 * Brings Sent and Done up to date once a run for each account: the people written to and the
 * mail read are there although neither was ever opened. Whether any came. Network.
 */
private suspend fun AppModel.refreshSentAndDone(accounts: List<String>, epoch: Int): Boolean {
    var came = false
    for (account in accounts) {
        // Taken before it is asked: Search opened again meanwhile does not ask too.
        if (!sentAsked.add(account)) continue
        var isWhole = false
        try {
            isWhole = listOf(Mailbox.Sent, Mailbox.Done).map { mailbox ->
                (askForHub(epoch) { it.refreshMailbox(account, mailbox) } != null).also { if (it) came = true }
            }.all { it }
        } finally {
            // Asked again the next time Search opens.
            if (!isWhole) sentAsked -= account
        }
    }
    return came
}

private val machines = listOf("noreply", "donotreply", "unsubscribe", "notification", "bounce", "newsletter")

/** An address that answers for a machine: Unsubscribe and the replies of a site write to them. */
internal fun isMachine(address: String): Boolean {
    val local = address.lowercase().substringBefore('@').filter { it !in "-_." }
    return local.startsWith("reply+") || local.length > 40 || machines.any { it in local }
}

// Files

/**
 * The files of the newest threads that have some, newest first, and the threads of those the
 * phone does not keep. Disk.
 */
private suspend fun AppModel.keptFiles(accounts: List<String>): Pair<List<FoundFile>, List<ThreadKey>> {
    val state = _state.value
    val threads = state.listedRows(accounts) { it.mailbox != Mailbox.Drafts && !state.isBin(it) }
        // A message listed on its own is not kept.
        .filter { it.hasAttachments == true && !it.key.isMessage && !state.isHeldBack(it) }
        .distinctBy { it.key }
        .sortedByDescending { it.timestampMs }
        .take(HUB_FILE_THREADS)
    if (threads.isEmpty()) return emptyList<FoundFile>() to emptyList()
    val functions = functions
    val read = engine(null) { engine ->
        threads.map { row ->
            val kept = try {
                engine.cachedThread(row.key.accountId, row.id)
            } catch (_: Exception) {
                null
            }
            kept?.let { FoundFile.of(it.messages, row.key, row.subject, functions) }
        }
    } ?: return emptyList<FoundFile>() to emptyList()
    // The same file sent back and forth in a conversation is one.
    val files = read.filterNotNull().flatten()
        .sortedByDescending { it.timestampMs }
        .distinctBy { it.thread to it.attachment.name }
        .take(HUB_FILES)
    return files to threads.filterIndexed { index, _ -> read[index] == null }.map { it.key }
}

/**
 * Reads the newest threads with files the phone does not keep yet, as `keepAhead` does for the
 * inbox: not marked read. Whether any came. Network.
 */
private suspend fun AppModel.readFilesAhead(missing: List<ThreadKey>, epoch: Int): Boolean =
    missing.take(HUB_READ_AHEAD).map { key -> askForHub(epoch) { it.readThread(key.accountId, key.threadId) } != null }.any { it }

// Drafts

/** The drafts of the accounts, newest first, as listed or as the phone keeps them. Disk. */
private suspend fun AppModel.hubDrafts(accounts: List<String>): List<ThreadRow> =
    accounts.flatMap { listed(Mailbox.Drafts, it) }.distinctBy { it.key }.sortedByDescending { it.timestampMs }.take(HUB_DRAFTS)

// Mail read last

/** The mail read last, newest first: read from the disk once. Disk. */
internal suspend fun AppModel.loadReadMail(): List<ReadMail> = searchTurn.withLock { readMailLoaded() }

private suspend fun AppModel.readMailLoaded(): List<ReadMail> =
    readMail ?: searchLists?.read?.load().orEmpty().also { readMail = it }

/**
 * An opened thread goes first in the mail read last: its ids and the time, nothing of what it
 * says. Not one that waits in Gatekeeper, which stays there. Disk.
 */
internal fun AppModel.noteRead(key: ThreadKey) {
    if (_state.value.waitingRow(key) != null) return
    val read = ReadMail(key.accountId, key.threadId, now())
    work.launch {
        searchTurn.withLock {
            keepReadMail((listOf(read) + readMailLoaded().filterNot { it.key == key }).take(READ_MAIL_KEPT))
        }
    }
}

/** Forgets the mail read last, of one account or (null) of all: with the mail kept here. Disk. */
internal suspend fun AppModel.forgetReadMail(accountId: String? = null) {
    hubEpoch++
    fun isGone(id: String) = accountId == null || id == accountId
    readRows.keys.removeAll { isGone(it.accountId) }
    sentAsked.removeAll(::isGone)
    _state.update { it.copy(searchHub = SearchHub()) }
    searchTurn.withLock { keepReadMail(readMailLoaded().filterNot { isGone(it.account) }) }
}

private suspend fun AppModel.keepReadMail(read: List<ReadMail>) {
    readMail = read
    searchLists?.read?.save(read)
}

/**
 * The mail read last with its rows, where they are known; not what is in Trash or Spam. Then
 * the read mail of the inbox and Done, by its own date: what was read before, or elsewhere. Disk.
 */
private suspend fun AppModel.readThreads(accounts: List<String>): List<ReadThread> {
    val done = accounts.flatMap { listed(Mailbox.Done, it) }
    val read = loadReadMail()
    val state = _state.value
    val opened = read.filter { it.account in accounts }.mapNotNull { mail ->
        val row = hubRow(mail.key) ?: return@mapNotNull null
        if (state.isHeldBack(row) || state.listingsOf(mail.key).any(state::isBin)) null else ReadThread(row, mail.at)
    }
    val seen = opened.map { it.key }.toMutableSet()
    val others = (state.listedRows(accounts) { it.mailbox.isInboxLike } + done)
        .filter { !it.unread && "DRAFT" !in it.labels && !state.isHeldBack(it) && seen.add(it.key) }
        .sortedByDescending { it.timestampMs }
        .take((READ_MAIL_KEPT - opened.size).coerceAtLeast(0))
    return opened + others.map { ReadThread(it, it.timestampMs) }
}

/**
 * The row of a thread as the lists have it. Never the opened copy of an encrypted one, whose
 * subject shows only where it is open.
 */
private fun AppModel.hubRow(key: ThreadKey): ThreadRow? {
    val state = _state.value
    val row = state.row(key) ?: readRows[key]
        ?: state.opened[key]?.takeIf { !it.hidesSubject }?.row
    return row?.copy(accountId = key.accountId)
}

/** Whether a message's encryption hid the subject it is opened with. */
internal val OpenedThread.hidesSubject: Boolean get() = withAside.messages.any { !it.protectedSubject.isNullOrBlank() }

/**
 * Before a shelf's thread is opened: one no list has (read long ago, or in Done) is known by
 * its row, which the reader starts from. Memory.
 */
fun AppModel.prepareToOpen(key: ThreadKey) {
    val state = _state.value
    if (state.thread(key) != null) return
    val row = readRows[key] ?: state.searchHub.read.firstOrNull { it.key == key }?.row
        ?: state.searchHub.files.firstOrNull { it.thread == key }?.let { hubRow(key) } ?: return
    _state.update { it.copy(opened = it.opened + (key to OpenedThread(row))) }
}

/**
 * Asks the server for the rows of the mail read last that no list here has; one that is gone is
 * left out. Network.
 */
private suspend fun AppModel.loadReadRows(accounts: List<String>, epoch: Int) {
    val unknown = loadReadMail().map { it.key }.filter { it.accountId in accounts && hubRow(it) == null }
    for ((account, keys) in unknown.groupBy { it.accountId }) {
        val rows = askForHub(epoch) { it.threadSummaries(account, keys.map { key -> key.threadId }) } ?: continue
        if (epoch != hubEpoch) return
        keys.zip(rows).forEach { (key, row) -> if (row != null) readRows[key] = row.copy(accountId = account) }
    }
}
