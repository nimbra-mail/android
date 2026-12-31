package com.riangle.nimbra.model

import com.riangle.nimbra.core.GroupOptions
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.flow.update

// Group mail by sender: each list's groups, and what an open group holds, its sender's older
// mail included. (iOS: AppModel+SenderGroups.swift.)

val AppState.groupsBySender: Boolean get() = preferences?.groupBySender == true

/** What a list's groups depend on besides its conversations. */
internal fun AppState.groupOptions(key: ListingKey): GroupOptions {
    val isInbox = key == inboxKey
    return GroupOptions(
        unreadOnly = isInbox && inboxFilter == InboxFilter.Unread,
        // Only the Inbox lists the starred first.
        starredApart = isInbox && inboxType == InboxType.StarredFirst,
    )
}

/** The conversations the list [key] shows, before grouping. */
fun AppState.shownThreads(key: ListingKey): List<ThreadRow> {
    val threads = listings[key]?.threads.orEmpty()
    return if (key == inboxKey) inboxFilter.apply(threads) else threads
}

/** What open groups found beyond what [key] lists. */
private fun AppState.foundMail(key: ListingKey): List<ThreadRow> =
    groupSearches.entries.filter { it.key.key == key }.flatMap { it.value.found }

/** The thread as each group's search has it. */
internal fun AppState.foundCopies(key: ThreadKey): Map<SenderGroupRef, ThreadRow> =
    groupSearches.mapNotNull { (ref, search) -> search.found.firstOrNull { it.isThread(key, ref.key) }?.let { ref to it } }.toMap()

/**
 * Back in the groups that found it, as it was. Only the thread: a search may have gone on
 * meanwhile, and one forgotten since stays so.
 */
internal fun AppState.givingBack(key: ThreadKey, copies: Map<SenderGroupRef, ThreadRow>): AppState =
    copy(groupSearches = groupSearches.mapValues { (ref, search) ->
        val row = copies[ref] ?: return@mapValues search
        val at = search.found.indexOfFirst { it.isThread(key, ref.key) }
        search.copy(found = if (at < 0) search.found + row else search.found.toMutableList().apply { set(at, row) })
    })

/** The groups of [threads], as [key] lists them. */
fun AppState.senderGroups(key: ListingKey, threads: List<ThreadRow> = shownThreads(key)): List<SenderThreads> {
    if (!groupsBySender) return emptyList()
    val grouper = grouper ?: return emptyList()
    return grouper.groups(key, GroupInput(threads, foundMail(key), groupOptions(key)))
}

/** The list's rows: its conversations, a group's standing as one row. */
fun AppState.entries(key: ListingKey, threads: List<ThreadRow> = shownThreads(key)): List<ListEntry> {
    if (!groupsBySender) return threads.map(ListEntry::Conversation)
    return listEntries(threads, senderGroups(key, threads), hasMore = listings[key]?.nextPage != null, account = key.accountId)
}

/** The open group's conversations, newest first. One left stays listed, though the engine groups two or more. */
fun AppState.members(sender: String, key: ListingKey, previous: List<ThreadRow> = emptyList()): List<ThreadRow> {
    val shown = shownThreads(key)
    senderGroups(key, shown).firstOrNull { it.sender == sender }?.let { return it.threads }
    fun at(row: ThreadRow) = ThreadKey(row.accountId ?: key.accountId, row.id)
    val older = foundMail(key).let { if (key == inboxKey) inboxFilter.apply(it) else it }
    val current = (shown + older).asReversed().associateBy(::at)
    return previous.mapNotNull { current[at(it)] }
}

/** Whom a group is with, as its conversations name them. */
fun groupPerson(sender: String, threads: List<ThreadRow>): Person {
    val matching = threads.asSequence()
        .flatMap { it.senders + it.recipients + listOfNotNull(it.senderAddress?.let { address -> Person(it.sender, address) }) }
        .filter { it.address.equals(sender, ignoreCase = true) }
    return matching.firstOrNull { it.name.isNotEmpty() && it.name != it.address } ?: matching.firstOrNull() ?: Person(sender, sender)
}

/** The accounts whose mailbox may hold mail the list [key] has not loaded. */
private fun AppState.accountsToAsk(key: ListingKey): List<String> {
    val listing = listings[key] ?: return emptyList()
    // A list not heard from since launch may have more than it keeps.
    if (listing.nextPage == null && listing.isFresh) return emptyList()
    return if (key.isEveryAccount) accountsWith(key.mailbox) else listOf(key.accountId)
}

/** Whether the group's sender may have more mail than is shown: its count ends in "+". */
fun AppState.hasOlderMail(ref: SenderGroupRef): Boolean {
    // One made under the inbox's other filter says nothing about this one: it starts again.
    groupSearches[ref]?.takeIf { it.unreadOnly == groupOptions(ref.key).unreadOnly }?.let { return it.ask.isNotEmpty() }
    return ref !in wholeGroups && accountsToAsk(ref.key).isNotEmpty()
}

