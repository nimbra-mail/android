package com.riangle.nimbra.features.mailboxes

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.SharedRole
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.LoadingRows
import com.riangle.nimbra.design.NavTitle
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PullToCheckBox
import com.riangle.nimbra.design.RowPill
import com.riangle.nimbra.design.gap
import com.riangle.nimbra.features.gatekeeper.KeepsTopForWaitingLine
import com.riangle.nimbra.features.gatekeeper.waitingLine
import com.riangle.nimbra.features.inbox.ChromeRow
import com.riangle.nimbra.features.inbox.ListEnd
import com.riangle.nimbra.features.inbox.SignInList
import com.riangle.nimbra.features.inbox.SignInSheet
import com.riangle.nimbra.features.inbox.ThreadSwipes
import com.riangle.nimbra.features.inbox.markAllReadText
import com.riangle.nimbra.features.inbox.signedOutCard
import com.riangle.nimbra.features.inbox.threadSections
import com.riangle.nimbra.features.inboxzero.InboxZeroView
import com.riangle.nimbra.features.selection.SelectionHeaderRow
import com.riangle.nimbra.features.selection.SelectsThreads
import com.riangle.nimbra.features.selection.rowSelecting
import com.riangle.nimbra.features.inbox.SenderGroupScreen
import com.riangle.nimbra.features.inbox.senderGroupRows
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.accountsToSignIn
import com.riangle.nimbra.model.entries
import com.riangle.nimbra.model.groupsBySender
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.LabelEdit
import com.riangle.nimbra.model.ListEntry
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.MailDate
import com.riangle.nimbra.model.MailLabel
import com.riangle.nimbra.model.ThreadGroup
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.actsAs
import com.riangle.nimbra.model.binOf
import com.riangle.nimbra.model.displayName
import com.riangle.nimbra.model.hasLabels
import com.riangle.nimbra.model.hasUnread
import com.riangle.nimbra.model.isSelecting
import com.riangle.nimbra.model.labelColor
import com.riangle.nimbra.model.labelNames
import com.riangle.nimbra.model.labels
import com.riangle.nimbra.model.refreshMailbox
import com.riangle.nimbra.model.sharedFolder
import com.riangle.nimbra.model.signedOutAccounts
import com.riangle.nimbra.model.waitingPeople
import com.riangle.nimbra.model.wakeTime
import java.time.LocalDate
import kotlinx.coroutines.delay

