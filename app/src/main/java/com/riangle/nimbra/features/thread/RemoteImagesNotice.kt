package com.riangle.nimbra.features.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraColors
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.model.ImagesSource

/**
 * Above a message whose remote images are hidden: why, and Load images, as on the Mac (iOS:
 * RemoteImagesNotice). When the message passed DMARC, Load images is a menu that also offers to
 * always load images from the sender or their domain ([choices]).
 */
@Composable
fun RemoteImagesNotice(choices: List<ImagesSource>, load: () -> Unit, always: (ImagesSource) -> Unit) {
    val colors = NimbraTheme.colors
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.imagesStrip(colors),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NimbraIcon.Eye, size = 18.dp, tint = colors.textTertiary)
        Text(
            stringResource(R.string.remote_images_hidden),
            style = NimbraTextStyle.Footnote.style,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        Box {
            Box(
                Modifier
                    .heightIn(min = 44.dp)
                    .clickable(role = Role.Button) { if (choices.isEmpty()) load() else menu = true },
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.load_images), style = NimbraTextStyle.SubheadMedium.style, color = colors.accent)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.this_message_only), style = NimbraTextStyle.Body.style) },
                    onClick = {
                        menu = false
                        load()
                    },
                )
                HorizontalDivider(color = colors.borderSubtle)
                for (choice in choices) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.always_from, choice.entry), style = NimbraTextStyle.Body.style) },
                        onClick = {
                            menu = false
                            always(choice)
                        },
                    )
                }
            }
        }
    }
}

/**
 * Above a message in the reader whose images are not as Settings has them (Show images in
 * reader mode), as on the Mac (iOS: ReaderImagesStrip): left out, with Show images for its
 * conversation, or shown against Settings ([shown]), with Hide images, the way back.
 */
@Composable
fun ReaderImagesStrip(shown: Boolean, flip: () -> Unit) {
    val colors = NimbraTheme.colors
    Row(
        Modifier.imagesStrip(colors),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NimbraIcon.Image, size = 18.dp, tint = colors.textTertiary)
        Text(
            stringResource(if (shown) R.string.reader_images_shown else R.string.reader_images_hidden),
            style = NimbraTextStyle.Footnote.style,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier
                .heightIn(min = 44.dp)
                .clickable(role = Role.Button, onClick = flip),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(if (shown) R.string.hide_images else R.string.show_images),
                style = NimbraTextStyle.SubheadMedium.style,
                color = colors.accent,
            )
        }
    }
}

/** The strip's card, as the kit's notice over a message. */
private fun Modifier.imagesStrip(colors: NimbraColors): Modifier {
    val shape = RoundedCornerShape(14.dp)
    return fillMaxWidth()
        .background(colors.surfaceHover, shape)
        .border(1.dp, colors.borderSubtle, shape)
        .padding(start = 12.dp, end = 14.dp, top = 4.dp, bottom = 4.dp)
}
