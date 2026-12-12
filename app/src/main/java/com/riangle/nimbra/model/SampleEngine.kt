package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.ActionOutcome
import com.riangle.nimbra.core.AllInboxesPage
import com.riangle.nimbra.core.AppPasswordProvider
import com.riangle.nimbra.core.ChangeWatch
import com.riangle.nimbra.core.NoHandle
import com.riangle.nimbra.core.PendingWork
import com.riangle.nimbra.core.SyncResult
import com.riangle.nimbra.core.WatchOutcome
import com.riangle.nimbra.core.Discovery
import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.core.JmapDiscovery
import com.riangle.nimbra.core.Label
import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxEntry
import com.riangle.nimbra.core.MailServers
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.Preferences
import com.riangle.nimbra.core.SnoozedThread
import com.riangle.nimbra.core.SignInRequest
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.core.knownServers
import com.riangle.nimbra.engine.EngineFunctions
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.unsupportedEngine

/**
 * [SampleData] served as the engine would, for previews, tests and the demo launch. No
 * network, no disk: what changes (the accounts' order, the default, a removed account, what is
 * read, starred, done, snoozed, trashed, deleted, labelled, moved or blocked, Preferences) is
 * kept in memory, in one place, so every list agrees. Calls it does not override throw
 * `Unsupported` ([unsupportedEngine]). Signing in is not possible on it: adding an account says
 * so, as the real engine would refuse a password.
 */
