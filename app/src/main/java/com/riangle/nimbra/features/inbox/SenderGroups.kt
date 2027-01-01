package com.riangle.nimbra.features.inbox

import com.riangle.nimbra.model.functions
import com.riangle.nimbra.model.toggleStarSenderOf
import androidx.compose.runtime.Composable
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.features.labels.LabelsSheet
import com.riangle.nimbra.features.thread.FullAccessDialog
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.ListEntry
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.SenderGroupRef
import com.riangle.nimbra.model.allowGroupDelete
import com.riangle.nimbra.model.askGroup
import com.riangle.nimbra.model.confirmGroup
import com.riangle.nimbra.model.dismissGroupAsk
import com.riangle.nimbra.model.dismissGroupMove
import com.riangle.nimbra.model.dismissGroupNeedsAccess
import com.riangle.nimbra.model.isSelecting
import com.riangle.nimbra.model.markGroupRead
import com.riangle.nimbra.model.moveGroup
import com.riangle.nimbra.model.openSenderGroup
import kotlinx.coroutines.launch

// Group mail by sender: a group's row in a list, with its menu and what that asks, and the
// open group's screen, which takes the list's place. (iOS: SenderGroupRow, SenderGroupLink,
// SenderGroupMenu, SenderGroupAlerts and SenderGroupView.)

/**
 * The group rows of the list [key], by the conversation each stands at, for `threadSections`;
 * with what their menus ask. A group neither swipes nor, while selecting, does anything.
 */
@Composable
fun senderGroupRows(
    state: AppState,
    key: ListingKey,
    entries: List<ListEntry>,
    swipes: ThreadSwipes?,
): (ThreadRow) -> (@Composable () -> Unit)? {
    val model = swipes?.model
    if (model != null) {
        // In the model's own scope: leaving the list must not stop it half way.
        state.groupAsk?.takeIf { it.ref.key == key }?.let { ask ->
            GroupAskDialog(ask, confirm = { model.work.launch { model.confirmGroup(ask) } }, dismiss = model::dismissGroupAsk)
        }
        state.groupNeedsAccess?.takeIf { it.ref.key == key }?.let { ask ->
            FullAccessDialog(grant = { model.allowGroupDelete(ask) }, dismiss = model::dismissGroupNeedsAccess)
        }
        state.groupMove?.takeIf { it.ref.key == key }?.let { move ->
            LabelsSheet(model = model, state = state, request = move.request, onDismiss = model::dismissGroupMove)
        }
    }
    val groups = entries.filterIsInstance<ListEntry.Group>().associateBy { it.thread.accountId to it.thread.id }
    val selecting = state.isSelecting(key)
    return rows@{ row ->
        val group = groups[row.accountId to row.id] ?: return@rows null
        if (model == null) return@rows null
        @Composable {
            val ref = SenderGroupRef(key, group.sender)
            SenderGroupRow(
                state = state,
                ref = ref,
                threads = group.threads,
                onClick = if (selecting) null else ({ model.openSenderGroup(ref) }),
                items = if (selecting) emptyList() else groupMenuItems(
                    state,
                    ref,
                    group.threads,
                    markRead = { model.work.launch { model.markGroupRead(ref, group.threads) } },
                    move = { model.moveGroup(ref, group.threads) },
                    ask = { kind -> model.askGroup(kind, ref, group.threads) },
                    toggleStarSender = { key -> model.toggleStarSenderOf(key, ref.sender) },
                    functions = model.functions,
                ),
            )
        }
    }
}
