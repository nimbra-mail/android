package com.riangle.nimbra.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp

/**
 * The kit's Attachment Pill: a thread's or message's attached files. The Pill's fill, border
 * and radius with the paperclip, and no colour of its own. [label] is what TalkBack reads
 * ("Has attachments"). (iOS: AttachmentPill.)
 */
@Composable
fun AttachmentPill(label: String, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    Box(
        modifier
            .height(20.dp)
            .background(colors.surfaceHover, CircleShape)
            .border(1.dp, colors.borderSubtle, CircleShape)
            .padding(horizontal = 6.dp)
            .clearAndSetSemantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(NimbraIcon.Clip, size = 12.dp, tint = colors.textSecondary)
    }
}
