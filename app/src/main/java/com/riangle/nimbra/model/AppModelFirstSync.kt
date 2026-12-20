package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.AllInboxesPage
import com.riangle.nimbra.core.Mailbox
import kotlinx.coroutines.flow.update

// The first sync (the desktop's `first_sync.rs`): an account whose inbox has nothing kept on
// the device, and whose listing never finished here, is coming down for the first time. A
// card over the tab bar says so ("Loading Gmail for the first time…") until its first
// refresh ends, while the inbox keeps its loading rows behind it. Once a listing finished,
// the device remembers it (`DeviceSettings.loadedOnce`), so the card never shows again.

/** Which service the first-sync card names: "Loading Gmail…", "Loading Outlook…", or "Loading your mail…". */
enum class FirstSyncService { Gmail, Outlook, Mail }

/** The service an account's card names, as the desktop's `first_sync_pill`: any other account reads "your mail". */
val AccountKind.firstSyncService: FirstSyncService
    get() = when (this) {
        AccountKind.GMAIL -> FirstSyncService.Gmail
        AccountKind.MICROSOFT -> FirstSyncService.Outlook
        AccountKind.IMAP, AccountKind.JMAP -> FirstSyncService.Mail
    }

/**
 * What the first-sync card says, or null when it is not shown: for the account shown while
 * its inbox comes down for the first time; in All inboxes, "your mail" while any account's does.
 */
val AppState.firstSync: FirstSyncService?
    get() {
        if (phase != Phase.SignedIn || firstSyncing.isEmpty()) return null
        if (isInboxMerged) return if (spaceAccounts.any { it.id in firstSyncing }) FirstSyncService.Mail else null
        val shown = account ?: return null
        return if (shown.id in firstSyncing) shown.kind.firstSyncService else null
    }

/**
 * Whether [accountId]'s inbox is coming down for the first time: nothing kept on the device
 * and never listed here. Rows already kept mark it loaded at once, so people who already use
 * the app never see the card. Disk.
 */
internal suspend fun AppModel.checkFirstSync(accountId: String) {
    if (device.settings.loadedOnce(accountId) || accountId in _state.value.firstSyncing) return
    val kept = engine(accountId) { it.cachedThreads(accountId, Mailbox.Inbox) } ?: return
    // The listing may have finished while the device was read.
    if (device.settings.loadedOnce(accountId)) return
    if (kept.isNotEmpty()) {
        device.settings.setLoadedOnce(accountId, true)
    } else {
        _state.update { it.copy(firstSyncing = it.firstSyncing + accountId) }
    }
}

/** The inbox shown (every account's, merged) checked for a first sync. Disk. */
internal suspend fun AppModel.checkFirstSyncShown() {
    val state = _state.value
    val accounts = if (state.isInboxMerged) state.spaceAccounts.map { it.id } else listOfNotNull(state.accountId)
    for (id in accounts) checkFirstSync(id)
}

/**
 * An account's inbox listing ended: [succeeded] marks it loaded on the device. Either way its
 * first sync is over (a failure shows as any failed refresh does).
 */
internal fun AppModel.firstSyncEnded(accountId: String, succeeded: Boolean) {
    if (succeeded && !device.settings.loadedOnce(accountId)) device.settings.setLoadedOnce(accountId, true)
    if (accountId in _state.value.firstSyncing) _state.update { it.copy(firstSyncing = it.firstSyncing - accountId) }
}

/**
 * All inboxes came back ([page]; null when it failed): every account it listed is loaded (all
 * of them when none failed), and every first sync is over.
 */
internal fun AppModel.firstSyncEndedEvery(page: AllInboxesPage?) {
    val listed = page?.threads.orEmpty().mapNotNull { it.accountId }.toSet()
    // All inboxes lists the Space shown's accounts only.
    for (account in _state.value.spaceAccounts) {
        val loaded = page != null && (page.failedAccounts == 0u || account.id in listed)
        firstSyncEnded(account.id, loaded)
    }
}

/** An account removed: its first sync, and the device's memory of its first listing, go with it. */
internal fun AppModel.forgetFirstSync(accountId: String) {
    device.settings.setLoadedOnce(accountId, false)
    _state.update { it.copy(firstSyncing = it.firstSyncing - accountId) }
}
