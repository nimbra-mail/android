package com.riangle.nimbra.app.regular

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.LocalAccountTint
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SectionHeader
import com.riangle.nimbra.design.SidebarRow
import com.riangle.nimbra.design.SidebarSearchField
import com.riangle.nimbra.design.labelTint
import com.riangle.nimbra.design.tint
import com.riangle.nimbra.features.mailboxes.LabelMenu
import com.riangle.nimbra.features.mailboxes.icon
import com.riangle.nimbra.features.mailboxes.spaceSwipes
import com.riangle.nimbra.features.mailboxes.title
import com.riangle.nimbra.features.spaces.SpaceSwitcherHost
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.InboxSplit
import com.riangle.nimbra.model.LabelEdit
import com.riangle.nimbra.model.LabelTree
import com.riangle.nimbra.model.ListChoice
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.allInboxesUnread
import com.riangle.nimbra.model.count
import com.riangle.nimbra.model.displayName
import com.riangle.nimbra.model.everyAccountMailboxes
import com.riangle.nimbra.model.everyCount
import com.riangle.nimbra.model.hasLabels
import com.riangle.nimbra.model.id
import com.riangle.nimbra.model.inboxMailbox
import com.riangle.nimbra.model.labels
import com.riangle.nimbra.model.mailboxes
import com.riangle.nimbra.model.scheduled
import com.riangle.nimbra.model.scheduledPlace
import com.riangle.nimbra.model.selectAccount
import com.riangle.nimbra.model.selectSplit
import com.riangle.nimbra.model.setShowsEveryAccount
import com.riangle.nimbra.model.sharedMailboxes
import com.riangle.nimbra.model.showEveryAccountsMailboxes
import com.riangle.nimbra.model.showMailboxes
import com.riangle.nimbra.model.shownSpace
import com.riangle.nimbra.model.shownSplit
import com.riangle.nimbra.model.splits
import com.riangle.nimbra.model.switchSpaceBy

/**
 * The kit's iPad/Sidebar (iOS: SidebarView): Mailboxes with the button that hides it
 * ([onHide]), Search, the accounts (All inboxes first), Templates, the account's Split Inbox and
 * mailboxes (or, with All inboxes, every account's), its labels, and Settings at the foot
 * ([onSettings]). Picking one shows it in the list ([onList]); a label held has its menu ([onEditLabel]).
 */
@Composable
fun SidebarView(
    model: AppModel,
    state: AppState,
    list: ListChoice,
    onList: (ListChoice) -> Unit,
    onHide: () -> Unit,
    onSearch: () -> Unit,
    onSettings: (() -> Unit)?,
    onEditLabel: (LabelEdit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NimbraTheme.colors
    LaunchedEffect(state.accountId) { state.accountId?.let { model.showMailboxes(it) } }
    val switchSpaceBy: (Int) -> Unit = remember(model) { { step -> model.switchSpaceBy(step) } }
    LaunchedEffect(state.showsEveryAccount) { if (state.showsEveryAccount) model.showEveryAccountsMailboxes() }

    Column(modifier.fillMaxHeight().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.mailboxes),
                style = NimbraTextStyle.Title.style,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            GlassIconButton(NimbraIcon.Sidebar, stringResource(R.string.hide_sidebar), onHide)
        }
        SidebarSearchField(onSearch)
        // The list runs down to Settings' line, and scrolls its last row clear of it.
        // What is selected takes the shown account's colour, as on the Mac.
        CompositionLocalProvider(LocalAccountTint provides if (state.showsEveryAccount) null else state.account?.tint) {
            LazyColumn(Modifier.weight(1f).spaceSwipes(switchSpaceBy.takeIf { state.spaces.size > 1 }), contentPadding = PaddingValues(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                accounts(model, state, list, onList)
                templates(state, list, onList)
                if (state.showsEveryAccount) {
                    everyAccount(state, list, onList)
                } else {
                    state.account?.let { sections(model, state, it, list, onList, onEditLabel) }
                }
            }
        }
        // The Space switcher at the sidebar's foot, as on the Mac.
        SpaceSwitcherHost(model, state, Modifier.fillMaxWidth())
        if (onSettings != null) {
            Column {
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.borderSubtle))
                SidebarRow(NimbraIcon.Settings, stringResource(R.string.settings), onSettings, Modifier.padding(top = 8.dp))
            }
        }
    }
}

/** A section's overline, in the sidebar's places. */
private fun LazyListScope.header(key: String, title: @Composable () -> String) {
    item(key = "header-$key") {
        SectionHeader(title(), Modifier.padding(start = 8.dp, top = 14.dp, bottom = 4.dp), color = NimbraTheme.colors.textTertiary)
    }
}