/** Whether the open group goes back to the list once it is empty: nothing more is coming by itself, nor back. */
fun AppState.leavesWhenEmpty(ref: SenderGroupRef): Boolean {
    val search = groupSearches[ref]
    // Offline, or every account resting.
    val stalled = search != null && !search.isLoading && search.next == null
    return deletingForever == 0 && (!hasOlderMail(ref) || stalled)
}

fun AppModel.openSenderGroup(ref: SenderGroupRef) = _state.update { it.copy(openGroup = ref, openGroupRows = emptyList()) }

/** What the open group of [ref] lists now; emptied by a deletion, it keeps its rows until that is answered. */
fun AppModel.keepGroupRows(ref: SenderGroupRef, rows: List<ThreadRow>) = _state.update {
    if (it.openGroup != ref || (rows.isEmpty() && it.deletingForever > 0)) it else it.copy(openGroupRows = rows)
}

/** Back in the list: a search still under way no longer counts. */
fun AppModel.closeSenderGroup(key: ListingKey) {
    val ref = _state.value.openGroup?.takeIf { it.key == key } ?: return
    _state.update { state ->
        state.copy(
            openGroup = null,
            openGroupRows = emptyList(),
            selection = state.selection?.takeIf { it.sender == null },
        )
    }
    updateSearch(ref) { it.copy(token = ++groupTokens, isLoading = false) }
}

/** The Inbox lists another inbox than [before] now: a group left open in that one closes. */
internal fun AppModel.closeGroupOfInboxLeft(before: ListingKey?) {
    if (before != null && before != _state.value.inboxKey) closeSenderGroup(before)
}

private fun AppModel.updateSearch(ref: SenderGroupRef, change: (SenderGroupSearch) -> SenderGroupSearch) = _state.update { state ->
    val search = state.groupSearches[ref] ?: return@update state
    state.copy(groupSearches = state.groupSearches + (ref to change(search)))
}

/** A mail check of [key]: what closed groups found goes, except what a question or a sign-in is for. */
internal fun AppModel.forgetFoundMail(key: ListingKey) = _state.update { state ->
    val used = listOf(state.openGroup, state.groupAsk?.ref, state.groupNeedsAccess?.ref, state.groupMove?.ref, groupSigningIn)
    fun kept(ref: SenderGroupRef) = ref.key != key || ref in used
    if (state.groupSearches.keys.all(::kept) && state.wholeGroups.all(::kept)) return@update state
    state.copy(groupSearches = state.groupSearches.filterKeys(::kept), wholeGroups = state.wholeGroups.filter(::kept).toSet())
}

/** Accounts [joined] every account's lists: a group there may have older mail of theirs too. */
internal fun AppState.askingToo(joined: Set<String>): AppState {
    if (joined.isEmpty()) return this
    return copy(
        groupSearches = groupSearches.mapValues { (ref, search) ->
            val asked = if (ref.key.isEveryAccount) accountsWith(ref.key.mailbox).filter { it in joined } else emptyList()
            if (asked.isEmpty()) search else search.copy(ask = search.ask + asked.map { SenderPage(it) }, step = search.step + 1)
        },
        wholeGroups = wholeGroups.filterNot { it.key.isEveryAccount }.toSet(),
    )
}

/** Scrolled to the end again: resting and offline accounts are asked anew. */
fun AppModel.wakeOlderMail(ref: SenderGroupRef) {
    val search = _state.value.groupSearches[ref] ?: return
    if (!search.isOffline && search.resting.isEmpty()) return
    updateSearch(ref) { it.copy(isOffline = false, resting = emptySet(), step = it.step + 1) }
}

/** While the group is open: once back online, what stopped offline is asked for again. */
suspend fun AppModel.followOlderMail(ref: SenderGroupRef) {
    state.collect { state ->
        if (state.isOffline || state.groupSearches[ref]?.isOffline != true) return@collect
        updateSearch(ref) { it.copy(isOffline = false, step = it.step + 1) }
    }
}

