package com.riangle.nimbra.features.scheduled

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.LoadingRows
import com.riangle.nimbra.design.LocalAccountStripes
import com.riangle.nimbra.features.inbox.LocalListInset
import com.riangle.nimbra.design.NavTitle
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PullToCheckBox
import com.riangle.nimbra.design.ThreadRowView
import com.riangle.nimbra.features.compose.SendLaterSheet
import com.riangle.nimbra.features.inbox.ChromeRow
import com.riangle.nimbra.features.inbox.OwnerTitle
import com.riangle.nimbra.features.inbox.SectionHeaderRow
import com.riangle.nimbra.features.inbox.rowActions
import com.riangle.nimbra.features.inbox.text
import com.riangle.nimbra.features.mailboxes.EmptyMailboxView
import com.riangle.nimbra.features.mailboxes.RowMenuItem
import com.riangle.nimbra.features.mailboxes.ThreadRowMenu
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.MailDate
import com.riangle.nimbra.model.ScheduledDraft
import com.riangle.nimbra.model.ScheduledItem
import com.riangle.nimbra.model.ThreadGroup
import com.riangle.nimbra.model.cancelScheduled
import com.riangle.nimbra.model.changeScheduled
import com.riangle.nimbra.model.functions
import com.riangle.nimbra.model.key
import com.riangle.nimbra.model.openScheduledDraft
import com.riangle.nimbra.model.readScheduled
import com.riangle.nimbra.model.scheduled
import com.riangle.nimbra.model.sendLaterTimes
import com.riangle.nimbra.model.sendScheduledNow
import com.riangle.nimbra.model.showScheduled
import kotlinx.coroutines.launch

/**
 * Scheduled: what waits for its time in an account, or in every one of the Space ([accountId]
 * null), soonest first under the day it goes. A tap opens the message in Compose; held, a row
 * has Send now, Change time and Cancel schedule, which TalkBack has too. No swipes, as on the
 * Mac. In a column beside the thread (tablet), [bar] takes the top bar's place.
 */
