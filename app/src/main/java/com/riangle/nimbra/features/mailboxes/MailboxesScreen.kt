package com.riangle.nimbra.features.mailboxes

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.MailboxSection
import com.riangle.nimbra.design.FloatingChrome
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.LabelTreeRow
import com.riangle.nimbra.design.NavTitle
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PullToCheckBox
import com.riangle.nimbra.design.SectionHeader
import com.riangle.nimbra.design.TabBarMeasures
import com.riangle.nimbra.design.glass
import com.riangle.nimbra.features.inbox.AccountActions
import com.riangle.nimbra.features.inbox.AccountGlyph
import com.riangle.nimbra.features.inbox.ChromeRow
import com.riangle.nimbra.features.labels.rememberLabelFolds
import com.riangle.nimbra.features.spaces.EmptySpaceView
import com.riangle.nimbra.features.spaces.SpaceSwitcherGap
import com.riangle.nimbra.features.spaces.SpaceSwitcherHeight
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.Appearance
import com.riangle.nimbra.model.LabelEdit
import com.riangle.nimbra.model.LabelFolds
import com.riangle.nimbra.model.LabelTree
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.MailLabel
import com.riangle.nimbra.model.SharedMailbox
import com.riangle.nimbra.model.allInboxesUnread
import com.riangle.nimbra.model.count
import com.riangle.nimbra.model.displayName
import com.riangle.nimbra.model.everyAccountMailboxes
import com.riangle.nimbra.model.everyCount
import com.riangle.nimbra.model.hasLabels
import com.riangle.nimbra.model.id
import com.riangle.nimbra.model.labelNames
import com.riangle.nimbra.model.labels
import com.riangle.nimbra.model.mailboxes
import com.riangle.nimbra.model.scheduled
import com.riangle.nimbra.model.scheduledPlace
import com.riangle.nimbra.model.sharedMailboxes
import com.riangle.nimbra.model.shownSpace

/** What Mailboxes asks of the model. */
class MailboxesActions(
    /** Mailboxes shows what [AppState.showsEveryAccount] says: its counts and snoozes, as kept then fetched. */
    val showMailboxes: (everyAccount: Boolean) -> Unit,
    /** Pull to refresh: the same, brought up to date before it returns. */
    val refresh: suspend (everyAccount: Boolean) -> Unit,
    /** All inboxes selected: every account's mailboxes listed here. */
    val selectEveryAccount: () -> Unit,
    /** An account selected: its mailboxes listed here, and its inbox in the Inbox. */
    val selectAccount: (String) -> Unit,
    val open: (ListingKey) -> Unit,
    /** Scheduled: an account's, or every one's of the Space (null). */
    val openScheduled: (accountId: String?) -> Unit,
    /** Templates, the same for every account and Space. */
    val openTemplates: () -> Unit,
    val moveAccount: (from: Int, to: Int) -> Unit,
    val setAppearance: (Appearance) -> Unit,
    val addAccount: (() -> Unit)? = null,
    val settings: (() -> Unit)? = null,
    /** Asks for a label's name and place, or to confirm deleting it, while the edit is set (`LabelEditing`). */
    val editLabels: (@Composable (edit: LabelEdit?, done: () -> Unit) -> Unit)? = null,
    /** The Space switcher at the bottom, above the tab bar (`SpaceSwitcherHost`); none on the phone, whose bar has the Spaces. */
    val spaceSwitcher: (@Composable (Modifier) -> Unit)? = null,
    /** A sideways swipe: the next Space (1) or the previous (-1). */
    val switchSpaceBy: ((Int) -> Unit)? = null,
    /** An empty Space's Move here: the account moves into the Space shown. */
    val moveHere: ((String) -> Unit)? = null,
)

