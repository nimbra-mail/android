package com.riangle.nimbra.model

import com.riangle.nimbra.background.MailNotification
import com.riangle.nimbra.background.NoteText
import com.riangle.nimbra.background.NotificationButton
import com.riangle.nimbra.background.NotificationId
import com.riangle.nimbra.background.NotificationPermission
import com.riangle.nimbra.background.NotificationResponder
import com.riangle.nimbra.background.NotificationSound
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.EncryptionState
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.SnoozedThread
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadRow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Notifications, as the Mac gives them (`notify.rs`), on Android's terms (iOS:
// AppModel+Notifications.swift):
//
// - New mail from `check_for_changes`: the engine names the first few new threads and counts
//   the rest, and leaves out blocked senders. Shown in front too, and from the background
//   refresh. With Notify about: All folders (`Preferences.notifyAllFolders`), mail filed in
//   the user's own folders and labels (`newUnreadElsewhere`, never Spam, Trash or Sent) is
//   named and counted with the inbox's, and notifies the same way.
// - Snoozes and reminders come back with a notification scheduled for their time, kept in
//   step with the snoozes (`SnoozeAlarms`); `wake_due` brings the thread back when the app
//   next runs.
// - Done and Mark as read on a thread's notification, without opening the app.
// - The badge: the engine's count, which notifications carry for the launcher.
//
// Permission is asked at the first new mail (16 · Ask, then the system's prompt), never at
// launch. New mail wears its sender's picture when there is one (AppModelNotificationPictures.kt).

/** Whether Nimbra may notify, 16 · Ask, and the thread a tapped notification opens. */
data class NotificationsState(
    /** Whether Android lets Nimbra notify, as last read. */
    val permission: NotificationPermission = NotificationPermission.NotAsked,
    /** 16 · Ask is up. */
    val isAsking: Boolean = false,
    /** The thread a tapped notification opens; the Inbox opens it and clears it. */
    val notifiedThread: ThreadKey? = null,
    /** The buttons new-mail notifications show, as chosen in Settings. */
    val buttons: List<NotificationButton> = NotificationButton.standard,
    /** The sound new mail and snoozes' returns play, as chosen in Settings. */
    val sound: NotificationSound = NotificationSound.NimbraChime,
)

internal fun AppModel.updateNotifications(change: (NotificationsState) -> NotificationsState) =
    _state.update { it.copy(notifications = change(it.notifications)) }

// Permission

/** Reads again whether Android lets Nimbra notify, and what is chosen for notifications. */
internal suspend fun AppModel.loadNotificationSettings() {
    val permission = upkeep.notifier.permission()
    updateNotifications { it.copy(permission = permission, buttons = upkeep.store.buttons, sound = upkeep.store.sound) }
}

/**
 * Shows [button] on new-mail notifications, or not: kept, for the next one to show (Android
 * gives each notification its buttons as it is posted).
 */
fun AppModel.setNotificationButton(button: NotificationButton, on: Boolean) {
    val buttons = NotificationButton.setting(button, on, upkeep.store.buttons)
    upkeep.store.buttons = buttons
    updateNotifications { it.copy(buttons = buttons) }
}

/**
 * Settings › Notifications › Notification sound: kept, and new mail and the snoozes' returns
 * play it from the next one (Android: on the sound's own channel).
 */
fun AppModel.setNotificationSound(sound: NotificationSound) {
    upkeep.store.sound = sound
    upkeep.notifier.setSound(sound)
    updateNotifications { it.copy(sound = sound) }
}

/** "Turn on notifications" (16 · Ask): the system's prompt; allowed, the badge follows at once. */
fun AppModel.turnOnNotifications() {
    work.launch { allowNotifications() }
}

internal suspend fun AppModel.allowNotifications() {
    updateNotifications { it.copy(isAsking = false) }
    upkeep.store.asked = true
    upkeep.notifier.requestPermission()
    loadNotificationSettings()
    notificationPreferencesChanged()
}

