package com.riangle.nimbra.features.inbox

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.model.waitingCount
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.FloatingChrome
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NavTitle
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.features.spaces.shownAccountName
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.InboxFilter
import com.riangle.nimbra.model.MailDate
import com.riangle.nimbra.model.barHasAccounts
import com.riangle.nimbra.model.shownSpace

/**
 * The Inbox's top bar (02 · Inbox), as iOS's InboxToolbar: the account on the left (its
 * menu picks All inboxes or an account), "Inbox" over today's date in the middle (OFFLINE,
 * in amber, while offline), Search and More (All or Unread, Select, Mark all as read) on the
 * right. [onSelect] starts selecting in the list, where it can. Without [onSearch] it is the
 * phone's, whose bar has Search and names the folder: the title says whose mail it is.
 */
@Composable
fun InboxToolbar(
    state: AppState,
    onShowInbox: (accountId: String?) -> Unit,
    onSearch: (() -> Unit)?,
    onFilter: (InboxFilter) -> Unit,
    onAddAccount: (() -> Unit)?,
    onSettings: (() -> Unit)?,
    modifier: Modifier = Modifier,
    titleLeads: Boolean = false,
    onMarkAllRead: (() -> Unit)? = null,
    onSelect: (() -> Unit)? = null,
) {
    val colors = NimbraTheme.colors
    ChromeRow(
        modifier = modifier,
        titleLeads = titleLeads,
        leading = {
            if (onSearch == null && onSettings != null) {
                PhoneLeading(state, onAddAccount, onSettings)
            } else {
                AccountMenu(state, onShowInbox, onAddAccount, onSettings)
            }
        },
        title = {
            if (onSearch == null) return@ChromeRow OwnerTitle(state)
            val connection = connectionOverline(state)
            if (connection != null) {
                NavTitle(stringResource(R.string.inbox), subtitle = connection, subtitleColor = colors.accentAmber)
            } else {
                NavTitle(stringResource(R.string.inbox), subtitle = MailDate.today())
            }
        },
        trailing = {
            if (onSearch != null) GlassIconButton(NimbraIcon.Search, stringResource(R.string.search), onSearch)
            MoreMenu(state.inboxFilter, onFilter, onMarkAllRead, onSelect)
        },
    )
}

/**
 * At the start of a phone's list: Settings where the bar's round button chooses the account;
 * with one account and no Spaces its picture, whose menu has Add account and Settings.
 */
@Composable
fun PhoneLeading(state: AppState, onAddAccount: (() -> Unit)?, onSettings: () -> Unit) {
    if (state.barHasAccounts) {
        GlassIconButton(NimbraIcon.Settings, stringResource(R.string.settings), onSettings)
    } else {
        AccountMenu(state, onShowInbox = {}, onAddAccount, onSettings)
    }
}

/**
 * A phone's list says whose mail it is, as the bar says which folder: the Space with the account
 * under it, or the account over today's date without Spaces. A shared mailbox's folder has [shared],
 * its mailbox, underneath; the connection's state, in amber, takes that line first.
 */
@Composable
fun OwnerTitle(state: AppState, shared: String? = null) {
    val space = state.shownSpace
    val account = shownAccountName(state)
    val connection = connectionOverline(state)
    val under = connection ?: shared ?: if (space == null) MailDate.today() else account.ifEmpty { null }
    val tint = if (connection != null) NimbraTheme.colors.accentAmber else NimbraTheme.colors.textTertiary
    NavTitle(space?.name ?: account, subtitle = under, subtitleColor = tint)
}

/**
 * Under the Inbox's title while offline, or with messages waiting for the connection:
 * "OFFLINE · 2 WAITING" (in amber); null otherwise, when the date shows.
 */
@Composable
fun connectionOverline(state: AppState): String? {
    val waiting = state.waitingCount
    return when {
        !state.showsOffline && waiting == 0 -> null
        !state.showsOffline -> pluralStringResource(R.plurals.waiting_overline, waiting, waiting)
        waiting > 0 -> pluralStringResource(R.plurals.offline_waiting_overline, waiting, waiting)
        else -> stringResource(R.string.offline_overline)
    }
}

/**
 * A screen's row of glass at the top, at the Inbox's places: [leading] on the left, the
 * [title] centred between the sides, [trailing] on the right (two 44 dp items at most).
 * [titleLeads]: the title after [leading] instead, for a column narrower than a phone (a
 * foldable's list beside the thread; iOS: `inboxHeaderTitleLeads`).
 */