/**
 * 11 · a mailbox's list: All inboxes or another mailbox of every account, a Split Inbox
 * category, Starred, Snoozed and Reminders (by when they come back), Drafts and Sent (who
 * they are to), Done, All Mail, Spam, Trash or a label. What the device keeps at once, then
 * up to date; more as it scrolls; pull to refresh ([onRefresh] says how many threads came in).
 * With [swipes], rows swipe as the mailbox has it and a long press opens their menu; More has
 * Mark all as read ([onMarkAllRead]) and a label's Edit… and Delete….
 *
 * In a column beside the thread (tablet, foldable), [bar] takes the top bar's place, and
 * [showsInboxZero] is off where the layout draws Inbox zero behind every column.
 *
 * With [swipes], the list can select (More's Select, a row's Select): Cancel takes Back's
 * place, with how many are picked and Select all (where [bar] does not draw its own), and rows
 * pick instead of opening.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MailboxListScreen(
    model: AppModel,
    state: AppState,
    key: ListingKey,
    bottomInset: Dp,
    onShow: () -> Unit,
    onRefresh: suspend () -> Int?,
    onLoadMore: () -> Unit,
    onOpen: (ThreadRow) -> Unit,
    onSearch: () -> Unit,
    onBack: () -> Unit,
    onMarkAllRead: (() -> Unit)? = null,
    /** Asks for a label's name and place, or to confirm deleting it, while the edit is set (`LabelEditing`). */
    editLabels: (@Composable (edit: LabelEdit?, done: () -> Unit) -> Unit)? = null,
    swipes: ThreadSwipes? = null,
    /** Asks to empty Trash or Spam while the key is set (`EmptyBinDialogs`); Trash and Spam then have Empty Trash and Empty Spam. */
    emptyBin: (@Composable (emptying: ListingKey?, done: () -> Unit) -> Unit)? = null,
    bar: (@Composable () -> Unit)? = null,
    showsInboxZero: Boolean = true,
    list: LazyListState = rememberLazyListState(),
    /** Gatekeeper's list, of the account listed or (null) of every one, from its line over an inbox. */
    onGatekeeper: ((accountId: String?) -> Unit)? = null,
) {
    val colors = NimbraTheme.colors
    val listing = state.listings[key]
    val threads = listing?.threads.orEmpty()
    // An open group takes the list's place.
    val group = state.openGroup?.takeIf { it.key == key }
    if (group != null && swipes != null) return SenderGroupScreen(state, group, bottomInset, onOpen, swipes)
    // Worked out again when the mail changes, not at each of the state's other changes.
    val entries = if (state.groupsBySender) state.entries(key, threads) else remember(threads) { threads.map(ListEntry::Conversation) }
    val groups = remember(entries, key, state.snoozes, LocalDate.now()) { groups(state, key, entries.map { it.thread }) }
    val groupRows = senderGroupRows(state, key, entries, swipes)
    val title = listTitle(state, key)
    val pill = pill(key.mailbox)
    var labelEdit by remember { mutableStateOf<LabelEdit?>(null) }
    // Trash or Spam asked to be emptied (`EmptyBinButton`). Debug builds ask at launch, for
    // screenshots: `--ez emptyBin true` (with `--es mailbox trash`).
    var emptying by remember { mutableStateOf<ListingKey?>(null) }
    LaunchedEffect(key) {
        if (EmptyBinDemo.launch && binOf(key.mailbox) != null) {
            EmptyBinDemo.launch = false
            delay(1_000)
            emptying = key
        }
    }
    // A label's own list: every row has it, so the pill shows the row's next label instead, as Gmail does.
    val ownLabel = (key.mailbox as? Mailbox.Label)?.let { state.labelNames(key.accountId)[it.id] }
    val shared = state.sharedFolder(key.accountId, key.mailbox)
    val label = (key.mailbox as? Mailbox.Label)?.let { box -> state.labels(key.accountId).firstOrNull { it.id == box.id } }
    LaunchedEffect(key) { onShow() }
    val selecting = swipes?.selecting
    if (selecting != null) SelectsThreads(state, key, selecting)
    val isSelecting = state.isSelecting(key)
    // A label deleted from its own list: back to where it was opened from.
    var hadLabel by remember { mutableStateOf(false) }
    LaunchedEffect(label != null) {
        if (label != null) hadLabel = true else if (hadLabel) onBack()
    }
    // Nothing to show until they are signed in to: they are listed in the mail's place.
    val toSignIn = state.accountsToSignIn(key)
    val signedOut = state.signedOutAccounts(key)
    val warned = if (key.mailbox == Mailbox.Inbox && toSignIn.isEmpty() && !isSelecting) signedOut else emptyList()
    var signsIn by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    signsIn?.let { ids -> SignInSheet(model, state, ids) { signsIn = null } }
    // An account signed in to from here: its mail comes in (a sign-in refreshes inboxes only).
    var signedOutBefore by remember(key) { mutableIntStateOf(signedOut.size) }
    LaunchedEffect(signedOut.size) {
        if (signedOut.size < signedOutBefore && key.mailbox != Mailbox.Inbox) model.refreshMailbox(key)
        signedOutBefore = signedOut.size
    }
    // All inboxes, or an account's Inbox, empty: Inbox zero behind the list, as the Inbox tab shows it.
    val isZero = key.mailbox == Mailbox.Inbox && threads.isEmpty() && listing?.isListed == true
    val pull = rememberPullToRefreshState()
    if (isZero && showsInboxZero) InboxZeroView(state.zeroLook, pull = pull.gap)
    Column(Modifier.fillMaxSize().then(if (isZero) Modifier else Modifier.background(colors.bgList)).statusBarsPadding()) {
        if (bar != null) {
            bar()
        } else {
            Crossfade(isSelecting && selecting != null, animationSpec = tween(250), label = "bar") { selectingNow ->
                if (selectingNow && selecting != null) {
                    // Selection: Cancel takes Back's place.
                    SelectionHeaderRow(state, selecting, Modifier.padding(top = 6.dp))
                } else {
                    ChromeRow(
                        modifier = Modifier.padding(top = 6.dp),
                        leading = { GlassIconButton(NimbraIcon.Back, stringResource(R.string.back), onBack) },
                        title = { NavTitle(title, subtitle = listSubtitle(state, key)) },
                        trailing = {
                            GlassIconButton(NimbraIcon.Search, stringResource(R.string.search), onSearch)
                            val onSelect = if (selecting != null && threads.isNotEmpty()) ({ selecting.begin(key, null) }) else null
                            MoreMenu(state, key, label.takeIf { editLabels != null }, onMarkAllRead?.takeIf { state.hasUnread(key) }, onSelect) { labelEdit = it }
                        },
                    )
                }
            }
        }
        PullToCheckBox(onCheck = onRefresh, modifier = Modifier.weight(1f), state = pull) {
            KeepsTopForWaitingLine(list, onGatekeeper != null && !isSelecting && state.waitingPeople(key).isNotEmpty())
            KeepsTopForWaitingLine(list, warned.isNotEmpty())
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = 8.dp, bottom = bottomInset)) {
                signedOutCard(warned) { signsIn = ArrayList(it) }
                if (key.mailbox == Mailbox.Inbox && !isSelecting && onGatekeeper != null) waitingLine(state, key, onGatekeeper, overSky = isZero)
                when {
                    threads.isNotEmpty() -> {
                        if (emptyBin != null && binOf(key.mailbox) != null) {
                            item(key = "empty-bin") {
                                EmptyBinButton(key, { emptying = key }, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp))
                            }
                        }
                        threadSections(
                            groups = groups,
                            groupRow = groupRows,
                            onOpen = onOpen,
                            labels = { row -> state.labelNames(row, key.accountId).filter { it != ownLabel } },
                            labelColors = state::labelColor,
                            pill = pill,
                            time = wake(state, key),
                            swipes = swipes,
                            mailbox = state.actsAs(key),
                            canSnooze = shared == null,
                            menu = swipes?.let { swipes ->
                                { row, thread -> rowMenuItems(state, row, thread, state.actsAs(key), swipes.menu) { swipes.selecting.begin(key, thread) } }
                            },
                            selecting = state.rowSelecting(key, selecting),
                            accountOf = { row -> row.accountId ?: key.accountId },
                            inDrafts = key.mailbox == Mailbox.Drafts,
                            ownCopies = key.mailbox == Mailbox.Drafts || key.mailbox == Mailbox.Sent ||
                                shared?.role == SharedRole.DRAFTS || shared?.role == SharedRole.SENT,
                            listsEveryAccount = key.isEveryAccount,
                        )
                        if (listing?.nextPage != null) {
                            item(key = "more") {
                                ListEnd(key, listing, entries.size, state.groupsBySender, list, state.isOffline, onLoadMore, Modifier.padding(vertical = 16.dp))
                            }
                        }
                    }
                    // Inbox zero is behind the list (above).
                    isZero -> Unit
                    listing?.isListed == true -> item(key = "empty") {
                        EmptyMailboxView(key.mailbox, title, Modifier.padding(top = 200.dp))
                    }
                    toSignIn.isNotEmpty() -> item(key = "sign-in") { SignInList(model, state, toSignIn, Modifier.animateItem()) }
                    listing?.isUnavailable == true -> item(key = "unavailable") { MessagesUnavailable(onRefresh) }
                    else -> item(key = "loading") { LoadingRows(stringResource(R.string.loading_mail)) }
                }
            }
        }
    }
    editLabels?.invoke(labelEdit) { labelEdit = null }
    emptyBin?.invoke(emptying) { emptying = null }
}

