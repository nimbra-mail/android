package com.riangle.nimbra.features.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.ThreadRow
import com.riangle.nimbra.design.AccountLineAvatarDrop
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.LocalAccountMarks
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.RowAccountLine
import com.riangle.nimbra.design.RowAccountSaid
import com.riangle.nimbra.design.SenderAvatar
import com.riangle.nimbra.features.mailboxes.RowMenuItem
import com.riangle.nimbra.features.mailboxes.ThreadRowMenu
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.MailDate
import com.riangle.nimbra.model.SenderGroupRef
import com.riangle.nimbra.model.groupPerson
import com.riangle.nimbra.model.hasOlderMail

/**
 * A group's row: the Thread Row with the avatar and name of whom its conversations are with,
 * how many there are, and the subjects of the newest two. It opens the group, and does nothing
 * to the mail.
 */
@Composable
internal fun SenderGroupRow(
    state: AppState,
    ref: SenderGroupRef,
    threads: List<ThreadRow>,
    onClick: (() -> Unit)?,
    items: List<RowMenuItem>,
) {
    val colors = NimbraTheme.colors
    val newest = threads[0]
    val more = state.hasOlderMail(ref)
    val person = groupPerson(ref.sender, threads)
    val unread = threads.any { it.unread }
    val unreadText = stringResource(R.string.filter_unread)
    val opens = stringResource(R.string.group_opens_list)
    val count = "${threads.size}" + if (more) "+" else ""
    val spoken = if (more) stringResource(R.string.group_or_more, threads.size) else count
    // As a conversation's row, when all the group's mail is of one account.
    val only = threads.map { it.accountId ?: ref.key.accountId }.toSet().singleOrNull()
    val account = if (ref.key.isEveryAccount) LocalAccountMarks.current[only] else null
    val time = MailDate.short(newest.timestampMs, stringResource(R.string.yesterday))
    val drop = if (account == null) 0.dp else AccountLineAvatarDrop
    val inset = LocalListInset.current
    var menuOpen by remember { mutableStateOf(false) }
    val actions = rowActions(items, emptyList())
    Box(
        Modifier
            .fillMaxWidth()
            .background(colors.bgList)
            .padding(horizontal = inset)
            .then(
                if (onClick == null) Modifier
                else Modifier.combinedClickable(
                    onClickLabel = opens,
                    onClick = onClick,
                    onLongClick = if (items.isEmpty()) null else ({ menuOpen = true }),
                ),
            )
            .semantics(mergeDescendants = true) {
                if (unread) stateDescription = unreadText
                if (actions.isNotEmpty()) customActions = actions
            },
    ) {
        if (unread) Box(Modifier.offset(x = 7.dp, y = 29.dp + drop).size(7.dp).background(colors.accent, CircleShape))
        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val vouched = newest.senderAddress.equals(ref.sender, ignoreCase = true)
            Box(Modifier.padding(top = drop)) {
                SenderAvatar(person.name, person.address, authenticity = if (vouched) newest.authenticity else Authenticity.UNKNOWN)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (account != null) RowAccountLine(account, time)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(person.name, style = NimbraTextStyle.Sender.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Text(count, style = NimbraTextStyle.Caption.style, color = colors.textTertiary, modifier = Modifier.clearAndSetSemantics { contentDescription = spoken })
                        Icon(NimbraIcon.Next, size = 14.dp, tint = colors.textTertiary)
                    }
                    if (account == null) Text(time, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
                }
                val none = stringResource(R.string.no_subject)
                Text(newest.subject.ifEmpty { none }, style = NimbraTextStyle.SubheadMedium.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(threads[1].subject.ifEmpty { none }, style = NimbraTextStyle.Subhead.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (account != null) RowAccountSaid(account, time)
        if (items.isNotEmpty()) ThreadRowMenu(menuOpen, { menuOpen = false }, items)
    }
}