/**
 * Preferences changed (notifications, their sound, the badge), or the permission: the badge,
 * the scheduled returns and push follow them.
 */
internal suspend fun AppModel.notificationPreferencesChanged() {
    updateBadge()
    scheduleSnoozeReturns()
    syncPush()
}

/** "Not now": 16 · Ask does not come back by itself; Settings can still turn them on. */
fun AppModel.notNowNotifications() {
    updateNotifications { it.copy(isAsking = false) }
    upkeep.store.asked = true
}

/** Whether an account's new mail notifies: not muted in Settings (its Space may still be). */
fun AppState.notifies(accountId: String): Boolean = account(accountId)?.muted != true

/**
 * Whether an account's new mail notifies now: turned on, and neither it nor its Space muted, as
 * shown and as the engine says (which knows Preferences' notifications too). Memory only.
 */
internal suspend fun AppModel.notifiesNow(accountId: String): Boolean =
    _state.value.account(accountId)?.off != true && _state.value.notifiesNewMail(accountId) && engine(null) { it.notifiesAccount(accountId) } != false

/**
 * Mutes an account, or not: its mail still syncs and counts in its inbox, but new mail sends no
 * notification and is left off the badge. Shown at once, kept by the engine, and put back when
 * it refuses. Disk.
 */
fun AppModel.setNotifies(on: Boolean, accountId: String) {
    if (_state.value.notifies(accountId) == on) return
    upkeep.store.keptMutes?.let { upkeep.store.keptMutes = it - accountId }
    changeAccount(accountId) { it.copy(muted = !on) }
    work.launch {
        if (engine(accountId, report = true) { it.muteAccount(accountId, !on) } == null) {
            changeAccount(accountId) { it.copy(muted = on) }
            return@launch
        }
        // An account switched off has no returns waiting, nor push; switched on, they come back.
        notificationPreferencesChanged()
    }
}

/**
 * The accounts muted on this phone before the engine kept them, moved into it once: the phone's
 * own list goes when every one is, and is tried again at the next start otherwise. One no longer
 * here is dropped. Disk.
 */
internal suspend fun AppModel.adoptKeptMutes(accounts: List<Account>) {
    val kept = upkeep.store.keptMutes ?: return
    var left = kept
    for (id in kept) {
        val moved = accounts.none { it.id == id } || engine(null) { it.muteAccount(id, true) } != null
        if (moved) left = left - id
    }
    upkeep.store.keptMutes = left
}

// New mail

/**
 * Asks every account's server what is new since the last look and notifies about it: the
 * inbox's new mail, and what was filed in the user's own folders and labels while Notify
 * about is All folders (the engine names both together). [canAsk]: in front, the first new mail brings up 16 · Ask when Nimbra never asked. One
 * check at a time in the process (the app's or a background refresh's). Network.
 */
internal suspend fun AppModel.checkForNewMail(canAsk: Boolean) {
    val store = upkeep.store
    val accounts = _state.value.accounts.map { it.id }
    if (accounts.isEmpty() || !store.checking.compareAndSet(false, true)) return
    try {
        val preferences = engine(null) { it.preferences() } ?: return
        for (account in accounts) {
            val cursor = store.cursor(account)
            val result = engine(account) { it.checkForChanges(account, cursor) } ?: continue
            reached(account)
            store.setCursor(result.cursor, account)
            // The badge counts all folders: what is unread outside the inbox, kept for it.
            if (preferences.badgeAllFolders) countUnreadElsewhere(account)
            if (result.expired) shownInbox(account)?.let { refresh(it) }
            val state = _state.value
            // Silent when the account is muted or its Space is (the engine's `notify` says so too).
            val notes = MailNotification.newMail(result, account, muted = !notifiesNow(account), sound = preferences.notificationSound)
            if (notes.isNotEmpty()) when {
                state.notifications.permission == NotificationPermission.Allowed -> for (note in withPictures(withholding(notes))) upkeep.notifier.post(note)
                state.notifications.permission == NotificationPermission.NotAsked && canAsk && !store.asked ->
                    updateNotifications { it.copy(isAsking = true) }
                else -> Unit
            }
            // Its filters and Starred senders ran in that check, after the inbox was listed: what they took out
            // or marked is listed again. After the notifications, which must not wait for it, and only in front, where a list shows.
            val inFront = !inBackground && _state.value.phase == Phase.SignedIn
            if (inFront && !result.expired && result.changedThreads.isNotEmpty() && starsOrFiltersMail(account)) relistFiltered(account)
        }
    } finally {
        store.checking.set(false)
    }
}