@Composable
fun ChromeRow(
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit = {},
    title: @Composable () -> Unit = {},
    trailing: @Composable () -> Unit = {},
    titleLeads: Boolean = false,
) {
    if (titleLeads) {
        Row(
            modifier.fillMaxWidth().heightIn(min = FloatingChrome.itemSize).padding(horizontal = FloatingChrome.margin),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FloatingChrome.itemGap),
        ) {
            leading()
            Box(Modifier.weight(1f)) { title() }
            trailing()
        }
        return
    }
    // The title stays in the middle, as wide as the buttons beside it leave.
    Layout(
        content = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FloatingChrome.itemGap)) { leading() }
            Box { title() }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FloatingChrome.itemGap)) { trailing() }
        },
        modifier = modifier.fillMaxWidth().heightIn(min = FloatingChrome.itemSize).padding(horizontal = FloatingChrome.margin),
    ) { (first, middle, last), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val width = constraints.maxWidth
        val before = first.measure(loose)
        val after = last.measure(loose)
        val beside = maxOf(before.width, after.width)
        val taken = if (beside == 0) 0 else (beside + FloatingChrome.titleGap.roundToPx()) * 2
        val words = middle.measure(loose.copy(maxWidth = (width - taken).coerceAtLeast(0)))
        val height = maxOf(before.height, after.height, words.height, constraints.minHeight)
        layout(width, height) {
            before.placeRelative(0, (height - before.height) / 2)
            words.placeRelative((width - words.width) / 2, (height - words.height) / 2)
            after.placeRelative(width - after.width, (height - after.height) / 2)
        }
    }
}

/** The account's picture: its menu has All inboxes (with more than one account) and the accounts. */
@Composable
private fun AccountMenu(
    state: AppState,
    onShowInbox: (String?) -> Unit,
    onAddAccount: (() -> Unit)?,
    onSettings: (() -> Unit)?,
) {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.accounts)
    Box {
        AccountGlyph(state, Modifier.clickable(role = Role.Button) { open = true }.semantics { contentDescription = label })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            // The Space shown's accounts (every account without Spaces).
            if (state.spaceAccounts.size > 1) {
                CheckedItem(stringResource(R.string.all_inboxes), checked = state.isInboxMerged) {
                    open = false
                    onShowInbox(null)
                }
            }
            for (account in state.spaceAccounts) {
                CheckedItem(account.email, checked = !state.isInboxMerged && account.id == state.accountId) {
                    open = false
                    onShowInbox(account.id)
                }
            }
            AccountActions(onAddAccount, onSettings) { open = false }
        }
    }
}

/** Add account and Settings, under a line, where the app has them. */
@Composable
fun AccountActions(onAddAccount: (() -> Unit)?, onSettings: (() -> Unit)?, divider: Boolean = true, close: () -> Unit) {
    if (onAddAccount == null && onSettings == null) return
    if (divider) HorizontalDivider(color = NimbraTheme.colors.borderSubtle)
    onAddAccount?.let { add -> MenuText(stringResource(R.string.add_account)) { close(); add() } }
    onSettings?.let { settings -> MenuText(stringResource(R.string.settings)) { close(); settings() } }
}

/**
 * The account's picture, as large as the glass beside it; the initials keep the size they
 * have at 36 (Figma: 13.5).
 */
@Composable
fun AccountGlyph(state: AppState, modifier: Modifier = Modifier) {
    AccountAvatar(state.account, modifier.size(FloatingChrome.itemSize).clip(CircleShape), size = FloatingChrome.itemSize, initialsSize = 13.5f)
}

/** More: All or Unread, as the list's filter, then Select and Mark all as read. */
@Composable
private fun MoreMenu(filter: InboxFilter, onFilter: (InboxFilter) -> Unit, onMarkAllRead: (() -> Unit)?, onSelect: (() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    Box {
        GlassIconButton(NimbraIcon.More, stringResource(R.string.more), onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                stringResource(R.string.show),
                style = NimbraTextStyle.Footnote.style,
                color = NimbraTheme.colors.textTertiary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
            for (choice in InboxFilter.entries) {
                CheckedItem(stringResource(choice.label()), checked = choice == filter) {
                    open = false
                    onFilter(choice)
                }
            }
            if (onSelect != null || onMarkAllRead != null) HorizontalDivider(color = NimbraTheme.colors.borderSubtle)
            if (onSelect != null) {
                MenuText(stringResource(R.string.select)) {
                    open = false
                    onSelect()
                }
            }
            if (onMarkAllRead != null) {
                MenuText(stringResource(R.string.mark_all_as_read)) {
                    open = false
                    onMarkAllRead()
                }
            }
        }
    }
}

private fun InboxFilter.label(): Int = when (this) {
    InboxFilter.All -> R.string.filter_all
    InboxFilter.Unread -> R.string.filter_unread
}

/** A menu's choice, checked when it is the one on (a state for TalkBack too). */
@Composable
fun CheckedItem(text: String, checked: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, style = NimbraTextStyle.Body.style) },
        onClick = onClick,
        trailingIcon = if (checked) {
            { Icon(NimbraIcon.Check, size = 18.dp, tint = NimbraTheme.colors.accent) }
        } else {
            null
        },
        modifier = Modifier.semantics { selected = checked },
    )
}

@Composable
private fun MenuText(text: String, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(text, style = NimbraTextStyle.Body.style) }, onClick = onClick)
}
