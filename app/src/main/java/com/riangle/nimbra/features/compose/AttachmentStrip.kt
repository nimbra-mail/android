package com.riangle.nimbra.features.compose

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.AttachmentInfo
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.model.Composer

/**
 * The files going with the message (13 · Compose · Attachments): tiles in a row that scrolls,
 * and how much of the 25 MB they take. (iOS: AttachmentStrip.)
 */
@Composable
fun AttachmentStrip(composer: Composer, removeFile: (Long) -> Unit, removeKept: (AttachmentInfo) -> Unit, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    val context = LocalContext.current
    Box(modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 20.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(end = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (kept in composer.kept) {
                    AttachmentTile(kept.name, kept.mime, kept.size.toLong()) { removeKept(kept) }
                }
                for (file in composer.files) {
                    AttachmentTile(file.name, file.mime, file.bytes.size.toLong()) { removeFile(file.id) }
                }
            }
            val count = composer.kept.size + composer.files.size
            // Only how many while none has a known size (a message forwarded as an attachment
            // is measured once it is downloaded, on sending).
            val summary = if (composer.attachmentBytes > 0) {
                // The limit is 25 MiB; it is called 25 MB, as on the Mac.
                pluralStringResource(R.plurals.attachment_usage, count, count, Formatter.formatShortFileSize(context, composer.attachmentBytes))
            } else {
                pluralStringResource(R.plurals.attachment_count, count, count)
            }
            Text(summary, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
        }
        RowDivider(Modifier.align(Alignment.TopStart))
    }
}

/**
 * One file: its tile (a picture's in sky, any other in rose), name, kind and size (when known),
 * and ✕. One element for TalkBack, with Remove as its action.
 */
@Composable
private fun AttachmentTile(name: String, mime: String, size: Long, remove: () -> Unit) {
    val colors = NimbraTheme.colors
    val context = LocalContext.current
    val isImage = mime.startsWith("image/")
    val kind = name.substringAfterLast('.', "").ifEmpty { mime.substringAfterLast('/') }.uppercase()
    // "PDF · 1.2 MB"; the kind alone while the size is not known.
    val details = if (size > 0) "$kind · ${Formatter.formatShortFileSize(context, size)}" else kind
    val removeLabel = stringResource(R.string.remove_named, name)
    val removeAction = stringResource(R.string.remove)
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .clip(shape)
            .background(colors.surfaceHover, shape)
            .border(1.dp, colors.borderSubtle, shape)
            .semantics(mergeDescendants = true) {
                customActions = listOf(CustomAccessibilityAction(removeAction) { remove(); true })
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(36.dp).background(if (isImage) colors.accentSky else colors.accentRose, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (isImage) NimbraIcon.Image else NimbraIcon.File, size = 18.dp, tint = colors.onAccent)
        }
        Column(Modifier.widthIn(max = 180.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(name, style = NimbraTextStyle.SubheadMedium.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(details, style = NimbraTextStyle.Caption.style, color = colors.textTertiary)
        }
        Box(
            Modifier
                .offset(x = 7.dp)
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = remove)
                .clearAndSetSemantics { contentDescription = removeLabel },
            contentAlignment = Alignment.Center,
        ) {
            Icon(NimbraIcon.X, size = 14.dp, tint = colors.textTertiary)
        }
    }
}
