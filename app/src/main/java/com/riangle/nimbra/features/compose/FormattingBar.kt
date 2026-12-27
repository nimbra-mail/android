package com.riangle.nimbra.features.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.glass

/**
 * Attach, Templates, the text styles, Link and Send later, in a glass capsule over the keyboard. A style
 * that is on at the caret takes the accent on the selected fill. (iOS: FormattingBar.)
 */
@Composable
fun FormattingBar(
    editor: ComposeEditorModel,
    hasAttachments: Boolean,
    isSchedulingLater: Boolean,
    showsTemplates: Boolean,
    attachPhotos: () -> Unit,
    attachFiles: () -> Unit,
    templates: () -> Unit,
    link: () -> Unit,
    sendLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var attaching by remember { mutableStateOf(false) }
    Row(
        modifier.padding(bottom = 8.dp).glass(CircleShape).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        // Each its width, or an equal share of a window too narrow for them all.
        Box(Modifier.weight(1f, fill = false)) {
            Tool(NimbraIcon.Clip, stringResource(R.string.attach), isOn = hasAttachments, selectable = false, width = TOOL_WIDTH) { attaching = true }
            DropdownMenu(expanded = attaching, onDismissRequest = { attaching = false }) {
                MenuItem(stringResource(R.string.photos), NimbraIcon.Image) {
                    attaching = false
                    attachPhotos()
                }
                MenuItem(stringResource(R.string.files), NimbraIcon.File) {
                    attaching = false
                    attachFiles()
                }
            }
        }
        Tool(NimbraIcon.FileText, stringResource(R.string.template_title), showsTemplates, Modifier.weight(1f, fill = false), width = TOOL_WIDTH, onClick = templates)
        Tool(NimbraIcon.Bold, stringResource(R.string.bold), editor.isBold, Modifier.weight(1f, fill = false), width = TOOL_WIDTH) { editor.exec("bold") }
        Tool(NimbraIcon.Italic, stringResource(R.string.italic), editor.isItalic, Modifier.weight(1f, fill = false), width = TOOL_WIDTH) { editor.exec("italic") }
        Tool(NimbraIcon.Underline, stringResource(R.string.underline), editor.isUnderlined, Modifier.weight(1f, fill = false), width = TOOL_WIDTH) { editor.exec("underline") }
        Tool(NimbraIcon.Bullets, stringResource(R.string.bulleted_list), editor.isBulleted, Modifier.weight(1f, fill = false), width = TOOL_WIDTH) { editor.exec("insertUnorderedList") }
        Tool(NimbraIcon.Link, stringResource(R.string.link), editor.link != null, Modifier.weight(1f, fill = false), width = TOOL_WIDTH, onClick = link)
        Tool(NimbraIcon.Clock, stringResource(R.string.send_later), isSchedulingLater, Modifier.weight(1f, fill = false), width = TOOL_WIDTH, onClick = sendLater)
    }
}

/** The eight of them fit a phone 360 dp wide; they are narrower on less. */
private val TOOL_WIDTH = 42.dp

/** One of the bar's tools: its glyph, lit on the selected fill while [isOn] (the signature editor's bar too). */
@Composable
internal fun Tool(
    icon: NimbraIcon,
    label: String,
    isOn: Boolean,
    modifier: Modifier = Modifier,
    selectable: Boolean = true,
    width: Dp = 46.dp,
    onClick: () -> Unit,
) {
    val colors = NimbraTheme.colors
    Box(
        modifier
            .size(width = width, height = 44.dp)
            .clip(CircleShape)
            .background(if (isOn) colors.surfaceSelected else Color.Transparent, CircleShape)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = label
                role = Role.Button
                if (selectable) selected = isOn
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, size = 18.dp, tint = if (isOn) colors.accent else colors.textPrimary)
    }
}

@Composable
private fun MenuItem(text: String, icon: NimbraIcon, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, style = NimbraTextStyle.Body.style) },
        leadingIcon = { Icon(icon, size = 20.dp, tint = NimbraTheme.colors.textPrimary) },
        onClick = onClick,
    )
}
