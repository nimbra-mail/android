package com.riangle.nimbra.model

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.key
import com.riangle.nimbra.core.GroupOptions
import com.riangle.nimbra.core.SenderGroup
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.AccountSecurity
import com.riangle.nimbra.core.ActionOutcome
import com.riangle.nimbra.core.AllInboxesPage
import com.riangle.nimbra.core.AttachmentFacts
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.CategoryStyle
import com.riangle.nimbra.core.Discovery
import com.riangle.nimbra.core.DraftParts
import com.riangle.nimbra.core.DraftQuote
import com.riangle.nimbra.core.FolderRole
import com.riangle.nimbra.core.InboxCategories
import com.riangle.nimbra.core.InboxCategory
import com.riangle.nimbra.core.JmapDiscovery
import com.riangle.nimbra.core.KeptSignaturePicture
import com.riangle.nimbra.core.KnownOpenPgpKey
import com.riangle.nimbra.core.Label
import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.MailServers
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxEntry
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.core.MailtoDraft
import com.riangle.nimbra.core.MessageProtection
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.OpenPgpKey
import com.riangle.nimbra.core.OpenPgpKeyTrust
import com.riangle.nimbra.core.OutgoingFile
import com.riangle.nimbra.core.OutgoingMessage
import com.riangle.nimbra.core.PaletteColor
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.Preferences
import com.riangle.nimbra.core.ProtectionProblem
import com.riangle.nimbra.core.RoleFolder
import com.riangle.nimbra.core.ScheduledSend
import com.riangle.nimbra.core.SecurityCertificate
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.core.SendLaterTime
import com.riangle.nimbra.core.SignInRequest
import com.riangle.nimbra.core.SignaturePicturePlacement
import com.riangle.nimbra.core.SignaturePictureSize
import com.riangle.nimbra.core.SnoozeTime
import com.riangle.nimbra.core.SnoozedThread
import com.riangle.nimbra.core.StarredSenderEntry
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadOutcome
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.core.TimeOfDay
import com.riangle.nimbra.core.Unsubscribe
import com.riangle.nimbra.engine.EngineFunctions
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.engine.unsupportedEngine
import java.net.URLDecoder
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
    /** What `loadMore` answers for one page token, over [more]. */
    val morePages = mutableMapOf<String, ThreadPage>()
    var allInboxRows = listOf<ThreadRow>()
    val every = mutableMapOf<Mailbox, List<ThreadRow>>()
    /** Calls that throw, by name. */
    val failing = mutableMapOf<String, NimbraException>()
    /** Calls that throw once, by name. */
    val failingOnce = mutableMapOf<String, NimbraException>()
    /** Called as a call throws from [failingOnce] (a test acting meanwhile). */
    var onFail: (() -> Unit)? = null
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

    /** Calls that throw for as many calls as given, by name. */
    val failingTimes = mutableMapOf<String, Pair<NimbraException, Int>>()

    // Reading
    /** What `readThread` brings, by thread id; else one plain message. */
    val threads = mutableMapOf<String, MailThread>()
    /** What `cachedThread` has, by thread id. */
    val kept = mutableMapOf<String, MailThread>()
    var markReadAfter: UInt? = 0u
    /** What `apply` answers when it does not fail. */
    var outcome = ActionOutcome.DONE
    /** Attachments' bytes, by attachment id. */
    val files = mutableMapOf<String, ByteArray>()
    var prefs: Preferences = standardPreferences

    private fun called(name: String, vararg args: Any?) {
        calls += (listOf(name) + args.map { it.toString() }).joinToString(" ")
        failingOnce.remove(name)?.let { onFail?.invoke(); throw it }
        failingTimes[name]?.let { (error, times) ->
            if (times <= 1) failingTimes.remove(name) else failingTimes[name] = error to times - 1
            throw error
        }
        failing[name]?.let { throw it }
    }

    override fun scheduledSends(accountId: String): List<ScheduledSend> = emptyList()

    override fun accounts(): List<Account> = accountList

    // An account's own settings, kept as the engine keeps them

    /** The labels each account's server lists. */
    val labelLists = mutableMapOf<String, List<Label>>()
    var roles = listOf<RoleFolder>()

    private fun change(accountId: String, change: (Account) -> Account) {
        if (accountList.none { it.id == accountId }) throw NimbraException.Invalid("No such account.")
        accountList = accountList.map { if (it.id == accountId) change(it) else it }
    }

    override fun turnAccountOff(accountId: String): Boolean {
        called("turnOff", accountId)
        if (accountList.none { it.id != accountId && !it.off }) return false
        change(accountId) { it.copy(off = true) }
        return true
    }

    override fun turnAccountOn(accountId: String): Boolean {
        called("turnOn", accountId)
        change(accountId) { it.copy(off = false) }
        return true
    }

    override fun muteAccount(accountId: String, muted: Boolean) {
        called("mute", accountId, muted)
        change(accountId) { it.copy(muted = muted) }
    }

    override fun setAlwaysBcc(accountId: String, addresses: List<String>): List<String> {
        called("alwaysBcc", accountId, addresses)
        change(accountId) { it.copy(alwaysBcc = addresses) }
        return addresses
    }

    override fun labels(accountId: String): List<Label> {
        called("labels", accountId)
        return labelLists[accountId].orEmpty()
    }

    override fun roleFolders(accountId: String): List<RoleFolder> {
        called("roleFolders", accountId)
        return roles
    }

    override fun setRoleFolder(accountId: String, role: FolderRole, labelId: String?) = called("setRole", accountId, role, labelId)

    override fun addSharedMailbox(accountId: String, address: String) {
        called("addShared", accountId, address)
        change(accountId) { it.copy(sharedMailboxes = it.sharedMailboxes + address) }
    }

    override fun removeSharedMailbox(accountId: String, address: String): Boolean {
        called("removeShared", accountId, address)
        change(accountId) { it.copy(sharedMailboxes = it.sharedMailboxes - address) }
        return true
    }

    override fun mailboxes(accountId: String): List<MailboxEntry> {
        called("mailboxes", accountId)
        val splits = when (categoriesOf(accountId).style) {
            CategoryStyle.OFF -> emptyList()
            CategoryStyle.CATEGORIES -> InboxSplit.gmail
            CategoryStyle.IMPORTANT_OTHER -> listOf(InboxSplit.IMPORTANT, InboxSplit.OTHER)
        }
        val split = if (splits.isEmpty()) emptyList() else {
            listOf(MailboxEntry(Mailbox.Inbox, MailboxSection.SPLIT, null)) + splits.map { MailboxEntry(it.mailbox, MailboxSection.SPLIT, null) }
        }
        return split + MailboxEntry(Mailbox.Starred, MailboxSection.MAILBOXES, null) +
            MailboxEntry(Mailbox.Label("L1"), MailboxSection.LABELS, "Travel")
    }

    // Inbox categories, kept as the engine keeps them: off until one is chosen

    val categories = mutableMapOf<String, InboxCategories>()
    val senderCategories = mutableMapOf<String, InboxCategory>()

    /** The account's inbox divided in People, Notifications and Newsletters, as if chosen before. */
    fun divide(accountId: String) {
        categories[accountId] = InboxCategories(CategoryStyle.CATEGORIES, false, false, emptyList())
    }

    private fun categoriesOf(accountId: String): InboxCategories =
        categories[accountId] ?: InboxCategories(CategoryStyle.OFF, false, false, emptyList())

    override fun inboxCategories(accountId: String): InboxCategories = categoriesOf(accountId)

    override fun setCategoryStyle(accountId: String, style: CategoryStyle) {
        called("setCategoryStyle", accountId, style)
        categories[accountId] = categoriesOf(accountId).copy(style = style)
    }

    override fun setSortOnGmail(accountId: String, on: Boolean) {
        called("setSortOnGmail", accountId, on)
        categories[accountId] = categoriesOf(accountId).copy(sortOnGmail = on)
    }

    override fun setImportantOnly(accountId: String, on: Boolean) {
        called("setImportantOnly", accountId, on)
        categories[accountId] = categoriesOf(accountId).copy(importantOnly = on)
    }

    override fun senderCategory(accountId: String, address: String): InboxCategory? {
        called("senderCategory", address)
        return senderCategories[address]
    }

    override fun chooseSenderCategory(accountId: String, address: String, category: InboxCategory?) {
        called("chooseSenderCategory", address, category)
        if (category == null) senderCategories -= address else senderCategories[address] = category
    }

    // One message a row

    /** What `messagesPage` brings, by listing and page (null: the first). */
    val messagePages = mutableMapOf<Pair<ListingKey, String?>, ThreadPage>()
    /** What `readMessage` reads, by row id. */
    val readMessages = mutableMapOf<String, MailThread>()
    var foundMessages = ThreadPage(emptyList(), null)
    val facts = mutableMapOf<String, Boolean>()

    override fun messagesPage(accountId: String, mailbox: Mailbox, page: String?, limit: UInt): ThreadPage {
        called("messagesPage", accountId, mailbox.routeId, page, limit)
        if (mailbox == Mailbox.Snoozed || mailbox == Mailbox.Reminders) throw NimbraException.Invalid("Not one message a row.")
        return messagePages[ListingKey(accountId, mailbox) to page] ?: ThreadPage(emptyList(), null)
    }

    override fun readMessage(accountId: String, rowId: String): MailThread {
        called("readMessage", rowId)
        return readMessages[rowId] ?: throw NimbraException.NotFound()
    }

    override fun searchMessages(accountId: String, query: String, page: String?, limit: UInt): ThreadPage {
        called("searchMessages", query, page)
        return foundMessages
    }

    override fun searchAttachmentFacts(accountId: String, query: String, threadIds: List<String>, newestMs: Long): List<AttachmentFacts> {
        called("searchAttachmentFacts", threadIds.joinToString(","))
        return threadIds.map { AttachmentFacts(facts[it], null) }
    }

    /** An open group's older mail, by "account page" ("first" for the first). */
    val senderPages = mutableMapOf<String, ThreadPage>()

    override fun senderGroups(accountId: String?, mailbox: Mailbox, options: GroupOptions, rows: List<ThreadRow>): List<SenderGroup> {
        called("senderGroups", accountId ?: "all", mailbox.routeId, rows.size)
        return rows.filterNot { (options.unreadOnly && !it.unread) || (options.starredApart && it.starred) }
            .groupBy { it.senderAddress.orEmpty() }
            .filter { it.key.isNotEmpty() && it.value.size > 1 }
            .map { (sender, threads) -> SenderGroup(sender, threads.sortedByDescending { it.timestampMs }) }
    }

    override fun senderThreads(accountId: String, mailbox: Mailbox, address: String, unreadOnly: Boolean, page: String?): ThreadPage {
        called("senderThreads", accountId, page ?: "first")
        return senderPages["$accountId ${page ?: "first"}"] ?: ThreadPage(emptyList(), null)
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
        return morePages[page] ?: more[ListingKey(accountId, mailbox)] ?: ThreadPage(emptyList(), null)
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

    /** What the device keeps of every inbox, when not what the server lists; and the accounts that do not answer. */
    var keptInboxRows: List<ThreadRow>? = null
    val unreachable = mutableSetOf<String>()

    override fun cachedAllInboxes(): List<ThreadRow> {
        called("cachedAllInboxes")
        return keptInboxRows ?: allInboxRows
    }

    override fun allInboxes(perAccount: UInt): AllInboxesPage {
        called("allInboxes", perAccount)
        return page(allInboxRows.filter { it.accountId !in unreachable }.groupBy { it.accountId }.values.flatMap { it.take(perAccount.toInt()) }.sortedByDescending { it.timestampMs })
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

    // Signing and encrypting

    /** What `accountSecurity` says of an account; one without a key or a certificate otherwise. */
    val securities = mutableMapOf<String, AccountSecurity>()
    /** Why `protectionProblem` says a message cannot go as it asks; null when it can. */
    var problem: (OutgoingMessage) -> ProtectionProblem? = { null }
    /** The accounts' own keys, their certificates, and the key book. */
    val ownKeys = mutableMapOf<String, OpenPgpKey>()
    val certificates = mutableMapOf<String, SecurityCertificate>()
    val book = mutableListOf<KnownOpenPgpKey>()
    /** Whose keys a search brings: on their own domain, and on the key server. */
    val onDomain = mutableSetOf<String>()
    val onServer = mutableSetOf<String>()
    var keyless = listOf<String>()

    override fun accountSecurity(accountId: String): AccountSecurity {
        failing["accountSecurity"]?.let { throw it }
        failingOnce.remove("accountSecurity")?.let { throw it }
        return securities[accountId] ?: AccountSecurity(false, false, null, MessageProtection(false, false, SecurityScheme.SMIME))
    }

    override fun protectionProblem(accountId: String, message: OutgoingMessage): ProtectionProblem? {
        called("protectionProblem", accountId)
        return problem(message)
    }

    override fun setDefaultProtection(accountId: String, sign: Boolean, encrypt: Boolean) {
        called("setDefaultProtection", accountId, sign, encrypt)
        val now = accountSecurity(accountId)
        securities[accountId] = now.copy(protection = now.protection.copy(sign = sign, encrypt = encrypt))
    }

    override fun chooseSecurityScheme(accountId: String, scheme: SecurityScheme) {
        called("chooseScheme", accountId, scheme)
        val now = accountSecurity(accountId)
        securities[accountId] = now.copy(scheme = scheme, protection = now.protection.copy(scheme = scheme))
    }

    override fun refreshOpenpgpKey(accountId: String) {}

    override fun openpgpKey(accountId: String): OpenPgpKey? = ownKeys[accountId]

    override fun generateOpenpgpKey(accountId: String): OpenPgpKey {
        called("generateKey", accountId)
        return SecurityFixture.key("own-$accountId").also { ownKeys[accountId] = it }
    }

    override fun importOpenpgpKey(accountId: String, bytes: ByteArray, passphrase: String?): OpenPgpKey {
        called("importKey", accountId, if (passphrase == null) "locked" else "unlocked")
        return SecurityFixture.key("imported").also { ownKeys[accountId] = it }
    }

    override fun removeOpenpgpKey(accountId: String) {
        called("removeKey", accountId)
        ownKeys -= accountId
    }

    override fun openpgpPublicKeyFile(accountId: String): OutgoingFile? =
        ownKeys[accountId]?.let { OutgoingFile("OpenPGP_$accountId.asc", "application/pgp-keys", accountId.toByteArray()) }

    override fun exportOpenpgpPublicKey(accountId: String): String? = ownKeys[accountId]?.let { "public $accountId" }

    override fun exportOpenpgpBackup(accountId: String, passphrase: String?): String? {
        called("backup", accountId, if (passphrase == null) "open" else "locked")
        return ownKeys[accountId]?.let { "secret $accountId" }
    }

    override fun smimeCertificate(accountId: String): SecurityCertificate? = certificates[accountId]

    override fun importSmimeCertificate(accountId: String, p12: ByteArray, password: String): SecurityCertificate {
        called("importCertificate", accountId)
        return SecurityFixture.certificate.also { certificates[accountId] = it }
    }

    override fun openpgpBook(): List<KnownOpenPgpKey> = book.toList()

    override fun openpgpKnownKey(fingerprint: String): KnownOpenPgpKey? = book.firstOrNull { it.key.fingerprint == fingerprint }

    override fun openpgpKeyBefore(fingerprint: String): KnownOpenPgpKey? = book.firstOrNull { it.trust != OpenPgpKeyTrust.CHANGED }

    override fun importOpenpgpPublicKeys(bytes: ByteArray): List<OpenPgpKey> {
        called("importPublicKeys", bytes.size)
        return listOf(SecurityFixture.key("a"), SecurityFixture.key("b"))
    }

    override fun verifyOpenpgpKey(fingerprint: String) {
        called("verifyKey", fingerprint)
        book.replaceAll { if (it.key.fingerprint == fingerprint) it.copy(trust = OpenPgpKeyTrust.VERIFIED) else it }
    }

    override fun removeOpenpgpBookKey(fingerprint: String) {
        called("removeBookKey", fingerprint)
        book.removeAll { it.key.fingerprint == fingerprint }
    }

    override fun discoverOpenpgpKey(accountId: String, address: String): OpenPgpKey? {
        called("discover", address)
        return if (address in onDomain) SecurityFixture.key(address).also { keyless = keyless - address } else null
    }

    override fun searchOpenpgpKeyserver(address: String): OpenPgpKey? {
        called("keyserver", address)
        return if (address in onServer) SecurityFixture.key(address).also { keyless = keyless - address } else null
    }

    override fun missingOpenpgpKeys(addresses: List<String>): List<String> = addresses.filter { it in keyless }

    // Reading and actions

    override fun cachedThread(accountId: String, threadId: String): MailThread? {
        called("cachedThread", threadId)
        return kept[threadId]
    }

    override fun readThread(accountId: String, threadId: String): MailThread {
        called("read", threadId)
        return threads[threadId] ?: MailThread(threadId, listOf(message("m-$threadId")))
    }

    override fun preferences(): Preferences = prefs

    override fun setPreferences(preferences: Preferences) {
        called("setPreferences")
        prefs = preferences
    }

    override fun markReadAfterMs(): UInt? = markReadAfter

    /** The people whose new mail gets a star, one list for the device. */
    val starred = mutableListOf<StarredSenderEntry>()

    override fun starredSenders(): List<StarredSenderEntry> {
        called("starredSenders")
        return starred.toList()
    }

    override fun starSender(address: String): Boolean {
        called("starSender", address)
        if (!FakeFunctions().isEmailAddress(address)) throw NimbraException.Invalid("That is not an email address.")
        if (starred.any { it.address.equals(address, ignoreCase = true) }) return false
        starred += StarredSenderEntry(address.lowercase(), 1_800_000_000_000)
        return true
    }

    override fun unstarSender(address: String): StarredSenderEntry? {
        called("unstarSender", address)
        val entry = starred.firstOrNull { it.address.equals(address, ignoreCase = true) } ?: return null
        starred -= entry
        return entry
    }

    override fun restoreStarredSender(sender: StarredSenderEntry) {
        called("restoreStarredSender", sender.address)
        starred += sender
    }

    override fun apply(accountId: String, threadId: String, action: ThreadAction): ActionOutcome {
        called("apply", threadId, action)
        return outcome
    }

    /** What `applyMany` and `relabelMany` answer for a thread, by id (else as [outcome]). */
    val manyOutcomes = mutableMapOf<String, ThreadOutcome>()
    /** Called as each `applyMany` and `relabelMany` goes out, with its threads (a test acting meanwhile). */
    var onMany: ((List<String>) -> Unit)? = null

    override fun applyMany(accountId: String, threadIds: List<String>, action: ThreadAction): List<ThreadOutcome> {
        onMany?.invoke(threadIds)
        called("applyMany", threadIds.joinToString(","), action)
        return manyOutcomes(threadIds)
    }

    override fun relabelMany(accountId: String, threadIds: List<String>, add: List<String>, remove: List<String>): List<ThreadOutcome> {
        onMany?.invoke(threadIds)
        called("relabelMany", threadIds.joinToString(","), "+$add", "-$remove")
        return manyOutcomes(threadIds)
    }

    private fun manyOutcomes(threadIds: List<String>): List<ThreadOutcome> =
        threadIds.map { manyOutcomes[it] ?: if (outcome == ActionOutcome.QUEUED) ThreadOutcome.Queued else ThreadOutcome.Done }

    override fun moveToInbox(accountId: String, threadId: String, from: Mailbox): ActionOutcome {
        called("moveToInbox", threadId, from.routeId)
        return outcome
    }

    override fun deleteThread(accountId: String, threadId: String) = called("delete", threadId)

    override fun snooze(accountId: String, threadId: String, untilMs: Long, onlyIfNoReply: Boolean) =
        called("snooze", threadId, onlyIfNoReply)

    override fun unsnooze(accountId: String, threadId: String) = called("unsnooze", threadId)

    override fun downloadAttachment(accountId: String, messageId: String, attachmentId: String): ByteArray {
        called("download", messageId, attachmentId)
        return files[attachmentId] ?: throw NimbraException.NotFound()
    }

    private fun page(rows: List<ThreadRow>): AllInboxesPage {
        val unread = rows.filter { it.unread }.groupBy { it.accountId.orEmpty() }
        return AllInboxesPage(rows, accountList.filter { it.id !in unreachable }.map { LabelCount(it.id, (unread[it.id]?.size ?: 0).toUInt(), 0u) }, unreachable.size.toUInt())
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
        fun model(engine: MailEngine, scope: TestScope, functions: EngineFunctions = FakeFunctions(), files: AttachmentFiles? = null) = AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = functions) },
            scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
            files = files,
        )

        /** One message from Ana, with [html] and a file when asked. */
        fun message(
            id: String,
            html: String? = null,
            attachments: List<AttachmentInfo> = emptyList(),
            unsubscribe: String? = null,
            authenticity: Authenticity = Authenticity.UNKNOWN,
            from: Person = Person("Ana Lima", "ana@example.com"),
        ) = MailMessage(
            key = "", from = from, to = emptyList(), cc = emptyList(), bcc = emptyList(), replyTo = null,
            sender = from.name, address = from.address, others = emptyList(), messageId = id,
            timestampMs = 1_800_000_000_000, snippet = "Hi", blocks = emptyList(), text = "Hi", html = html,
            attachments = attachments, unsubscribe = unsubscribe, authenticity = authenticity, ownCopy = false,
        )
    }
}