@Composable
fun ScheduledScreen(
    model: AppModel,
    state: AppState,
    accountId: String?,
    bottomInset: Dp,
    onSearch: (() -> Unit)?,
    onBack: () -> Unit,
    /** The phone's start of the top bar, whose bar names the folder: the title says whose mail it is. */
    phoneLeading: (@Composable () -> Unit)? = null,
    bar: (@Composable () -> Unit)? = null,
) {
    val items = state.scheduled(accountId)
    var isListed by remember(accountId) { mutableStateOf(false) }
    var changing by remember { mutableStateOf<ScheduledItem?>(null) }
    LaunchedEffect(accountId) {
        model.showScheduled(accountId)
        isListed = true
    }
    // Who each is to and how it starts, for the rows that have nothing of it yet.
    val unread = items.map { it.key }.filter { it !in state.scheduledDrafts }
    LaunchedEffect(unread) { if (unread.isNotEmpty()) model.work.launch { model.readScheduled(accountId) } }

    Column(Modifier.fillMaxSize().background(NimbraTheme.colors.bgList).statusBarsPadding()) {
        if (bar != null) {
            bar()
        } else {
            ChromeRow(
                modifier = Modifier.padding(top = 6.dp),
                leading = { phoneLeading?.invoke() ?: GlassIconButton(NimbraIcon.Back, stringResource(R.string.back), onBack) },
                title = { if (phoneLeading != null) OwnerTitle(state) else NavTitle(stringResource(R.string.mailbox_scheduled)) },
                trailing = { if (onSearch != null) GlassIconButton(NimbraIcon.Search, stringResource(R.string.search), onSearch) },
            )
        }
        PullToCheckBox(
            onCheck = {
                model.showScheduled(accountId)
                model.readScheduled(accountId)
                null
            },
            modifier = Modifier.weight(1f),
        ) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = bottomInset)) {
                if (items.isEmpty()) {
                    if (isListed) {
                        item(key = "empty") {
                            EmptyMailboxView(stringResource(R.string.mailbox_scheduled), R.string.empty_scheduled, Modifier.padding(top = 200.dp))
                        }
                    } else {
                        item(key = "loading") { LoadingRows(stringResource(R.string.loading_mail)) }
                    }
                }
                val byId = items.associateBy { it.key.accountId to it.key.draftId }
                val rows = items.map { it.row(state.scheduledDrafts[it.key]) }
                for (group in ThreadGroup.group(rows, ThreadGroup.Kind.Upcoming)) {
                    item(key = "header-${group.title}", contentType = "header") { SectionHeaderRow(group.title.text()) }
                    items(group.threads, key = { "${it.accountId}/${it.id}" }, contentType = { "row" }) { row ->
                        val item = byId.getValue(row.accountId.orEmpty() to row.id)
                        Box(Modifier.animateItem()) {
                            ScheduledRow(
                                row = row,
                                draft = state.scheduledDrafts[item.key],
                                isSending = item.key in state.sendingScheduled,
                                stripe = if (accountId == null) LocalAccountStripes.current[item.accountId] else null,
                                onOpen = { model.openScheduledDraft(item.accountId, item.send.draftId) },
                                menu = listOf(
                                    RowMenuItem(R.string.send_now, 0, icon = NimbraIcon.Send) {
                                        model.work.launch { model.sendScheduledNow(item.send, item.accountId) }
                                    },
                                    RowMenuItem(R.string.change_time, 1, icon = NimbraIcon.Clock) { changing = item },
                                    RowMenuItem(R.string.cancel_schedule, 2, icon = NimbraIcon.X) {
                                        model.work.launch { model.cancelScheduled(item.send, item.accountId) }
                                    },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
    changing?.let { item ->
        SendLaterSheet(
            subject = subject(item, state.scheduledDrafts[item.key]),
            functions = model.functions,
            times = remember(item) { model.sendLaterTimes },
            onDismiss = { changing = null },
            title = R.string.change_time,
        ) { at -> model.work.launch { model.changeScheduled(item.send, item.accountId, at) } }
    }
}

@Composable
private fun ScheduledRow(
    row: ThreadRow,
    draft: ScheduledDraft?,
    isSending: Boolean,
    stripe: Color?,
    onOpen: () -> Unit,
    menu: List<RowMenuItem>,
) {
    var isOpen by remember { mutableStateOf(false) }
    ThreadRowView(
        row = row,
        onClick = onOpen,
        time = if (isSending) stringResource(R.string.sending) else MailDate.wake(row.timestampMs),
        inset = LocalListInset.current,
        ownCopies = true,
        onLongClick = { isOpen = true },
        actions = rowActions(menu, emptyList()),
        stripe = stripe,
        title = when {
            draft == null -> stringResource(R.string.scheduled_to_unknown)
            draft.people.isEmpty() -> stringResource(R.string.scheduled_to_nobody)
            else -> stringResource(R.string.scheduled_to, draft.people.joinToString(", ") { it.name.ifBlank { it.address } })
        },
    )
    ThreadRowMenu(isOpen, { isOpen = false }, menu)
}

/** The draft's own subject, else the one it was scheduled with. */
private fun subject(item: ScheduledItem, draft: ScheduledDraft?): String = draft?.subject?.ifBlank { null } ?: item.send.subject

/** The message as a list's row: its first recipient's face, when it goes, and what its draft says. */
private fun ScheduledItem.row(draft: ScheduledDraft?): ThreadRow {
    val first = draft?.people?.firstOrNull()
    return ThreadRow(
        id = send.draftId, accountId = accountId, sender = first?.name.orEmpty(), senderAddress = first?.address,
        subject = subject(this, draft), snippet = draft?.snippet.orEmpty(), timestampMs = send.atMs, messageCount = 1u,
        unread = false, starred = false, labels = emptyList(), participants = "", loaded = true, brandDomain = null,
        authenticity = Authenticity.UNKNOWN, hasAttachments = false, recipients = listOfNotNull(first),
    )
}