class SampleEngine(
    items: List<SampleData.Item> = SampleData.mail(),
    accounts: List<Account> = SampleData.accounts,
) : MailEngine by unsupportedEngine() {
    private val lock = Any()
    private var accounts: List<Account> = accounts
    private val ids = accounts.map { it.id }.toSet()
    /** The inboxes' threads. */
    private val items = items.toMutableList()
    /** Threads outside the inboxes (Drafts, Sent, Done, Trash, Spam), each in its mailbox. */
    private val filed = SampleData.filed().filter { it.item.account.id in ids }.toMutableList()
    private val snoozed = SampleData.reminders().filter { it.accountId in ids }.toMutableList()
    /** Labels, the threads they are on, and blocked senders, as they change. */
    private val labelling = SampleLabelling(
        items + filed.map { it.item },
        SampleData.labels.filterKeys { it in ids },
        SampleData.blocked.filterKeys { it in ids },
    )
    private var preferences = standardPreferences

    // Accounts

    override fun accounts(): List<Account> = synchronized(lock) { accounts }

    override fun moveAccount(accountId: String, to: UInt) = synchronized(lock) {
        val list = accounts.toMutableList()
        val from = list.indexOfFirst { it.id == accountId }
        if (from < 0) throw MailError.NotFound
        val account = list.removeAt(from)
        list.add(minOf(to.toInt(), list.size), account)
        accounts = list
    }

    override fun setDefaultAccount(accountId: String) = synchronized(lock) {
        if (accounts.none { it.id == accountId }) throw NimbraException.Invalid(UNKNOWN_ACCOUNT)
        accounts = accounts.map { it.copy(isDefault = it.id == accountId) }
    }

    override fun removeAccount(accountId: String) = synchronized(lock) {
        accounts = accounts.filter { it.id != accountId }
    }

    override fun beginGoogleSignIn(redirectUri: String, accountId: String?, fullAccess: Boolean): SignInRequest = throw noSignIn()

    override fun beginMicrosoftSignIn(redirectUri: String, accountId: String?, hint: String?): SignInRequest = throw noSignIn()

    override fun finishGoogleSignIn(requestId: String, callbackUrl: String): Account = throw noSignIn()

    override fun finishMicrosoftSignIn(requestId: String, callbackUrl: String): Account = throw noSignIn()

    override fun cancelSignIn(requestId: String) {}

    /** The engine's well-known providers (no network); any other address is typed in. */
    override fun discoverServers(email: String): Discovery = knownServers(email) ?: Discovery.Unknown

    /**
     * What Gmail says to a Google account's own password, and Yahoo and AOL to any password,
     * for the demo's Google, Yahoo and AOL addresses; no sign-in for the rest.
     */
    override fun addImapAccount(email: String, servers: MailServers, password: String): Account {
        val provider = appPasswordProvider(knownServers(email))
        if (provider != null) throw NimbraException.NeedsAppPassword(null, provider)
        throw noSignIn()
    }

    override fun updateImapPassword(accountId: String, password: String): Account = throw noSignIn()

    /** Fastmail for its own domains, as the engine knows them without the network; no other. */
    override fun discoverJmap(email: String): JmapDiscovery? =
        if (isFastmailAddress(email)) JmapDiscovery(FASTMAIL_SESSION, fastmail = true) else null

    override fun addJmapAccount(email: String, sessionUrl: String, token: String): Account = throw noSignIn()

    override fun addJmapPasswordAccount(email: String, sessionUrl: String, password: String, login: String?): Account =
        throw noSignIn()

    override fun updateJmapToken(accountId: String, token: String): Account = throw noSignIn()


    // Mailboxes

    override fun mailboxes(accountId: String): List<MailboxEntry> = synchronized(lock) {
        val gmail = account(accountId).kind == AccountKind.GMAIL
        val split = if (gmail) {
            listOf(MailboxEntry(Mailbox.Inbox, MailboxSection.SPLIT, null)) +
                SplitCategory.entries.map { MailboxEntry(Mailbox.Split(it), MailboxSection.SPLIT, null) }
        } else {
            emptyList()
        }
        // As the engine lists them: an account with its own servers has its inbox here and
        // no Important.
        val boxes = (if (gmail) listOf(Mailbox.Starred, Mailbox.Important) else listOf(Mailbox.Inbox, Mailbox.Starred)) +
            listOf(Mailbox.Snoozed, Mailbox.Reminders, Mailbox.Drafts, Mailbox.Sent, Mailbox.Done, Mailbox.AllMail, Mailbox.Spam, Mailbox.Trash)
        val names = labelling.names(accountId)
        split +
            boxes.map { MailboxEntry(it, MailboxSection.MAILBOXES, null) } +
            names.map { MailboxEntry(Mailbox.Label(SampleData.labelId(it)), MailboxSection.LABELS, it) }
    }

    override fun cachedThreads(accountId: String, mailbox: Mailbox): List<ThreadRow> = synchronized(lock) {
        account(accountId)
        val away = snoozed.map { it.threadId }.toSet()
        val inboxes = items.filter { it.account.id == accountId && it.row.id !in away && !labelling.isOutOfInbox(accountId, it.row.id) }
        // Moved out of the inbox (Move to, Block sender): in its label and All Mail only.
        val moved = items.filter { it.account.id == accountId && it.row.id !in away && labelling.isOutOfInbox(accountId, it.row.id) }
        val others = filed.filter { it.item.account.id == accountId }
        val everything = inboxes + moved + others.map { it.item }
        val threads: List<SampleData.Item> = when (mailbox) {
            Mailbox.Inbox -> inboxes
            is Mailbox.Split -> inboxes.filter { it.category == mailbox.category }
            Mailbox.Starred -> everything.filter { it.row.starred }
            Mailbox.Important -> inboxes.filter { it.category == SplitCategory.PRIMARY }
            Mailbox.Snoozed, Mailbox.Reminders -> snoozed
                .filter { it.accountId == accountId && it.onlyIfNoReply == (mailbox == Mailbox.Reminders) }
                .mapNotNull { snooze -> everything.firstOrNull { it.row.id == snooze.threadId } }
            Mailbox.AllMail -> inboxes + moved + others.filter { it.mailbox != Mailbox.Drafts }.map { it.item }
            is Mailbox.Label -> everything.filter { item ->
                labelling.labelsOf(accountId, item.row.id).any { SampleData.labelId(it) == mailbox.id }
            }
            else -> others.filter { it.mailbox == mailbox }.map { it.item }
        }
        threads.map { labelling.row(accountId, it.row) }.sortedByDescending { it.timestampMs }
    }

    override fun refreshMailbox(accountId: String, mailbox: Mailbox) = ThreadPage(cachedThreads(accountId, mailbox), null)

    override fun loadMore(accountId: String, mailbox: Mailbox, page: String) = ThreadPage(emptyList(), null)

    override fun cachedCounts(accountId: String): List<LabelCount> = synchronized(lock) {
        account(accountId)
        val unread = items.filter { it.account.id == accountId && it.row.unread }
        fun count(label: String, n: Int, total: Int = n) = LabelCount(label, n.toUInt(), total.toUInt())
        val drafts = filed.count { it.item.account.id == accountId && it.mailbox == Mailbox.Drafts }
        // Moved out of the inbox (Move to, Block sender): counted in its labels only.
        val inbox = unread.filter { !labelling.isOutOfInbox(accountId, it.row.id) }
        val important = inbox.count { it.category == SplitCategory.PRIMARY }
        listOf(count("INBOX", inbox.size)) +
            SplitCategory.entries.map { category -> count(category.labelId, inbox.count { it.category == category }) } +
            listOf(count("DRAFT", 0, drafts), count("IMPORTANT", important)) +
            labelling.names(accountId).map { name ->
                count(SampleData.labelId(name), unread.count { name in labelling.labelsOf(accountId, it.row.id) })
            }
    }

    override fun counts(accountId: String, labelIds: List<String>): List<LabelCount> =
        cachedCounts(accountId).filter { it.labelId in labelIds }

    override fun snoozed(accountId: String): List<SnoozedThread> = synchronized(lock) { snoozed.filter { it.accountId == accountId } }

    // All inboxes and every account's mailboxes

    override fun cachedAllInboxes(): List<ThreadRow> =
        accounts().flatMap { account -> cachedThreads(account.id, Mailbox.Inbox).map { it.copy(accountId = account.id) } }
            .sortedByDescending { it.timestampMs }

    override fun allInboxes(perAccount: UInt): AllInboxesPage = page(cachedAllInboxes())

    override fun cachedEveryMailbox(mailbox: Mailbox): List<ThreadRow> {
        if (mailbox is Mailbox.Label) throw NimbraException.Invalid("Labels are each account's own.")
        // As the engine does: Gmail's own mailboxes leave out the other accounts.
        val gmailOnly = mailbox is Mailbox.Split || mailbox == Mailbox.Important
        return accounts().filter { !gmailOnly || it.kind == AccountKind.GMAIL }
            .flatMap { account -> cachedThreads(account.id, mailbox).map { it.copy(accountId = account.id) } }
            .sortedByDescending { it.timestampMs }
    }

    override fun everyMailbox(mailbox: Mailbox, perAccount: UInt): AllInboxesPage = page(cachedEveryMailbox(mailbox))

    // Reading

    override fun cachedThread(accountId: String, threadId: String): MailThread? = synchronized(lock) {
        (items + filed.map { it.item }).firstOrNull { it.account.id == accountId && it.row.id == threadId }?.thread
    }

    override fun readThread(accountId: String, threadId: String): MailThread =
        cachedThread(accountId, threadId) ?: throw MailError.NotFound

    // Search and People (iOS: SampleEngine.swift's search, SampleEngine+People.swift)

    override fun search(accountId: String, query: String, page: String?, limit: UInt): ThreadPage {
        account(accountId)
        val rows = items
            .filter { it.account.id == accountId && SampleLabelling.matches(it.thread, it.row.subject, query) }
            .sortedByDescending { it.row.timestampMs }
            .map { labelling.row(accountId, it.row) }
        return ThreadPage(rows, null)
    }

    override fun searchPeople(query: String, limit: UInt): List<FoundPerson> = SampleLabelling.people(query, limit)

    // Labels and blocking (iOS: SampleEngine.swift)

    override fun labels(accountId: String): List<Label> = mailboxes(accountId).mapNotNull { entry ->
        val label = entry.mailbox as? Mailbox.Label ?: return@mapNotNull null
        entry.name?.let { Label(label.id, it) }
    }

    override fun createLabel(accountId: String, name: String): Label {
        account(accountId)
        val made = labelling.create(accountId, name)
        return Label(SampleData.labelId(made), made)
    }

    override fun renameLabel(accountId: String, labelId: String, name: String) = labelling.rename(accountId, labelId, name)

    override fun deleteLabel(accountId: String, labelId: String) = labelling.delete(accountId, labelId)

    override fun relabel(accountId: String, threadId: String, add: List<String>, remove: List<String>) =
        labelling.relabel(accountId, threadId, add, remove)

    override fun moveToLabel(accountId: String, threadId: String, labelId: String, from: Mailbox) =
        labelling.move(accountId, threadId, labelId, fromInbox = from.isInboxLike)

    override fun blockSender(accountId: String, address: String, threadId: String?, from: Mailbox) {
        account(accountId)
        labelling.block(accountId, address, threadId, fromInbox = from.isInboxLike)
    }

    override fun unblockSender(accountId: String, address: String, threadId: String?) = labelling.unblock(accountId, address, threadId)

    override fun blockedSenders(accountId: String): List<String> {
        account(accountId)
        return labelling.blocked(accountId)
    }

    // Reading (files, Preferences)

    /** A small PDF that says what it stands for, for any attachment. */
    override fun downloadAttachment(accountId: String, messageId: String, attachmentId: String): ByteArray =
        SampleFiles.pdf(attachmentId)

    override fun preferences(): Preferences = synchronized(lock) { preferences }

    override fun setPreferences(preferences: Preferences) = synchronized(lock) { this.preferences = preferences }

    override fun markReadAfterMs(): UInt? = 0u

    // Actions

    override fun apply(accountId: String, threadId: String, action: ThreadAction): ActionOutcome = synchronized(lock) {
        val index = items.indexOfFirst { it.account.id == accountId && it.row.id == threadId }
        if (index >= 0) {
            val item = items[index]
            when (action) {
                ThreadAction.MARK_READ, ThreadAction.MARK_UNREAD, ThreadAction.STAR, ThreadAction.UNSTAR ->
                    items[index] = item.copy(row = item.row.changed(action))
                ThreadAction.DONE -> filed += SampleData.Filed(items.removeAt(index), Mailbox.Done)
                ThreadAction.TRASH -> filed += SampleData.Filed(items.removeAt(index), Mailbox.Trash)
                ThreadAction.SPAM -> filed += SampleData.Filed(items.removeAt(index), Mailbox.Spam)
                // Moved to a label or blocked: back in the inbox.
                ThreadAction.MOVE_TO_INBOX, ThreadAction.UNTRASH, ThreadAction.NOT_SPAM -> labelling.backToInbox(accountId, threadId)
            }
            return ActionOutcome.DONE
        }
        val at = filed.indexOfFirst { it.item.account.id == accountId && it.item.row.id == threadId }
        if (at < 0) throw MailError.NotFound
        val one = filed[at]
        when (action) {
            ThreadAction.MARK_READ, ThreadAction.MARK_UNREAD, ThreadAction.STAR, ThreadAction.UNSTAR ->
                filed[at] = one.copy(item = one.item.copy(row = one.item.row.changed(action)))
            ThreadAction.DONE -> filed[at] = one.copy(mailbox = Mailbox.Done)
            ThreadAction.TRASH -> filed[at] = one.copy(mailbox = Mailbox.Trash)
            ThreadAction.SPAM -> filed[at] = one.copy(mailbox = Mailbox.Spam)
            ThreadAction.MOVE_TO_INBOX, ThreadAction.UNTRASH, ThreadAction.NOT_SPAM -> {
                // Back in its account's inbox (Move to inbox, Undo).
                filed.removeAt(at)
                val gmail = one.item.account.kind == AccountKind.GMAIL
                items += one.item.copy(category = if (gmail) SplitCategory.PRIMARY else null)
            }
        }
        ActionOutcome.DONE
    }

    override fun moveToInbox(accountId: String, threadId: String, from: Mailbox): ActionOutcome =
        apply(accountId, threadId, ThreadAction.MOVE_TO_INBOX)

    override fun deleteThread(accountId: String, threadId: String) = synchronized(lock) {
        items.removeAll { it.account.id == accountId && it.row.id == threadId }
        filed.removeAll { it.item.account.id == accountId && it.item.row.id == threadId }
        snoozed.removeAll { it.accountId == accountId && it.threadId == threadId }
        Unit
    }

    override fun snooze(accountId: String, threadId: String, untilMs: Long, onlyIfNoReply: Boolean) = synchronized(lock) {
        val item = items.firstOrNull { it.account.id == accountId && it.row.id == threadId } ?: throw MailError.NotFound
        snoozed.removeAll { it.threadId == threadId }
        snoozed += SnoozedThread(
            threadId = threadId, accountId = accountId, untilMs = untilMs, onlyIfNoReply = onlyIfNoReply,
            subject = item.row.subject, sender = item.row.sender, snippet = item.row.snippet,
        )
        snoozed.sortBy { it.untilMs }
    }

    override fun unsnooze(accountId: String, threadId: String) = synchronized(lock) {
        snoozed.removeAll { it.threadId == threadId && it.accountId == accountId }
        Unit
    }

    private fun ThreadRow.changed(action: ThreadAction) = when (action) {
        ThreadAction.MARK_READ -> copy(unread = false)
        ThreadAction.MARK_UNREAD -> copy(unread = true)
        ThreadAction.STAR -> copy(starred = true)
        ThreadAction.UNSTAR -> copy(starred = false)
        else -> this
    }

    // Staying current and notifications (iOS: SampleEngine.swift)

    override fun flush(): Boolean = true

    override fun checkIntervalSeconds(): UInt = 300u

    override fun watch(accountId: String): ChangeWatch {
        account(accountId)
        return SampleWatch()
    }

    /** Nothing new arrives in the sample mail. */
    override fun checkForChanges(accountId: String, cursor: String?): SyncResult {
        account(accountId)
        return SyncResult("sample", emptyList(), emptyList(), emptyList(), 0u, notify = true, expired = false)
    }

    /** The snoozes due by now come back to the inbox, as iOS's sample does. */
    override fun wakeDue(accountId: String): List<SnoozedThread> = synchronized(lock) {
        val now = System.currentTimeMillis()
        val due = snoozed.filter { it.accountId == accountId && it.untilMs <= now }
        snoozed.removeAll(due)
        due
    }

    override fun pendingWork(accountId: String): PendingWork = synchronized(lock) {
        PendingWork(0u, 0u, snoozed.filter { it.accountId == accountId }.minOfOrNull { it.untilMs })
    }

    /** Nothing is scheduled to send in the sample mail. */
    override fun sendDue(accountId: String): List<String> {
        account(accountId)
        return emptyList()
    }

    override fun badgeCount(): UInt = synchronized(lock) { items.count { it.row.unread }.toUInt() }

    override fun threadSummaries(accountId: String, threadIds: List<String>): List<ThreadRow?> {
        val rows = cachedThreads(accountId, Mailbox.AllMail)
        return threadIds.map { id -> rows.firstOrNull { it.id == id } }
    }

    private fun page(rows: List<ThreadRow>): AllInboxesPage {
        val unread = rows.filter { it.unread }.groupBy { it.accountId.orEmpty() }
        return AllInboxesPage(
            threads = rows,
            unread = accounts().map { LabelCount(it.id, (unread[it.id]?.size ?: 0).toUInt(), 0u) },
            failedAccounts = 0u,
        )
    }

    /** A change watch with nothing to say: it waits out the interval, or until cancelled. */
    private class SampleWatch : ChangeWatch(NoHandle) {
        private val ended = java.util.concurrent.CountDownLatch(1)

        override fun cancel() = ended.countDown()

        override fun wait(seconds: UInt): WatchOutcome =
            if (ended.await(seconds.toLong(), java.util.concurrent.TimeUnit.SECONDS)) WatchOutcome.CANCELLED else WatchOutcome.TIMED_OUT
    }

    companion object {
        /** The engine's free functions for the sample mail: its pictures are drawn here, never fetched. */
        val functions: EngineFunctions = object : EngineFunctions by EngineFunctions.Live {
            override fun fetchRemoteImage(url: String): ByteArray = SampleFiles.picture()
        }

        private const val UNKNOWN_ACCOUNT = "There is no such account here."
        private const val NO_SIGN_IN = "The sample mail has no sign-in."
        private const val FASTMAIL_SESSION = "https://api.fastmail.com/jmap/session"

        private fun noSignIn() = NimbraException.Failed(NO_SIGN_IN)

        /** The provider whose servers take only an app password, for a known address. */
        private fun appPasswordProvider(discovery: Discovery?): AppPasswordProvider? = when (discovery) {
            is Discovery.Google -> AppPasswordProvider.GOOGLE
            is Discovery.Servers -> when (discovery.servers.imap.host) {
                "imap.mail.yahoo.com" -> AppPasswordProvider.YAHOO
                "imap.aol.com" -> AppPasswordProvider.AOL
                else -> null
            }
            else -> null
        }

        /** An address on one of Fastmail's own domains, as the engine's `discover_jmap` lists them. */
        fun isFastmailAddress(email: String): Boolean {
            val at = email.lastIndexOf('@')
            if (at < 0) return false
            val domain = email.substring(at + 1).trim().lowercase().trimEnd('.')
            return domain in fastmailDomains
        }

        private val fastmailDomains = setOf(
            "fastmail.com", "fastmail.fm", "fastmail.cn", "fastmail.co.uk", "fastmail.com.au", "fastmail.de",
            "fastmail.es", "fastmail.in", "fastmail.jp", "fastmail.net", "fastmail.nl", "fastmail.org",
            "fastmail.se", "fastmail.to", "fastmail.tw", "fastmail.uk", "fastmail.us", "messagingengine.com",
        )
    }

    private fun account(id: String) = accounts().firstOrNull { it.id == id } ?: throw MailError.NotFound
}