/**
 * A list's More menu: Select ([onSelect]) and Mark all as read (while something is unread),
 * then in a label's list Edit… and Delete label… (folder, on IMAP and Microsoft accounts).
 * Disabled when it would be empty.
 */
@Composable
private fun MoreMenu(
    state: AppState,
    key: ListingKey,
    label: MailLabel?,
    onMarkAllRead: (() -> Unit)?,
    onSelect: (() -> Unit)?,
    edit: (LabelEdit) -> Unit,
) {
    val colors = NimbraTheme.colors
    var open by remember { mutableStateOf(false) }
    Box {
        GlassIconButton(NimbraIcon.More, stringResource(R.string.more), { open = true }, enabled = label != null || onMarkAllRead != null || onSelect != null)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.surfaceRaised) {
            if (onSelect != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.select), style = NimbraTextStyle.Body.style, color = colors.textPrimary) },
                    onClick = {
                        open = false
                        onSelect()
                    },
                )
            }
            if (onMarkAllRead != null) {
                DropdownMenuItem(
                    text = { Text(markAllReadText(key), style = NimbraTextStyle.Body.style, color = colors.textPrimary) },
                    onClick = {
                        open = false
                        onMarkAllRead()
                    },
                )
            }
            if (label == null) return@DropdownMenu
            if (onMarkAllRead != null || onSelect != null) HorizontalDivider(color = colors.borderSubtle)
            DropdownMenuItem(
                text = { Text(stringResource(R.string.label_edit_ellipsis), style = NimbraTextStyle.Body.style, color = colors.textPrimary) },
                onClick = {
                    open = false
                    edit(LabelEdit.Rename(label, key.accountId))
                },
            )
            val folder = state.account(key.accountId)?.kind?.hasLabels == false
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(if (folder) R.string.delete_folder_ellipsis else R.string.delete_label_ellipsis),
                        style = NimbraTextStyle.Body.style,
                        color = colors.accentRose,
                    )
                },
                onClick = {
                    open = false
                    edit(LabelEdit.Delete(label, key.accountId))
                },
            )
        }
    }
}

