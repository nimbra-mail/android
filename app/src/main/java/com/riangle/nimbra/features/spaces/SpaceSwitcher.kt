package com.riangle.nimbra.features.spaces

import android.animation.ValueAnimator
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Space
import com.riangle.nimbra.design.HomeItem
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SpaceItem
import com.riangle.nimbra.design.glass
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.removeSpace
import com.riangle.nimbra.model.spaceDot
import com.riangle.nimbra.model.switchSpace

/** The switcher's height, and the room the band takes above what it floats over (with its gap). */
val SpaceSwitcherHeight = 44.dp
val SpaceSwitcherGap = 12.dp

/** What the Spaces UI shows over the screen: the New Space sheet, a Space's sheet, the delete confirm. */
sealed interface SpaceEditing {
    data object New : SpaceEditing
    data class Edit(val spaceId: String) : SpaceEditing
    data class Delete(val spaceId: String) : SpaceEditing
}

/**
 * The Space switcher with what it opens (iOS: SpaceSwitcher): the band, a Space's menu on a
 * long press, the New and Edit sheet, and the delete confirm. At the bottom of a foldable's
 * Mailboxes, above the tab bar, and of the tablet's sidebar; the phone has [SpacesBar].
 */
@Composable
fun SpaceSwitcherHost(model: AppModel, state: AppState, modifier: Modifier = Modifier) {
    var editing by remember { mutableStateOf<SpaceEditing?>(null) }
    SpaceSwitcher(
        state = state,
        onSwitch = { model.switchSpace(it) },
        onNew = { editing = SpaceEditing.New },
        menu = { space, dismiss ->
            SpaceMenu(
                model = model,
                space = space,
                onRename = {
                    dismiss()
                    editing = SpaceEditing.Edit(space.id)
                },
                onDelete = {
                    dismiss()
                    editing = SpaceEditing.Delete(space.id)
                },
                onDismiss = dismiss,
            )
        },
        modifier = modifier,
    )
    SpaceEditingHost(model, state, editing, switches = true) { editing = null }
}

/**
 * The sheet or the confirm [editing] asks for, over whatever shows them. [switches]: a Space
 * made from the switcher is shown at once; from Settings it is not.
 */
@Composable
fun SpaceEditingHost(model: AppModel, state: AppState, editing: SpaceEditing?, switches: Boolean, onDone: () -> Unit) {
    when (editing) {
        null -> Unit
        SpaceEditing.New -> SpaceSheet(model, state, spaceId = null, switches = switches, onDone = onDone)
        is SpaceEditing.Edit -> SpaceSheet(model, state, spaceId = editing.spaceId, switches = false, onDone = onDone)
        is SpaceEditing.Delete -> {
            val space = state.spaces.firstOrNull { it.id == editing.spaceId }
            if (space == null) {
                LaunchedEffect(Unit) { onDone() }
            } else {
                // Its accounts go to the first Space left.
                val first = state.spaces.firstOrNull { it.id != space.id }
                SpaceDeleteDialog(space.name, first?.name.orEmpty(), onConfirm = {
                    model.removeSpace(space.id)
                    onDone()
                }, onDismiss = onDone)
            }
        }
    }
}

/**
 * The band (18 · Spaces · Mailboxes): one item per Space, the shown one on its colour's wash
 * with its name, then "+" at the right end. Scrolls sideways when it overflows, keeping the
 * shown one in view. Without Spaces, Home and "+", Home's long press doing nothing. Each item
 * is a tab TalkBack names ("Work, 3 unread"), selected as its state; a long press opens its
 * menu ([menu]).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SpaceSwitcher(
    state: AppState,
    onSwitch: (String) -> Unit,
    onNew: () -> Unit,
    menu: @Composable (space: Space, dismiss: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NimbraTheme.colors
    val list = rememberLazyListState()
    val shownAt = state.spaces.indexOfFirst { it.id == state.activeSpace }
    LaunchedEffect(shownAt) {
        if (shownAt < 0) return@LaunchedEffect
        // In view, gliding there unless animations are off.
        if (ValueAnimator.areAnimatorsEnabled()) list.animateScrollToItem(shownAt) else list.scrollToItem(shownAt)
    }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val newLabel = stringResource(R.string.spaces_new)
    Row(
        modifier
            .height(SpaceSwitcherHeight)
            .glass(RoundedCornerShape(22.dp))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.spaces.isEmpty()) {
            val home = stringResource(R.string.spaces_home_a11y)
            // Not a control: Home does nothing until there are Spaces.
            Box(Modifier.semantics { contentDescription = home }) { HomeItem() }
            Box(Modifier.weight(1f))
        } else {
            LazyRow(
                Modifier.weight(1f),
                state = list,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(state.spaces, key = { it.id }) { space ->
                    val isActive = space.id == state.activeSpace
                    val dot = state.spaceDot(space.id)
                    val name = when {
                        dot == null -> space.name
                        dot.muted -> pluralStringResource(R.plurals.spaces_item_unread_muted, dot.unread, space.name, dot.unread)
                        else -> pluralStringResource(R.plurals.spaces_item_unread, dot.unread, space.name, dot.unread)
                    }
                    val menuLabel = stringResource(R.string.more)
                    Box {
                        SpaceItem(
                            icon = space.icon,
                            name = space.name,
                            color = space.color,
                            isActive = isActive,
                            dot = dot != null,
                            dotMuted = dot?.muted == true,
                            modifier = Modifier
                                .combinedClickable(
                                    role = Role.Tab,
                                    onLongClickLabel = menuLabel,
                                    onLongClick = { menuFor = space.id },
                                    onClick = { if (!isActive) onSwitch(space.id) },
                                )
                                .clearAndSetSemantics {
                                    role = Role.Tab
                                    selected = isActive
                                    contentDescription = name
                                },
                        )
                        if (menuFor == space.id) menu(space) { menuFor = null }
                    }
                }
            }
        }
        Box(
            Modifier
                .padding(start = 6.dp)
                .size(28.dp)
                .clip(RoundedCornerShape(9.dp))
                .clickable(role = Role.Button, onClick = onNew)
                .semantics { contentDescription = newLabel },
            contentAlignment = Alignment.Center,
        ) {
            Icon(NimbraIcon.Plus, size = 18.dp, tint = colors.textSecondary)
        }
    }
}