/** Whether a check may have changed listed mail: the account has a filter, or new mail gets a star. */
private suspend fun AppModel.starsOrFiltersMail(accountId: String): Boolean =
    _state.value.run { starredSendersOn && starredSenders.isNotEmpty() } ||
        engine(accountId) { it.filters(accountId) }?.isNotEmpty() == true

/**
 * [notes] with those of encrypted conversations saying only that ([MailNotification.withheld]):
 * once a message was read, its row's subject and first words are what was decrypted. One that
 * cannot be looked at is held back the same way. New mail not kept here is as the server lists
 * it, with nothing decrypted. A snooze's subject was kept with it, and may be a decrypted one:
 * unless its messages are here to say it is not, it shows who wrote instead ([senders], by the
 * notification's id, only for snoozes). Disk.
 */
private suspend fun AppModel.withholding(notes: List<MailNotification>, senders: Map<String, String>? = null): List<MailNotification> = notes.map { note ->
    val thread = note.thread ?: return@map note
    val kept = engine(null) { listOf(it.cachedThread(note.account, thread)) }
    val messages = kept?.single()?.messages.orEmpty()
    val isEncrypted = messages.any { it.protectedSubject != null || (it.security?.encryption ?: EncryptionState.NONE) != EncryptionState.NONE }
    when {
        isEncrypted -> note.withheld()
        senders != null && messages.isEmpty() -> note.copy(subtitle = "", body = NoteText.Verbatim(senders[note.id].orEmpty()))
        kept == null -> note.withheld()
        else -> note
    }
}

/** Who wrote each snoozed conversation, by its notification's id: never encrypted, unlike its subject. */
private fun sendersOf(snoozed: List<Pair<String, SnoozedThread>>): Map<String, String> =
    snoozed.associate { (account, thread) -> MailNotification.id(thread.accountId ?: account, thread.threadId) to thread.sender }

// Snoozes

/**
 * Schedules a timed notification for each snooze's return, and takes back those cancelled,
 * answered or of an account switched off. Nothing waits while notifications are off. Disk.
 */
internal suspend fun AppModel.scheduleSnoozeReturns() {
    val ids = _state.value.accounts.map { it.id }
    val found = engine(null) { engine ->
        val snoozed = ids.flatMap { id ->
            val threads = try {
                engine.snoozed(id)
            } catch (_: NimbraException) {
                emptyList()
            }
            threads.map { id to it }
        }
        engine.preferences() to snoozed
    } ?: return
    val (preferences, snoozed) = found
    val notifier = upkeep.notifier
    val store = upkeep.store
    val pending = notifier.pending()
    // Asked of the system: the state's may not be read yet (just launched).
    if (!preferences.notifications || notifier.permission() != NotificationPermission.Allowed) {
        notifier.cancel(pending)
        store.scheduledReturns = emptySet()
        return
    }
    // Muted, or in a muted Space.
    val shown = _state.value
    val silent = shown.accounts.map { it.id }.filterNot { shown.notifiesNewMail(it) }.toSet()
    val returns = withholding(MailNotification.returns(snoozed, upkeep.now(), silent, preferences.notificationSound), sendersOf(snoozed))
    val wanted = returns.map { it.id }.toSet()
    notifier.cancel(pending.filter { it !in wanted })
    for (note in returns) notifier.post(note)
    // Those whose time came stay known as shown, until `wake_due` brings them back.
    val stillSnoozed = snoozed.map { (account, thread) -> MailNotification.id(thread.accountId ?: account, thread.threadId) }.toSet()
    store.scheduledReturns = wanted + (store.scheduledReturns intersect stillSnoozed)
}

