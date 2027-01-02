package com.riangle.nimbra.features.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.features.thread.kind
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.FoundFile
import com.riangle.nimbra.model.firstName
import com.riangle.nimbra.model.isOwnAddress

/** What a file in Search does: a tap opens it, its menu offers its mail. [opening]: the one being downloaded. */
internal class FileActions(val opening: String?, val open: (FoundFile) -> Unit, val showMail: (FoundFile) -> Unit)

/**
 * A file as Search shows it (iOS: SearchFileCard): a page (or a picture) with its kind on it,
 * its name and who it is from. The page is drawn, not the file's own: nothing is downloaded to
 * show it.
 */
@Composable
internal fun SearchFileCard(state: AppState, file: FoundFile, files: FileActions, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    val sender = if (state.isOwnAddress(file.from.address)) stringResource(R.string.sender_me) else file.from.firstName
    FileButton(file, files, "${file.attachment.name}, $sender", modifier.clip(RoundedCornerShape(12.dp))) { more ->
        Column(Modifier.fillMaxWidth()) {
            Page(file, isOpening = files.opening == file.id)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(top = 6.dp, bottom = 4.dp)) {
                    Text(file.title, style = NimbraTextStyle.Footnote.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(sender, style = NimbraTextStyle.Caption.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                more()
            }
        }
    }
}

/** A file that matches what is typed: its glyph and its name, in one line. */
@Composable
internal fun SearchFilePill(file: FoundFile, files: FileActions) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(14.dp)
    FileButton(file, files, file.attachment.name, Modifier.clip(shape).border(1.dp, colors.borderSubtle, shape)) { more ->
        Row(
            Modifier.heightIn(min = 48.dp).padding(start = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (files.opening == file.id) {
                CircularProgressIndicator(Modifier.size(18.dp), color = colors.textTertiary, strokeWidth = 2.dp)
            } else {
                Icon(if (file.isImage) NimbraIcon.Image else NimbraIcon.File, size = 18.dp, tint = if (file.isImage) colors.accentSky else colors.accentRose)
            }
            Text(
                file.attachment.name,
                style = NimbraTextStyle.SubheadMedium.style,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
                modifier = Modifier.widthIn(max = 200.dp),
            )
            more()
        }
    }
}

/** A tap opens the file; holding it, or its "more" button, offers its mail too. */
@Composable
private fun FileButton(file: FoundFile, files: FileActions, name: String, modifier: Modifier, content: @Composable (more: @Composable () -> Unit) -> Unit) {
    val colors = NimbraTheme.colors
    var isOpen by remember { mutableStateOf(false) }
    val opens = stringResource(R.string.opens_the_file)
    val showsMail = stringResource(R.string.search_show_email)
    Box(
        modifier
            .combinedClickable(onLongClick = { isOpen = true }) { files.open(file) }
            // One element for TalkBack, which has the menu's choice as an action.
            .clearAndSetSemantics {
                contentDescription = name
                role = Role.Button
                onClick(label = opens) { files.open(file); true }
                customActions = listOf(CustomAccessibilityAction(showsMail) { files.showMail(file); true })
            },
    ) {
        content {
            Box {
                Box(
                    Modifier.width(36.dp).height(48.dp).clip(CircleShape).clickable { isOpen = true },
                    contentAlignment = Alignment.Center,
                ) { Icon(NimbraIcon.More, size = 18.dp, tint = colors.textTertiary) }
                DropdownMenu(isOpen, onDismissRequest = { isOpen = false }, containerColor = colors.surfaceRaised) {
                    MenuItem(stringResource(R.string.open_file), NimbraIcon.Eye) { isOpen = false; files.open(file) }
                    MenuItem(showsMail, NimbraIcon.Mail) { isOpen = false; files.showMail(file) }
                }
            }
        }
    }
}

@Composable
private fun MenuItem(title: String, icon: NimbraIcon, onClick: () -> Unit) = DropdownMenuItem(
    text = { Text(title, style = NimbraTextStyle.Body.style, color = NimbraTheme.colors.textPrimary) },
    trailingIcon = { Icon(icon, size = 20.dp, tint = NimbraTheme.colors.textPrimary) },
    onClick = onClick,
)

@Composable
private fun Page(file: FoundFile, isOpening: Boolean) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(104.dp)
            .clip(shape)
            .background(if (file.isImage) colors.accentSky.copy(alpha = 0.18f) else colors.surfaceHover)
            .border(1.dp, colors.borderSubtle, shape),
    ) {
        if (file.isImage) {
            Icon(NimbraIcon.Image, Modifier.align(Alignment.TopCenter).padding(top = 27.dp), size = 26.dp, tint = colors.accentSky)
        } else {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0.55f, 1f, 1f, 0.8f).forEachIndexed { index, part ->
                    Box(Modifier.fillMaxWidth(part).height(4.dp).background(colors.textTertiary.copy(alpha = if (index == 0) 0.55f else 0.25f), CircleShape))
                }
            }
        }
        Text(
            file.attachment.kind.take(5),
            style = NimbraTextStyle.Caption.style.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onAccent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
                .background(if (file.isImage) colors.accentSky else colors.accentRose, RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 1.dp),
        )
        if (isOpening) {
            Box(Modifier.fillMaxSize().background(colors.bgList.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(22.dp), color = colors.textTertiary, strokeWidth = 2.dp)
            }
        }
    }
}