/** The demo launch's Empty Trash or Spam confirmation, set by the activity in debug builds only. */
object EmptyBinDemo {
    var launch = false
}

/** The mailbox's name: its own, a label's, or All inboxes. */
@Composable
internal fun listTitle(state: AppState, key: ListingKey): String {
    if (key == ListingKey.allInboxes) return stringResource(R.string.all_inboxes)
    val label = (key.mailbox as? Mailbox.Label)?.let { state.labelNames(key.accountId)[it.id] }
    // A shared mailbox's folder, by its name there.
    return key.mailbox.title(label ?: state.sharedFolder(key.accountId, key.mailbox)?.label?.name)
}

/**
 * Under the title: the date (All inboxes, as the Inbox), every account (another mailbox of
 * them all), what a reminder is, else the account.
 */
@Composable
internal fun listSubtitle(state: AppState, key: ListingKey): String? = when {
    key == ListingKey.allInboxes -> MailDate.today()
    key.isEveryAccount -> stringResource(R.string.all_accounts)
    key.mailbox == Mailbox.Reminders -> stringResource(R.string.if_nobody_replies)
    // A shared mailbox's folder: the mailbox it is in.
    else -> state.sharedFolder(key.accountId, key.mailbox)?.mailbox ?: state.account(key.accountId)?.displayName
}

/** Snoozed and Reminders by when they come back, the rest by how long ago. */
private fun groups(state: AppState, key: ListingKey, threads: List<ThreadRow>): List<ThreadGroup> {
    fun woken(row: ThreadRow) = state.wakeTime(ThreadKey(row.accountId ?: key.accountId, row.id)) ?: row.timestampMs
    return when {
        key.mailbox == Mailbox.Snoozed || key.mailbox == Mailbox.Reminders ->
            ThreadGroup.group(threads.sortedBy(::woken), ThreadGroup.Kind.Upcoming, date = ::woken)
        else -> ThreadGroup.group(threads, ThreadGroup.Kind.Past)
    }
}

/** Drafts marks each row a draft. */
@Composable
private fun pill(mailbox: Mailbox): ((ThreadRow) -> RowPill?)? {
    if (mailbox != Mailbox.Drafts) return null
    val pill = RowPill(stringResource(R.string.draft), NimbraTheme.colors.accentRose)
    return { pill }
}

/** When a snoozed thread or reminder comes back ("Fri 8:00 AM"), in place of its date. */
private fun wake(state: AppState, key: ListingKey): ((ThreadRow) -> String?)? {
    if (key.mailbox != Mailbox.Snoozed && key.mailbox != Mailbox.Reminders) return null
    return { row -> state.wakeTime(ThreadKey(row.accountId ?: key.accountId, row.id))?.let { MailDate.wake(it) } }
}
