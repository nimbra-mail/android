package com.riangle.nimbra.model

import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.AllInboxesPage
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.Discovery
import com.riangle.nimbra.core.JmapDiscovery
import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxEntry
import com.riangle.nimbra.core.MailServers
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.SignInRequest
import com.riangle.nimbra.core.SnoozedThread
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.engine.unsupportedEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/**
 * An engine the tests set up call by call, as iOS's FakeEngine: what it answers, the calls
 * it was asked (by name and their arguments), and calls made to fail. Adding an account:
 * what discovery finds, what was handed over (`password`, `token`), and the added account
 * kept as "added".
 */
class FakeEngine(var accountList: List<Account> = emptyList()) : MailEngine by unsupportedEngine() {
    val calls = mutableListOf<String>()
    val counts = mutableMapOf<String, List<LabelCount>>()
    val snoozedThreads = mutableMapOf<String, List<SnoozedThread>>()
    val cached = mutableMapOf<ListingKey, List<ThreadRow>>()
    val pages = mutableMapOf<ListingKey, ThreadPage>()
    val more = mutableMapOf<ListingKey, ThreadPage>()
    var allInboxRows = listOf<ThreadRow>()
    val every = mutableMapOf<Mailbox, List<ThreadRow>>()
    /** Calls that throw, by name. */
    val failing = mutableMapOf<String, NimbraException>()
    /** Calls that throw once, by name. */
    val failingOnce = mutableMapOf<String, NimbraException>()
    /** What `discoverServers` finds. */
    var discovery: Discovery = Discovery.Unknown
    /** What `discoverJmap` finds: null, no JMAP server. */
    var jmap: JmapDiscovery? = null
    /** The last API token handed to `addJmapAccount` or `updateJmapToken`, or password to `addJmapPasswordAccount`. */
    var token: String? = null
    /** The password `addImapAccount` or `updateImapPassword` was last given. */
    var password: String? = null

    /** The next call to [method] throws [error]. */
    fun fail(method: String, error: NimbraException) {
        failingOnce[method] = error
    }

    /** Records [call] as said, and throws what [method] is set to throw. */
    private fun record(call: String, method: String) {
        calls += call
        failingOnce.remove(method)?.let { throw it }
        failing[method]?.let { throw it }
    }

    private fun called(name: String, vararg args: Any?) {
        calls += (listOf(name) + args.map { it.toString() }).joinToString(" ")
        failingOnce.remove(name)?.let { throw it }
        failing[name]?.let { throw it }
    }

    override fun accounts(): List<Account> = accountList

    override fun mailboxes(accountId: String): List<MailboxEntry> {
        called("mailboxes", accountId)
        val gmail = accountList.first { it.id == accountId }.kind == AccountKind.GMAIL
        val split = if (gmail) {
            listOf(MailboxEntry(Mailbox.Inbox, MailboxSection.SPLIT, null)) +
                SplitCategory.entries.map { MailboxEntry(Mailbox.Split(it), MailboxSection.SPLIT, null) }
        } else {
            emptyList()
        }
        return split + MailboxEntry(Mailbox.Starred, MailboxSection.MAILBOXES, null) +
            MailboxEntry(Mailbox.Label("L1"), MailboxSection.LABELS, "Travel")
    }

    override fun cachedThreads(accountId: String, mailbox: Mailbox): List<ThreadRow> {
        called("cachedThreads", accountId, mailbox.routeId)
        return cached[ListingKey(accountId, mailbox)].orEmpty()
    }

    override fun refreshMailbox(accountId: String, mailbox: Mailbox): ThreadPage {
        called("refreshMailbox", accountId, mailbox.routeId)
        val key = ListingKey(accountId, mailbox)
        return pages[key] ?: ThreadPage(cached[key].orEmpty(), null)
    }

    override fun loadMore(accountId: String, mailbox: Mailbox, page: String): ThreadPage {
        called("loadMore", accountId, mailbox.routeId, page)
        return more[ListingKey(accountId, mailbox)] ?: ThreadPage(emptyList(), null)
    }

    override fun cachedCounts(accountId: String): List<LabelCount> {
        called("cachedCounts", accountId)
        return counts[accountId].orEmpty()
    }

    override fun counts(accountId: String, labelIds: List<String>): List<LabelCount> {
        called("counts", accountId)
        return counts[accountId].orEmpty().filter { it.labelId in labelIds }
    }

    override fun snoozed(accountId: String): List<SnoozedThread> {
        called("snoozed", accountId)
        return snoozedThreads[accountId].orEmpty()
    }

    override fun cachedAllInboxes(): List<ThreadRow> {
        called("cachedAllInboxes")
        return allInboxRows
    }

    override fun allInboxes(perAccount: UInt): AllInboxesPage {
        called("allInboxes", perAccount)
        return page(allInboxRows)
    }

    override fun cachedEveryMailbox(mailbox: Mailbox): List<ThreadRow> {
        called("cachedEveryMailbox", mailbox.routeId)
        return every[mailbox].orEmpty()
    }

