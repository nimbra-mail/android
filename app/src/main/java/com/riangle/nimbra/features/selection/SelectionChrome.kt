package com.riangle.nimbra.features.selection

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.FloatingChrome
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.NavTitle
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.glass
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.ListingKey
import com.riangle.nimbra.model.isAllSelected
import com.riangle.nimbra.model.isSelecting
import com.riangle.nimbra.model.selectedThreads

/** "3 selected" in the top bar while selecting ("Select conversations" before any is). */
@Composable
fun selectionTitle(state: AppState): String {
    val count = state.selectedThreads.size
    return if (count == 0) stringResource(R.string.select_conversations) else pluralStringResource(R.plurals.selected_count, count, count)
}

/** Select all, or Deselect all once every row is: the kit's glass, as a capsule with words. */
@Composable
fun SelectAllButton(state: AppState, selecting: ListSelecting, modifier: Modifier = Modifier) {
    val all = state.isAllSelected
    Box(
        modifier
            .height(FloatingChrome.itemSize)
            .glass(CircleShape)
            .clickable(role = Role.Button) { if (all) selecting.deselectAll() else selecting.selectAll() }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(if (all) R.string.deselect_all else R.string.select_all),
            style = NimbraTextStyle.SubheadMedium.style,
            color = NimbraTheme.colors.textPrimary,
            maxLines = 1,
        )
    }
}

/** Cancel: the kit's Glass Button with its ×. */
@Composable
fun CancelSelectionButton(selecting: ListSelecting, modifier: Modifier = Modifier) {
    GlassIconButton(NimbraIcon.X, stringResource(R.string.cancel), selecting.end, modifier)
}

/**
 * A list's header row while selecting, in place of its own (the Inbox's account, title, Search
 * and More; a mailbox's Back, title, Search and More): Cancel, how many are picked, and Select
 * all.
 */
@Composable
fun SelectionHeaderRow(state: AppState, selecting: ListSelecting, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().height(FloatingChrome.itemSize).padding(horizontal = FloatingChrome.margin),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FloatingChrome.titleGap),
    ) {
        CancelSelectionButton(selecting)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { NavTitle(selectionTitle(state)) }
        SelectAllButton(state, selecting)
    }
}

/**
 * Selecting in the list [key]: Back cancels it, and it ends when the list goes or another takes
 * its place (an account, a category, a mailbox).
 */
@Composable
fun SelectsThreads(state: AppState, key: ListingKey?, selecting: ListSelecting) {
    BackHandler(state.isSelecting(key)) { selecting.end() }
    DisposableEffect(key) {
        onDispose { key?.let(selecting.endIn) }
    }
}

/** What a list's rows do while it is selecting; null when it is not. */
fun AppState.rowSelecting(key: ListingKey?, selecting: ListSelecting?): RowSelecting? {
    val selection = selection ?: return null
    if (selecting == null || !isSelecting(key)) return null
    return RowSelecting(selection.ids, selecting.toggle, selecting.extend)
}
