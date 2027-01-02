package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.Space
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Spaces (iOS: AppModel+Spaces.swift; the Mac's spaces.rs): named groups of accounts, shown
// one at a time. The engine keeps them (`spaces`, `activeSpace`, `spaceAccounts`) and scopes
// All inboxes and every account's mailboxes to the Space shown; the app scopes the rest from
// `AppState.spaceAccounts`: Mailboxes' accounts, the tablet's sidebar, the Inbox's account
// menu, the From menu and the default From. Sync, notifications (but a muted Space's), the
// badge, the outbox, contacts and Settings › Accounts stay every account's.
//
// One Space alone holds every account. Without Spaces nothing is scoped, and the switcher shows
// Home and "+". Where each Space was left (account, category, All inboxes) is remembered on the
// phone by its id ([DeviceSettings.spacePlace]), and a Space opens there.

/** The Spaces as the engine has them: in order, the one shown, its accounts and its default. */
internal data class SpacesRead(
    val spaces: List<Space>,
    val active: String,
    val accountIds: List<String>,
    val defaultAccount: String?,
)

/** The engine's Spaces; none (every account listed) when it cannot say. Memory only. */
internal suspend fun AppModel.readSpaces(accounts: List<Account>): SpacesRead =
    engine(null) { SpacesRead(it.spaces(), it.activeSpace(), it.spaceAccounts(), it.spaceDefaultAccount()) }
        ?: SpacesRead(emptyList(), "", accounts.map { it.id }, null)

/**
 * Every account's lists ([keys]) were another Space's: listed again from the device, then
 * brought up to date, a page of each account at a time.
 */
internal fun AppModel.everyListingsRescoped(keys: Set<ListingKey>) {
    for (key in keys) everyPerAccount.remove(key.mailbox)
    _state.value.openGroup?.let { if (it.key in keys) closeSenderGroup(it.key) }
    _state.update { state -> if (state.selection?.key?.let { it in keys } == true) state.copy(selection = null) else state }
    // What their groups found was the other accounts' too.
    _state.update { state ->
        state.copy(groupSearches = state.groupSearches.filterKeys { it.key !in keys }, wholeGroups = state.wholeGroups.filter { it.key !in keys }.toSet())
    }
    work.launch { for (key in keys) showEvery(key.mailbox) }
}

// Reading

/** The Space with [id]; null without Spaces. */
fun AppState.space(id: String): Space? = spaces.firstOrNull { it.id == id }

/** The Space shown; null without Spaces. */
val AppState.shownSpace: Space? get() = space(activeSpace)

/** The accounts in a Space, in their order, those turned off too (Settings, and what moves between Spaces). */
fun AppState.accountsIn(spaceId: String): List<Account> = allAccounts.filter { it.space == spaceId }

/** The Space [accountId] is in; null without Spaces. */
fun AppState.spaceOf(accountId: String): Space? = account(accountId)?.space?.let { space(it) }

/** Whether [accountId]'s new mail stays silent for its Space (muted in its menu). */
fun AppState.isSpaceMuted(accountId: String): Boolean = spaceOf(accountId)?.muted == true

/**
 * Whether [accountId]'s new mail notifies: not muted here (Settings › Notifications) nor
 * in a muted Space.
 */
fun AppState.notifiesNewMail(accountId: String): Boolean = notifies(accountId) && !isSpaceMuted(accountId)

/** Unread threads in a Space's inboxes, as each account's Inbox counts them. */
fun AppState.spaceUnread(spaceId: String): Int = accounts.filter { it.space == spaceId }.sumOf { inboxUnread(it.id) }

/** The dot on another Space's item in the switcher: violet, or grey while it is muted. */
data class SpaceDot(val unread: Int, val muted: Boolean)

/** [spaceId]'s dot: none on the Space shown or without unread mail. */
fun AppState.spaceDot(spaceId: String): SpaceDot? {
    if (spaceId == activeSpace) return null
    val space = space(spaceId) ?: return null
    val unread = spaceUnread(spaceId)
    return if (unread > 0) SpaceDot(unread, space.muted) else null
}

/** A new Space's colour: the first of [palette] (`#rrggbb`) no Space wears yet. */
fun AppState.freeSpaceColor(palette: List<String>): String? =
    palette.firstOrNull { hex -> spaces.none { it.color.equals(hex, ignoreCase = true) } }

/**
 * The accounts the From menu offers: the Space shown's, and the current From's when it is
 * another Space's (a reply to its mail, a draft).
 */
fun AppState.fromAccounts(current: String?): List<Account> {
    val listed = spaceAccounts
    val other = current?.takeIf { id -> listed.none { it.id == id } }?.let { account(it) }
    return if (other == null) listed else listed + other
}

/**
 * The accounts that can move into [spaceId], in the Spaces' order (an empty Space's Move
 * here): every other Space's. Before there are Spaces, every account.
 */
fun AppState.accountsOutside(spaceId: String?): List<Account> =
    if (spaces.isEmpty()) allAccounts else spaces.filter { it.id != spaceId }.flatMap { accountsIn(it.id) }

/**
 * The accounts the New or Edit sheet offers to move into [spaceId], in the accounts' order:
 * every account for a new Space (null), else those in other Spaces (iOS: `others`).
 */
fun AppState.accountsToMove(spaceId: String?): List<Account> =
    if (spaceId == null) allAccounts else allAccounts.filter { it.space != spaceId }

// Switching

/** Shows another Space, where it was left ([landInSpace]). Disk. */
fun AppModel.switchSpace(spaceId: String) {
    work.launch { switchSpaceNow(spaceId) }
}

/**
 * The next Space ([step] 1) or the previous (-1), as a sideways swipe on Mailboxes; none past
 * either end.
 */
fun AppModel.switchSpaceBy(step: Int) {
    val state = _state.value
    val at = state.spaces.indexOfFirst { it.id == state.activeSpace }
    if (at < 0) return
    val next = state.spaces.getOrNull(at + step) ?: return
    switchSpace(next.id)
}

/**
 * Shows [spaceId] and lands in it ([landInSpace]), on [landOn] when given. Whether it is
 * shown. Disk.
 */
internal suspend fun AppModel.switchSpaceNow(spaceId: String, landOn: String? = null): Boolean {
    val state = _state.value
    if (state.space(spaceId) == null) return false
    if (spaceId != state.activeSpace) {
        engine(null, report = true) { it.switchSpace(spaceId) } ?: return false
        reloadAccounts()
    }
    landInSpace(landOn)
    return true
}

/**
 * An account in another Space (a notification's): its Space is shown first, on that account,
 * in All inboxes when the Space has two or more (the thread opens there, as any account's
 * does), else its Inbox (iOS: `showSpace(of:)`). Disk.
 */
internal suspend fun AppModel.showSpaceOf(accountId: String) {
    val state = _state.value
    val space = state.spaceOf(accountId) ?: return
    if (space.id == state.activeSpace) return
    if (!switchSpaceNow(space.id, landOn = accountId)) return
    if (_state.value.spaceAccounts.size > 1) {
        _state.update { it.copy(showsEveryAccount = true) }
        showInbox()
    }
}

/**
 * Where the Space shown opens: [on] (an account just moved here, or followed); else where it
 * was left, while that account is still in it and, for All inboxes, it still has two; else
 * All inboxes with two or more accounts; else its one account's Inbox; with none, the empty
 * Space (no account shown).
 */
internal fun AppModel.landInSpace(on: String? = null) {
    val state = _state.value
    val members = state.spaceAccounts
    val ids = members.map { it.id }
    val place = state.activeSpace.takeIf { it.isNotEmpty() }?.let { device.settings.spacePlace(it) }
    val landing: Triple<String?, Boolean, InboxSplit?> = when {
        on != null && on in ids -> Triple(on, false, null)
        place != null && place.accountId in ids && (!place.allInboxes || ids.size > 1) ->
            Triple(place.accountId, place.allInboxes, place.split)
        ids.size > 1 -> Triple(state.spaceDefaultAccount?.takeIf { it in ids } ?: ids.first(), true, null)
        else -> Triple(ids.firstOrNull(), false, null)
    }
    val (account, every, split) = landing
    // Nor does what a server still answers to a search made in the one before.
    searchRun++
    hiddenSearch = null
    _state.update {
        it.copy(
            accountId = account,
            showsEveryAccount = every,
            split = split?.takeIf { kept -> account != null && kept in it.splits(account) },
            selection = null,
            openGroup = null,
            openGroupRows = emptyList(),
            groupAsk = null,
            groupNeedsAccess = null,
            groupMove = null,
            // Another Space's mail never shows in this one's Search.
            search = it.search.copy(results = emptyList(), nextPages = emptyMap(), failed = emptySet(), people = emptyList(), account = null, answered = null, isFinding = false),
            searchHub = SearchHub(),
            spaceLandings = it.spaceLandings + 1,
        )
    }
    if (account != null) showInbox() else keepPlace()
}

// Changing

/**
 * Makes a Space named [name] with [icon] and [color] (`#rrggbb` of the palette, or null for
 * the accent), with the [moving] accounts in it. With no Spaces yet, the accounts left out go
 * in a first one named [firstName] ("Personal", in the app's language); with none left out,
 * the new Space stands alone. [switches]: shown once made ("+" in the switcher); Settings' New Space leaves the
 * Space shown as it is. Disk.
 */
fun AppModel.createSpace(firstName: String, name: String, icon: String?, color: String?, moving: List<String>, switches: Boolean) {
    work.launch {
        val before = _state.value
        val id = engine(null, report = true) { engine ->
            engine.makeSpace(firstName, name, icon, color, moving)
        } ?: return@launch
        reloadAccounts()
        if (switches) switchSpaceNow(id) else spaceAccountsChanged(before)
        spaceMutesChanged()
    }
}

/** A Space's name, icon and colour, as the sheet has them (an empty name keeps its own). Disk. */
fun AppModel.updateSpace(spaceId: String, name: String, icon: String?, color: String?, moving: List<String> = emptyList()) {
    work.launch {
        val before = _state.value
        engine(null, report = true) { engine ->
            engine.updateSpace(spaceId, name, icon, color)
            for (account in moving) engine.setAccountSpace(account, spaceId)
        } ?: return@launch
        reloadAccounts()
        if (moving.isNotEmpty()) {
            spaceAccountsChanged(before)
            spaceMutesChanged()
        }
    }
}

/** A Space's icon alone (its menu's Icon): its name and colour stay. Disk. */
fun AppModel.setSpaceIcon(spaceId: String, icon: String?) {
    val space = _state.value.space(spaceId) ?: return
    updateSpace(spaceId, space.name, icon, space.color)
}

/** A Space's colour alone (its menu's Color): its name and icon stay. Disk. */
fun AppModel.setSpaceColor(spaceId: String, color: String?) {
    val space = _state.value.space(spaceId) ?: return
    updateSpace(spaceId, space.name, space.icon, color)
}

/**
 * Deletes a Space, once confirmed: its accounts go to the first Space left (no mail is
 * touched), and with the last one there are no Spaces. The Space shown, deleted, gives way to the
 * first, which opens as a Space does. Disk.
 */
fun AppModel.removeSpace(spaceId: String) {
    work.launch {
        val before = _state.value
        engine(null, report = true) { it.removeSpace(spaceId) } ?: return@launch
        device.settings.setSpacePlace(spaceId, null)
        reloadAccounts()
        if (before.activeSpace == spaceId) landInSpace() else spaceAccountsChanged(before)
        spaceMutesChanged()
    }
}

/**
 * Moves a Space to place [to] in the switcher (after the move). Shown at once, and as the
 * engine has it after. Disk.
 */
fun AppModel.moveSpace(spaceId: String, to: Int) {
    val spaces = _state.value.spaces
    val from = spaces.indexOfFirst { it.id == spaceId }
    if (from < 0 || to !in spaces.indices || from == to) return
    _state.update { it.copy(spaces = spaces.toMutableList().apply { add(to, removeAt(from)) }) }
    work.launch {
        engine(null, report = true) { it.moveSpace(spaceId, to.toUInt()) }
        reloadAccounts()
    }
}

/**
 * Puts an account in a Space (the account page's Space, or "Move here" in an empty one). An
 * empty Space shown opens on the account moved into it; the account shown, moved away, is
 * followed into its new Space. Disk.
 */
fun AppModel.setAccountSpace(accountId: String, spaceId: String) {
    work.launch { moveAccountToSpace(accountId, spaceId) }
}

internal suspend fun AppModel.moveAccountToSpace(accountId: String, spaceId: String) {
    val before = _state.value
    if (before.account(accountId)?.space == spaceId) return
    engine(accountId, report = true) { it.setAccountSpace(accountId, spaceId) } ?: return
    reloadAccounts()
    when {
        spaceId == before.activeSpace && before.spaceAccounts.isEmpty() -> landInSpace(on = accountId)
        before.accountId == accountId && !before.showsEveryAccount && spaceId != before.activeSpace ->
            switchSpaceNow(spaceId, landOn = accountId)
        else -> spaceAccountsChanged(before)
    }
    spaceMutesChanged()
}

/**
 * Mutes a Space, or not: its accounts still sync and show their unread, but new mail sends
 * no notification and is left off the badge. Shown at once. Disk.
 */
fun AppModel.muteSpace(spaceId: String, muted: Boolean) {
    _state.update { state -> state.copy(spaces = state.spaces.map { if (it.id == spaceId) it.copy(muted = muted) else it }) }
    work.launch {
        engine(null, report = true) { it.muteSpace(spaceId, muted) }
        reloadAccounts()
        spaceMutesChanged()
        // Its accounts' push stops, or comes back.
        syncPush()
    }
}

/**
 * Leaves a Space's unread mail off the badge, or not: its new mail still notifies. Shown at
 * once. Disk.
 */
fun AppModel.hideSpaceFromBadge(spaceId: String, hidden: Boolean) {
    _state.update { state -> state.copy(spaces = state.spaces.map { if (it.id == spaceId) it.copy(hiddenFromBadge = hidden) else it }) }
    work.launch {
        engine(null, report = true) { it.hideSpaceFromBadge(spaceId, hidden) }
        reloadAccounts()
        updateBadge()
    }
}

/**
 * The Spaces' mutes or members changed: the snoozes' returns follow (a muted Space's are
 * silent), and the badge leaves muted Spaces out (iOS: `spaceMutesChanged`).
 */
internal suspend fun AppModel.spaceMutesChanged() {
    scheduleSnoozeReturns()
    updateBadge()
}

/**
 * The Space shown may hold other accounts now ([before] the change): the inbox is listed
 * again. Emptied by moving the account it showed to another Space, that Space is shown, on
 * it, rather than the empty one; else, with none left, the empty Space shows.
 */
private suspend fun AppModel.spaceAccountsChanged(before: AppState) {
    val state = _state.value
    val left = before.accountId
    val moved = left?.let { state.spaceOf(it) }
    when {
        state.accountId != null -> showInbox()
        before.spaceAccounts.isNotEmpty() && left != null && moved != null && moved.id != state.activeSpace ->
            switchSpaceNow(moved.id, landOn = left)
        else -> landInSpace()
    }
}

/** The longest a Space's name is kept, in characters (the name field cuts it there). Memory only. */
fun AppModel.spaceNameChars(): Int = host?.functions?.spaceNameChars()?.toInt() ?: 40

/**
 * A Space's name as typed, kept as the engine keeps it: one line (newlines dropped), at most
 * [most] characters as the engine counts them (`chars()`, Kotlin's code points). Whole
 * characters as people see them only (grapheme clusters), so a family emoji of five code
 * points is never cut in half and the engine never has to cut (iOS: the same).
 */
fun spaceNameCut(text: String, most: Int): String {
    val line = text.replace("\r", "").replace("\n", "")
    var kept = 0
    var count = 0
    for (end in graphemeEnds(line)) {
        val points = line.codePointCount(kept, end)
        if (count + points > most) break
        count += points
        kept = end
    }
    return line.substring(0, kept)
}

/**
 * Where each character as people see it (grapheme cluster) ends in [line]. The JDK's and
 * Android's character [java.text.BreakIterator] splits emoji sequences (a family's joiners, a
 * skin tone, an emoji presentation selector, a flag's two letters), so its pieces are joined
 * again as Unicode's extended grapheme clusters keep them.
 */
private fun graphemeEnds(line: String): List<Int> {
    val breaks = java.text.BreakIterator.getCharacterInstance()
    breaks.setText(line)
    val ends = mutableListOf<Int>()
    // The cluster before ends in one regional indicator still waiting for its pair.
    var loneRegional = false
    var start = breaks.first()
    var end = breaks.next()
    while (end != java.text.BreakIterator.DONE) {
        val first = line.codePointAt(start)
        val regional = isRegionalIndicator(first)
        val joins = ends.isNotEmpty() && (
            line.codePointBefore(start) == ZERO_WIDTH_JOINER ||
                extendsCluster(first) ||
                (regional && loneRegional)
            )
        if (joins) {
            ends[ends.lastIndex] = end
            loneRegional = false
        } else {
            ends += end
            loneRegional = regional && line.codePointCount(start, end) == 1
        }
        start = end
        end = breaks.next()
    }
    return ends
}

private const val ZERO_WIDTH_JOINER = 0x200D

private fun isRegionalIndicator(point: Int): Boolean = point in 0x1F1E6..0x1F1FF

/** A code point that belongs to the character before it, never one of its own. */
private fun extendsCluster(point: Int): Boolean =
    point == ZERO_WIDTH_JOINER ||
        point == 0xFE0E || point == 0xFE0F || // text and emoji presentation selectors
        point in 0x1F3FB..0x1F3FF || // skin tones
        point == 0x20E3 || // the keycap
        point in 0xE0020..0xE007F || // tags (a subdivision's flag)
        when (Character.getType(point).toByte()) {
            Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK -> true
            else -> false
        }