/**
 * The engine's free functions as the tests need them, without the native engine: what undoes
 * an action, whose images load (by Preferences' plain switch, or a listed address or domain),
 * the snooze times and typed times, and a fetched image (recorded).
 */
class FakeFunctions : EngineFunctions {
    val fetched = mutableListOf<String>()
    var snoozeTimes = listOf<SnoozeTime>()

    override fun undoAction(action: ThreadAction): ThreadAction? = when (action) {
        ThreadAction.DONE -> ThreadAction.MOVE_TO_INBOX
        ThreadAction.SPAM -> ThreadAction.NOT_SPAM
        ThreadAction.MOVE_TO_INBOX -> ThreadAction.DONE
        ThreadAction.TRASH -> ThreadAction.UNTRASH
        ThreadAction.UNTRASH -> ThreadAction.TRASH
        ThreadAction.STAR -> ThreadAction.UNSTAR
        ThreadAction.UNSTAR -> ThreadAction.STAR
        ThreadAction.MARK_READ -> ThreadAction.MARK_UNREAD
        ThreadAction.MARK_UNREAD -> ThreadAction.MARK_READ
        ThreadAction.NOT_SPAM -> ThreadAction.SPAM
    }

    override fun imagesLoad(preferences: Preferences, address: String, authenticity: Authenticity): Boolean =
        preferences.loadImages || (authenticity != Authenticity.FAIL && imagesListed(preferences.imagesFrom, address))

