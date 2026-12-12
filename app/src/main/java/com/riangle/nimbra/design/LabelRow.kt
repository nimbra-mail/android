package com.riangle.nimbra.design

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * A label to pick in a card (15 · Labels, Move to, and Nest under): its tag in [tint] (none
 * for Top level), its name set in by [depth] (22 dp a step), and [check] in the accent when
 * it is the one picked, which is its selected state too.
 */
@Composable
fun LabelRow(
    title: String,
    onClick: () -> Unit,
    tint: Color?,
    isChecked: Boolean,
    modifier: Modifier = Modifier,
    check: NimbraIcon = NimbraIcon.Check,
    depth: Int = 0,
    divider: Boolean = true,
) {
    val colors = NimbraTheme.colors
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) { selected = isChecked }
                .padding(start = 16.dp + 22.dp * depth, end = 16.dp, top = 13.dp, bottom = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (tint != null) Icon(NimbraIcon.Tag, tint = tint)
            Text(title, style = NimbraTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (isChecked) Icon(check, tint = colors.accent)
        }
        if (divider) RowDivider()
    }
}