/**
 * 06 · Mailboxes: All inboxes and the accounts, Templates, then the selected account's Split Inbox,
 * mailboxes and labels, in the engine's order as the Mac's sidebar lists them; with All
 * inboxes selected, every account's mailboxes. Each opens its list. Edit puts the accounts
 * in order (06 · Mailboxes · Edit accounts).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MailboxesScreen(
    state: AppState,
    actions: MailboxesActions,
    bottomInset: Dp,
    reselections: Int,
    list: LazyListState = rememberLazyListState(),
) {
    val colors = NimbraTheme.colors
    var isEditing by rememberSaveable { mutableStateOf(false) }
    var labelEdit by remember { mutableStateOf<LabelEdit?>(null) }
    /** The labels folded, the labels inside them hidden ([LabelFolds]). */
    val folds = rememberLabelFolds()
    LaunchedEffect(state.accountId, state.showsEveryAccount) { actions.showMailboxes(state.showsEveryAccount) }
    LaunchedEffect(reselections) { if (reselections > 0) list.animateScrollToItem(0) }
    LaunchedEffect(state.spaceAccounts.size) { if (state.spaceAccounts.size < 2) isEditing = false }
    // The switcher floats over the list's foot, which scrolls clear of it.
    val switcher = actions.spaceSwitcher
    val listBottom = if (switcher != null) bottomInset + SpaceSwitcherHeight + SpaceSwitcherGap else bottomInset
    val emptySpace = state.shownSpace?.takeIf { state.spaceAccounts.isEmpty() }

    Box(Modifier.fillMaxSize().background(colors.bgList)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().spaceSwipes(actions.switchSpaceBy?.takeIf { state.spaces.size > 1 })) {
            ChromeRow(
                modifier = Modifier.padding(top = 6.dp),
                leading = { AccountActionsMenu(state, actions) },
                title = { NavTitle(stringResource(R.string.mailboxes)) },
                trailing = {
                    if (isEditing) {
                        DoneButton { isEditing = false }
                    } else {
                        AppearanceButton(state.appearance, actions.setAppearance)
                    }
                },
            )
            AnimatedContent(isEditing, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "editing", modifier = Modifier.weight(1f)) { editing ->
                if (editing) {
                    // The Space shown's accounts, put in order among themselves.
                    AccountOrderList(
                        accounts = state.spaceAccounts,
                        onMove = actions.moveAccount,
                        onAddAccount = actions.addAccount,
                        contentPadding = PaddingValues(top = 4.dp, bottom = listBottom),
                    )
                } else {
                    PullToCheckBox(onCheck = {
                        actions.refresh(state.showsEveryAccount)
                        // Mailboxes cannot tell how many threads came in.
                        null
                    }) {
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            state = list,
                            contentPadding = PaddingValues(start = FloatingChrome.margin, end = FloatingChrome.margin, top = 4.dp, bottom = listBottom),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (emptySpace != null) {
                                // A Space with no account yet: how to fill it.
                                item(key = "empty-space-${emptySpace.id}") {
                                    EmptySpaceView(state, emptySpace, actions.addAccount, onMoveHere = { actions.moveHere?.invoke(it) })
                                }
                                item(key = "templates") { TemplatesCard(state, actions) }
                            } else {
                                item(key = "accounts") { AccountsSection(state, actions, onEdit = { isEditing = true }) }
                                item(key = "templates") { TemplatesCard(state, actions) }
                                if (state.showsEveryAccount) {
                                    item(key = "every") { EveryAccountSection(state, actions) }
                                } else {
                                    state.account?.let { account ->
                                        item(key = "account-${account.id}") { AccountSections(state, account, actions, folds) { labelEdit = it } }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (switcher != null && !isEditing) {
            switcher(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(
                        start = TabBarMeasures.margin,
                        // It ends where the tab bar's tabs end, clear of Compose beside them.
                        end = TabBarMeasures.margin + TabBarMeasures.height + 28.dp,
                        bottom = TabBarMeasures.bottomGap + TabBarMeasures.height + SpaceSwitcherGap,
                    ),
            )
        }
    }
    actions.editLabels?.invoke(labelEdit) { labelEdit = null }
}

/**
 * A sideways swipe over Mailboxes, or the tablet's sidebar, changes Space ([switchBy]: 1 the next, -1 the previous), as
 * the Mac's two-finger swipe does. Vertical scrolling is left to the list. Not there at all
 * without Spaces (null).
 */
internal fun Modifier.spaceSwipes(switchBy: ((Int) -> Unit)?): Modifier {
    if (switchBy == null) return this
    return pointerInput(switchBy) {
        val far = 80.dp.toPx()
        var dragged = 0f
        detectHorizontalDragGestures(
            onDragStart = { dragged = 0f },
            onDragEnd = {
                if (dragged <= -far) switchBy(1) else if (dragged >= far) switchBy(-1)
                dragged = 0f
            },
            onDragCancel = { dragged = 0f },
        ) { _, amount -> dragged += amount }
    }
}

/** ACCOUNTS, with Edit for more than one, then All inboxes and each account with its unread inbox. */
@Composable
private fun AccountsSection(state: AppState, actions: MailboxesActions, onEdit: () -> Unit) {
    val colors = NimbraTheme.colors
    val editHint = stringResource(R.string.edit_accounts_hint)
    // With Spaces, the Space shown's accounts: ACCOUNTS · WORK.
    val space = state.shownSpace
    val header = if (space != null) stringResource(R.string.accounts_of, space.name.uppercase()) else stringResource(R.string.accounts_header)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            SectionHeader(header, Modifier.weight(1f).padding(start = 4.dp, top = 10.dp))
            if (state.spaceAccounts.size > 1) {
                Text(
                    stringResource(R.string.edit),
                    style = NimbraTextStyle.SubheadMedium.style,
                    color = colors.accent,
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .clickable(role = Role.Button, onClick = onEdit)
                        .semantics { onClick(label = editHint) { onEdit(); true } },
                )
            }
        }
        GroupCard {
            if (state.spaceAccounts.size > 1) {
                MailboxRow(
                    icon = NimbraIcon.Mail,
                    title = stringResource(R.string.all_inboxes),
                    onClick = {
                        actions.selectEveryAccount()
                        actions.open(ListingKey.allInboxes)
                    },
                    count = state.allInboxesUnread,
                    divider = false,
                    iconColor = colors.accent,
                    iconSlot = 28.dp,
                    isSelected = state.showsEveryAccount,
                )
            }
            for (account in state.spaceAccounts) {
                AccountRow(
                    account = account,
                    unread = state.inboxUnread(account.id),
                    isSelected = !state.showsEveryAccount && account.id == state.accountId,
                    onSelect = { actions.selectAccount(account.id) },
                )
            }
        }
    }
}

/** Templates, in a card of its own: every account uses them. */
@Composable
private fun TemplatesCard(state: AppState, actions: MailboxesActions) {
    GroupCard(Modifier.padding(top = 4.dp)) {
        MailboxRow(
            icon = NimbraIcon.FileText,
            title = stringResource(R.string.template_title),
            onClick = actions.openTemplates,
            count = state.templates.saved?.size ?: 0,
            divider = false,
        )
    }
}

/**
 * With All inboxes selected: every account's Starred, Important, Snoozed, Reminders, Drafts,
 * Sent, Spam and Trash, each one list of them all.
 */
@Composable
private fun EveryAccountSection(state: AppState, actions: MailboxesActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // With Spaces, every account of the Space shown: MAILBOX · WORK.
        val space = state.shownSpace
        val header = if (space != null) stringResource(R.string.mailbox_of, space.name.uppercase()) else stringResource(R.string.mailbox_every_account)
        SectionHeader(header, Modifier.padding(start = 4.dp, top = 10.dp))
        GroupCard {
            val mailboxes = state.everyAccountMailboxes
            WithScheduled(state, null, mailboxes, actions) { index, mailbox ->
                MailboxRow(
                    icon = mailbox.icon,
                    title = mailbox.title(),
                    onClick = { actions.open(ListingKey.every(mailbox)) },
                    count = state.everyCount(mailbox),
                    divider = index > 0,
                )
            }
        }
    }
}

/** The selected account's inbox categories, mailboxes, and labels (folders on IMAP and Microsoft). */
@Composable
private fun AccountSections(state: AppState, account: Account, actions: MailboxesActions, folds: MutableState<String>, edit: (LabelEdit) -> Unit) {
    val name = account.displayName.uppercase()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val split = state.mailboxes(account.id, MailboxSection.SPLIT)
        if (split.isNotEmpty()) {
            SectionHeader(stringResource(R.string.inbox_categories_of, name), Modifier.padding(start = 4.dp, top = 10.dp))
            MailboxCard(state, account, split.map { it.mailbox }, actions, hasScheduled = false)
        }
        SectionHeader(stringResource(R.string.mailbox_of, name), Modifier.padding(start = 4.dp, top = 10.dp))
        MailboxCard(state, account, state.mailboxes(account.id, MailboxSection.MAILBOXES).map { it.mailbox }, actions)
        LabelSections(state, account, selected = null, actions.open, folds, edit)
    }
}

/** An account's labels (folders on IMAP and Microsoft), then its shared mailboxes' folders; the one open is [selected]. */
@Composable
internal fun LabelSections(state: AppState, account: Account, selected: ListingKey?, open: (ListingKey) -> Unit, folds: MutableState<String>, edit: (LabelEdit) -> Unit) {
    val name = account.displayName.uppercase()
    // Gmail and JMAP have labels; an IMAP or Microsoft account folders, as the Mac calls them.
    val hasLabels = account.kind.hasLabels
    SectionHeader(stringResource(if (hasLabels) R.string.labels_of else R.string.folders_of, name), Modifier.padding(start = 4.dp, top = 10.dp))
    LabelsCard(state, account, selected, open, folds, edit)
    val names = state.labels(account.id).map { it.name }
    when {
        names.any { '/' in it } ->
            GroupFootnote(stringResource(if (hasLabels) R.string.labels_fold_footnote else R.string.folders_fold_footnote))
        names.isNotEmpty() ->
            GroupFootnote(stringResource(if (hasLabels) R.string.labels_hold_footnote else R.string.folders_hold_footnote))
    }
    val shared = state.sharedMailboxes(account.id)
    if (shared.isNotEmpty()) {
        SectionHeader(stringResource(R.string.shared_section), Modifier.padding(start = 4.dp, top = 10.dp))
        for (mailbox in shared) key(mailbox.group) { SharedMailboxCard(state, account, mailbox, selected, open, folds) }
    }
}

/** A shared mailbox: its name, its Inbox, Drafts, Sent… and its other folders as a tree with their folds. */
@Composable
private fun SharedMailboxCard(state: AppState, account: Account, mailbox: SharedMailbox, selected: ListingKey?, openFolder: (ListingKey) -> Unit, folds: MutableState<String>) {
    // Its folders fold apart from the account's own of the same name.
    val folding = account.id + "/" + mailbox.group
    val names = mailbox.folders.map { it.label.name }.toSet()
    val shown = mailbox.folders.filter { !LabelFolds.isHidden(it, folding, names, folds.value) }
    fun open(id: String) = openFolder(ListingKey(account.id, Mailbox.Label(id)))
    fun isOpen(id: String) = selected == ListingKey(account.id, Mailbox.Label(id))
    Text(
        mailbox.name,
        style = NimbraTextStyle.SubheadMedium.style,
        color = NimbraTheme.colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
    )
    GroupCard(Modifier.animateContentSize()) {
        mailbox.roles.forEachIndexed { index, folder ->
            key(folder.id) {
                MailboxRow(
                    icon = folder.icon,
                    title = folder.label.name,
                    onClick = { open(folder.id) },
                    count = state.count(folder, account.id),
                    divider = index > 0,
                    isSelected = isOpen(folder.id),
                )
            }
        }
        shown.forEachIndexed { index, node ->
            key(node.id) {
                LabelTreeRow(
                    node = node,
                    onClick = { open(node.id) },
                    onLongClick = null,
                    fold = { folds.value = LabelFolds.toggled(node.label.name, folding, folds.value) },
                    count = state.count(Mailbox.Label(node.id), account.id),
                    isFolded = LabelFolds.isFolded(node.label.name, folding, folds.value),
                    divider = index > 0 || mailbox.roles.isNotEmpty(),
                    isSelected = isOpen(node.id),
                )
            }
        }
    }
}

/**
 * The account's labels as a tree with their folds, each with its menu when held (Edit…, New
 * label inside…, Delete label…), then New label.
 */
@Composable
private fun LabelsCard(state: AppState, account: Account, selected: ListingKey?, open: (ListingKey) -> Unit, folds: MutableState<String>, edit: (LabelEdit) -> Unit) {
    val colors = NimbraTheme.colors
    val labels = state.labels(account.id)
    val names = labels.map { it.name }.toSet()
    val shown = LabelTree.nodes(labels).filter { !LabelFolds.isHidden(it, account.id, names, folds.value) }
    GroupCard(Modifier.animateContentSize()) {
        shown.forEachIndexed { index, node ->
            key(node.id) {
                var menu by remember { mutableStateOf(false) }
                val listing = ListingKey(account.id, Mailbox.Label(node.label.id))
                Box {
                    LabelTreeRow(
                        node = node,
                        onClick = { open(listing) },
                        onLongClick = { menu = true },
                        fold = { folds.value = LabelFolds.toggled(node.label.name, account.id, folds.value) },
                        count = state.count(Mailbox.Label(node.label.id), account.id),
                        isFolded = LabelFolds.isFolded(node.label.name, account.id, folds.value),
                        divider = index > 0,
                        isSelected = listing == selected,
                    )
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        LabelMenu(node.label, account) {
                            menu = false
                            edit(it)
                        }
                    }
                }
            }
        }
        MailboxRow(
            icon = NimbraIcon.Plus,
            title = stringResource(if (account.kind.hasLabels) R.string.new_label else R.string.new_folder),
            onClick = { edit(LabelEdit.New(account.id)) },
            divider = shown.isNotEmpty(),
            iconColor = colors.accent,
            titleColor = colors.accent,
        )
    }
}

