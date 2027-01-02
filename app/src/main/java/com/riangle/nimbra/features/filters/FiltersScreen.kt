package com.riangle.nimbra.features.filters

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.app.ToastHost
import com.riangle.nimbra.core.MailFilter
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.ListRowChevron
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.SwipeAction
import com.riangle.nimbra.design.SwipeActionsRow
import com.riangle.nimbra.design.SwipeRole
import com.riangle.nimbra.features.settings.SettingsHeader
import com.riangle.nimbra.features.settings.SettingsScreen
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.displayName
import com.riangle.nimbra.model.cancelToast
import com.riangle.nimbra.model.deleteFilter
import com.riangle.nimbra.model.editFilter
import com.riangle.nimbra.model.filterCount
import com.riangle.nimbra.model.hasLabels
import com.riangle.nimbra.model.isPlaceGone
import com.riangle.nimbra.model.labels
import com.riangle.nimbra.model.newFilter
import com.riangle.nimbra.model.showFilters
import com.riangle.nimbra.model.undoToast

/**
 * Settings › Filters and blocking › Filters (iOS: FiltersView): each account's filters in a card, in words, with New
 * filter at its end. A tap changes one ([openForm]), a swipe deletes it, with Undo in the toast,
 * which shows here as Settings covers the tabs'.
 */
@Composable
fun FiltersScreen(model: AppModel, state: AppState, openForm: () -> Unit, onBack: () -> Unit) {
    LaunchedEffect(Unit) { model.showFilters() }
    /** The row swiped open, by account and filter. */
    val openRow = remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize()) {
        SettingsScreen(stringResource(R.string.filters_title), SheetLeading.Back, onBack) {
            Text(
                stringResource(R.string.filters_what),
                style = NimbraTextStyle.Subhead.style,
                color = NimbraTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            for (account in state.accounts) {
                val filters = state.filters[account.id].orEmpty()
                if (state.accounts.size > 1) SettingsHeader(account.displayName)
                GroupCard(Modifier.animateContentSize()) {
                    filters.forEachIndexed { index, filter ->
                        key(filter.id) {
                            val delete = SwipeAction(
                                id = "delete", icon = NimbraIcon.Trash, title = stringResource(R.string.filters_delete), role = SwipeRole.Destructive,
                            ) { model.deleteFilter(account.id, filter.id) }
                            SwipeActionsRow(id = "${account.id}/${filter.id}", openRow = openRow, trailing = listOf(delete), fullSwipeTrailing = true) {
                                // Opaque over the button as it slides: the card's own fill on the sheet's.
                                Column(Modifier.background(NimbraTheme.colors.surfaceRaised).background(NimbraTheme.colors.surfaceHover)) {
                                    if (index > 0) RowDivider()
                                    FilterRow(
                                        filter,
                                        does = actionsInWords(filter, state.labels(account.id), account.kind.hasLabels),
                                        isPlaceGone = state.isPlaceGone(filter, account.id),
                                    ) {
                                        model.editFilter(account.id, filter.id)
                                        openForm()
                                    }
                                }
                            }
                        }
                    }
                    ListRow(
                        stringResource(R.string.filters_new), icon = NimbraIcon.Plus, titleColor = NimbraTheme.colors.accent, divider = filters.isNotEmpty(),
                        onClick = {
                            model.newFilter(account.id)
                            openForm()
                        },
                    )
                }
            }
            if (state.filterCount == 0) GroupFootnote(stringResource(R.string.filters_how))
            GroupFootnote(stringResource(R.string.filters_kept), Modifier.padding(bottom = if (state.toast != null) 72.dp else 0.dp))
        }
        AnimatedContent(
            targetState = state.toast,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
            transitionSpec = {
                (slideInVertically { it } + fadeIn(tween(250))) togetherWith (slideOutVertically { it } + fadeOut(tween(200)))
            },
            contentKey = { it?.id },
            label = "toast",
        ) { toast ->
            if (toast != null) ToastHost(toast, onUndo = { model.undoToast() }, onCancel = { model.cancelToast() })
        }
    }
}

/** A filter: what it looks for, what it does under it, and in rose that its label or folder is gone. */
@Composable
private fun FilterRow(filter: MailFilter, does: String, isPlaceGone: Boolean, onClick: () -> Unit) {
    val colors = NimbraTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 63.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(searchInWords(filter.query), style = NimbraTextStyle.Body.style, color = colors.textPrimary)
            if (does.isNotEmpty()) Text(does, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
            if (isPlaceGone) Text(stringResource(R.string.filters_gone), style = NimbraTextStyle.Footnote.style, color = colors.accentRose)
        }
        ListRowChevron()
    }
}
