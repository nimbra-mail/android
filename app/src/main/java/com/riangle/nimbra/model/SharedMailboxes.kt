package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.Label
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.SharedRole
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.flow.update

// Shared mailboxes: a team's or another user's, opened with the account's own sign-in (Microsoft
// 365's added in Settings; an IMAP or JMAP server's own listed by it). Their folders are labels
// of the account with `Label.shared` set. `Engine.mailboxes` leaves them out, so they are kept
// here from `Engine.labels` ([refreshLabels]) and shown under their own mailbox, never among the
// account's labels. Mail never moves between one and the account's own.

/** A folder of a shared mailbox. */
data class SharedFolder(
    /** Its id, its name inside the mailbox (its path) and its place among the account's labels. */
    val label: MailLabel,
    /** The mailbox it is in: the same id for each of its folders, and the name shown. */
    val group: String,
    val mailbox: String,
    /** What it is for there (its Inbox, Sent…); null for the rest. */
    val role: SharedRole?,
) {
    val id: String get() = label.id

    companion object {
        /** The shared mailboxes' folders among an account's [labels]. */
        fun of(labels: List<Label>): List<SharedFolder> = labels.mapIndexedNotNull { index, label ->
            label.shared?.let { SharedFolder(MailLabel(label.id, label.name, index, label.color), it.group, it.name, it.role) }
        }
    }
}

/** A shared mailbox as Mailboxes lists it: its folders with a role first, then the rest as a tree. */
data class SharedMailbox(val group: String, val name: String, val roles: List<SharedFolder>, val folders: List<LabelTree.Node>)

/** The order a shared mailbox's own folders are listed in, as on the Mac. */
private val roleOrder = listOf(SharedRole.INBOX, SharedRole.DRAFTS, SharedRole.SENT, SharedRole.ARCHIVE, SharedRole.SPAM, SharedRole.TRASH)

/** The account's shared mailboxes, by name. */
fun AppState.sharedMailboxes(accountId: String): List<SharedMailbox> =
    sharedFolders[accountId].orEmpty().groupBy { it.group }.map { (group, folders) ->
        val (roles, rest) = folders.partition { it.role != null }
        SharedMailbox(group, folders.first().mailbox, roles.sortedBy { roleOrder.indexOf(it.role) }, LabelTree.nodes(rest.map { it.label }))
    }.sortedWith(compareBy({ it.name.lowercase() }, { it.group }))

/** The shared mailbox's folder [mailbox] is; null for the account's own. */
fun AppState.sharedFolder(accountId: String, mailbox: Mailbox): SharedFolder? {
    val id = (mailbox as? Mailbox.Label)?.id ?: return null
    return sharedFolders[accountId]?.firstOrNull { it.id == id }
}

/** The shared mailbox (its group) a thread is in, by its labels and where it is listed; null for the account's own mail. */
fun AppState.sharedGroup(key: ThreadKey): String? {
    val folders = sharedFolders[key.accountId] ?: return null
    val on = thread(key)?.labels.orEmpty()
    folders.firstOrNull { it.id in on }?.let { return it.group }
    return listingsOf(key).firstNotNullOfOrNull { sharedFolder(it.accountId, it.mailbox) }?.group
}

/**
 * The mailbox a list acts as: a shared mailbox's Inbox, Spam and Trash as the account's own do
 * (Done takes out of it, Move to inbox back in; the engine keeps each within its mailbox), any
 * other list as itself.
 */
fun AppState.actsAs(key: ListingKey): Mailbox = when (sharedFolder(key.accountId, key.mailbox)?.role) {
    SharedRole.INBOX -> Mailbox.Inbox
    SharedRole.SPAM -> Mailbox.Spam
    SharedRole.TRASH -> Mailbox.Trash
    else -> key.mailbox
}

/**
 * The labels or folders a thread can go in: its shared mailbox's folders ([to] move, not its
 * Inbox or Spam, which are Move to inbox and Report spam there), or the account's own.
 */