/** A label's menu: Edit…, New label inside… and Delete label… (folder, on IMAP and Microsoft accounts). */
@Composable
internal fun LabelMenu(label: MailLabel, account: Account, pick: (LabelEdit) -> Unit) {
    val colors = NimbraTheme.colors
    val hasLabels = account.kind.hasLabels
    DropdownMenuItem(
        text = { Text(stringResource(R.string.label_edit_ellipsis), style = NimbraTextStyle.Body.style, color = colors.textPrimary) },
        leadingIcon = { Icon(NimbraIcon.Pen) },
        onClick = { pick(LabelEdit.Rename(label, account.id)) },
    )
    DropdownMenuItem(
        text = {
            Text(stringResource(if (hasLabels) R.string.new_label_inside else R.string.new_folder_inside), style = NimbraTextStyle.Body.style, color = colors.textPrimary)
        },
        leadingIcon = { Icon(NimbraIcon.Plus) },
        onClick = { pick(LabelEdit.New(account.id, inside = label.name)) },
    )
    DropdownMenuItem(
        text = {
            Text(stringResource(if (hasLabels) R.string.delete_label_ellipsis else R.string.delete_folder_ellipsis), style = NimbraTextStyle.Body.style, color = colors.accentRose)
        },
        leadingIcon = { Icon(NimbraIcon.Trash, tint = colors.accentRose) },
        onClick = { pick(LabelEdit.Delete(label, account.id)) },
    )
}