    override fun imagesEntry(address: String, wholeDomain: Boolean): String? {
        if (!address.contains('@')) return null
        return if (wholeDomain) address.substringAfter('@').lowercase() else address.lowercase()
    }

    override fun imagesListed(imagesFrom: List<String>, address: String): Boolean {
        val lower = address.lowercase()
        return lower in imagesFrom || lower.substringAfter('@') in imagesFrom
    }

    override fun snoozeTimes(): List<SnoozeTime> = snoozeTimes

    override fun parseTime(text: String): TimeOfDay? =
        Regex("^(\\d{1,2}):(\\d{2})$").find(text.trim())?.destructured?.let { (h, m) -> TimeOfDay(h.toUInt(), m.toUInt()) }

    override fun dayTime(year: Int, month: UInt, day: UInt, time: TimeOfDay): Long? = null

    override fun unsubscribeAction(link: String): Unsubscribe? = null

    /** The engine's `people_search_query`, roughly. */
    override fun peopleSearchQuery(address: String): String? {
        val trimmed = address.trim()
        val plain = Regex("^[^@\\s{}()\"]+@[^@\\s{}()\"]+\\.[^@\\s{}()\".]+$")
        return if (plain.matches(trimmed)) "with:$trimmed" else null
    }

    override fun fetchRemoteImage(url: String): ByteArray {
        fetched += url
        return byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
    }