fun AppState.labelsFor(key: ThreadKey): List<MailLabel> {
    val group = sharedGroup(key) ?: return labels(key.accountId)
    return sharedFolders[key.accountId].orEmpty()
        .filter { it.group == group && it.role != SharedRole.INBOX && it.role != SharedRole.SPAM }
        .map { it.label }
}

// Settings (Microsoft 365)

/** The shared mailboxes a Microsoft account opens at most (the engine's). */
const val MOST_SHARED_MAILBOXES = 10

/** Why [address] cannot be a shared mailbox of the account, before Microsoft is asked; null when it can. */
fun AppState.sharedMailboxRefusal(address: String, accountId: String, isAddress: (String) -> Boolean): Words? {
    val account = account(accountId) ?: return Words.Resource(R.string.error_not_found)
    fun same(other: String) = other.equals(address, ignoreCase = true)
    return when {
        account.kind != AccountKind.MICROSOFT -> Words.Resource(R.string.shared_mailbox_not_microsoft)
        !isAddress(address) -> Words.Resource(R.string.not_an_email_address)
        same(account.email) || account.aliases.any { same(it.address) } -> Words.Resource(R.string.shared_mailbox_own_address)
        account.sharedMailboxes.any(::same) -> Words.Resource(R.string.shared_mailbox_already_there)
        account.sharedMailboxes.size >= MOST_SHARED_MAILBOXES -> Words.Resource(R.string.shared_mailbox_too_many, listOf(MOST_SHARED_MAILBOXES.toString()))
        else -> null
    }
}

/**
 * Adds a Microsoft 365 shared mailbox to a Microsoft account, once Microsoft lets its user in;
 * its folders are listed at once. Network.
 */
suspend fun AppModel.addSharedMailbox(typed: String, accountId: String): AddressAdding {
    val address = typed.trim()
    _state.value.sharedMailboxRefusal(address, accountId, functions::isEmailAddress)?.let { return AddressAdding.Refused(it) }
    val host = host ?: return AddressAdding.Refused(Words.Resource(R.string.still_opening))
    try {
        host.call { it.addSharedMailbox(accountId, address) }
    } catch (error: MailError) {
        // Its sign-in gone, or no connection, shows as it does for any other call too.
        handle(error, accountId, report = false)
        // No Full Access and IMAP turned off look the same to Exchange: the words say both.
        val why = if (error is MailError.Failed) Words.Resource(R.string.shared_mailbox_unavailable, listOf(address)) else error.words
        return AddressAdding.Refused(why)
    }
    reached(accountId)
    changeAccount(accountId) { it.copy(sharedMailboxes = it.sharedMailboxes + address) }
    refreshSharedMailboxes(accountId)
    return AddressAdding.Added
}

/** Takes a shared mailbox out of the account: only this phone stops listing it. Disk, then network. */
suspend fun AppModel.removeSharedMailbox(address: String, accountId: String) {
    engine(accountId, report = true) { it.removeSharedMailbox(accountId, address) } ?: return
    changeAccount(accountId) { account -> account.copy(sharedMailboxes = account.sharedMailboxes.filterNot { it.equals(address, ignoreCase = true) }) }
    refreshSharedMailboxes(accountId)
}

/** The account as the engine has it now, and its folders from the server; the lists of those gone go too. */
private suspend fun AppModel.refreshSharedMailboxes(accountId: String) {
    val kept = engine(null) { engine -> engine.accounts().firstOrNull { it.id == accountId } }
    if (kept != null) changeAccount(accountId) { it.copy(sharedMailboxes = kept.sharedMailboxes) }
    val before = _state.value.sharedFolders[accountId].orEmpty()
    refreshLabels(accountId)
    _state.update { state ->
        val now = state.sharedFolders[accountId].orEmpty().map { it.id }.toSet()
        val gone = before.map { it.id }.filter { it !in now }.map { ListingKey(accountId, Mailbox.Label(it)) }.toSet()
        if (gone.isEmpty()) state else state.copy(listings = state.listings - gone)
    }
}

/** Whether a thread can be snoozed: not a shared mailbox's, which the engine does not snooze. */
fun AppState.canSnooze(key: ThreadKey): Boolean = sharedGroup(key) == null
