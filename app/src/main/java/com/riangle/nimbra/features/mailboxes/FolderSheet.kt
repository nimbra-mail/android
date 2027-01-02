package com.riangle.nimbra.features.mailboxes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SheetTitle
import com.riangle.nimbra.model.LabelEdit
import com.riangle.nimbra.features.labels.rememberLabelFolds
import com.riangle.nimbra.features.spaces.shownAccountName
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.BarFolder
import com.riangle.nimbra.model.ListChoice
import com.riangle.nimbra.model.barFolders
import com.riangle.nimbra.model.barLabelsAccount
import com.riangle.nimbra.model.labels
import com.riangle.nimbra.model.sharedFolder
import com.riangle.nimbra.model.shownSpace
import kotlinx.coroutines.launch

/**
 * Where the bar's folder button goes: the inbox first, the other mailboxes with Scheduled and
 * the templates, then the labels of the account shown, each opened at a tap. With every account
 * shown, theirs together and no labels, as a label is one account's. Half the screen at first
 * when there is more, the rest a pull away. [current] is marked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderSheet(
    state: AppState,
    current: ListChoice,
    /** The account's mailboxes and counts, or (true) every account's, brought up to date. */
    onShow: (everyAccount: Boolean) -> Unit,
    onOpen: (ListChoice) -> Unit,
    onEditLabel: (LabelEdit) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NimbraTheme.colors
    val sheet = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    val folds = rememberLabelFolds()
    val every = state.barLabelsAccount == null
    LaunchedEffect(state.accountId, every) { onShow(every) }
    val pick: (ListChoice) -> Unit = { list ->
        onOpen(list)
        scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() }
    }
    val edit: (LabelEdit) -> Unit = { edit ->
        scope.launch { sheet.hide() }.invokeOnCompletion {
            onDismiss()
            onEditLabel(edit)
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = colors.bgList,
        contentColor = colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.textFaint) },
        // The list goes under the navigation bar, its end above it.
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal) },
    ) {
        val name = shownAccountName(state)
        SheetTitle(state.shownSpace?.name ?: name.ifEmpty { stringResource(R.string.mailboxes) }, subtitle = name.takeIf { state.shownSpace != null && it.isNotEmpty() })
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottom + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "mailboxes") {
                val folders = remember(state) { listOf(BarFolder(ListChoice.Inbox, state.unreadCount(null))) + state.barFolders }
                GroupCard {
                    folders.forEachIndexed { index, folder ->
                        MailboxRow(
                            icon = folderIcon(folder.list),
                            title = folderName(state, folder.list),
                            onClick = { pick(folder.list) },
                            count = folder.count,
                            divider = index > 0,
                            isSelected = folder.list == current,
                        )
                    }
                }
            }
            state.barLabelsAccount?.let { account ->
                item(key = "labels-${account.id}") {
                    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LabelSections(state, account, (current as? ListChoice.Listing)?.key, open = { pick(ListChoice.Listing(it)) }, folds, edit)
                    }
                }
            }
        }
    }
}

/** A folder's name: the mailbox's, a label's own part of it, Scheduled or Templates. */
@Composable
fun folderName(state: AppState, list: ListChoice): String = when (list) {
    ListChoice.Inbox, is ListChoice.Gatekeeper -> stringResource(R.string.inbox)
    is ListChoice.Scheduled -> stringResource(R.string.mailbox_scheduled)
    ListChoice.Templates -> stringResource(R.string.template_title)
    is ListChoice.Listing -> {
        val label = (list.key.mailbox as? Mailbox.Label)?.let { box -> state.labels(list.key.accountId).firstOrNull { it.id == box.id }?.name?.substringAfterLast('/') }
        list.key.mailbox.title(label ?: state.sharedFolder(list.key.accountId, list.key.mailbox)?.label?.name)
    }
}

fun folderIcon(list: ListChoice): NimbraIcon = when (list) {
    ListChoice.Inbox, is ListChoice.Gatekeeper -> NimbraIcon.Inbox
    is ListChoice.Scheduled -> NimbraIcon.ClockArrowUp
    ListChoice.Templates -> NimbraIcon.FileText
    is ListChoice.Listing -> list.key.mailbox.icon
}
