package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.CategoryStyle
import com.riangle.nimbra.core.InboxCategory
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Inbox categories (desktop's `accounts.rs` and `menus.rs`): how each account's inbox is
// divided (off, People, Notifications and Newsletters, or Important and Other), which of it
// notifies, and the category a sender's mail always goes to. Nothing changes until the person
// chooses, and nothing is ever moved on Gmail until Sort on Gmail too is turned on.

/** How an account's inbox is divided, for its settings and a sender's "Always show in…". Memory only. */
suspend fun AppModel.loadCategories(accountId: String) {
    val read = engine(accountId) { it.inboxCategories(accountId) } ?: return
    _state.update { it.copy(categories = it.categories + (accountId to read)) }
}

/**
 * Settings › an account › Inbox categories: its inbox divided in [style], shown at once from
 * the mail on the phone and sorted as the inbox is next listed. Disk, then network.
 */
suspend fun AppModel.setCategoryStyle(accountId: String, style: CategoryStyle) {
    engine(accountId, report = true) { it.setCategoryStyle(accountId, style) } ?: return
    val chosen = device.settings.chosenCategories + accountId
    device.settings.chosenCategories = chosen
    _state.update { it.copy(chosenCategories = chosen) }
    loadCategories(accountId)
    loadMailboxes(accountId)
    sortedAgain(accountId)
}

/**
 * Sort on Gmail too: from then on Nimbra moves automated mail out of Primary in Gmail itself,
 * on every device. The screen asks first, saying so; off again, what was moved stays. Disk.
 */
suspend fun AppModel.setSortsOnGmail(accountId: String, on: Boolean) {
    if (_state.value.account(accountId)?.kind != AccountKind.GMAIL) return
    engine(accountId, report = true) { it.setSortOnGmail(accountId, on) } ?: return
    loadCategories(accountId)
    if (on) sortedAgain(accountId)
}

/** Notify only for important mail: People and Notifications, or Important. The lists keep all of it. Disk. */
suspend fun AppModel.setImportantOnly(accountId: String, on: Boolean) {
    engine(accountId, report = true) { it.setImportantOnly(accountId, on) } ?: return
    loadCategories(accountId)
}

/** An account's inbox is divided otherwise now: its categories' lists are made again, and the one shown is listed. */
private suspend fun AppModel.sortedAgain(accountId: String) {
    _state.update { state ->
        val listings = state.listings.filterKeys { key ->
            InboxSplit.of(key.mailbox) == null || (key.accountId != accountId && !key.isEveryAccount)
        }
        val left = state.copy(listings = listings)
        // The category shown may be gone: the whole inbox then.
        left.copy(split = left.shownSplit)
    }
    listShown(_state.value.inboxKey)
    loadInbox()
}

/** A sender whose mail can be put in a category for good ("Always show in…"), and what is chosen now. */
data class SenderSorting(
    val accountId: String,
    val name: String,
    val address: String,
    /** Null: Automatic, what their mail says. */
    val chosen: InboxCategory?,
    val choices: List<InboxCategory>,
    /** How the account's inbox is divided: it names the choices. */
    val style: CategoryStyle,
)

/**
 * Whether a thread's menu offers "Always show in…": only while Nimbra sorts the account's
 * inbox (never a Gmail that is not sorted there), and for someone else's mail.
 */
fun AppState.sortsSender(key: ThreadKey): Boolean =
    categories[key.accountId]?.choices.orEmpty().isNotEmpty() && row(key)?.senderAddress?.let { !isOwnAddress(it) } != false

/** The thread's sender and where their mail goes. Null when nobody else wrote it, or it cannot be asked. */
suspend fun AppModel.senderSorting(key: ThreadKey): SenderSorting? {
    val sorting = engine(key.accountId, report = true) { it.inboxCategories(key.accountId) } ?: return null
    if (sorting.choices.isEmpty()) return null
    val person = sender(key)?.takeIf { it.address.isNotEmpty() } ?: return null
    // Read as it is, null included: a failure is not Automatic.
    val chosen = engine(key.accountId, report = true) { listOf(it.senderCategory(key.accountId, person.address)) } ?: return null
    return SenderSorting(key.accountId, person.name.ifEmpty { person.address }, person.address, chosen.first(), sorting.choices, sorting.style)
}

/**
 * "Always show in…": the sender's mail goes to [category] from now on, or with null where it
 * says it belongs. The engine keeps the choice; on Gmail it also asks for their conversations
 * to be moved, and does not say when Gmail refused, so the toast only says what is known. Network.
 */
suspend fun AppModel.chooseCategory(sender: SenderSorting, category: InboxCategory?) {
    val account = sender.accountId
    engine(account, report = true) { it.chooseSenderCategory(account, sender.address, category) } ?: return
    val onGmail = _state.value.account(account)?.kind == AccountKind.GMAIL
    show(Toast(Toast.What.SenderSorted(sender.name, category, onGmail, sender.style), durationMs = Toast.TELLING_MS))
    _state.value.inboxKey?.let { refreshListing(it) }
}

/** [setCategoryStyle], for a screen. */
fun AppModel.pickCategoryStyle(accountId: String, style: CategoryStyle) {
    work.launch { setCategoryStyle(accountId, style) }
}

/** [setSortsOnGmail], for a screen, once the person said yes to it. */
fun AppModel.sortOnGmail(accountId: String, on: Boolean) {
    work.launch { setSortsOnGmail(accountId, on) }
}

/** [setImportantOnly], for a screen. */
fun AppModel.notifyImportantOnly(accountId: String, on: Boolean) {
    work.launch { setImportantOnly(accountId, on) }
}

/** [chooseCategory], for a screen. */
fun AppModel.alwaysShowIn(sender: SenderSorting, category: InboxCategory?) {
    work.launch { chooseCategory(sender, category) }
}
