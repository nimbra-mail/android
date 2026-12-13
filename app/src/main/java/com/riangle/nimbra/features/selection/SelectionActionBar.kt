package com.riangle.nimbra.features.selection

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.glass
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.BulkAction
import com.riangle.nimbra.model.BulkOptions
import com.riangle.nimbra.model.LabelRequest
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.bulkOptions
import com.riangle.nimbra.model.selectedThreads

/**
 * What can be done to the threads picked, in one glass capsule at the tab bar's place (the tab
 * bar slides away under it, as under a thread's action bar), as icons (iOS:
 * SelectionActionBar): Done (Move to inbox in Done, Spam and Trash), read or unread, star or
 * unstar, Move to (one account's threads), Trash (Delete forever in Trash), and More with Label,
 * Snooze and Report spam where they apply, by the same rules as one thread's ([BulkOptions]).
 * Each runs as one job on all of them; nothing picked, they wait. [isCompact]: beside a narrow
 * list (a foldable's portrait), narrower actions.
 */
@Composable
fun SelectionActionBar(state: AppState, selecting: ListSelecting, modifier: Modifier = Modifier, isCompact: Boolean = false) {
    val options = state.bulkOptions ?: return
    val picked = state.selectedThreads.map { it.first }
    val enabled = picked.isNotEmpty()
    val width = if (isCompact) CompactWidth else ActionWidth
    val label = stringResource(R.string.selection_actions)
    Row(
        modifier
            .glass(CircleShape)
            .padding(horizontal = 5.dp, vertical = 4.dp)
            .semantics {
                isTraversalGroup = true
                paneTitle = label
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.primary?.let { primary ->
            if (primary is BulkAction.Restore) {
                Action(NimbraIcon.Inbox, stringResource(R.string.row_move_to_inbox), width, enabled) { selecting.act(primary) }
            } else {
                Action(NimbraIcon.Done, stringResource(R.string.row_mark_done), width, enabled) { selecting.act(primary) }
            }
        }
        if (options.read == ThreadAction.MARK_READ) {
            Action(NimbraIcon.MailOpen, stringResource(R.string.mark_as_read), width, enabled) { selecting.act(BulkAction.Apply(ThreadAction.MARK_READ)) }
        } else {
            Action(NimbraIcon.MailDot, stringResource(R.string.mark_as_unread), width, enabled) { selecting.act(BulkAction.Apply(ThreadAction.MARK_UNREAD)) }
        }
        if (options.star == ThreadAction.STAR) {
            Action(NimbraIcon.Star, stringResource(R.string.star), width, enabled) { selecting.act(BulkAction.Apply(ThreadAction.STAR)) }
        } else {
            Action(NimbraIcon.StarMinus, stringResource(R.string.remove_star), width, enabled) { selecting.act(BulkAction.Apply(ThreadAction.UNSTAR)) }
        }
        if (options.accountId != null) {
            Action(NimbraIcon.Folder, stringResource(R.string.row_move_to), width, enabled) { selecting.label(LabelRequest(picked, LabelRequest.Mode.Move)) }
        }
        if (options.deletesForever) {
            Action(NimbraIcon.Trash, stringResource(R.string.delete_forever), width, enabled) { selecting.deleteForever(picked) }
        } else {
            Action(NimbraIcon.Trash, stringResource(R.string.move_to_trash), width, enabled) { selecting.act(BulkAction.Apply(ThreadAction.TRASH)) }
        }
        if (options.canLabel || options.canSnooze || options.canReportSpam) {
            More(options, picked, selecting, width, enabled)
        }
    }
}

/** More: Label…, Snooze… and Report spam, where they apply. */
@Composable
private fun More(options: BulkOptions, picked: List<ThreadKey>, selecting: ListSelecting, width: Dp, enabled: Boolean) {
    val colors = NimbraTheme.colors
    var open by remember { mutableStateOf(false) }
    Box {
        Action(NimbraIcon.More, stringResource(R.string.more), width, enabled) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.surfaceRaised) {
            if (options.canLabel) {
                MenuItem(stringResource(R.string.row_label)) {
                    open = false
                    selecting.label(LabelRequest(picked, LabelRequest.Mode.Label))
                }
            }
            if (options.canSnooze) {
                MenuItem(stringResource(R.string.swipe_snooze_more)) {
                    open = false
                    selecting.snooze()
                }
            }
            if (options.canReportSpam) {
                MenuItem(stringResource(R.string.report_spam), destructive = true) {
                    open = false
                    selecting.act(BulkAction.Apply(ThreadAction.SPAM))
                }
            }
        }
    }
}

@Composable
private fun MenuItem(text: String, destructive: Boolean = false, onClick: () -> Unit) {
    val colors = NimbraTheme.colors
    DropdownMenuItem(
        text = { Text(text, style = NimbraTextStyle.Body.style, color = if (destructive) colors.accentRose else colors.textPrimary) },
        onClick = onClick,
    )
}

/** An icon only, faint while nothing is picked; its name is what TalkBack says. */
@Composable
private fun Action(icon: NimbraIcon, label: String, width: Dp, enabled: Boolean, run: () -> Unit) {
    val colors = NimbraTheme.colors
    Box(
        Modifier
            .width(width)
            .height(ActionHeight)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = run)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, size = 22.dp, tint = if (enabled) colors.textPrimary else colors.textFaint)
    }
}

/** Up to six, so a little narrower than the thread's five. */
private val ActionWidth = 56.dp
private val CompactWidth = 44.dp
private val ActionHeight = 48.dp

/** The bar's height: an action and its insets. */
val SelectionActionBarHeight = ActionHeight + 8.dp