    // Writing: the engine's HTML, made the same simple way every time, so a draft taken apart
    // again comes back as it was saved; and a `mailto:` link, read as the engine reads one.

    var sendLaterTimes = listOf<SendLaterTime>()

    /** As the engine checks it (core `mail::is_address`): plain ASCII, 254 bytes at most. */
    override fun isEmailAddress(text: String): Boolean = text.trim().let {
        it.length <= 254 && Regex("[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@(?!\\.)[A-Za-z0-9.-]*\\.[A-Za-z0-9.-]*(?<!\\.)").matches(it)
    }

    override fun messageHtml(written: String, signature: String?, quoted: String?): String =
        "<div dir=\"ltr\">$written</div>" + signature.orEmpty().let { if (it.isEmpty()) "" else "$SIGNATURE$it</div>" } +
            quoted.orEmpty().let { if (it.isEmpty()) "" else "<br>$QUOTE\">${textToHtml(it)}</div>" }

    override fun messageHtmlQuoting(written: String, signature: String?, quote: String): String =
        "<div dir=\"ltr\">$written</div>" + signature.orEmpty().let { if (it.isEmpty()) "" else "$SIGNATURE$it</div>" } + "<br>$quote"

    /** What was written, without the wrapper and line break around it, and the quote block as it is. */
    override fun draftParts(html: String): DraftQuote? {
        val at = html.indexOf(QUOTE).takeIf { it >= 0 } ?: return null
        var written = html.substring(0, at).removeSuffix("<br>")
        val wrapper = "<div dir=\"ltr\">"
        if (written.startsWith(wrapper)) {
            written = written.removePrefix(wrapper)
            val signature = written.indexOf(SIGNATURE)
            written = if (signature >= 0) {
                written.substring(0, signature).removeSuffix("</div>") + written.substring(signature)
            } else {
                written.removeSuffix("</div>")
            }
        }
        return DraftQuote(written, html.substring(at))
    }

