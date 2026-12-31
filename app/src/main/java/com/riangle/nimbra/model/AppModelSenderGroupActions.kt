package com.riangle.nimbra.model

import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadAction
import com.riangle.nimbra.core.ThreadRow
import kotlinx.coroutines.flow.update

// What a group's menu does: the actions of a selection, on the conversations known when one
// is chosen. (iOS: AppModel+SenderGroupActions.swift.)

fun AppModel.askGroup(kind: GroupAsk.Kind, ref: SenderGroupRef, threads: List<ThreadRow>) = _state.update { state ->
    state.copy(
        groupAsk = GroupAsk(
            kind = kind,
            ref = ref,
            ids = threads.keys(ref.key),
            starred = threads.count { it.starred },
            more = state.hasOlderMail(ref),
        ),
    )
}

fun AppModel.dismissGroupAsk() = _state.update { it.copy(groupAsk = null) }

fun AppModel.dismissGroupNeedsAccess() = _state.update { it.copy(groupNeedsAccess = null) }

/** Where to move the group's conversations known now: the sheet asks. */
fun AppModel.moveGroup(ref: SenderGroupRef, threads: List<ThreadRow>) = _state.update {
    it.copy(groupMove = GroupMove(ref, LabelRequest(threads.keys(ref.key), LabelRequest.Mode.Move)))
}

fun AppModel.dismissGroupMove() = _state.update { it.copy(groupMove = null) }

/** The conversations of a list, each with its account. */
fun List<ThreadRow>.keys(key: ListingKey): List<ThreadKey> = map { ThreadKey(it.accountId ?: key.accountId, it.id) }

/** Those of [ids] the group's list still has. */
private fun AppState.stillIn(ref: SenderGroupRef, ids: List<ThreadKey>): List<ThreadKey> {
    val listed = listings[ref.key]?.threads.orEmpty().keys(ref.key).toMutableSet()
    for ((other, search) in groupSearches) if (other.key == ref.key) listed += search.found.keys(ref.key)
    return ids.filter { it in listed }
}

/**
 * Does what was asked about. Delete forever may need Google's full access first:
 * `groupNeedsAccess` then asks, and runs it again.
 */
suspend fun AppModel.confirmGroup(ask: GroupAsk) {
    dismissGroupAsk()
    val ids = _state.value.stillIn(ask.ref, ask.ids)
    if (ids.isEmpty()) return
    when (ask.kind) {
        GroupAsk.Kind.Done -> runBulk(BulkAction.Apply(ThreadAction.DONE), ids)
        GroupAsk.Kind.Trash -> runBulk(BulkAction.Apply(ThreadAction.TRASH), ids)
        GroupAsk.Kind.DeleteForever -> {
            val generation = spaceGeneration
            if (deleteForever(ids) == DeleteOutcome.NeedsFullAccess) askForAccess(ask, generation)
        }
    }
}

/** Asks for full access, unless another Space, or other accounts in it, are shown than at [generation]. */
private fun AppModel.askForAccess(ask: GroupAsk, generation: Int) {
    if (generation == spaceGeneration) _state.update { it.copy(groupNeedsAccess = ask) }
}

/** Labels and folders are an account's own, and Trash and Spam are left by other ways. */
fun canMoveGroup(ref: SenderGroupRef, threads: List<ThreadRow>): Boolean {
    val mailbox = ref.key.mailbox
    return mailbox != Mailbox.Trash && mailbox != Mailbox.Spam && threads.keys(ref.key).map { it.accountId }.toSet().size == 1
}

/**
 * Signs in again for the full access deleting for good needs, with the Gmail account of what
 * is still to delete (another kind of account needs none), then deletes.
 */
fun AppModel.allowGroupDelete(ask: GroupAsk) {
    dismissGroupNeedsAccess()
    val state = _state.value
    // The account asked is the first one's: a Gmail account's goes first.
    val ids = state.stillIn(ask.ref, ask.ids).sortedBy { state.account(it.accountId)?.kind != AccountKind.GMAIL }
    val generation = spaceGeneration
    groupSigningIn = ask.ref
    grantFullAccessThenDelete(ids) { askForAccess(ask, generation) }?.invokeOnCompletion { groupSigningIn = null }
}

/** Only the unread ones, so that Undo leaves the read ones read. */
suspend fun AppModel.markGroupRead(ref: SenderGroupRef, threads: List<ThreadRow>) {
    runBulk(BulkAction.Apply(ThreadAction.MARK_READ), threads.filter { it.unread }.keys(ref.key))
}