    override fun everyMailbox(mailbox: Mailbox, perAccount: UInt): AllInboxesPage {
        called("everyMailbox", mailbox.routeId, perAccount)
        return page(every[mailbox].orEmpty())
    }

    override fun moveAccount(accountId: String, to: UInt) {
        called("moveAccount", accountId, to)
        val list = accountList.toMutableList()
        val account = list.removeAt(list.indexOfFirst { it.id == accountId })
        list.add(to.toInt(), account)
        accountList = list
    }

    // Adding and signing in

    override fun beginGoogleSignIn(redirectUri: String, accountId: String?, fullAccess: Boolean): SignInRequest {
        record("beginGoogle ${accountId ?: "new"}", "beginGoogleSignIn")
        return SignInRequest("r1", "https://accounts.google.com/o/oauth2/v2/auth?x=1")
    }

    override fun finishGoogleSignIn(requestId: String, callbackUrl: String): Account {
        record("finishGoogle $requestId", "finishGoogleSignIn")
        return keepAdded(AccountKind.GMAIL, "ana@gmail.com")
    }

    override fun cancelSignIn(requestId: String) {
        calls += "cancel $requestId"
    }

    override fun removeAccount(accountId: String) {
        record("remove $accountId", "removeAccount")
        accountList = accountList.filter { it.id != accountId }
    }

    override fun setDefaultAccount(accountId: String) {
        record("default $accountId", "setDefaultAccount")
        accountList = accountList.map { it.copy(isDefault = it.id == accountId) }
    }

    override fun discoverServers(email: String): Discovery {
        record("discover $email", "discoverServers")
        return discovery
    }

    override fun addImapAccount(email: String, servers: MailServers, password: String): Account {
        record(
            "addImap $email ${servers.imap.host}:${servers.imap.port} ${servers.smtp.host}:${servers.smtp.port} ${servers.username}",
            "addImapAccount",
        )
        this.password = password
        return keepAdded(AccountKind.IMAP, email)
    }

    override fun updateImapPassword(accountId: String, password: String): Account {
        record("updateImapPassword $accountId", "updateImapPassword")
        this.password = password
        return accountList.first { it.id == accountId }
    }

    override fun discoverJmap(email: String): JmapDiscovery? {
        record("discoverJmap $email", "discoverJmap")
        return jmap
    }

    override fun addJmapAccount(email: String, sessionUrl: String, token: String): Account {
        record("addJmap $email $sessionUrl", "addJmapAccount")
        this.token = token
        return keepAdded(AccountKind.JMAP, email, fastmail = jmap?.fastmail == true)
    }

    override fun addJmapPasswordAccount(email: String, sessionUrl: String, password: String, login: String?): Account {
        record("addJmapPassword $email $sessionUrl", "addJmapPasswordAccount")
        token = password
        return keepAdded(AccountKind.JMAP, email)
    }

    override fun updateJmapToken(accountId: String, token: String): Account {
        record("updateJmapToken $accountId", "updateJmapToken")
        this.token = token
        return accountList.firstOrNull { it.id == accountId } ?: throw NimbraException.NotFound()
    }

    private fun keepAdded(kind: AccountKind, email: String, fastmail: Boolean = false): Account {
        val account = Account("added", email, kind, false, emptyList(), fastmail = fastmail)
        accountList = accountList + account
        return account
    }

    private fun page(rows: List<ThreadRow>): AllInboxesPage {
        val unread = rows.filter { it.unread }.groupBy { it.accountId.orEmpty() }
        return AllInboxesPage(rows, accountList.map { LabelCount(it.id, (unread[it.id]?.size ?: 0).toUInt(), 0u) }, 0u)
    }

    companion object {
        val gmail = Account(id = "g1", email = "ana@gmail.com", kind = AccountKind.GMAIL, isDefault = true, aliases = emptyList())
        val gmail2 = Account(id = "g2", email = "ana@work.example.com", kind = AccountKind.GMAIL, isDefault = false, aliases = emptyList())
        val imap = Account(id = "i1", email = "ana@example.org", kind = AccountKind.IMAP, isDefault = false, aliases = emptyList())

        /** A row in [account] (null: the listing's own), at [seconds] since 1970. */
        fun row(id: String, account: String? = null, unread: Boolean = false, seconds: Long = 1_700_000_000, labels: List<String> = listOf("INBOX")) =
            ThreadRow(
                id = id, accountId = account, sender = "Mira", senderAddress = "mira@example.com", subject = id,
                snippet = "", timestampMs = seconds * 1000, messageCount = 1u, unread = unread, starred = false,
                labels = labels, participants = "Mira", loaded = true, brandDomain = null,
                authenticity = Authenticity.PASS, hasAttachments = false,
            )

        /** A model over [engine], its work run at once on the test's scheduler. */
        @OptIn(ExperimentalCoroutinesApi::class)
        fun model(engine: MailEngine, scope: TestScope) = AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined) },
            scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
        )
    }
}
