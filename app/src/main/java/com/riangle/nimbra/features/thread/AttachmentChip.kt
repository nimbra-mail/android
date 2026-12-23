package com.riangle.nimbra.features.thread

import android.text.format.Formatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.model.CalendarInvite

/** What a file's tile says it is: its extension ("PDF"), else what its type says. */
val AttachmentInfo.kind: String
    get() {
        val ext = name.substringAfterLast('.', "").takeIf { it.isNotEmpty() && !it.contains('/') }
        return (ext ?: mime.substringAfterLast('/')).uppercase()
    }

/**
 * A file under a message: its tile, name, kind and size (iOS: AttachmentChip). Tapping it
 * downloads it into a protected file and opens it in another app; holding it offers Open and
 * Share. A calendar invitation (.ics) opens Add to Calendar instead, the calendar app's new
 * event filled from it (desktop #428), and keeps Open and Share in its menu. [downloading]
 * shows the tile's spinner while it comes.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AttachmentChip(attachment: AttachmentInfo, downloading: Boolean, open: () -> Unit, share: () -> Unit, addToCalendar: () -> Unit, isKey: Boolean = false) {
    val colors = NimbraTheme.colors
    val context = LocalContext.current
    val shape = RoundedCornerShape(14.dp)
    var menu by remember { mutableStateOf(false) }
    val isInvite = CalendarInvite.isInvite(attachment.name, attachment.mime)
    val tap = if (isInvite) addToCalendar else open
    val openWord = stringResource(if (isInvite) R.string.adds_event_to_calendar else R.string.opens_the_file)
    Box {
        Row(
            Modifier
                .clip(shape)
                .background(colors.surfaceHover, shape)
                .border(1.dp, colors.borderSubtle, shape)
                .combinedClickable(enabled = !downloading, role = Role.Button, onLongClick = { menu = true }, onClick = tap)
                .semantics(mergeDescendants = true) { onClick(label = openWord) { tap(); true } }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(36.dp).background(colors.accentRose, RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (downloading) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = colors.onAccent, strokeWidth = 2.dp)
                } else {
                    Icon(NimbraIcon.File, size = 18.dp, tint = colors.onAccent)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    attachment.name,
                    style = NimbraTextStyle.SubheadMedium.style,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                Text(
                    "${if (isKey) stringResource(R.string.openpgp_key) else attachment.kind} · ${Formatter.formatShortFileSize(context, attachment.size.toLong())}",
                    style = NimbraTextStyle.Caption.style,
                    color = colors.textTertiary,
                )
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = colors.surfaceRaised) {
            if (isInvite) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.add_to_calendar), style = NimbraTextStyle.Body.style) },
                    leadingIcon = { Icon(NimbraIcon.Calendar, size = 18.dp) },
                    onClick = {
                        menu = false
                        addToCalendar()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.open_file), style = NimbraTextStyle.Body.style) },
                leadingIcon = { Icon(NimbraIcon.Eye, size = 18.dp) },
                onClick = {
                    menu = false
                    open()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.share), style = NimbraTextStyle.Body.style) },
                leadingIcon = { Icon(NimbraIcon.Forward, size = 18.dp) },
                onClick = {
                    menu = false
                    share()
                },
            )
        }
    }
}