/**
 * ACCOUNTS: All inboxes (with more than one), then each account by its address: the Space
 * shown's (ACCOUNTS · WORK).
 */
private fun LazyListScope.accounts(model: AppModel, state: AppState, list: ListChoice, onList: (ListChoice) -> Unit) {
    val space = state.shownSpace
    header("accounts") { if (space != null) stringResource(R.string.accounts_of, space.name.uppercase()) else stringResource(R.string.accounts_header) }
    if (space != null && state.spaceAccounts.isEmpty()) {
        item(key = "empty-space") {
            Text(
                stringResource(R.string.spaces_empty_sidebar),
                style = NimbraTextStyle.Subhead.style,
                color = NimbraTheme.colors.textTertiary,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
    if (state.spaceAccounts.size > 1) {
        item(key = "all-inboxes") {
            CompositionLocalProvider(LocalAccountTint provides null) {
                SidebarRow(
                    NimbraIcon.Mail,
                    stringResource(R.string.all_inboxes),
                    onClick = {
                        model.setShowsEveryAccount(true)
                        onList(ListChoice.Listing(ListingKey.allInboxes))
                    },
                    count = state.allInboxesUnread,
                    isSelected = list == ListChoice.Listing(ListingKey.allInboxes),
                )
            }
        }
    }
    items(state.spaceAccounts, key = { "account-${it.id}" }) { account ->
        // The account shown is picked too, unless every account's are (All inboxes). Its
        // nickname or full address, cut short with "…" when the sidebar is too narrow for it,
        // and its colour for the selection, as the Mac's sidebar.
        CompositionLocalProvider(LocalAccountTint provides account.tint) {
            SidebarRow(
                title = account.nickname.ifEmpty { account.email },
                onClick = {
                    model.setShowsEveryAccount(false)
                    onList(ListChoice.Inbox)
                    model.selectAccount(account.id)
                    model.selectSplit(null)
                },
                count = state.inboxUnread(account.id),
                isSelected = !state.showsEveryAccount && account.id == state.accountId,
            ) { AccountAvatar(account, size = 24.dp, initialsSize = 9f) }
        }
    }
}

/** Templates, a little under the accounts: every account uses them. */
private fun LazyListScope.templates(state: AppState, list: ListChoice, onList: (ListChoice) -> Unit) {
    item(key = "templates") {
        CompositionLocalProvider(LocalAccountTint provides null) {
            SidebarRow(
                NimbraIcon.FileText,
                stringResource(R.string.template_title),
                onClick = { onList(ListChoice.Templates) },
                modifier = Modifier.padding(top = 10.dp),
                count = state.templates.saved?.size ?: 0,
                isSelected = list == ListChoice.Templates,
            )
        }
    }
}

/** MAILBOX · EVERY ACCOUNT (MAILBOX · WORK with Spaces): every account's Starred, Snoozed, Sent… each one list of them all. */
private fun LazyListScope.everyAccount(state: AppState, list: ListChoice, onList: (ListChoice) -> Unit) {
    val space = state.shownSpace
    header("every") { if (space != null) stringResource(R.string.mailbox_of, space.name.uppercase()) else stringResource(R.string.mailbox_every_account) }
    val mailboxes = state.everyAccountMailboxes
    withScheduled(state, null, mailboxes, list, onList, key = { "every-$it" }) { mailbox ->
        val choice = ListChoice.Listing(ListingKey.every(mailbox))
        SidebarRow(mailbox.icon, mailbox.title(), { onList(choice) }, count = state.everyCount(mailbox), isSelected = list == choice)
    }
}

/**
 * The account shown: its Split Inbox (the inbox and its categories) or its inbox, its
 * mailboxes, then its labels as a tree (folders on IMAP and Microsoft accounts).
 */
private fun LazyListScope.sections(
    model: AppModel,
    state: AppState,
    account: Account,
    list: ListChoice,
    onList: (ListChoice) -> Unit,
    onEditLabel: (LabelEdit) -> Unit,
) {
    val name = account.displayName.uppercase()
    fun inbox(category: InboxSplit?) = item(key = "inbox-${category?.name}") {
        val mailbox = inboxMailbox(category)
        SidebarRow(
            mailbox.icon,
            mailbox.title(),
            onClick = {
                onList(ListChoice.Inbox)
                model.selectSplit(category)
            },
            count = state.unreadCount(category),
            isSelected = list == ListChoice.Inbox && state.shownSplit == category,
        )
    }
    if (state.hasSplitInbox(account.id)) {
        header("split") { stringResource(R.string.inbox_categories_of, name) }
        inbox(null)
        for (category in state.splits(account.id)) inbox(category)
        header("mailbox") { stringResource(R.string.mailbox_of, name) }
    } else {
        header("mailbox") { stringResource(R.string.mailbox_of, name) }
        inbox(null)
    }
    val mailboxes = state.mailboxes(account.id, MailboxSection.MAILBOXES).map { it.mailbox }
    withScheduled(state, account.id, mailboxes, list, onList, key = { "mailbox-$it" }) { mailbox ->
        val choice = ListChoice.Listing(ListingKey(account.id, mailbox))
        SidebarRow(mailbox.icon, mailbox.title(), { onList(choice) }, count = state.count(mailbox, account.id), isSelected = list == choice)
    }
    labels(state, account, list, onList, onEditLabel)
    // The mailboxes shared with it, each with its folders under its name.
    val shared = state.sharedMailboxes(account.id)
    if (shared.isEmpty()) return
    header("shared") { stringResource(R.string.shared_section) }
    for (mailbox in shared) {
        item(key = "shared-${mailbox.group}") {
            Text(
                mailbox.name,
                style = NimbraTextStyle.SubheadMedium.style,
                color = NimbraTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp).semantics { heading() },
            )
        }
        items(mailbox.roles, key = { "label-${it.id}" }) { folder ->
            val choice = ListChoice.Listing(ListingKey(account.id, Mailbox.Label(folder.id)))
            SidebarRow(folder.icon, folder.label.name, { onList(choice) }, count = state.count(folder, account.id), isSelected = list == choice)
        }
        items(mailbox.folders, key = { "label-${it.id}" }) { node ->
            val choice = ListChoice.Listing(ListingKey(account.id, Mailbox.Label(node.id)))
            SidebarRow(
                title = node.own,
                onClick = { onList(choice) },
                count = state.count(Mailbox.Label(node.id), account.id),
                isSelected = list == choice,
            ) { Icon(NimbraIcon.Tag, Modifier.padding(start = (22 * node.depth).dp), tint = labelTint(node)) }
        }
    }
}

/** The mailboxes' rows with Scheduled in its place, while something waits ([scheduledPlace]). */
private fun LazyListScope.withScheduled(
    state: AppState,
    accountId: String?,
    mailboxes: List<Mailbox>,
    list: ListChoice,
    onList: (ListChoice) -> Unit,
    key: (Mailbox) -> String,
    row: @Composable (Mailbox) -> Unit,
) {
    val place = state.scheduledPlace(accountId, mailboxes) ?: return items(mailboxes, key = key) { row(it) }
    items(mailboxes.take(place), key = key) { row(it) }
    item(key = "scheduled-$accountId") {
        val choice = ListChoice.Scheduled(accountId)
        SidebarRow(
            NimbraIcon.ClockArrowUp,
            stringResource(R.string.mailbox_scheduled),
            { onList(choice) },
            count = state.scheduled(accountId).size,
            isSelected = list == choice,
        )
    }
    items(mailboxes.drop(place), key = key) { row(it) }
}

/** The account's own labels as a tree, each with its menu when held. */
private fun LazyListScope.labels(
    state: AppState,
    account: Account,
    list: ListChoice,
    onList: (ListChoice) -> Unit,
    onEditLabel: (LabelEdit) -> Unit,
) {
    val name = account.displayName.uppercase()
    val labels = state.labels(account.id)
    if (labels.isEmpty()) return
    // An IMAP or Microsoft account has folders, as the Mac calls them; Gmail and JMAP labels.
    header("labels") { stringResource(if (account.kind.hasLabels) R.string.labels_of else R.string.folders_of, name) }
    items(LabelTree.nodes(labels), key = { "label-${it.id}" }) { node ->
        val choice = ListChoice.Listing(ListingKey(account.id, Mailbox.Label(node.label.id)))
        var menu by remember { mutableStateOf(false) }
        Box {
            SidebarRow(
                title = node.own,
                onClick = { onList(choice) },
                count = state.count(Mailbox.Label(node.label.id), account.id),
                isSelected = list == choice,
                onLongClick = { menu = true },
            ) { Icon(NimbraIcon.Tag, Modifier.padding(start = (22 * node.depth).dp), tint = labelTint(node)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                LabelMenu(node.label, account) {
                    menu = false
                    onEditLabel(it)
                }
            }
        }
    }
}