/**
 * Brings back the snoozes due by now, in every account. A return whose timed notification
 * already showed is not shown again; one that was not scheduled (past the limit, notifications
 * off then) or whose alarm has not gone off yet shows now. A reminder that was answered does
 * not come back, so its notification is taken back. Network.
 */
internal suspend fun AppModel.wakeDueSnoozes() {
    val preferences = engine(null) { it.preferences() } ?: return
    val woken = mutableListOf<Pair<String, SnoozedThread>>()
    val answered = mutableListOf<String>()
    for (account in _state.value.accounts.map { it.id }) {
        val now = upkeep.now()
        val outcome = engine(account) { engine ->
            val due = engine.snoozed(account).filter { it.untilMs <= now }
            val back = engine.wakeDue(account)
            val left = engine.snoozed(account)
            Triple(due, back, left)
        } ?: continue
        val (due, back, left) = outcome
        woken += back.map { account to it }
        val gone = back.map { it.threadId }.toSet() + left.map { it.threadId }
        answered += due.filter { it.onlyIfNoReply && it.threadId !in gone }
            .map { MailNotification.id(it.accountId ?: account, it.threadId) }
        if (back.isNotEmpty()) {
            // Out of Snoozed and Reminders, then listed in the inbox again as the engine has it.
            for (thread in back) remove(ThreadKey(thread.accountId ?: account, thread.threadId))
            shownInbox(account)?.let { refresh(it) }
            loadSnoozes(account)
        }
    }
    if (answered.isNotEmpty()) {
        upkeep.notifier.cancel(answered)
        upkeep.notifier.withdraw(answered)
        upkeep.store.scheduledReturns -= answered.toSet()
    }
    // The phone's inbox lists every account's merged.
    if (woken.isNotEmpty()) _state.value.inboxKey?.takeIf { it.isEveryAccount }?.let { refreshEvery(it.mailbox) }
    if (woken.isEmpty()) return
    val store = upkeep.store
    val scheduled = store.scheduledReturns.toMutableSet()
    val waiting = upkeep.notifier.pending().toSet()
    val state = _state.value
    val canNotify = preferences.notifications && state.notifications.permission == NotificationPermission.Allowed
    for ((account, thread) in woken) {
        val note = MailNotification.snoozeReturn(thread, account, preferences.notificationSound)
        // Its alarm went off already: it showed. Still waiting (late, or lost to a restart): now instead.
        val showed = scheduled.remove(note.id) && note.id !in waiting
        if (note.id in waiting) upkeep.notifier.cancel(listOf(note.id))
        if (!showed && canNotify && state.notifiesNewMail(note.account)) withholding(listOf(note), sendersOf(listOf(account to thread))).forEach { upkeep.notifier.post(it) }
    }
    store.scheduledReturns = scheduled
}

// Read

/** Takes the notifications of [threads] away (read, Done or moved here), and sets the badge again. */
internal suspend fun AppModel.withdrawNotifications(threads: Set<ThreadKey>) {
    val gone = upkeep.notifier.delivered().filter { note ->
        val about = NotificationId.parse(note.id) ?: return@filter false
        val thread = about.thread ?: return@filter false
        ThreadKey(about.account, thread) in threads
    }
    if (gone.isEmpty()) return
    upkeep.notifier.withdraw(gone.map { it.id })
    updateBadge()
}

/**
 * Takes away the new mail notifications of threads read elsewhere (another device, the web),
 * as the inbox kept on the device lists them: only those shown before the inbox was last
 * brought up to date, so a new reply to a thread read before is never taken for read. A
 * thread the inbox does not list is asked of the account: it goes once read, out of the
 * inbox or deleted, and stays while it is unread in the inbox further down, or when the
 * account cannot be asked. New mail filed in the user's own folders and labels (Notify
 * about: All folders) was never in the inbox: it goes once read, in Trash or Spam, or
 * deleted, and stays while it is unread where it was filed. Snoozes' returns stay. Disk, and the network only for the threads
 * not listed.
 */
