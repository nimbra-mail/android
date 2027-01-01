package com.riangle.nimbra.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.RowDivider

/** A card's row that goes when swiped from the end (or by Remove, for TalkBack). */
@Composable
internal fun SwipeRemoveRow(divider: Boolean, onRemove: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val colors = NimbraTheme.colors
    val remove = stringResource(R.string.remove)
    val swipe = rememberSwipeToDismissBoxState()
    LaunchedEffect(swipe.currentValue) {
        if (swipe.currentValue == SwipeToDismissBoxValue.EndToStart) onRemove()
    }
    Column {
        if (divider) RowDivider()
        SwipeToDismissBox(
            state = swipe,
            enableDismissFromStartToEnd = false,
            backgroundContent = {
                Box(Modifier.fillMaxSize().background(colors.accentRose).padding(end = 20.dp), contentAlignment = Alignment.CenterEnd) {
                    Icon(NimbraIcon.Trash, tint = colors.onAccent)
                }
            },
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceRaised)
                    .background(colors.surfaceHover)
                    .semantics(mergeDescendants = true) {
                        customActions = listOf(CustomAccessibilityAction(remove) { onRemove(); true })
                    }
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}