/** Asks for one more page of the sender's conversations. Network. */
suspend fun AppModel.loadOlderMail(ref: SenderGroupRef) {
    val state = _state.value
    val host = host ?: return
    if (!state.groupsBySender || state.openGroup != ref) return
    val unreadOnly = state.groupOptions(ref.key).unreadOnly
    var search = state.groupSearches[ref]
    if (search == null || search.unreadOnly != unreadOnly || search.restarts) {
        if (ref in state.wholeGroups && search?.restarts != true) return
        search = (search ?: SenderGroupSearch()).let {
            it.copy(
                token = ++groupTokens,
                found = if (it.unreadOnly != unreadOnly) emptyList() else it.found,
                ask = state.accountsToAsk(ref.key).map { account -> SenderPage(account) },
                unreadOnly = unreadOnly,
                isLoading = false,
                resting = emptySet(),
                restarts = false,
            )
        }
    }
    val page = search.next.takeUnless { search.isLoading }
    val started = if (page == null) search else search.copy(isLoading = true)
    _state.update { it.copy(groupSearches = it.groupSearches + (ref to started)) }
    if (page == null) return
    val token = started.token
    val generations = rowsGeneration to spaceGeneration
    fun isCurrent() = _state.value.groupSearches[ref]?.token == token && generations == (rowsGeneration to spaceGeneration)
    try {
        // After the actions under way: the server's pages move as conversations leave.
        bulkTail?.join()
        val answer = try {
            host.call { it.senderThreads(page.accountId, ref.key.mailbox, ref.sender, unreadOnly, page.next) }
        } catch (error: MailError) {
            if (!isCurrent()) return
            when (error) {
                MailError.Offline -> {
                    _state.update { it.copy(isOffline = true) }
                    updateSearch(ref) { it.copy(isOffline = true) }
                }
                MailError.Busy -> {
                    val limited = (_state.value.groupSearches[ref]?.limited ?: 0) + 1
                    updateSearch(ref) { it.copy(limited = limited) }
                    groupSleep(minOf(1L shl minOf(limited, 6), 60L) * 1000)
                    if (isCurrent()) updateSearch(ref) { it.copy(step = it.step + 1) }
                }
                else -> {
                    handle(error, page.accountId, report = true)
                    updateSearch(ref) { it.copy(resting = it.resting + page.accountId, step = it.step + 1) }
                }
            }
            return
        }
        if (!isCurrent()) return
        reached(page.accountId)
        addOlderMail(answer, page.accountId, ref)
    } finally {
        // A late answer too: the search is no longer under way.
        if (_state.value.groupSearches[ref]?.token == token) updateSearch(ref) { it.copy(isLoading = false) }
    }
}

private fun AppModel.addOlderMail(answer: ThreadPage, accountId: String, ref: SenderGroupRef) {
    val state = _state.value
    val search = state.groupSearches[ref] ?: return
    val at = search.ask.indexOfFirst { it.accountId == accountId }
    if (at < 0) return
    fun at(row: ThreadRow) = ThreadKey(row.accountId ?: ref.key.accountId, row.id)
    val seen = (state.listings[ref.key]?.threads.orEmpty() + search.found).map(::at).toMutableSet()
    val got = answer.threads.map { it.copy(accountId = accountId) }
    val added = keepingOutLeft(got, ref.key, fresh = false).filter { seen.add(at(it)) }
    val next = answer.nextPage
    val ask = if (next == null) search.ask.filterIndexed { index, _ -> index != at }
    else search.ask.mapIndexed { index, page -> if (index == at) page.copy(next = next) else page }
    // An empty page: the next one waits for a scroll.
    val resting = if (next != null && answer.threads.isEmpty()) search.resting + accountId else search.resting
    var updated = search.copy(found = search.found + added, ask = ask, resting = resting, limited = 0, isLoading = false)
    if (updated.next != null) updated = updated.copy(step = updated.step + 1)
    _state.update {
        it.copy(
            groupSearches = it.groupSearches + (ref to updated),
            wholeGroups = if (updated.ask.isEmpty() && !updated.unreadOnly) it.wholeGroups + ref else it.wholeGroups,
        )
    }
}

/**
 * Conversations left the lists [picks] chooses: out of what was found there too. Returns the
 * lists each was found in.
 */
internal fun AppModel.leaveFound(ids: Set<ThreadKey>, picks: (ListingKey) -> Boolean): Map<ThreadKey, List<ListingKey>> {
    val from = mutableMapOf<ThreadKey, MutableList<ListingKey>>()
    _state.update { state ->
        from.clear()
        if (state.groupSearches.isEmpty()) return@update state
        state.copy(
            groupSearches = state.groupSearches.mapValues { (ref, search) ->
                if (!picks(ref.key)) return@mapValues search
                fun at(row: ThreadRow) = ThreadKey(row.accountId ?: ref.key.accountId, row.id)
                for (row in search.found) if (at(row) in ids) from.getOrPut(at(row)) { mutableListOf() } += ref.key
                val moved = ids.any { ref.key.isEveryAccount || it.accountId == ref.key.accountId }
                search.copy(found = search.found.filterNot { at(it) in ids }, restarts = search.restarts || moved)
            },
        )
    }
    return from
}

/** Nothing of the groups stays: the rows changed kind, the accounts or what is kept did. */
internal fun AppState.withoutSenderGroups(): AppState {
    grouper?.forget()
    return copy(openGroup = null, openGroupRows = emptyList(), groupSearches = emptyMap(), wholeGroups = emptySet(), groupAsk = null, groupNeedsAccess = null, groupMove = null)
}