internal suspend fun AppModel.withdrawReadNotifications() {
    val byAccount = mutableMapOf<String, MutableList<Pair<String, String>>>()
    val filed = mutableSetOf<String>()
    for (note in upkeep.notifier.delivered()) {
        if (note.isReturn) continue
        val about = NotificationId.parse(note.id) ?: continue
        val thread = about.thread ?: continue
        val since = upkeep.inboxCurrentSince[about.account] ?: continue
        if (note.postedAtMs >= since) continue
        byAccount.getOrPut(about.account) { mutableListOf() } += note.id to thread
        if (note.isElsewhere) filed += note.id
    }
    val gone = mutableListOf<String>()
    val accounts = _state.value.accounts.map { it.id }.toSet()
    for ((account, notes) in byAccount) {
        if (account !in accounts) continue
        val rows = engine(account) { it.cachedThreads(account, Mailbox.Inbox) } ?: continue
        val listed = rows.reversed().associate { it.id to it.unread }
        gone += notes.filter { listed[it.second] == false }.map { it.first }
        val unlisted = notes.map { it.second }.filter { it !in listed }.distinct()
        if (unlisted.isEmpty()) continue
        // Failing (offline, the server) only leaves them showing: it says nothing of the
        // account, so it is never reported.
        val fresh = engine(account) { engine ->
            try {
                engine.threadSummaries(account, unlisted)
            } catch (_: NimbraException) {
                null
            }
        } ?: continue
        if (fresh.size != unlisted.size) continue
        val asked = unlisted.zip(fresh).toMap()
        gone += notes.filter { (id, thread) ->
            if (thread !in asked) return@filter false
            val row = asked[thread] ?: return@filter true
            if (id in filed) !row.unread || "TRASH" in row.labels || "SPAM" in row.labels
            else !(row.unread && "INBOX" in row.labels)
        }.map { it.first }
    }
    if (gone.isNotEmpty()) upkeep.notifier.withdraw(gone)
}

/**
 * In the background: the inboxes of the accounts with new mail notifications showing are
 * brought up to date, and those read elsewhere go. Network, only when something shows.
 */
internal suspend fun AppModel.withdrawReadNotificationsInBackground() {
    val showing = upkeep.notifier.delivered().filter { !it.isReturn }.mapNotNull { NotificationId.parse(it.id)?.account }.toSet()
    if (showing.isEmpty()) return
    for (account in showing) shownInbox(account)?.let { refresh(it) }
    withdrawReadNotifications()
}

// Badge

/**
 * While the badge counts all folders (`badgeAllFolders`): the account's unread in its own
 * folders and labels outside the inbox, kept by the engine for `badgeCount`. A failure keeps
 * the last count. Network.
 */
internal suspend fun AppModel.countUnreadElsewhere(accountId: String) {
    engine(accountId) { it.countUnreadElsewhere(accountId) }
}

/**
 * The launcher's number from the engine: unread in every inbox (and with Badge counts on All
 * folders, in the user's own folders and labels too), 0 when it is off.
 */
internal suspend fun AppModel.updateBadge() {
    if (_state.value.notifications.permission != NotificationPermission.Allowed) return
    val count = engine(null) { it.badgeCount() } ?: return
    upkeep.notifier.setBadge(count.toInt())
}

// Answers

/**
 * A tapped notification opened the app: once it is open, the thread opens in the Inbox
 * (`notifiedThread`).
 */
fun AppModel.openNotification(id: String, subject: String) {
    if (NotificationId.heldSendAccount(id) != null) return showHeldSend(id)
    work.launch {
        state.first { it.phase != Phase.Starting }
        answerNotification(id, NotificationResponder.OPEN, subject)
    }
}

