package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.AllInboxesPage
import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxEntry
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.SnoozedThread
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.unsupportedEngine

/**
 * [SampleData] served as the engine would, for previews, tests and the demo launch. No
 * network, no disk: what changes (the accounts' order) is kept in memory. Calls it does not
 * override throw `NotConfigured` ([unsupportedEngine]).
 */
class SampleEngine(
    private val items: List<SampleData.Item> = SampleData.mail(),
    accounts: List<Account> = SampleData.accounts,
) : MailEngine by unsupportedEngine() {
    private val lock = Any()
    private var accounts: List<Account> = accounts
    private val ids = accounts.map { it.id }.toSet()
    /** Threads outside the inboxes (Drafts, Sent, Done), each in its mailbox. */
    private val filed = SampleData.filed().filter { it.item.account.id in ids }
    private val snoozed: List<SnoozedThread> = SampleData.reminders().filter { it.accountId in ids }
    private val labels = SampleData.labels.filterKeys { it in ids }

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

    // Mailboxes

    override fun mailboxes(accountId: String): List<MailboxEntry> {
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
        val names = labels[accountId].orEmpty().toMutableList()
        val used = (items.filter { it.account.id == accountId } + filed.map { it.item }.filter { it.account.id == accountId })
            .flatMap { it.labels }
        for (name in used) if (name !in names) names += name
        return split +
            boxes.map { MailboxEntry(it, MailboxSection.MAILBOXES, null) } +
            names.map { MailboxEntry(Mailbox.Label(SampleData.labelId(it)), MailboxSection.LABELS, it) }
    }

    override fun cachedThreads(accountId: String, mailbox: Mailbox): List<ThreadRow> {
        account(accountId)
        val away = snoozed.map { it.threadId }.toSet()
        val inboxes = items.filter { it.account.id == accountId && it.row.id !in away }
        val others = filed.filter { it.item.account.id == accountId }
        val everything = inboxes + others.map { it.item }
        val threads: List<SampleData.Item> = when (mailbox) {
            Mailbox.Inbox -> inboxes
            is Mailbox.Split -> inboxes.filter { it.category == mailbox.category }
            Mailbox.Starred -> everything.filter { it.row.starred }
            Mailbox.Important -> inboxes.filter { it.category == SplitCategory.PRIMARY }
            Mailbox.Snoozed, Mailbox.Reminders -> snoozed
                .filter { it.accountId == accountId && it.onlyIfNoReply == (mailbox == Mailbox.Reminders) }
                .mapNotNull { snooze -> everything.firstOrNull { it.row.id == snooze.threadId } }
            Mailbox.AllMail -> inboxes + others.filter { it.mailbox != Mailbox.Drafts }.map { it.item }
            is Mailbox.Label -> everything.filter { item -> item.labels.any { SampleData.labelId(it) == mailbox.id } }
            else -> others.filter { it.mailbox == mailbox }.map { it.item }
        }
        return threads.map { it.row }.sortedByDescending { it.timestampMs }
    }

    override fun refreshMailbox(accountId: String, mailbox: Mailbox) = ThreadPage(cachedThreads(accountId, mailbox), null)

    override fun loadMore(accountId: String, mailbox: Mailbox, page: String) = ThreadPage(emptyList(), null)

    override fun cachedCounts(accountId: String): List<LabelCount> {
        account(accountId)
        val unread = items.filter { it.account.id == accountId && it.row.unread }
        fun count(label: String, n: Int, total: Int = n) = LabelCount(label, n.toUInt(), total.toUInt())
        val drafts = filed.count { it.item.account.id == accountId && it.mailbox == Mailbox.Drafts }
        val important = unread.count { it.category == SplitCategory.PRIMARY }
        return listOf(count("INBOX", unread.size)) +
            SplitCategory.entries.map { category -> count(category.labelId, unread.count { it.category == category }) } +
            listOf(count("DRAFT", 0, drafts), count("IMPORTANT", important)) +
            labels[accountId].orEmpty().map { name -> count(SampleData.labelId(name), unread.count { name in it.labels }) }
    }

    override fun counts(accountId: String, labelIds: List<String>): List<LabelCount> =
        cachedCounts(accountId).filter { it.labelId in labelIds }

    override fun snoozed(accountId: String): List<SnoozedThread> = snoozed.filter { it.accountId == accountId }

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

    override fun cachedThread(accountId: String, threadId: String): MailThread? =
        (items + filed.map { it.item }).firstOrNull { it.account.id == accountId && it.row.id == threadId }?.thread

    override fun readThread(accountId: String, threadId: String): MailThread =
        cachedThread(accountId, threadId) ?: throw MailError.NotFound

    private fun page(rows: List<ThreadRow>): AllInboxesPage {
        val unread = rows.filter { it.unread }.groupBy { it.accountId.orEmpty() }
        return AllInboxesPage(
            threads = rows,
            unread = accounts().map { LabelCount(it.id, (unread[it.id]?.size ?: 0).toUInt(), 0u) },
            failedAccounts = 0u,
        )
    }

    private fun account(id: String) = accounts().firstOrNull { it.id == id } ?: throw MailError.NotFound
}
