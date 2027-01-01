package com.riangle.nimbra.model

import com.riangle.nimbra.core.StarredSenderEntry
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.AccountPhoto
import com.riangle.nimbra.core.AccountSecurity
import com.riangle.nimbra.core.AccountStorage
import com.riangle.nimbra.core.ActionOutcome
import com.riangle.nimbra.core.Alias
import com.riangle.nimbra.core.AliasSignatureChoice
import com.riangle.nimbra.core.AllInboxesPage
import com.riangle.nimbra.core.AnswerKind
import com.riangle.nimbra.core.AppPasswordProvider
import com.riangle.nimbra.core.AttachmentFacts
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.AvatarSource
import com.riangle.nimbra.core.BackupReview
import com.riangle.nimbra.core.CatchUpResult
import com.riangle.nimbra.core.CategoryStyle
import com.riangle.nimbra.core.ChangeWatch
import com.riangle.nimbra.core.DeletedTemplate
import com.riangle.nimbra.core.Discovery
import com.riangle.nimbra.core.DraftMessage
import com.riangle.nimbra.core.DraftStart
import com.riangle.nimbra.core.DraftState
import com.riangle.nimbra.core.FilterProblem
import com.riangle.nimbra.core.FolderRole
import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.core.GroupOptions
import com.riangle.nimbra.core.ImageKind
import com.riangle.nimbra.core.InboxCategories
import com.riangle.nimbra.core.InboxCategory
import com.riangle.nimbra.core.JmapDiscovery
import com.riangle.nimbra.core.KeyImportProblem
import com.riangle.nimbra.core.KnownOpenPgpKey
import com.riangle.nimbra.core.Label
import com.riangle.nimbra.core.LabelCount
import com.riangle.nimbra.core.LinkedMessage
import com.riangle.nimbra.core.MailHeld
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.MailFilter
import com.riangle.nimbra.core.MailServers
import com.riangle.nimbra.core.MailTemplate
import com.riangle.nimbra.core.MailThread
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxEntry
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.core.MessageBin
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.NoHandle
import com.riangle.nimbra.core.OpenPgpKey
import com.riangle.nimbra.core.OutgoingFile
import com.riangle.nimbra.core.OutgoingMessage
import com.riangle.nimbra.core.OutgoingSend
import com.riangle.nimbra.core.OwnPicture
import com.riangle.nimbra.core.PaletteColor
import com.riangle.nimbra.core.PendingWork
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.core.Preferences
import com.riangle.nimbra.core.ProtectionProblem
import com.riangle.nimbra.core.ReplyRef
import com.riangle.nimbra.core.RoleFolder
import com.riangle.nimbra.core.SavedDraft
import com.riangle.nimbra.core.ScheduledOutcome
import com.riangle.nimbra.core.ScheduledReport
import com.riangle.nimbra.core.ScheduledSend
import com.riangle.nimbra.core.SecurityCertificate
import com.riangle.nimbra.core.SecurityScheme
import com.riangle.nimbra.core.SendOutcome
import com.riangle.nimbra.core.SenderGroup
import com.riangle.nimbra.core.SenderPicture
import com.riangle.nimbra.core.SenderPictureRequest
import com.riangle.nimbra.core.SentCopy
import com.riangle.nimbra.core.SharedPlace
import com.riangle.nimbra.core.SharedRole
import com.riangle.nimbra.core.SignInRequest
import com.riangle.nimbra.core.SignatureInfo
import com.riangle.nimbra.core.SnoozedThread
import com.riangle.nimbra.core.Space
import com.riangle.nimbra.core.SplitCategory
import com.riangle.nimbra.core.SyncResult
import com.riangle.nimbra.core.SystemContact
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadOutcome
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.core.UnsentReport
import com.riangle.nimbra.core.WatchOutcome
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
    /** The demo's offline state (`--ez offline true`): sends wait for the connection. */
    private val offline: Boolean = false,
    /**
     * The demo's first sync (`--ez firstSync true`): the inboxes start with nothing kept, and
     * their first listing takes [firstSyncHoldMs].
     */
    firstSync: Boolean = false,
    private val firstSyncHoldMs: Long = 8_000,
    /** The colours an account or label can take: the engine's palette, asked only when one is picked. */
    private val palette: () -> List<PaletteColor> = { functions.colorPalette() },
    /**
     * The Preferences it starts with: the Mac's defaults, or the demo launch's
     * (`--es readerImages off`, `--ez badgeAllFolders true`).
     */
    preferences: Preferences = standardPreferences,
    /** A draft gone from Drafts was sent elsewhere rather than deleted (the demo's `--es draftState sent`). */
    private val draftsSentElsewhere: Boolean = false,
    /** Its Spaces: none, or the demo's (`--ez sampleSpaces true`, [SampleSpaces.sample]). */
    private val spaceKeeper: SampleSpaces = SampleSpaces(),
    /** Who waits in Gatekeeper, on for every account: none when it has no mail at all (the demo's Inbox zero). */
    unanswered: List<SampleData.Item> = if (items.isEmpty()) emptyList() else SampleData.waiting(),
    /** Its templates: the demo's five. */
    private val templateKeeper: SampleTemplates = SampleTemplates(SampleTemplates.sample),
) : MailEngine by unsupportedEngine() {
    private val lock = Any()
    /** The accounts whose inbox was listed (all of them, but in the first-sync demo). */
    private val synced = if (firstSync) mutableSetOf() else accounts.map { it.id }.toMutableSet()
    /** When the first-sync demo's first listing ends, once one started, in ms since 1970. */
    private var firstSyncEnds: Long? = null
    private var accounts: List<Account> = accounts
    private val ids = accounts.map { it.id }.toSet()
    /** The inboxes' threads, with more from Stripe when the demo starts with mail grouped. */
    private val items = (items + if (preferences.groupBySender && items.isNotEmpty()) SampleData.groupedMail() else emptyList()).toMutableList()
    /** Threads outside the inboxes (Drafts, Sent, Done, Trash, Spam), each in its mailbox. */
    private val filed = SampleData.filed().filter { it.item.account.id in ids }.toMutableList()
    /** The first mail of the people who wait in Gatekeeper, out of every list. */
    private val held = unanswered.filter { it.account.id in ids }.toMutableList()
    /** Gatekeeper's switch, by account. */
    private val screeners = ids.associateWith { true }.toMutableMap()
    /** The threads of the people answered in Gatekeeper, for Undo, by account and address. */
    private val answered = mutableMapOf<Pair<String, String>, List<String>>()
    private val snoozed = SampleData.reminders().filter { it.accountId in ids }.toMutableList()
    /** Labels, the threads they are on, and blocked senders, as they change. */
    private val labelling = SampleLabelling(
        items + held + filed.map { it.item },
        SampleData.labels.filterKeys { it in ids },
        SampleData.blocked.filterKeys { it in ids },
    )
    private var preferences = preferences
    /** What `countUnreadElsewhere` last counted, by account, for the badge. */
    private val unreadElsewhere = mutableMapOf<String, UInt>()
    /** The colours picked behind people's initials, by address. */
    private val avatarColors = mutableMapOf<String, String>()
    /** Signatures, as Settings keeps them: two for the work account. */
    private val signatureList = SampleData.signatures.toMutableList()
    private var nextSignature = 1
    /** What each alias's signature follows, by account then lowercased address; none there follows the account's default. */
    private val aliasSignatures = mutableMapOf<String, MutableMap<String, AliasSignatureChoice>>()
    /** Drafts saved here, by id (a demo draft's id is its thread's). */
    private val drafts = mutableMapOf<String, OutgoingMessage>()
    /** Messages waiting for the connection, by account. */
    private val waiting = mutableMapOf<String, MutableList<OutgoingSend>>()
    /** Send later, by account. */
    private val scheduled = mutableMapOf<String, MutableList<ScheduledSend>>()
    /** Where senders' pictures come from (Profile Pictures), the pictures chosen for the accounts, and the contacts handed over. */
    private var avatarSources = SampleData.avatarSources
    private val chosenPictures = mutableMapOf<String, ByteArray>()
    private var systemContacts = listOf<SystemContact>()
    /** Label colours by account then label id (`setLabelColor`), the sample's to start. */
    private val labelColors: MutableMap<String, MutableMap<String, String>> = SampleData.labelColors
        .mapValues { (_, colors) -> colors.entries.associate { SampleData.labelId(it.key) to it.value }.toMutableMap() }
        .toMutableMap()
    /** Accounts whose kept mail was cleared (`clearAccountMail`): they take less. */
    private val clearedAccounts = mutableSetOf<String>()

    // Accounts

    override fun accounts(): List<Account> = synchronized(lock) {
        spaceKeeper.adopt(accounts.map { it.id })
        spaceKeeper.resolved(accounts)
    }

    /** The accounts listed in the Space shown (every one without Spaces), as All inboxes lists them. */
    private fun listedAccounts(): List<Account> = synchronized(lock) { spaceKeeper.listed(spaceKeeper.resolved(accounts.filter { !it.off })) }

    // Spaces (core's `spaces.rs`, kept by [SampleSpaces])

    override fun spaces(): List<Space> = synchronized(lock) { spaceKeeper.spaces() }

    override fun activeSpace(): String = synchronized(lock) { spaceKeeper.active() }

    override fun spaceAccounts(): List<String> = listedAccounts().map { it.id }

    override fun spaceDefaultAccount(): String? = synchronized(lock) { spaceKeeper.defaultAccount(accounts.filter { !it.off }) }

    override fun makeSpace(firstName: String, name: String, icon: String?, color: String?, accountIds: List<String>): String {
        val hexes = palette().map { it.hex }.toSet()
        return synchronized(lock) { spaceKeeper.make(firstName, name, icon, color, accountIds, hexes, accounts) }
    }

    override fun updateSpace(spaceId: String, name: String, icon: String?, color: String?) {
        val hexes = palette().map { it.hex }.toSet()
        synchronized(lock) { spaceKeeper.update(spaceId, name, icon, color, hexes) }
    }

    override fun removeSpace(spaceId: String) = synchronized(lock) { spaceKeeper.remove(spaceId, accounts.map { it.id }) }

    override fun moveSpace(spaceId: String, to: UInt) = synchronized(lock) { spaceKeeper.move(spaceId, to, accounts.map { it.id }) }

    override fun setAccountSpace(accountId: String, spaceId: String) =
        synchronized(lock) { spaceKeeper.setAccountSpace(accountId, spaceId, accounts) }

    override fun switchSpace(spaceId: String) = synchronized(lock) { spaceKeeper.switch(spaceId) }

    override fun muteSpace(spaceId: String, muted: Boolean) = synchronized(lock) { spaceKeeper.mute(spaceId, muted) }

    override fun hideSpaceFromBadge(spaceId: String, hidden: Boolean) = synchronized(lock) { spaceKeeper.hideFromBadge(spaceId, hidden) }

    /** Off, unless it is the only one on. */
    override fun turnAccountOff(accountId: String): Boolean = synchronized(lock) {
        account(accountId)
        if (accounts.none { it.id != accountId && !it.off }) return false
        change(accountId) { it.copy(off = true) }
        true
    }

    override fun turnAccountOn(accountId: String): Boolean = synchronized(lock) {
        val was = account(accountId).off
        change(accountId) { it.copy(off = false) }
        was
    }

    override fun muteAccount(accountId: String, muted: Boolean) = change(accountId) { it.copy(muted = muted) }

    override fun notifiesAccount(accountId: String): Boolean = synchronized(lock) {
        accounts.any { it.id == accountId && !it.off && !it.muted } && !spaceKeeper.muted(accountId)
    }

    override fun setAlwaysBcc(accountId: String, addresses: List<String>): List<String> {
        val kept = addresses.distinctBy { it.lowercase() }
        change(accountId) { it.copy(alwaysBcc = kept) }
        return kept
    }

    override fun addSharedMailbox(accountId: String, address: String) =
        change(accountId) { it.copy(sharedMailboxes = it.sharedMailboxes + address) }

    override fun removeSharedMailbox(accountId: String, address: String): Boolean = synchronized(lock) {
        val had = account(accountId).sharedMailboxes.any { it.equals(address, ignoreCase = true) }
        change(accountId) { account -> account.copy(sharedMailboxes = account.sharedMailboxes.filterNot { it.equals(address, ignoreCase = true) }) }
        had
    }

    /** The folders picked for the accounts' jobs, by account. */
    private val roleFolders = mutableMapOf<String, MutableMap<FolderRole, String>>()

    /** Gmail has only the label Archive adds; any other account, its server's own folders until one is picked. */
    override fun roleFolders(accountId: String): List<RoleFolder> = synchronized(lock) {
        val chosen = roleFolders[accountId].orEmpty()
        if (account(accountId).kind == AccountKind.GMAIL) return listOf(RoleFolder(FolderRole.ARCHIVE, chosen[FolderRole.ARCHIVE], null, null))
        val names = labels(accountId).associate { it.id to it.name }
        FolderRole.entries.map { role ->
            val id = chosen[role]
            RoleFolder(role, id, id ?: "sample-${role.name}", id?.let { names[it] } ?: role.name.lowercase().replaceFirstChar(Char::uppercase))
        }
    }

    override fun setRoleFolder(accountId: String, role: FolderRole, labelId: String?): Unit = synchronized(lock) {
        account(accountId)
        val chosen = roleFolders.getOrPut(accountId) { mutableMapOf() }
        if (labelId == null) chosen -= role else chosen[role] = labelId
    }

    private fun change(accountId: String, change: (Account) -> Account) = synchronized(lock) {
        if (accounts.none { it.id == accountId }) throw NimbraException.Invalid(UNKNOWN_ACCOUNT)
        accounts = accounts.map { if (it.id == accountId) change(it) else it }
    }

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

    /** As the engine keeps it: one line, no control characters, held to 64, trimmed. */
    override fun setAccountNickname(accountId: String, nickname: String) = synchronized(lock) {
        if (accounts.none { it.id == accountId }) throw NimbraException.Invalid(UNKNOWN_ACCOUNT)
        val line = nickname.filter { !Character.isISOControl(it) }.take(64).trim()
        accounts = accounts.map { if (it.id == accountId) it.copy(nickname = line) else it }
    }

    override fun avatarColor(address: String): String? = synchronized(lock) { avatarColors[address.trim().lowercase()] }

    override fun setAvatarColor(address: String, color: String?) {
        val kept = color?.let(::paletteColor)
        synchronized(lock) {
            val key = address.trim().lowercase()
            if (kept == null) avatarColors.remove(key) else avatarColors[key] = kept
        }
    }

    override fun setAccountColor(accountId: String, color: String?) {
        val kept = color?.let(::paletteColor)
        synchronized(lock) {
            if (accounts.none { it.id == accountId }) throw NimbraException.Invalid(UNKNOWN_ACCOUNT)
            accounts = accounts.map { if (it.id == accountId) it.copy(color = kept) else it }
        }
    }

    /** [color] when it is one of the palette's (any case), in lower case; else null, as the engine takes any other. */
    private fun paletteColor(color: String): String? {
        val lower = color.lowercase()
        return lower.takeIf { palette().any { it.hex == lower } }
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
        // A domain whose own server name is an alias for a hosting company's, as the demo's
        // `--es imapDemo certificate` types it: its certificate is for the company's names.
        if (email.endsWith("@studio.example") && servers.imap.host != "box12.mailhost.net") {
            throw NimbraException.CertificateName(true, servers.imap.host, listOf("*.mailhost.net", "mailhost.net"), "box12.mailhost.net")
        }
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

    /** How each account's inbox is divided: off until chosen, as the sample Gmail account has. */
    private val categories = mutableMapOf(SampleData.work.id to InboxCategories(CategoryStyle.CATEGORIES, false, false, emptyList()))
    private val senderCategories = mutableMapOf<Pair<String, String>, InboxCategory>()
    private val messages = SampleMessages()

    private fun splits(accountId: String): List<InboxSplit> = when (inboxCategories(accountId).style) {
        CategoryStyle.OFF -> emptyList()
        CategoryStyle.CATEGORIES -> InboxSplit.gmail
        CategoryStyle.IMPORTANT_OTHER -> listOf(InboxSplit.IMPORTANT, InboxSplit.OTHER)
    }

    override fun inboxCategories(accountId: String): InboxCategories = synchronized(lock) {
        val gmail = account(accountId).kind == AccountKind.GMAIL
        val kept = categories[accountId] ?: InboxCategories(CategoryStyle.OFF, false, false, emptyList())
        val choices = when {
            gmail && !kept.sortOnGmail -> emptyList()
            kept.style == CategoryStyle.CATEGORIES -> listOf(InboxCategory.PEOPLE, InboxCategory.FORUMS, InboxCategory.NEWSLETTERS)
            kept.style == CategoryStyle.IMPORTANT_OTHER -> listOf(InboxCategory.UPDATES, InboxCategory.FORUMS)
            else -> emptyList()
        }
        kept.copy(choices = choices)
    }

    override fun setCategoryStyle(accountId: String, style: CategoryStyle) = synchronized(lock) {
        categories[accountId] = inboxCategories(accountId).copy(style = style)
    }

    override fun setSortOnGmail(accountId: String, on: Boolean) = synchronized(lock) {
        if (account(accountId).kind != AccountKind.GMAIL) throw NimbraException.Unsupported()
        categories[accountId] = inboxCategories(accountId).copy(sortOnGmail = on)
    }

    override fun setImportantOnly(accountId: String, on: Boolean) = synchronized(lock) {
        categories[accountId] = inboxCategories(accountId).copy(importantOnly = on)
    }

    override fun senderCategory(accountId: String, address: String): InboxCategory? =
        synchronized(lock) { senderCategories[accountId to address.lowercase()] }

    override fun chooseSenderCategory(accountId: String, address: String, category: InboxCategory?) = synchronized(lock) {
        val key = accountId to address.lowercase()
        if (category == null) senderCategories -= key else senderCategories[key] = category
    }

    /** The category an inbox thread is in: the sender's as chosen, else the sample's own. */
    private fun categoryOf(item: SampleData.Item): SplitCategory =
        when (senderCategories[item.account.id to item.row.senderAddress.orEmpty().lowercase()]) {
            null -> item.category ?: SplitCategory.PRIMARY
            InboxCategory.PEOPLE -> SplitCategory.PRIMARY
            InboxCategory.UPDATES, InboxCategory.FORUMS -> SplitCategory.UPDATES
            InboxCategory.NEWSLETTERS -> SplitCategory.PROMOTIONS
        }

    private fun isIn(split: InboxSplit, item: SampleData.Item): Boolean = when (split) {
        InboxSplit.PRIMARY -> categoryOf(item) == SplitCategory.PRIMARY
        InboxSplit.UPDATES -> categoryOf(item) == SplitCategory.UPDATES
        InboxSplit.PROMOTIONS -> categoryOf(item) == SplitCategory.PROMOTIONS
        InboxSplit.OTHER -> categoryOf(item) == SplitCategory.PROMOTIONS ||
            senderCategories[item.account.id to item.row.senderAddress.orEmpty().lowercase()] == InboxCategory.FORUMS
        InboxSplit.IMPORTANT -> !isIn(InboxSplit.OTHER, item)
    }

    // One message a row

    private fun samples(accountId: String): List<SampleData.Item> = (items + filed.map { it.item }).filter { it.account.id == accountId }

    override fun messagesPage(accountId: String, mailbox: Mailbox, page: String?, limit: UInt): ThreadPage = synchronized(lock) {
        if (offline) throw NimbraException.Offline()
        val listed = cachedThreads(accountId, mailbox).map { it.id }.toSet()
        val all = samples(accountId)
        ThreadPage(messages.page(mailbox, all.filter { it.row.id in listed }, all), null)
    }

    override fun readMessage(accountId: String, rowId: String): MailThread = synchronized(lock) {
        if (offline) throw NimbraException.Offline()
        messages.one(rowId, samples(accountId)).thread
    }

    override fun searchMessages(accountId: String, query: String, page: String?, limit: UInt): ThreadPage = synchronized(lock) {
        if (offline) throw NimbraException.Offline()
        val found = search(accountId, query, page, limit).threads.map { it.id }.toSet()
        // A filter's search, with its own words ("or", phrases), finds the messages it is about.
        val rows = if (found.isEmpty()) filterMatches(accountId, query).map { it.row }
        else messages.of(samples(accountId).filter { it.row.id in found }).map { it.row }
        ThreadPage(rows, null)
    }

    // Mail filters (AppModelFilters)

    private val filterKeeper = SampleFilters(ids)

    /** The messages a filter's search finds, newest first: none the user wrote, nor in Trash or Spam. */
    private fun filterMatches(accountId: String, query: String): List<SampleMessages.One> {
        val own = account(accountId).email
        val out = setOf(Mailbox.Trash, Mailbox.Spam, Mailbox.Drafts, Mailbox.Sent)
        val kept = (items + filed.filter { it.mailbox !in out }.map { it.item }).filter { it.account.id == accountId }
        return messages.of(kept).filter { one ->
            val message = one.thread.messages.first()
            !message.ownCopy && !message.from.address.equals(own, ignoreCase = true) && SampleFilters.matches(one, query)
        }
    }

    override fun filters(accountId: String): List<MailFilter> = synchronized(lock) { filterKeeper.list(account(accountId).id) }

    override fun filterProblem(accountId: String, filter: MailFilter): FilterProblem? =
        synchronized(lock) { filterKeeper.problem(account(accountId).id, filter) }

    override fun saveFilter(accountId: String, filter: MailFilter): MailFilter = synchronized(lock) { filterKeeper.save(account(accountId).id, filter) }

    override fun deleteFilter(accountId: String, filterId: String) = synchronized(lock) { filterKeeper.delete(accountId, filterId) }

    override fun moveFilter(accountId: String, filterId: String, to: UInt) = synchronized(lock) { filterKeeper.move(accountId, filterId, to.toInt()) }

    override fun countFilterMatches(accountId: String, query: String): UInt = synchronized(lock) {
        if (offline) throw NimbraException.Offline()
        filterMatches(accountId, query).size.toUInt()
    }

    /** Done to the conversations of the messages found: the demo's lists are of conversations. */
    override fun applyFilter(accountId: String, filter: MailFilter): UInt = synchronized(lock) {
        if (offline) throw NimbraException.Offline()
        val found = filterMatches(accountId, filter.query)
        val inbox = items.map { it.row.id }.toSet()
        for (id in found.map { it.item.row.id }.distinct()) {
            if (filter.markRead) apply(accountId, id, ThreadAction.MARK_READ)
            if (filter.star) apply(accountId, id, ThreadAction.STAR)
            if (filter.labelIds.isNotEmpty()) labelling.relabel(accountId, id, filter.labelIds, emptyList())
            filter.moveTo?.let { labelling.move(accountId, id, it, fromInbox = id in inbox) }
            if (filter.trash) apply(accountId, id, ThreadAction.TRASH) else if (filter.archive && id in inbox) apply(accountId, id, ThreadAction.DONE)
        }
        found.size.toUInt()
    }

    /** Nothing came while the demo was closed. */
    override fun sweepFilters(accountId: String): UInt = 0u

    override fun searchAttachmentFacts(accountId: String, query: String, threadIds: List<String>, newestMs: Long): List<AttachmentFacts> =
        threadIds.map { AttachmentFacts(files = null, invite = null) }

    override fun mailboxes(accountId: String): List<MailboxEntry> = synchronized(lock) {
        val gmail = account(accountId).kind == AccountKind.GMAIL
        val splits = splits(accountId)
        val split = if (splits.isEmpty()) emptyList() else {
            listOf(MailboxEntry(Mailbox.Inbox, MailboxSection.SPLIT, null)) + splits.map { MailboxEntry(it.mailbox, MailboxSection.SPLIT, null) }
        }
        // As the engine lists them: an account with its own servers has its inbox here and
        // no Important.
        val boxes = (if (split.isEmpty()) listOf(Mailbox.Inbox) else emptyList()) +
            (if (gmail) listOf(Mailbox.Starred, Mailbox.Important) else listOf(Mailbox.Starred)) +
            listOf(Mailbox.Snoozed, Mailbox.Reminders, Mailbox.Drafts, Mailbox.Sent, Mailbox.Done, Mailbox.AllMail, Mailbox.Spam, Mailbox.Trash)
        val names = labelling.names(accountId)
        val colors = labelColors[accountId].orEmpty()
        split +
            boxes.map { MailboxEntry(it, MailboxSection.MAILBOXES, null) } +
            names.map { name ->
                val id = SampleData.labelId(name)
                MailboxEntry(Mailbox.Label(id), MailboxSection.LABELS, name, colors[id])
            }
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
            // The first-sync demo's inbox: nothing kept until it is listed.
            Mailbox.Inbox -> if (accountId in synced) inboxes else emptyList()
            is Mailbox.Split, Mailbox.Priority, Mailbox.Other -> {
                val split = InboxSplit.of(mailbox)
                if (accountId !in synced || split == null) emptyList() else inboxes.filter { isIn(split, it) }
            }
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
        val places = others.associate { it.item.row.id to it.mailbox }
        threads.map { row(accountId, it, places[it.row.id]) }.sortedByDescending { it.timestampMs }
    }

    /**
     * A thread's row with its labels; [filedIn] is the mailbox a filed thread is in (out of the
     * inbox), whose label it has instead of INBOX, as the engine's rows do (none for Done).
     */
    private fun row(accountId: String, item: SampleData.Item, filedIn: Mailbox?): ThreadRow {
        val row = labelling.row(accountId, item.row)
        if (filedIn == null) return row
        return row.copy(labels = listOfNotNull(systemLabel(filedIn)) + row.labels.filter { it != "INBOX" })
    }

    /** The label the engine gives a thread in a mailbox out of the inbox (none for Done). */
    private fun systemLabel(mailbox: Mailbox): String? = when (mailbox) {
        Mailbox.Sent -> "SENT"
        Mailbox.Drafts -> "DRAFT"
        Mailbox.Trash -> "TRASH"
        Mailbox.Spam -> "SPAM"
        else -> null
    }

    override fun refreshMailbox(accountId: String, mailbox: Mailbox): ThreadPage {
        if (mailbox.isInboxLike) syncFirst(listOf(accountId))
        // While mail is grouped a sample inbox leaves a page unloaded, so a group's count ends in "+".
        val more = mailbox.isInboxLike && synchronized(lock) { preferences.groupBySender }
        return ThreadPage(cachedThreads(accountId, mailbox), if (more) OLDER_PAGE else null)
    }

    /**
     * The first-sync demo: the first listing of [accountIds]' inboxes holds until
     * [firstSyncHoldMs] after the first one started (they come down side by side), then keeps them.
     */
    private fun syncFirst(accountIds: List<String>) {
        val ends = synchronized(lock) {
            if (accountIds.all { it in synced }) return
            firstSyncEnds ?: (System.currentTimeMillis() + firstSyncHoldMs).also { firstSyncEnds = it }
        }
        val wait = ends - System.currentTimeMillis()
        if (wait > 0) Thread.sleep(wait)
        synchronized(lock) { synced += accountIds }
    }

    override fun loadMore(accountId: String, mailbox: Mailbox, page: String) =
        ThreadPage(emptyList(), page.takeIf { it == OLDER_PAGE })

    // Group mail by sender: a conversation with one other address shares a row with the rest
    // of theirs, and each such sender has two older ones on the server.

    override fun senderGroups(accountId: String?, mailbox: Mailbox, options: GroupOptions, rows: List<ThreadRow>): List<SenderGroup> {
        if (mailbox in ungrouped) return emptyList()
        return rows
            .filterNot { (options.unreadOnly && !it.unread) || (options.starredApart && it.starred) }
            .map { it.copy(accountId = it.accountId ?: accountId) }
            .groupBy(::other)
            .mapNotNull { (sender, threads) ->
                if (sender == null || threads.size < 2) null else SenderGroup(sender, threads.sortedByDescending { it.timestampMs })
            }
    }

    override fun senderThreads(accountId: String, mailbox: Mailbox, address: String, unreadOnly: Boolean, page: String?): ThreadPage {
        if (offline) throw MailError.Offline
        val listed = cachedThreads(accountId, mailbox).filter { other(it) == address }
        val newest = listed.firstOrNull()
        if (unreadOnly || newest == null) return ThreadPage(listed.filter { it.unread }, null)
        val older = listOf("Your monthly statement", "A change to your payout schedule").mapIndexed { index, subject ->
            val number = index + 1
            newest.copy(
                id = "${newest.id}-older$number", subject = subject,
                timestampMs = listed.last().timestampMs - number * 8 * 86_400_000L, unread = false, starred = false,
            )
        }
        return ThreadPage(older, null)
    }

    /** The one address other than the user's own a row is with. */
    private fun other(row: ThreadRow): String? {
        val mine = SampleData.accounts.flatMap { account -> listOf(account.email) + account.aliases.map { it.address } }
            .map { it.lowercase() }.toSet()
        val addresses = (row.senders + row.recipients).map { it.address } + listOfNotNull(row.senderAddress)
        return (addresses.map { it.lowercase() }.toSet() - mine).singleOrNull()
    }

    /** The sample rows already say. */
    override fun attachmentFlags(accountId: String, mailbox: Mailbox, threadIds: List<String>, newestMs: Long): List<Boolean?> =
        threadIds.map { null }

    override fun cachedCounts(accountId: String): List<LabelCount> = synchronized(lock) {
        account(accountId)
        val unread = items.filter { it.account.id == accountId && it.row.unread }
        fun count(label: String, n: Int, total: Int = n) = LabelCount(label, n.toUInt(), total.toUInt())
        val drafts = filed.count { it.item.account.id == accountId && it.mailbox == Mailbox.Drafts }
        // Moved out of the inbox (Move to, Block sender): counted in its labels only.
        val inbox = unread.filter { !labelling.isOutOfInbox(accountId, it.row.id) }
        val important = inbox.count { it.category == SplitCategory.PRIMARY }
        listOf(count("INBOX", inbox.size)) +
            // A category's count is its labels' together: all of it on the first that is its own.
            InboxSplit.gmail.map { split -> count(split.labelIds.first(), inbox.count { isIn(split, it) }) } +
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
        listedAccounts().flatMap { account -> cachedThreads(account.id, Mailbox.Inbox).map { it.copy(accountId = account.id) } }
            .sortedByDescending { it.timestampMs }

    override fun allInboxes(perAccount: UInt): AllInboxesPage {
        syncFirst(listedAccounts().map { it.id })
        return page(cachedAllInboxes())
    }

    override fun cachedEveryMailbox(mailbox: Mailbox): List<ThreadRow> {
        if (mailbox is Mailbox.Label) throw NimbraException.Invalid("Labels are each account's own.")
        // As the engine does: Important leaves out the accounts that are not Gmail, a category those without it.
        val split = InboxSplit.of(mailbox)
        return listedAccounts()
            .filter { if (split != null) split in splits(it.id) else mailbox != Mailbox.Important || it.kind == AccountKind.GMAIL }
            .flatMap { account -> cachedThreads(account.id, mailbox).map { it.copy(accountId = account.id) } }
            .sortedByDescending { it.timestampMs }
    }

    override fun everyMailbox(mailbox: Mailbox, perAccount: UInt): AllInboxesPage {
        if (InboxSplit.of(mailbox) != null) syncFirst(listedAccounts().map { it.id })
        return page(cachedEveryMailbox(mailbox))
    }

    // Reading

    override fun cachedThread(accountId: String, threadId: String): MailThread? = synchronized(lock) {
        (items + held + filed.map { it.item }).firstOrNull { it.account.id == accountId && it.row.id == threadId }?.thread
    }

    override fun findLinkedMessage(messageId: String): LinkedMessage? = synchronized(lock) {
        val id = messageId.removeSurrounding("<", ">")
        (items + filed.map { it.item }).firstOrNull { item -> item.thread.messages.any { it.messageId == id } }
            ?.let { LinkedMessage(it.account.id, it.row.id) }
    }

    override fun threadSummary(accountId: String, threadId: String): ThreadRow = synchronized(lock) {
        if (isMessageRow(threadId)) return messages.one(threadId, samples(accountId)).row
        (items + held + filed.map { it.item }).firstOrNull { it.account.id == accountId && it.row.id == threadId }?.row ?: throw MailError.NotFound
    }

    override fun readThread(accountId: String, threadId: String): MailThread =
        cachedThread(accountId, threadId) ?: throw MailError.NotFound

    // Search and People (iOS: SampleEngine.swift's search, SampleEngine+People.swift)

    /**
     * Every word in the sender, subject or text; a `with:` word, the address among who the mail
     * is from, to or copied to; `from:` the sender, `subject:` a word of the subject. Sent and
     * Done are searched too, Trash and Spam only with `in:anywhere`.
     */
    override fun search(accountId: String, query: String, page: String?, limit: UInt): ThreadPage {
        val me = account(accountId).email
        val all = query.split(Regex("\\s+")).filter { it.isNotEmpty() }
        // `in:anywhere` (core 0.1.65): Trash and Spam too.
        val anywhere = all.any { it.lowercase() == SearchAnywhere.WORD }
        val words = all.filter { it.lowercase() != SearchAnywhere.WORD }
        val rows = synchronized(lock) {
            val inboxes = items.map { it to null }
            val others = filed
                .filter { it.mailbox != Mailbox.Drafts && (anywhere || (it.mailbox != Mailbox.Trash && it.mailbox != Mailbox.Spam)) }
                .map { it.item to it.mailbox }
            (inboxes + others)
                .filter { (item, _) -> item.account.id == accountId && SampleLabelling.matches(item.thread, item.row, words, me) }
                .sortedByDescending { (item, _) -> item.row.timestampMs }
                .map { (item, filedIn) -> row(accountId, item, filedIn) }
        }
        return ThreadPage(rows, null)
    }

    /** The contacts' cards first (not the user's own), then the people the mail writes with; each address once. */
    override fun searchPeople(query: String, limit: UInt): List<FoundPerson> {
        val typed = query.trim().lowercase()
        if (typed.isEmpty()) return emptyList()
        val cards = synchronized(lock) { systemContacts }.filter { !it.isMe }.flatMap { card ->
            card.emails.map { FoundPerson(card.name, it.address, card.organization, true) }
        }.filter { found ->
            found.address.lowercase().startsWith(typed) || found.name.split(' ').any { it.lowercase().startsWith(typed) }
        }
        return (cards + SampleLabelling.people(query, 50u))
            .distinctBy { it.address.lowercase() }
            .take(minOf(limit, 50u).toInt())
    }

    // Labels and blocking (iOS: SampleEngine.swift)

    override fun labels(accountId: String): List<Label> = mailboxes(accountId).mapNotNull { entry ->
        val label = entry.mailbox as? Mailbox.Label ?: return@mapNotNull null
        entry.name?.let { Label(label.id, it, entry.color) }
    } + sharedLabels(accountId)

    /** The folders of the mailboxes shared with the account: an Inbox, Sent and a folder of its own, all empty. */
    private fun sharedLabels(accountId: String): List<Label> = account(accountId).sharedMailboxes.flatMap { address ->
        fun folder(name: String, role: SharedRole?) = Label("$address/$name", name, shared = SharedPlace(address, address.substringBefore('@'), role))
        listOf(folder("Inbox", SharedRole.INBOX), folder("Sent Items", SharedRole.SENT), folder("Invoices", null))
    }

    override fun setLabelColor(accountId: String, labelId: String, color: String?): Label {
        val label = labels(accountId).firstOrNull { it.id == labelId } ?: throw NimbraException.NotFound()
        val kept = color?.let(::paletteColor)
        synchronized(lock) {
            val colors = labelColors.getOrPut(accountId) { mutableMapOf() }
            if (kept == null) colors.remove(labelId) else colors[labelId] = kept
        }
        return label.copy(color = kept)
    }

    override fun createLabel(accountId: String, name: String): Label {
        account(accountId)
        val made = labelling.create(accountId, name)
        return Label(SampleData.labelId(made), made)
    }

    override fun renameLabel(accountId: String, labelId: String, name: String) = labelling.rename(accountId, labelId, name)

    override fun deleteLabel(accountId: String, labelId: String) = labelling.delete(accountId, labelId)

    override fun relabel(accountId: String, threadId: String, add: List<String>, remove: List<String>) = synchronized(lock) {
        if (isMessageRow(threadId)) messages.relabel(messages.one(threadId, samples(accountId)), add, remove)
        else labelling.relabel(accountId, threadId, add, remove)
    }

    override fun moveToLabel(accountId: String, threadId: String, labelId: String, from: Mailbox) =
        synchronized(lock) {
            if (isMessageRow(threadId)) messages.relabel(messages.one(threadId, samples(accountId)), listOf(labelId), listOf("INBOX"), Mailbox.Label(labelId))
            else labelling.move(accountId, threadId, labelId, fromInbox = from.isInboxLike)
            // Moved out of the inbox, it waits in Gatekeeper no more.
            if (from.isInboxLike) letIn(held.filter { it.account.id == accountId && it.row.id == threadId })
        }

    override fun blockSender(accountId: String, address: String, threadId: String?, from: Mailbox) {
        account(accountId)
        labelling.block(accountId, address, threadId?.let { conversation(accountId, it) }, fromInbox = from.isInboxLike)
    }

    override fun unblockSender(accountId: String, address: String, threadId: String?) = labelling.unblock(accountId, address, threadId?.let { conversation(accountId, it) })

    override fun blockedSenders(accountId: String): List<String> {
        account(accountId)
        return labelling.blocked(accountId)
    }

    // Reading (files, Preferences)

    /** A small PDF that says what it stands for, for any attachment; a calendar invitation for an .ics. */
    override fun downloadAttachment(accountId: String, messageId: String, attachmentId: String): ByteArray =
        if (attachmentId.lowercase().endsWith(".ics")) SampleFiles.ics("Offsite dinner", System.currentTimeMillis()) else SampleFiles.pdf(attachmentId)

    override fun preferences(): Preferences = synchronized(lock) { preferences }

    override fun setPreferences(preferences: Preferences) = synchronized(lock) { this.preferences = preferences }

    override fun markReadAfterMs(): UInt? = 0u

    private val starred = mutableListOf<StarredSenderEntry>()

    override fun starredSenders(): List<StarredSenderEntry> = synchronized(lock) { starred.toList() }

    override fun starSender(address: String): Boolean = synchronized(lock) {
        if (starred.any { it.address.equals(address, ignoreCase = true) }) return false
        starred.add(StarredSenderEntry(address.lowercase(), System.currentTimeMillis()))
    }

    override fun unstarSender(address: String): StarredSenderEntry? = synchronized(lock) {
        val entry = starred.firstOrNull { it.address.equals(address, ignoreCase = true) } ?: return null
        starred.remove(entry)
        entry
    }

    override fun restoreStarredSender(sender: StarredSenderEntry) {
        synchronized(lock) { starred.add(sender) }
    }

    // Actions

    override fun apply(accountId: String, threadId: String, action: ThreadAction): ActionOutcome = synchronized(lock) {
        if (isMessageRow(threadId)) {
            messages.one(threadId, samples(accountId))
            messages.apply(threadId, action)
            return ActionOutcome.DONE
        }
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
        val waits = held.indexOfFirst { it.account.id == accountId && it.row.id == threadId }
        if (waits >= 0) {
            when (action) {
                ThreadAction.DONE -> filed += SampleData.Filed(held.removeAt(waits), Mailbox.Done)
                ThreadAction.TRASH -> filed += SampleData.Filed(held.removeAt(waits), Mailbox.Trash)
                ThreadAction.SPAM -> filed += SampleData.Filed(held.removeAt(waits), Mailbox.Spam)
                else -> held[waits] = held[waits].let { it.copy(row = it.row.changed(action)) }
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
                val row = one.item.row.let { if ("INBOX" in it.labels) it else it.copy(labels = listOf("INBOX") + it.labels) }
                items += one.item.copy(row = row, category = if (gmail) SplitCategory.PRIMARY else null)
            }
        }
        ActionOutcome.DONE
    }

    override fun moveToInbox(accountId: String, threadId: String, from: Mailbox): ActionOutcome =
        apply(accountId, threadId, ThreadAction.MOVE_TO_INBOX)

    /** One thread at a time, as a server without batches does: a thread not there fails alone. */
    override fun applyMany(accountId: String, threadIds: List<String>, action: ThreadAction): List<ThreadOutcome> =
        threadIds.map { id -> outcome { apply(accountId, id, action) } }

    override fun relabelMany(accountId: String, threadIds: List<String>, add: List<String>, remove: List<String>): List<ThreadOutcome> =
        threadIds.map { id -> outcome { relabel(accountId, id, add, remove) } }

    /** One thread's outcome in a selection: done, or failed with the words shown for it. */
    private fun outcome(work: () -> Unit): ThreadOutcome = try {
        work()
        ThreadOutcome.Done
    } catch (error: Exception) {
        // The engine's own words, as a server's refusal reads.
        ThreadOutcome.Failed(
            when (error) {
                is NimbraException.Invalid -> error.reason
                is NimbraException.Failed -> error.reason
                else -> "That conversation is not there any more."
            },
        )
    }

    /** Everything in the account's sample Trash or Spam, deleted; one message a thread. */
    override fun emptyBin(accountId: String, bin: MessageBin): UInt {
        if (offline) throw NimbraException.Offline()
        account(accountId)
        val mailbox = if (bin == MessageBin.TRASH) Mailbox.Trash else Mailbox.Spam
        return synchronized(lock) {
            val before = filed.size
            filed.removeAll { it.item.account.id == accountId && it.mailbox == mailbox }
            (before - filed.size).toUInt()
        }
    }

    // Gatekeeper (core's `screener.rs`)

    override fun screenerOn(accountId: String): Boolean = synchronized(lock) { screeners[accountId] == true }

    /** Off, what waited is in the inbox again. */
    override fun setScreener(accountId: String, on: Boolean) = synchronized(lock) {
        account(accountId)
        screeners[accountId] = on
        if (!on) letIn(held.filter { it.account.id == accountId })
    }

    override fun screenerWaiting(accountId: String?): List<ThreadRow> = synchronized(lock) {
        val listed = if (accountId != null) setOf(accountId) else listedAccounts().map { it.id }.toSet()
        held.filter { it.account.id in listed }.map { row(it.account.id, it, null) }.sortedByDescending { it.timestampMs }
    }

    /** Nobody new writes in the sample mail. */
    override fun checkScreener(accountId: String?): List<ThreadRow> {
        if (offline) throw NimbraException.Offline()
        return screenerWaiting(accountId)
    }

    override fun letSenderIn(accountId: String, address: String) = synchronized(lock) {
        val theirs = heldFrom(accountId, address)
        answered[accountId to address.lowercase()] = theirs.map { it.row.id }
        letIn(theirs)
    }

    override fun blockWaitingSender(accountId: String, address: String) {
        if (offline) throw NimbraException.Offline()
        synchronized(lock) {
            val theirs = heldFrom(accountId, address)
            answered[accountId to address.lowercase()] = theirs.map { it.row.id }
            letIn(theirs)
            labelling.block(accountId, address, null, fromInbox = true)
            for (item in theirs) labelling.block(accountId, address, item.row.id, fromInbox = true)
        }
    }

    override fun undoSenderAnswer(accountId: String, address: String) = synchronized(lock) {
        val threads = answered.remove(accountId to address.lowercase()).orEmpty()
        if (labelling.blocked(accountId).any { it.equals(address, ignoreCase = true) }) {
            if (offline) throw NimbraException.Offline()
            labelling.unblock(accountId, address, null)
            for (id in threads) labelling.unblock(accountId, address, id)
        }
        val back = items.filter { it.account.id == accountId && it.row.id in threads }
        items.removeAll(back)
        held += back
        Unit
    }

    private fun heldFrom(accountId: String, address: String) =
        held.filter { it.account.id == accountId && it.row.senderAddress.equals(address, ignoreCase = true) }

    private fun letIn(theirs: List<SampleData.Item>) {
        held.removeAll(theirs)
        items += theirs
    }

    override fun deleteThread(accountId: String, threadId: String) = synchronized(lock) {
        if (isMessageRow(threadId)) messages.delete(threadId)
        items.removeAll { it.account.id == accountId && it.row.id == threadId }
        held.removeAll { it.account.id == accountId && it.row.id == threadId }
        filed.removeAll { it.item.account.id == accountId && it.item.row.id == threadId }
        snoozed.removeAll { it.accountId == accountId && it.threadId == threadId }
        Unit
    }

    override fun snooze(accountId: String, threadId: String, untilMs: Long, onlyIfNoReply: Boolean) = synchronized(lock) {
        // One message's row puts its conversation away.
        val threadId = conversation(accountId, threadId)
        val item = items.firstOrNull { it.account.id == accountId && it.row.id == threadId } ?: throw MailError.NotFound
        snoozed.removeAll { it.threadId == threadId }
        snoozed += SnoozedThread(
            threadId = threadId, accountId = accountId, untilMs = untilMs, onlyIfNoReply = onlyIfNoReply,
            subject = item.row.subject, sender = item.row.sender, snippet = item.row.snippet,
        )
        snoozed.sortBy { it.untilMs }
    }

    private fun conversation(accountId: String, id: String): String =
        if (isMessageRow(id)) messages.one(id, samples(accountId)).item.row.id else id

    override fun unsnooze(accountId: String, threadId: String) = synchronized(lock) {
        val threadId = conversation(accountId, threadId)
        snoozed.removeAll { it.threadId == threadId && it.accountId == accountId }
        Unit
    }

    // Compose (iOS: SampleEngine.swift's Compose, SampleEngine+Settings.swift's signatures)

    override fun signatures(accountId: String): List<SignatureInfo> = synchronized(lock) {
        signatureList.filter { it.accountId == accountId }
    }

    override fun signatureFor(accountId: String, from: String?): SignatureInfo? {
        val list = signatures(accountId)
        val choice = from?.let { aliasSignature(accountId, it) }
        if (choice == null || choice.followsAccount) return list.firstOrNull { it.isDefault }
        return choice.signatureId?.let { id -> list.firstOrNull { it.id == id } }
    }

    override fun aliasSignature(accountId: String, address: String): AliasSignatureChoice {
        val follows = AliasSignatureChoice(true, null)
        val choice = synchronized(lock) { aliasSignatures[accountId]?.get(address.lowercase()) } ?: follows
        // A chosen signature that is gone follows the account again, as the engine does.
        val id = choice.signatureId
        if (id != null && signatures(accountId).none { it.id == id }) return follows
        return choice
    }

    override fun addSignature(accountId: String): String = synchronized(lock) {
        account(accountId)
        val count = signatureList.count { it.accountId == accountId }
        val id = "sample-signature-${nextSignature++}"
        signatureList += SignatureInfo(id, accountId, if (count == 0) "Signature" else "Signature ${count + 1}", "", count == 0)
        id
    }

    override fun updateSignature(signatureId: String, name: String, html: String) = synchronized(lock) {
        val index = signatureList.indexOfFirst { it.id == signatureId }
        if (index < 0) throw MailError.NotFound
        signatureList[index] = signatureList[index].copy(name = name, html = html)
    }

    override fun deleteSignature(signatureId: String) = synchronized(lock) {
        val index = signatureList.indexOfFirst { it.id == signatureId }
        if (index < 0) return@synchronized
        val removed = signatureList.removeAt(index)
        // As the engine does: the default falls back to the account's first.
        if (removed.isDefault) {
            val first = signatureList.indexOfFirst { it.accountId == removed.accountId }
            if (first >= 0) signatureList[first] = signatureList[first].copy(isDefault = true)
        }
    }

    override fun setDefaultSignature(accountId: String, signatureId: String?) = synchronized(lock) {
        signatureList.replaceAll { if (it.accountId == accountId) it.copy(isDefault = it.id == signatureId) else it }
    }

    override fun setAliasSignature(accountId: String, address: String, followAccount: Boolean, signatureId: String?) = synchronized(lock) {
        val choices = aliasSignatures.getOrPut(accountId) { mutableMapOf() }
        if (followAccount) choices.remove(address.lowercase()) else choices[address.lowercase()] = AliasSignatureChoice(false, signatureId)
        Unit
    }

    /** The sample Gmail signature for the address, as Gmail would hand it over. */
    override fun importGmailSignature(accountId: String, address: String): String {
        val id = addSignature(accountId)
        updateSignature(id, address, "<div>Luan Gjokaj</div><div>${SignatureHTML.escape(address)}</div>")
        val own = account(accountId).email.equals(address, ignoreCase = true)
        if (own) setDefaultSignature(accountId, id) else setAliasSignature(accountId, address, false, id)
        // Taken in: Gmail's signature for it is one of the account's now.
        synchronized(lock) {
            accounts = accounts.map { account ->
                if (account.id != accountId) return@map account
                if (own) account.copy(gmailSignature = false)
                else account.copy(aliases = account.aliases.map { if (it.address.equals(address, ignoreCase = true)) it.copy(gmailSignature = false) else it })
            }
        }
        return id
    }

    /** An address typed in, checked as the engine checks it. */
    override fun addAlias(accountId: String, address: String, name: String) = synchronized(lock) {
        val account = account(accountId)
        val typed = address.trim()
        if (!Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(typed)) throw NimbraException.Invalid("That is not an email address.")
        if (typed.equals(account.email, ignoreCase = true)) throw NimbraException.Invalid("That is this account’s own address.")
        if (account.aliases.any { it.address.equals(typed, ignoreCase = true) }) throw NimbraException.Invalid("This account already sends from that address.")
        accounts = accounts.map { if (it.id == accountId) it.copy(aliases = it.aliases + Alias(typed, name.trim(), fromGmail = false)) else it }
    }

    override fun removeAlias(accountId: String, address: String) = synchronized(lock) {
        account(accountId)
        accounts = accounts.map { account ->
            if (account.id == accountId) account.copy(aliases = account.aliases.filter { !it.address.equals(address, ignoreCase = true) }) else account
        }
    }

    /** The sample accounts list their aliases again, as Gmail would. */
    override fun refreshAliases(accountId: String): List<Alias> = account(accountId).aliases

    override fun startAnswer(accountId: String, threadId: String, kind: AnswerKind, dateText: String): DraftStart {
        val one = if (isMessageRow(threadId)) synchronized(lock) { messages.one(threadId, samples(accountId)) } else null
        val item = one?.item ?: synchronized(lock) { (items + filed.map { it.item }).firstOrNull { it.account.id == accountId && it.row.id == threadId } }
            ?: throw MailError.NotFound
        // From one message's row, that message; else the conversation's latest.
        val latest = (one?.thread ?: item.thread).messages.lastOrNull()
        val answering = account(accountId)
        val own = answering.email
        // As the engine answers: reply-all keeps Cc, and on the account's own message (where the
        // To is who it went to) its Bcc.
        val isOwn = latest?.from?.address == own
        val to = when (kind) {
            AnswerKind.REPLY -> listOfNotNull(latest?.from?.address)
            AnswerKind.REPLY_ALL -> ((if (isOwn) emptyList() else listOfNotNull(latest?.from)) + latest?.to.orEmpty())
                .map { it.address }.filter { it != own }
            AnswerKind.FORWARD, AnswerKind.FORWARD_AS_ATTACHMENT -> emptyList()
        }.distinct()
        val isForward = kind == AnswerKind.FORWARD || kind == AnswerKind.FORWARD_AS_ATTACHMENT
        val cc = if (kind == AnswerKind.REPLY_ALL) latest?.cc.orEmpty().map { it.address }.filter { it != own && it !in to } else emptyList()
        val bcc = if (kind == AnswerKind.REPLY_ALL && isOwn) latest.bcc.map { it.address } else emptyList()
        val prefix = if (isForward) "Fwd: " else "Re: "
        val subject = item.row.subject.let { if (it.startsWith(prefix)) it else prefix + it }
        // As the engine does: as an attachment, the message itself (its files inside it) and nothing quoted.
        val asAttachment = if (kind == AnswerKind.FORWARD_AS_ATTACHMENT) latest?.let { original(it, item.row.subject) } else null
        val quoted = if (asAttachment != null) null else latest?.let { "On $dateText, ${it.from.name} wrote:\n\n${it.text}" }
        val kept = asAttachment?.let { listOf(it) } ?: if (isForward) latest?.attachments.orEmpty() else emptyList()
        return DraftStart(
            subject = subject, to = to, cc = cc, bcc = bcc, quoted = quoted, kept = kept,
            reply = if (isForward) null else latest?.let { ReplyRef(item.row.id, it.messageId) },
            signature = signatures(accountId).firstOrNull { it.isDefault },
            from = sentTo(latest, answering),
        )
    }

    /** A demo draft saved again updates its row in Drafts, as Gmail's preview does: the text with its quote on one line. */
    override fun saveDraft(accountId: String, draftId: String?, message: OutgoingMessage): SavedDraft = synchronized(lock) {
        val id = draftId ?: "sample-draft-${java.util.UUID.randomUUID()}"
        drafts[id] = message
        val index = filed.indexOfFirst { it.mailbox == Mailbox.Drafts && it.item.row.id == id }
        if (index >= 0) {
            val one = filed[index]
            val row = one.item.row.copy(
                snippet = message.body.lines().filter { it.isNotEmpty() }.joinToString(" "),
                subject = message.subject,
                timestampMs = System.currentTimeMillis(),
            )
            filed[index] = one.copy(item = one.item.copy(row = row))
        }
        // A demo draft's thread is its id, and stays so across saves.
        SavedDraft(id, id, id)
    }

    override fun deleteDraft(accountId: String, draftId: String) = synchronized(lock) {
        drafts.remove(draftId)
        Unit
    }

    /** A demo draft as saved here, or as the demo starts it ([SampleData.draft]); its quote as text stays the demo's. */
    override fun draftForThread(accountId: String, threadId: String): DraftMessage {
        val start = SampleData.draft(threadId)
        val message = synchronized(lock) { drafts[threadId] } ?: return start ?: throw MailError.NotFound
        return DraftMessage(
            id = threadId, threadId = threadId, to = message.to, cc = message.cc, bcc = message.bcc, subject = message.subject,
            body = message.body, quoted = start?.quoted, html = message.html, attachments = message.kept, reply = message.reply,
            from = message.from,
        )
    }

    /** A demo draft's id is its thread's. */
    override fun draft(accountId: String, draftId: String): DraftMessage = draftForThread(accountId, draftId)

    /**
     * Saved while it is a sample draft or one saved here; else gone, deleted elsewhere (or sent
     * there, [draftsSentElsewhere]).
     */
    override fun draftState(accountId: String, draftId: String, threadId: String?, savedAtMs: Long): DraftState {
        if (offline) throw NimbraException.Offline()
        val kept = synchronized(lock) {
            draftId in drafts || filed.any { it.mailbox == Mailbox.Drafts && it.item.row.id == draftId }
        }
        return when {
            kept -> DraftState.SAVED
            draftsSentElsewhere -> DraftState.SENT_ELSEWHERE
            else -> DraftState.DELETED
        }
    }

    override fun suggestContacts(accountId: String, query: String, present: List<String>): List<Person> {
        val people = listOf(SampleData.jonah, SampleData.joana, SampleData.jordan, SampleData.mira, SampleData.ana, SampleData.elena)
        val own = accounts().map { it.email }.toSet()
        return people.filter { it.address !in own && it.address !in present && matches(it.name, it.address, query) }
    }

    /** The demo learns no more contacts: the suggestions above are what it knows. */
    override fun learnContacts(accountId: String): Boolean = false

    // Sending

    override fun queueSend(accountId: String, message: OutgoingMessage, draftId: String?): OutgoingSend {
        account(accountId)
        if ((message.to + message.cc + message.bcc).isBlank()) throw NimbraException.Invalid(NO_RECIPIENT)
        val offline = offline
        val at = System.currentTimeMillis() + preferences().undoSendSeconds.toLong() * 1000
        return SampleSend(accountId, message, at) {
            Thread.sleep(600)
            if (offline) SendOutcome.WaitingForConnection else SendOutcome.Sent
        }
    }

    override fun unsent(accountId: String): UnsentReport = UnsentReport(emptyList(), emptyList())

    override fun waitForConnection(send: OutgoingSend) = synchronized(lock) {
        waiting.getOrPut(send.accountId()) { mutableListOf() } += send
    }

    override fun catchUp(accountId: String): CatchUpResult {
        if (offline) throw NimbraException.Offline()
        val sent = synchronized(lock) { waiting.remove(accountId)?.size ?: 0 }
        return CatchUpResult(0u, sent.toUInt(), emptyList(), true)
    }

    override fun pendingWork(accountId: String): PendingWork = synchronized(lock) {
        val waitingNow = waiting[accountId]?.size ?: 0
        val snoozedNext = snoozed.filter { it.accountId == accountId }.minOfOrNull { it.untilMs }
        val next = listOfNotNull(
            scheduled[accountId]?.minOfOrNull { it.atMs },
            if (waitingNow > 0) System.currentTimeMillis() + 15_000 else null,
            snoozedNext,
        ).minOrNull()
        PendingWork(0u, waitingNow.toUInt(), next)
    }

    override fun scheduleSend(accountId: String, message: OutgoingMessage, draftId: String?, atMs: Long): ScheduledSend {
        val id = saveDraft(accountId, draftId, message).id
        val item = ScheduledSend(id, atMs, message.subject)
        synchronized(lock) {
            val list = scheduled.getOrPut(accountId) { mutableListOf() }
            list.removeAll { it.draftId == id }
            list += item
        }
        return item
    }

    override fun scheduledSends(accountId: String): List<ScheduledSend> = synchronized(lock) {
        scheduled[accountId].orEmpty().sortedBy { it.atMs }
    }

    override fun cancelScheduled(accountId: String, draftId: String) = synchronized(lock) {
        scheduled[accountId]?.removeAll { it.draftId == draftId }
        Unit
    }

    /** What is due, sent: nothing leaves the device, and each copy is in Sent. */
    override fun sendDueWithReport(accountId: String): List<ScheduledReport> = synchronized(lock) {
        val now = System.currentTimeMillis()
        val due = scheduled[accountId].orEmpty().filter { it.atMs <= now }
        scheduled[accountId]?.removeAll { item -> due.any { it.draftId == item.draftId } }
        due.map { ScheduledReport(it.draftId, it.subject, ScheduledOutcome.Sent(SentCopy.CONFIRMED)) }
    }

    /** The sample keeps no copies to file in Sent. */
    override fun fileSentCopies(accountId: String): SentCopy? = null

    /** A message forwarded as an attachment: itself, as an `.eml`. */
    private fun original(message: MailMessage, subject: String): AttachmentInfo {
        val name = subject.trim()
        return AttachmentInfo(message.messageId, ORIGINAL_ATTACHMENT, "${name.ifEmpty { "Message" }}.eml", "message/rfc822", 0u)
    }

    /** The account's address the message was sent to: one of its aliases, else its own. */
    private fun sentTo(message: MailMessage?, account: Account): String {
        val addresses = message?.let { listOf(it.from) + it.to + it.cc }.orEmpty().map { it.address }
        for (address in addresses) account.alias(address)?.let { return it.address }
        return account.email
    }

    private fun matches(name: String, address: String, query: String): Boolean {
        val typed = query.trim().lowercase()
        if (typed.isEmpty()) return false
        return address.lowercase().startsWith(typed) || name.split(' ').any { it.lowercase().startsWith(typed) }
    }

    private fun ThreadRow.changed(action: ThreadAction) = when (action) {
        ThreadAction.MARK_READ -> copy(unread = false)
        ThreadAction.MARK_UNREAD -> copy(unread = true)
        ThreadAction.STAR -> copy(starred = true)
        ThreadAction.UNSTAR -> copy(starred = false)
        else -> this
    }

    // Settings: senders' and accounts' pictures, contacts and Clear (iOS: SampleEngine+Pictures.swift,
    // SampleEngine+SystemContacts.swift, SampleEngine+Settings.swift)

    override fun avatarSources(): List<AvatarSource> = synchronized(lock) { avatarSources }

    override fun setAvatarSources(sources: List<AvatarSource>) = synchronized(lock) { avatarSources = sources }

    override fun senderPicture(address: String, authenticity: Authenticity, pixels: UInt): SenderPicture? =
        samplePicture(address, authenticity, pixels)

    /** Nothing is fetched here, so everything is as good as kept. */
    override fun cachedSenderPictures(requests: List<SenderPictureRequest>): List<SenderPicture?> =
        requests.mapIndexed { index, request -> if (index < 1000) samplePicture(request.address, request.authenticity, request.pixels) else null }

    /** The sample pictures are drawn, not kept: there is nothing to clear. */
    override fun clearAvatarCache() {}

    /** The sample mail is not kept on the device: every account takes less after. */
    override fun clearKeptMail() = synchronized(lock) { clearedAccounts += accounts.map { it.id } }

    // Storage and backup (iOS: SampleEngine+Settings.swift)

    /** What the sample accounts would take: a few megabytes each, less once cleared. */
    override fun storage(): List<AccountStorage> = synchronized(lock) {
        accounts.mapIndexed { index, account ->
            val bytes = if (account.id in clearedAccounts) 96uL * 1024uL else (48_300_000 / (index + 1)).toULong()
            AccountStorage(account.id, bytes)
        }
    }

    override fun clearAccountMail(accountId: String) = synchronized(lock) {
        if (accounts.none { it.id == accountId }) throw NimbraException.Invalid(UNKNOWN_ACCOUNT)
        clearedAccounts += accountId
    }

    /** The sample's backup: its accounts' addresses, nicknames and colours, as JSON. */
    override fun exportSettings(): ByteArray {
        val list = org.json.JSONArray()
        for (account in accounts()) {
            list.put(org.json.JSONObject().put("email", account.email).put("nickname", account.nickname).put("color", account.color.orEmpty()))
        }
        return org.json.JSONObject().put("nimbra", "settings").put("format", 1).put("accounts", list).toString().toByteArray()
    }

    /** Reads a backup as the engine would: a file that is not one is `Invalid`. */
    override fun reviewSettingsBackup(bytes: ByteArray): BackupReview {
        if (bytes.size > BACKUP_MAX_BYTES) throw NimbraException.Invalid("This file is too large to be a Nimbra settings backup.")
        val emails = try {
            val json = org.json.JSONObject(String(bytes))
            if (json.optString("nimbra") != "settings") null
            else json.getJSONArray("accounts").let { list -> (0 until list.length()).map { list.getJSONObject(it).getString("email") } }
        } catch (_: org.json.JSONException) {
            null
        } ?: throw NimbraException.Invalid("This file is not a Nimbra settings backup.")
        val here = accounts().map { it.email.lowercase() }.toSet()
        return BackupReview(
            accounts = emails.filter { it.lowercase() in here },
            added = emptyList(),
            missing = emails.filter { it.lowercase() !in here },
        )
    }

    /** The sample keeps nothing from a backup: it says what it would have done. */
    override fun importSettingsBackup(bytes: ByteArray): BackupReview = reviewSettingsBackup(bytes)

    override fun templates(): List<MailTemplate> = synchronized(lock) { templateKeeper.all() }

    override fun templateNamed(name: String): MailTemplate? = synchronized(lock) { templateKeeper.named(name) }

    override fun saveTemplate(name: String, untitled: String, subject: String, html: String): MailTemplate =
        synchronized(lock) { templateKeeper.save(name, untitled, subject, html) }

    override fun renameTemplate(templateId: String, name: String) = synchronized(lock) { templateKeeper.rename(templateId, name) }

    override fun deleteTemplate(templateId: String): DeletedTemplate? = synchronized(lock) { templateKeeper.delete(templateId) }

    override fun restoreTemplate(deleted: DeletedTemplate) = synchronized(lock) { templateKeeper.restore(deleted) }

    override fun keptAccountPhoto(accountId: String): ByteArray? {
        account(accountId)
        return synchronized(lock) { chosenPictures[accountId] } ?: SampleData.providerPhoto(accountId)
    }

    override fun accountPhoto(accountId: String): AccountPhoto {
        account(accountId)
        return SampleData.providerPhoto(accountId)?.let { AccountPhoto.Image(it) } ?: AccountPhoto.NoPhoto
    }

    override fun setAccountPicture(accountId: String, bytes: ByteArray): ImageKind {
        account(accountId)
        if (bytes.size > 1_000_000 || bytes.isEmpty()) throw NimbraException.Invalid("That picture cannot be used. Choose a PNG, JPEG, GIF or WebP image.")
        synchronized(lock) { chosenPictures[accountId] = bytes }
        return ImageKind.JPEG
    }

    override fun clearAccountPicture(accountId: String) {
        account(accountId)
        synchronized(lock) { chosenPictures.remove(accountId) }
    }

    override fun chosenAccountPicture(accountId: String): ByteArray? {
        account(accountId)
        return synchronized(lock) { chosenPictures[accountId] }
    }

    /** As the engine decides: the user's own copy always, received mail only on `pass`. */
    override fun ownPicture(address: String, held: MailHeld): OwnPicture? {
        val account = accounts().firstOrNull { it.email.equals(address, ignoreCase = true) } ?: return null
        if (held is MailHeld.Received && held.authenticity != Authenticity.PASS) return null
        val bytes = keptAccountPhoto(account.id) ?: return null
        return OwnPicture(account.id, bytes, ImageKind.PNG)
    }

    override fun setSystemContacts(contacts: List<SystemContact>): UInt = synchronized(lock) {
        systemContacts = contacts.filter { it.emails.isNotEmpty() }.distinctBy { it.identifier }.take(SystemContacts.MOST_CARDS)
        systemContacts.size.toUInt()
    }

    override fun clearSystemContacts() = synchronized(lock) { systemContacts = emptyList() }

    override fun systemContactsCount(): UInt = synchronized(lock) { systemContacts.size.toUInt() }

    private fun samplePicture(address: String, authenticity: Authenticity, pixels: UInt): SenderPicture? {
        val cards = synchronized(lock) { systemContacts }.flatMap { card -> card.emails.map { SystemContacts.normalized(it.address) } }.toSet()
        val (picture, source) = SampleData.picture(address, authenticity, avatarSources(), cards) ?: return null
        return SenderPicture(picture.png(pixels.toInt()), ImageKind.PNG, source)
    }

    // Staying current and notifications (iOS: SampleEngine.swift)

    private val security = SampleSecurity(accounts)

    override fun accountSecurity(accountId: String): AccountSecurity = synchronized(lock) { security.of(accountId) }

    override fun protectionProblem(accountId: String, message: OutgoingMessage): ProtectionProblem? =
        synchronized(lock) { security.problem(accountId, message) }

    override fun setDefaultProtection(accountId: String, sign: Boolean, encrypt: Boolean) = synchronized(lock) { security.ask(accountId, sign, encrypt) }

    override fun chooseSecurityScheme(accountId: String, scheme: SecurityScheme) = synchronized(lock) { security.choose(accountId, scheme) }

    override fun openpgpKey(accountId: String): OpenPgpKey? = synchronized(lock) { security.key(accountId) }

    override fun refreshOpenpgpKey(accountId: String) {}

    override fun generateOpenpgpKey(accountId: String): OpenPgpKey = synchronized(lock) { security.make(account(accountId)) }

    /** The sample mail has no key to import: every file reads as none. */
    override fun importOpenpgpKey(accountId: String, bytes: ByteArray, passphrase: String?): OpenPgpKey =
        throw NimbraException.KeyImport(KeyImportProblem.UNREADABLE)

    override fun removeOpenpgpKey(accountId: String) = synchronized(lock) { security.removeKey(accountId) }

    override fun exportOpenpgpPublicKey(accountId: String): String? = SampleSecurity.PUBLIC_KEY.takeIf { openpgpKey(accountId) != null }

    override fun exportOpenpgpBackup(accountId: String, passphrase: String?): String? = exportOpenpgpPublicKey(accountId)

    override fun openpgpPublicKeyFile(accountId: String): OutgoingFile? = openpgpKey(accountId)?.let { key ->
        OutgoingFile("OpenPGP_0x${key.fingerprint.replace(" ", "").takeLast(16)}.asc", "application/pgp-keys", SampleSecurity.PUBLIC_KEY.toByteArray())
    }

    override fun smimeCertificate(accountId: String): SecurityCertificate? = synchronized(lock) { security.certificate(accountId) }

    override fun importSmimeCertificate(accountId: String, p12: ByteArray, password: String): SecurityCertificate =
        throw NimbraException.KeyImport(KeyImportProblem.UNREADABLE)

    override fun removeSmimeCertificate(accountId: String) = synchronized(lock) { security.removeCertificate(accountId) }

    override fun openpgpBook(): List<KnownOpenPgpKey> = synchronized(lock) { security.book() }

    override fun openpgpKnownKey(fingerprint: String): KnownOpenPgpKey? = synchronized(lock) { security.known(fingerprint) }

    override fun openpgpKeyBefore(fingerprint: String): KnownOpenPgpKey? = synchronized(lock) { security.before(fingerprint) }

    override fun importOpenpgpPublicKeys(bytes: ByteArray): List<OpenPgpKey> = throw NimbraException.KeyImport(KeyImportProblem.UNREADABLE)

    override fun verifyOpenpgpKey(fingerprint: String) = synchronized(lock) { security.verify(fingerprint) }

    override fun removeOpenpgpBookKey(fingerprint: String) = synchronized(lock) { security.remove(fingerprint) }

    override fun missingOpenpgpKeys(addresses: List<String>): List<String> = synchronized(lock) { security.missing(addresses) }

    override fun discoverOpenpgpKey(accountId: String, address: String): OpenPgpKey? = null

    override fun searchOpenpgpKeyserver(address: String): OpenPgpKey? = null

    override fun addAttachedOpenpgpKey(accountId: String, messageId: String, attachmentId: String): List<OpenPgpKey> =
        synchronized(lock) { security.attached() }

    override fun flush(): Boolean = true

    override fun checkIntervalSeconds(): UInt = 300u

    override fun watch(accountId: String): ChangeWatch {
        account(accountId)
        return SampleWatch()
    }

    /** Nothing new arrives in the sample mail. */
    override fun checkForChanges(accountId: String, cursor: String?): SyncResult {
        account(accountId)
        // A muted account's or Space's new mail sends no notification, as the engine's does not.
        val notify = notifiesAccount(accountId)
        return SyncResult("sample", emptyList(), emptyList(), emptyList(), 0u, notify = notify, expired = false)
    }

    /** The snoozes due by now come back to the inbox, as iOS's sample does. */
    override fun wakeDue(accountId: String): List<SnoozedThread> = synchronized(lock) {
        val now = System.currentTimeMillis()
        val due = snoozed.filter { it.accountId == accountId && it.untilMs <= now }
        snoozed.removeAll(due)
        due
    }

    override fun badgeCount(): UInt = synchronized(lock) {
        val elsewhere = if (preferences.badgeAllFolders) unreadElsewhere.filterKeys { id -> accounts.any { it.id == id && !it.off } }.values.sum() else 0u
        val counted = accounts.filter { !it.off && !spaceKeeper.offBadge(it.id) }.map { it.id }.toSet()
        items.count { it.row.unread && it.account.id in counted }.toUInt() + elsewhere
    }

    /**
     * The sample's own folders and labels hold [SampleData.unreadElsewhere] unread
     * conversations outside the inbox; kept for the badge.
     */
    override fun countUnreadElsewhere(accountId: String): UInt {
        if (offline) throw NimbraException.Offline()
        account(accountId)
        val count = SampleData.unreadElsewhere[accountId] ?: 0u
        synchronized(lock) { unreadElsewhere[accountId] = count }
        return count
    }

    override fun threadSummaries(accountId: String, threadIds: List<String>): List<ThreadRow?> {
        val rows = cachedThreads(accountId, Mailbox.AllMail)
        return threadIds.map { id -> rows.firstOrNull { it.id == id } }
    }

    private fun page(rows: List<ThreadRow>): AllInboxesPage {
        val unread = rows.filter { it.unread }.groupBy { it.accountId.orEmpty() }
        return AllInboxesPage(
            threads = rows,
            unread = listedAccounts().map { LabelCount(it.id, (unread[it.id]?.size ?: 0).toUInt(), 0u) },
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

        /** The page a sample inbox leaves unloaded while mail is grouped. */
        private const val OLDER_PAGE = "older"

        /** The mailboxes whose mail is never grouped. */
        private val ungrouped = setOf(Mailbox.Sent, Mailbox.Drafts, Mailbox.Snoozed, Mailbox.Reminders, Mailbox.Starred)

        private const val UNKNOWN_ACCOUNT = "There is no such account here."
        private const val NO_SIGN_IN = "The sample mail has no sign-in."
        private const val FASTMAIL_SESSION = "https://api.fastmail.com/jmap/session"
        private const val NO_RECIPIENT = "Add someone to send it to."
        /** The attachment id a message forwarded as an attachment has, as the engine names it. */
        const val ORIGINAL_ATTACHMENT = "nimbra-original"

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
