package com.riangle.nimbra.features.thread

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.core.Person
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.features.mailboxes.icon
import com.riangle.nimbra.features.mailboxes.title
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.MailDate
import com.riangle.nimbra.model.RelatedMail
import com.riangle.nimbra.model.Toast
import com.riangle.nimbra.model.show

/**
 * The details card under an open message's header (03 · Thread · Details): From, To, Cc, Bcc
 * (on the account's own messages), Reply-To and the date. Each label sits in a 64 dp column
 * beside its value, and each person is a name over an address, so long addresses never run
 * into each other. Holding an address offers to copy it, and for someone else, to find their
 * mail (Find related, as on the Mac: [findRelated]). The sender's menu also has Avatar color
 * ([avatarColor]). [isOwn] says which addresses are the
 * user's. (iOS: MessageDetails.)
 */
@Composable
fun MessageDetails(
    message: MailMessage,
    isOwn: (String) -> Boolean,
    findRelated: (RelatedMail, String) -> Unit,
    avatarColor: (MailMessage) -> (() -> Unit)? = { null },
    copyLink: (MailMessage) -> (() -> Unit)? = { null },
) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.surfaceHover, shape)
            .border(1.dp, colors.borderSubtle, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Field(stringResource(R.string.detail_from)) { Someone(message.from, isOwn, findRelated, { copyLink(message) }) { avatarColor(message) } }
        if (message.to.isNotEmpty()) Field(stringResource(R.string.detail_to)) { message.to.forEach { Someone(it, isOwn, findRelated) } }
        if (message.cc.isNotEmpty()) Field(stringResource(R.string.detail_cc)) { message.cc.forEach { Someone(it, isOwn, findRelated) } }
        if (message.bcc.isNotEmpty()) Field(stringResource(R.string.detail_bcc)) { message.bcc.forEach { Someone(it, isOwn, findRelated) } }
        message.replyTo?.let { replyTo -> Field(stringResource(R.string.detail_reply_to)) { Someone(replyTo, isOwn, findRelated) } }
        Field(stringResource(R.string.detail_date)) {
            Text(MailDate.details(message.timestampMs), style = NimbraTextStyle.Subhead.style, color = colors.textPrimary)
        }
    }
}

/** A label on the first line of its value (Subhead's 20 dp), then the value. */
@Composable
private fun Field(label: String, value: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.width(64.dp).height(20.dp), contentAlignment = Alignment.CenterStart) {
            Text(label, style = NimbraTextStyle.Footnote.style, color = NimbraTheme.colors.textTertiary, maxLines = 1)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) { value() }
    }
}

/**
 * A name over its address, or the address alone in the name's place; "(you)" after the
 * account's own. Held: Copy address, and for someone else Mail from and All mail with them.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Someone(
    person: Person,
    isOwn: (String) -> Boolean,
    findRelated: (RelatedMail, String) -> Unit,
    copyLink: () -> (() -> Unit)? = { null },
    avatarColor: () -> (() -> Unit)? = { null },
) {
    val colors = NimbraTheme.colors
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val named = person.name.isNotEmpty() && person.name != person.address
    Box {
        Column(
            Modifier
                .combinedClickable(onLongClick = { menu = true }, onClick = {})
                .semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (named) person.name else person.address,
                    style = NimbraTextStyle.SubheadMedium.style,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isOwn(person.address)) {
                    Text(stringResource(R.string.detail_you), style = NimbraTextStyle.Subhead.style, color = colors.textTertiary)
                }
            }
            if (named) Text(person.address, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.copy_address), style = NimbraTextStyle.Body.style) },
                leadingIcon = { Icon(NimbraIcon.Copy, size = 18.dp) },
                onClick = {
                    menu = false
                    copy(context, person.address)
                },
            )
            // The sender's: the link to this message.
            copyLink()?.let { copyIt ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.copy_nimbra_link), style = NimbraTextStyle.Body.style) },
                    leadingIcon = { Icon(NimbraIcon.Link, size = 18.dp) },
                    onClick = {
                        menu = false
                        copyIt()
                    },
                )
            }
            // The sender's: the colour behind their initials, while no picture shows for them.
            avatarColor()?.let { pick ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.avatar_color), style = NimbraTextStyle.Body.style) },
                    leadingIcon = { Icon(NimbraIcon.Palette, size = 18.dp) },
                    onClick = {
                        menu = false
                        pick()
                    },
                )
            }
            val related = listOf(RelatedMail.From, RelatedMail.With).filter { it.query(person.address, "") != null }
            if (!isOwn(person.address) && related.isNotEmpty()) {
                HorizontalDivider(color = colors.borderSubtle)
                for (item in related) {
                    DropdownMenuItem(
                        text = { Text(stringResource(item.title, RelatedMail.shown(person.address)), style = NimbraTextStyle.Body.style, modifier = Modifier.padding(vertical = 8.dp)) },
                        leadingIcon = { Icon(item.icon, size = 18.dp) },
                        onClick = {
                            menu = false
                            findRelated(item, person.address)
                        },
                    )
                }
            }
        }
    }
}

/** Copies a link to an email and says so; Android says it itself from 13 on. */
fun copyLink(context: Context, model: AppModel, link: String) {
    copy(context, link)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) model.show(Toast(Toast.What.LinkCopied))
}

/** Puts plain text on the clipboard. */
internal fun copy(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(null, text))
}
