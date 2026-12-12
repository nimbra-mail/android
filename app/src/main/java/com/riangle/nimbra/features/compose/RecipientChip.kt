package com.riangle.nimbra.features.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme

/** An address in To, Cc or Bcc, with ✕ to take it out. (iOS: RecipientChip.) */
@Composable
fun RecipientChip(address: String, remove: () -> Unit, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    val removeLabel = stringResource(R.string.remove_named, address)
    val removeAction = stringResource(R.string.remove)
    Row(
        modifier
            .clip(ChipShape)
            .background(colors.surfaceSelected, ChipShape)
            .semantics(mergeDescendants = true) {
                customActions = listOf(CustomAccessibilityAction(removeAction) { remove(); true })
            }
            .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            address,
            style = NimbraTextStyle.Subhead.style,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Box(
            Modifier
                .size(24.dp)
                .clip(ChipShape)
                .clickable(onClick = remove)
                .clearAndSetSemantics { contentDescription = removeLabel },
            contentAlignment = Alignment.Center,
        ) {
            Icon(NimbraIcon.X, size = 12.dp, tint = colors.textTertiary)
        }
    }
}

private val ChipShape = RoundedCornerShape(14.dp)