    override fun splitDraftHtml(html: String): DraftParts {
        val at = html.indexOf(SIGNATURE)
        if (at < 0) return DraftParts(html, null)
        val written = html.substring(0, at)
        val signature = html.substring(at + SIGNATURE.length).removeSuffix("</div>")
        // What message_html put around what was written stays, as the engine's does.
        return DraftParts(written, signature)
    }

    override fun textToHtml(text: String): String = text.split("\n").joinToString("") { line ->
        val escaped = line.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        if (escaped.isEmpty()) "<div><br></div>" else "<div>$escaped</div>"
    }

    override fun parseMailto(link: String): MailtoDraft? {
        if (!link.startsWith("mailto:", ignoreCase = true)) return null
        val rest = link.substring("mailto:".length)
        val to = rest.substringBefore('?')
        val query = rest.substringAfter('?', "").split('&').filter { it.contains('=') }
            .associate { it.substringBefore('=').lowercase() to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        fun list(value: String?) = value.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        return MailtoDraft(list(URLDecoder.decode(to, "UTF-8")), list(query["cc"]), list(query["bcc"]), query["subject"].orEmpty(), query["body"].orEmpty(), query["from"])
    }

    override fun messageLink(messageId: String): String? =
        messageId.takeIf { '@' in it && ' ' !in it }?.let { "nimbra://message/" + it.removeSurrounding("<", ">") }

    override fun parseMessageLink(link: String): String? =
        link.takeIf { it.startsWith("nimbra://message/") }?.let { "<${it.removePrefix("nimbra://message/")}>" }

    override fun sendLaterTimes(): List<SendLaterTime> = sendLaterTimes

    override fun contactScanPauseSeconds(): UInt = 30u

    /** The signature pictures kept: `nimbra-sig:` addresses and their `data:` images. */
    val signaturePictures = mutableMapOf<String, String>()
    var pictureRefused: NimbraException? = null

    override fun addSignaturePicture(bytes: ByteArray): KeptSignaturePicture {
        pictureRefused?.let { throw it }
        val id = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        signaturePictures["nimbra-sig:$id"] = "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(bytes)
        return KeptSignaturePicture(id, "nimbra-sig:$id", 200u, 100u)
    }

    /** As the engine lays a picture out (`signature::inline_picture`, cleaned). */
    override fun signaturePictureHtml(
        text: String,
        picture: KeptSignaturePicture,
        alt: String,
        placement: SignaturePicturePlacement,
        size: SignaturePictureSize,
    ): String {
        val tall = when (size) {
            SignaturePictureSize.SMALL -> 40u
            SignaturePictureSize.MEDIUM -> 64u
            SignaturePictureSize.LARGE -> 96u
        }
        val height = minOf(tall, picture.height)
        val width = (picture.width * height + picture.height - 1u) / picture.height
        val said = if (alt.isEmpty()) "" else " alt=\"${SignatureHTML.escape(alt, quotes = true)}\""
        val image = "<img src=\"${picture.src}\"$said width=\"$width\" height=\"$height\" style=\"vertical-align:middle\">"
        if (placement == SignaturePicturePlacement.ABOVE || text.isEmpty()) return "<div>$image</div>$text"
        return "<table border=\"0\" cellpadding=\"0\" cellspacing=\"0\"><tbody><tr><td valign=\"middle\" style=\"padding-right:16px\">" +
            "$image</td><td valign=\"middle\">$text</td></tr></tbody></table>"
    }

    override fun signaturePictureDataUri(src: String): String? = signaturePictures[src]

    override fun signatureHtmlShown(html: String): String =
        signaturePictures.entries.fold(html) { shown, (src, data) -> shown.replace(src, data) }

    /** The engine's palette (`label_colors::PALETTE`), as the Mac orders it. */
    override fun colorPalette(): List<PaletteColor> = listOf(
        "Red" to "#fb4c2f", "Orange" to "#ffad47", "Yellow" to "#fad165", "Green" to "#16a766", "Mint" to "#43d692",
        "Teal" to "#2da2bb", "Blue" to "#4a86e8", "Purple" to "#a479e2", "Pink" to "#f691b3", "Gray" to "#999999",
    ).map { (name, hex) -> PaletteColor(name, hex) }

    override fun settingsBackupFileName(): String = "Nimbra Settings.json"

    companion object {
        const val SIGNATURE = "<div class=\"signature\">"
        const val QUOTE = "<div class=\"gmail_quote"
    }
}
