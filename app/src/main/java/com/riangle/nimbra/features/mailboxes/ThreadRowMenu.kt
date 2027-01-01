package com.riangle.nimbra.features.mailboxes

import com.riangle.nimbra.engine.EngineFunctions
import com.riangle.nimbra.model.starrableSenders
import com.riangle.nimbra.model.isStarredSender
import com.riangle.nimbra.core.Person
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.LabelRequest
import com.riangle.nimbra.model.RelatedMail
import com.riangle.nimbra.model.ThreadKey
import com.riangle.nimbra.model.gmailUrl
import com.riangle.nimbra.model.hasLabels
import com.riangle.nimbra.model.isInboxLike
import com.riangle.nimbra.model.isOwnAddress
import com.riangle.nimbra.model.relatedPerson
import com.riangle.nimbra.model.restoringAction
import com.riangle.nimbra.model.sortsSender

/**
 * What a row's long-press menu does in the Inbox and a mailbox's list (iOS: ThreadRowMenu),
 * the list's own: Delete forever asks first, Label… and Move to… open the Labels sheet, Find
 * related opens Search.
 */
class ThreadRowActions(
    val markRead: (ThreadKey) -> Unit,
    val markUnread: (ThreadKey) -> Unit,
    val toggleStar: (ThreadKey) -> Unit,
    /** Star sender, or stop: with the conversation it was chosen on. */
    val toggleStarSender: (ThreadKey, Person) -> Unit = { _, _ -> },
    /** The engine's checks: which senders can be starred. */
    val functions: EngineFunctions = EngineFunctions.Live,
    val markDone: (ThreadKey) -> Unit,
    val moveToInbox: (ThreadKey) -> Unit,
    val label: (LabelRequest) -> Unit,
    val trash: (ThreadKey) -> Unit,
    val deleteForever: (ThreadKey) -> Unit,
    val reportSpam: (ThreadKey) -> Unit,
    /** Find related: [RelatedMail] of the thread, about the person given. */
    val findRelated: (RelatedMail, ThreadKey, String?) -> Unit,
    /** Copy Nimbra link: to the thread's latest message. */
    val copyLink: (ThreadKey) -> Unit,
    /** Always show in…: the category the sender's mail goes to. */
    val sortSender: (ThreadKey) -> Unit,
    val openInGmail: (String) -> Unit,
)

/**
 * One choice of a row's menu: its words (with [arg] in them, when they take one), whether it
 * is destructive, and the group it is in (a line between groups).
 */
data class RowMenuItem(
    @param:StringRes val text: Int,
    val group: Int,
    val destructive: Boolean = false,
    val arg: String? = null,
    /** At its end, in the menus drawn with icons (Scheduled's). */
    val icon: NimbraIcon? = null,
    val run: () -> Unit,
) {
    /** Its words, as the menu and TalkBack say them. */
    @Composable
    fun words(): String = if (arg == null) stringResource(text) else stringResource(text, arg)
}

/**
 * A row's menu in [mailbox], as the Mac's row actions (desktop's `menus.rs`): Mark as read or
 * unread, Star or Remove star, Mark done (an inbox) or Move to inbox (Done, Spam, Trash),
 * Label… (accounts with labels), Move to… and Always show in… (where Nimbra sorts the inbox); then Move to trash (Delete forever in Trash) and
 * Report spam (not in Spam or Trash); then Find related (mail from the other person, all mail
 * with them, mail with the subject: each one the thread has what it needs for); then Copy
 * Nimbra link, and Open in Gmail for a Gmail account's thread. Where the list can select, Select comes first, picking
 * the row ([select]).
 */
