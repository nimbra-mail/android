package com.riangle.nimbra.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.model.LabelTree

/**
 * The tint of a label's tag, by its place, as the Mac tints its labels: violet, amber, rose,
 * sky, mint, then again (secondary text in Mono).
 */
@Composable
fun labelTint(index: Int): Color {
    val tints = NimbraTheme.colors.labelTints
    return tints[Math.floorMod(index, tints.size)]
}

/**
 * The kit's Label Tree Row: a label in Mailboxes, set in by how far inside other labels it is
 * (22 dp a step), its own part of the name, the fold arrow after it when labels are inside it
 * (down while open, turned while folded), and its count. Touched it opens; held, [onLongClick]
 * (its menu).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LabelTreeRow(
    node: LabelTree.Node,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    fold: () -> Unit,
    count: Int = 0,
    isFolded: Boolean = false,
    divider: Boolean = true,
    isSelected: Boolean = false,
) {
    val colors = NimbraTheme.colors
    val turn by animateFloatAsState(if (isFolded) -90f else 0f, label = "fold")
    val state = stringResource(if (isFolded) R.string.label_folded else R.string.label_open)
    val foldLabel = stringResource(if (isFolded) R.string.label_unfold else R.string.label_fold)
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .background(if (isSelected) colors.surfaceSelected else Color.Transparent)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .semantics(mergeDescendants = true) {
                    if (isSelected) selected = true
                    if (node.hasInside) {
                        stateDescription = state
                        customActions = listOf(CustomAccessibilityAction(foldLabel) { fold(); true })
                    }
                }
                .padding(start = 16.dp + 22.dp * node.depth, end = 16.dp, top = 13.dp, bottom = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(NimbraIcon.Tag, tint = labelTint(node))
            // The name and its arrow take what the count leaves; the name gives way first.
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(node.own, style = NimbraTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (node.hasInside) {
                    // A larger target than the arrow, without making the row taller or the gap after the name wider.
                    Box(
                        Modifier
                            .outset(8.dp)
                            .size(30.dp)
                            .clickable(onClick = fold)
                            .clearAndSetSemantics {},
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(NimbraIcon.Down, size = 14.dp, tint = colors.textTertiary, modifier = Modifier.rotate(turn))
                    }
                }
            }
            if (count > 0) {
                Text("$count", style = NimbraTextStyle.Subhead.style, color = colors.textTertiary)
            }
        }
        if (divider) RowDivider()
    }
}