/** The Inbox opened the notified thread. */
fun AppModel.notifiedThreadShown() = updateNotifications { it.copy(notifiedThread = null) }

/**
 * Done, Mark as read or Delete on a notification, without opening the app, or a tap that opens its
 * thread. A snooze that is due is brought back first, so Done leaves it done rather than
 * snoozed. [subject] is the thread's as the notification showed it.
 */
suspend fun AppModel.answerNotification(id: String, action: String, subject: String = "") {
    val about = NotificationId.parse(id) ?: return
    if (!openEngine()) return
    if (_state.value.accounts.isEmpty()) reloadAccounts()
    // Turned off or removed since it showed: nothing of it opens or changes here.
    if (_state.value.accounts.none { it.id == about.account }) {
        upkeep.notifier.withdraw(listOf(id))
        return
    }
    val thread = about.thread ?: return
    val key = ThreadKey(about.account, thread)
    when (action) {
        NotificationResponder.DONE, NotificationResponder.MARK_READ, NotificationResponder.TRASH -> {
            engine(about.account) { engine ->
                try {
                    engine.wakeDue(about.account)
                } catch (_: NimbraException) {
                    // Nothing due, or it cannot be brought back now: the change still goes.
                }
            }
            // As the thread's own Done, Mark as read and Trash: shown at once, put back when
            // refused, and the notification taken away once made (`act`).
            val outcome = when (action) {
                NotificationResponder.DONE -> act(key, ThreadAction.DONE, removes = true)
                NotificationResponder.TRASH -> act(key, ThreadAction.TRASH, removes = true)
                else -> act(key, ThreadAction.MARK_READ) { it.copy(unread = false) }
            }
            if (outcome == null) return
            upkeep.notifier.withdraw(listOf(id))
            updateBadge()
            flush()
        }
        else -> openNotified(key, subject)
    }
}

/**
 * Opens a thread from its notification: found in what is listed, else the account's inbox
 * brought up to date first (a snooze that just came back, new mail), else read from the
 * server: new mail in another category of the inbox, or the app just started by the tap with
 * nothing listed yet. [subject] names it until it is listed.
 */
private suspend fun AppModel.openNotified(key: ThreadKey, subject: String) {
    // An account in another Space: that Space is shown first, so its thread opens among its own.
    showSpaceOf(key.accountId)
    if (_state.value.thread(key) == null) {
        wakeDueSnoozes()
        shownInbox(key.accountId)?.let { show(it) }
    }
    if (_state.value.thread(key) == null) {
        val row = engine(key.accountId) { it.cachedThreads(key.accountId, Mailbox.Inbox) }?.firstOrNull { it.id == key.threadId }
        if (row != null) _state.update { it.copy(opened = it.opened + (key to OpenedThread(row.copy(accountId = key.accountId)))) }
    }
    if (_state.value.thread(key) == null) {
        val read = engine(key.accountId) { it.readThread(key.accountId, key.threadId) }
        val last = read?.messages?.lastOrNull() ?: return
        val row = ThreadRow(
            id = key.threadId, accountId = key.accountId, sender = last.sender, senderAddress = last.address, subject = subject,
            snippet = last.snippet, timestampMs = last.timestampMs, messageCount = read.messages.size.toUInt(), unread = true,
            starred = false, labels = listOf("INBOX"), participants = last.sender, loaded = true, brandDomain = null,
            authenticity = Authenticity.UNKNOWN, hasAttachments = null,
        )
        _state.update { it.copy(opened = it.opened + (key to OpenedThread(row, read.messages))) }
    }
    updateNotifications { it.copy(notifiedThread = key) }
}

/** The inbox listing of an account, as the Inbox tab lists it. */
private fun AppModel.shownInbox(accountId: String): ListingKey? {
    val state = _state.value
    if (state.accounts.none { it.id == accountId }) return null
    val shown = state.inboxKey
    if (accountId == state.accountId && shown != null && !shown.isEveryAccount) return shown
    return ListingKey(accountId, Mailbox.Inbox)
}
