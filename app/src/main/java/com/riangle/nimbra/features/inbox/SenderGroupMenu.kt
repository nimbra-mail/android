package com.riangle.nimbra.features.inbox

import com.riangle.nimbra.model.isOwnAddress
import com.riangle.nimbra.model.starredSendersOn
import com.riangle.nimbra.model.isStarredSender
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.RelatedMail
import com.riangle.nimbra.engine.EngineFunctions
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.features.mailboxes.RowMenuItem
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.GroupAsk
import com.riangle.nimbra.model.SenderGroupRef
import com.riangle.nimbra.model.actsAs
import com.riangle.nimbra.model.canMoveGroup
import com.riangle.nimbra.model.isInboxLike

/** A group row's menu: the list's row menu, for all the conversations it holds. */
internal fun groupMenuItems(
    state: AppState,
    ref: SenderGroupRef,
    threads: List<ThreadRow>,
    markRead: () -> Unit,
    move: () -> Unit,
    ask: (GroupAsk.Kind) -> Unit,
    toggleStarSender: (ThreadKey) -> Unit = {},
    functions: EngineFunctions = EngineFunctions.Live,
): List<RowMenuItem> = buildList {
    val mailbox = state.actsAs(ref.key)
    if (threads.any { it.unread }) add(RowMenuItem(R.string.mark_as_read, 0, run = markRead))
    val newest = threads.firstOrNull()
    if (newest != null && state.starredSendersOn && mailbox != Mailbox.Drafts && functions.isEmailAddress(ref.sender) && !state.isOwnAddress(ref.sender)) {
        val text = if (state.isStarredSender(ref.sender)) R.string.stop_starring_address else R.string.star_address
        add(RowMenuItem(text, 0, arg = RelatedMail.shown(ref.sender)) {
            toggleStarSender(ThreadKey(newest.accountId ?: ref.key.accountId, newest.id))
        })
    }
    if (canMoveGroup(ref, threads)) add(RowMenuItem(R.string.row_move_to, 0, run = move))
    if (mailbox.isInboxLike) add(RowMenuItem(R.string.row_mark_done, 0) { ask(GroupAsk.Kind.Done) })
    if (ref.key.mailbox == Mailbox.Trash) {
        add(RowMenuItem(R.string.delete_forever, 1, destructive = true) { ask(GroupAsk.Kind.DeleteForever) })
    } else {
        add(RowMenuItem(R.string.move_to_trash, 1, destructive = true) { ask(GroupAsk.Kind.Trash) })
    }
}