fun rowMenuItems(
    state: AppState,
    row: ThreadRow,
    key: ThreadKey,
    mailbox: Mailbox,
    actions: ThreadRowActions,
    select: (() -> Unit)? = null,
): List<RowMenuItem> = buildList {
    if (select != null) add(RowMenuItem(R.string.select, -1, run = select))
    if (row.unread) {
        add(RowMenuItem(R.string.mark_as_read, 0) { actions.markRead(key) })
    } else {
        add(RowMenuItem(R.string.mark_as_unread, 0) { actions.markUnread(key) })
    }
    add(RowMenuItem(if (row.starred) R.string.remove_star else R.string.star, 0) { actions.toggleStar(key) })
    if (mailbox != Mailbox.Drafts) {
        // Named by address: a sender is starred by it, and a conversation may have several.
        for (person in state.starrableSenders(key, actions.functions, row)) {
            val text = if (state.isStarredSender(person.address)) R.string.stop_starring_address else R.string.star_address
            add(RowMenuItem(text, 0, arg = RelatedMail.shown(person.address)) { actions.toggleStarSender(key, person) })
        }
    }
    if (mailbox.isInboxLike) {
        add(RowMenuItem(R.string.row_mark_done, 0) { actions.markDone(key) })
    } else if (mailbox.restoringAction != null) {
        add(RowMenuItem(R.string.row_move_to_inbox, 0) { actions.moveToInbox(key) })
    }
    // Where a label is a folder (IMAP, Microsoft), labelling moves the thread: Move to does it.
    if (state.account(key.accountId)?.kind?.hasLabels != false) {
        add(RowMenuItem(R.string.row_label, 0) { actions.label(LabelRequest(key, LabelRequest.Mode.Label)) })
    }
    add(RowMenuItem(R.string.row_move_to, 0) { actions.label(LabelRequest(key, LabelRequest.Mode.Move)) })
    if (state.sortsSender(key)) add(RowMenuItem(R.string.always_show_in, 0) { actions.sortSender(key) })
    if (mailbox == Mailbox.Trash) {
        add(RowMenuItem(R.string.delete_forever, 1, destructive = true) { actions.deleteForever(key) })
    } else {
        add(RowMenuItem(R.string.move_to_trash, 1, destructive = true) { actions.trash(key) })
    }
    if (mailbox != Mailbox.Spam && mailbox != Mailbox.Trash) {
        add(RowMenuItem(R.string.report_spam, 1, destructive = true) { actions.reportSpam(key) })
    }
    val person = state.relatedPerson(key) ?: RelatedMail.person(row.senderAddress, emptyList(), state::isOwnAddress)
    for (related in RelatedMail.entries) {
        if (related.query(person, row.subject) == null) continue
        val shown = person?.takeIf { related != RelatedMail.Subject }?.let(RelatedMail::shown)
        add(RowMenuItem(related.title, 2, arg = shown) { actions.findRelated(related, key, person) })
    }
    add(RowMenuItem(R.string.copy_nimbra_link, 3) { actions.copyLink(key) })
    state.gmailUrl(key)?.let { url -> add(RowMenuItem(R.string.open_in_gmail, 3) { actions.openInGmail(url) }) }
}

/** A Find related item's words: the person's address goes in the first two ([RowMenuItem.arg]). */
val RelatedMail.title: Int
    @StringRes get() = when (this) {
        RelatedMail.From -> R.string.related_mail_from
        RelatedMail.With -> R.string.related_all_mail_with
        RelatedMail.Subject -> R.string.related_subject
    }

/** The kit's glyphs the Mac gives them. */
val RelatedMail.icon: NimbraIcon
    get() = when (this) {
        RelatedMail.From -> NimbraIcon.Search
        RelatedMail.With -> NimbraIcon.Users
        RelatedMail.Subject -> NimbraIcon.File
    }

/** A row's menu, opened by a long press: Android's own, a line between its groups. */
@Composable
fun ThreadRowMenu(expanded: Boolean, onDismiss: () -> Unit, items: List<RowMenuItem>) {
    val colors = NimbraTheme.colors
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, containerColor = colors.surfaceRaised) {
        items.forEachIndexed { index, item ->
            if (index > 0 && items[index - 1].group != item.group) HorizontalDivider(color = colors.borderSubtle)
            DropdownMenuItem(
                text = {
                    // Room above and below when it takes two lines (an address, or a language that says it at length).
                    Text(
                        item.words(),
                        style = NimbraTextStyle.Body.style,
                        color = if (item.destructive) colors.accentRose else colors.textPrimary,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                },
                trailingIcon = item.icon?.let { icon -> { Icon(icon, size = 20.dp, tint = colors.textPrimary) } },
                onClick = {
                    onDismiss()
                    item.run()
                },
            )
        }
    }
}

/**
 * Opens [url] (a thread in Gmail, `AppState.gmailUrl`, which only makes plain links) in the
 * browser. Nothing happens on a phone with none.
 */
fun openInBrowser(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
    try {
        context.startActivity(intent)
    } catch (none: ActivityNotFoundException) {
        // No browser on this phone: nothing to open it in.
    }
}