@Composable
private fun MailboxCard(state: AppState, account: Account, mailboxes: List<Mailbox>, actions: MailboxesActions, hasScheduled: Boolean = true) {
    val names = state.labelNames(account.id)
    GroupCard {
        val row = @Composable { index: Int, mailbox: Mailbox ->
            MailboxRow(
                icon = mailbox.icon,
                title = mailbox.title((mailbox as? Mailbox.Label)?.let { names[it.id] }),
                onClick = { actions.open(ListingKey(account.id, mailbox)) },
                count = state.count(mailbox, account.id),
                divider = index > 0,
            )
        }
        if (hasScheduled) WithScheduled(state, account.id, mailboxes, actions, row) else mailboxes.forEachIndexed { index, mailbox -> row(index, mailbox) }
    }
}

/** The mailboxes' rows with Scheduled in its place, while something waits ([scheduledPlace]). */
@Composable
private fun WithScheduled(state: AppState, accountId: String?, mailboxes: List<Mailbox>, actions: MailboxesActions, row: @Composable (Int, Mailbox) -> Unit) {
    val place = state.scheduledPlace(accountId, mailboxes)
    for (index in 0..mailboxes.size) {
        if (index == place) {
            MailboxRow(
                icon = NimbraIcon.ClockArrowUp,
                title = stringResource(R.string.mailbox_scheduled),
                onClick = { actions.openScheduled(accountId) },
                count = state.scheduled(accountId).size,
                divider = index > 0,
            )
        }
        mailboxes.getOrNull(index)?.let { row(index, it) }
    }
}

/**
 * The account's picture in the Inbox's place: its menu has Add account and Settings (the
 * accounts themselves are listed under it). Not there while neither is in the app, as the
 * 06 · Mailboxes frame draws the row.
 */
@Composable
private fun AccountActionsMenu(state: AppState, actions: MailboxesActions) {
    var open by remember { mutableStateOf(false) }
    val hasMenu = actions.addAccount != null || actions.settings != null
    if (!hasMenu) return
    val label = stringResource(R.string.account_and_settings)
    Box {
        AccountGlyph(state, Modifier.clickable(role = Role.Button) { open = true }.semantics { contentDescription = label })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            AccountActions(actions.addAccount, actions.settings, divider = false) { open = false }
        }
    }
}

/** Done, on the accent's glass, while the accounts are put in order. */
@Composable
private fun DoneButton(onClick: () -> Unit) {
    val colors = NimbraTheme.colors
    Box(
        Modifier
            .height(FloatingChrome.itemSize)
            .glass(CircleShape)
            .background(colors.accent.copy(alpha = 0.22f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(stringResource(R.string.done), style = NimbraTextStyle.BodyMedium.style, color = colors.textPrimary)
    }
}
