package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxEntry
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.unsupportedEngine

/**
 * [SampleData] served as the engine would, for previews, tests and the demo launch. No
 * network, no disk. Calls it does not override throw `NotConfigured` ([unsupportedEngine]).
 */
class SampleEngine(private val items: List<SampleData.Item> = SampleData.mail()) : MailEngine by unsupportedEngine() {
    override fun accounts(): List<Account> = SampleData.accounts

    override fun mailboxes(accountId: String): List<MailboxEntry> {
        val split = if (account(accountId).kind == com.riangle.nimbra.core.AccountKind.GMAIL) {
            SplitCategory.entries.map { MailboxEntry(Mailbox.Split(it), MailboxSection.SPLIT, null) }
        } else {
            emptyList()
        }
        return listOf(MailboxEntry(Mailbox.Inbox, MailboxSection.MAILBOXES, null)) + split
    }

    override fun cachedThreads(accountId: String, mailbox: Mailbox): List<ThreadRow> =
        items.filter { it.account.id == accountId && it.matches(mailbox) }
            .map { it.row }
            .sortedByDescending { it.timestampMs }

    override fun refreshMailbox(accountId: String, mailbox: Mailbox) = ThreadPage(cachedThreads(accountId, mailbox), null)

    override fun loadMore(accountId: String, mailbox: Mailbox, page: String) = ThreadPage(emptyList(), null)

    override fun cachedCounts(accountId: String): List<LabelCount> {
        val mine = items.filter { it.account.id == accountId }
        val inbox = LabelCount("INBOX", mine.count { it.row.unread }.toUInt(), mine.size.toUInt())
        return listOf(inbox) + SplitCategory.entries.map { category ->
            val inCategory = mine.filter { it.category == category }
            LabelCount(category.labelId, inCategory.count { it.row.unread }.toUInt(), inCategory.size.toUInt())
        }
    }

    override fun cachedThread(accountId: String, threadId: String): MailThread? =
        items.firstOrNull { it.account.id == accountId && it.row.id == threadId }?.thread

    override fun readThread(accountId: String, threadId: String): MailThread =
        cachedThread(accountId, threadId) ?: throw MailError.NotFound


    private fun account(id: String) = SampleData.accounts.first { it.id == id }

    private fun SampleData.Item.matches(mailbox: Mailbox) = when (mailbox) {
        is Mailbox.Inbox -> true
        is Mailbox.Split -> category == mailbox.category
        else -> false
    }
}
