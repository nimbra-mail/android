package com.riangle.nimbra.features.spaces

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Space
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SpaceGlyph
import com.riangle.nimbra.design.spaceColor
import com.riangle.nimbra.design.spaceInk
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.accountStop
import com.riangle.nimbra.model.accountStops
import com.riangle.nimbra.model.allInboxesUnread
import com.riangle.nimbra.model.distinctName
import com.riangle.nimbra.model.shownSpace

/**
 * The menu of the accounts the bar's round button chooses from. A tap opens it, on the button or
 * on the Space shown in the open row; holding the button, or sliding up from it, brings it too,
 * and the same finger then picks the row it lifts on. Where the rows are is told by them, on the
 * screen, as the menu is a window of its own while the finger stays the bar's.
 */
@Stable
class AccountsMenuState {
    var isOpen by mutableStateOf(false)
        private set

    /** The row a sliding finger is on. */
    var marked by mutableStateOf<Int?>(null)
        private set

    /** Each row's place on the screen while it is shown. */
    internal val rows = mutableMapOf<Int, () -> Rect?>()
    private var hasMarked = false

    fun open() {
        isOpen = true
        marked = null
        hasMarked = false
    }

    fun close() {
        isOpen = false
        marked = null
    }

    /** The finger that brought the menu, at [at] on the screen; [onChange] for each row it comes on. */
    internal fun slide(at: Offset, onChange: () -> Unit) {
        val on = rows.entries.firstOrNull { (_, place) -> place()?.let { at.y >= it.top && at.y < it.bottom && at.x >= it.left && at.x < it.right } == true }?.key
        if (on == marked) return
        marked = on
        if (on != null) {
            hasMarked = true
            onChange()
        }
    }

    /** The finger lifted: the row it was on, which closes the menu; away from the rows it was on, nothing. Where it started, the menu stays to be tapped. */
    internal fun lift(): Int? {
        val picked = marked
        if (picked != null || hasMarked) close()
        return picked
    }
}

/** The accounts of the Space shown, all of them together first; [onPick] gets the place in [accountStops]. */
@Composable
fun AccountsMenu(state: AppState, menu: AccountsMenuState, onPick: (Int) -> Unit) {
    val colors = NimbraTheme.colors
    val shown = state.accountStop
    DropdownMenu(
        expanded = menu.isOpen,
        onDismissRequest = { menu.close() },
        offset = DpOffset(0.dp, (-8).dp),
        containerColor = colors.surfaceRaised,
    ) {
        state.accountStops.forEachIndexed { index, id ->
            val account = id?.let { state.account(it) }
            val name = account?.let { state.distinctName(it) } ?: stringResource(R.string.all_accounts)
            val unread = if (id == null) state.allInboxesUnread else state.inboxUnread(id)
            val label = if (unread > 0) pluralStringResource(R.plurals.spaces_item_unread, unread, name, unread) else name
            val isShown = index == shown
            DropdownMenuItem(
                text = { Text(name, style = NimbraTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp)) },
                leadingIcon = {
                    if (account != null) AccountAvatar(account) else Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { AllAccountsGlyph(state.shownSpace) }
                },
                trailingIcon = {
                    if (isShown) {
                        Icon(NimbraIcon.Check, size = 18.dp, tint = colors.accent)
                    } else if (unread > 0) {
                        Text("$unread", style = NimbraTextStyle.Subhead.style, color = colors.textTertiary)
                    }
                },
                onClick = {
                    menu.close()
                    onPick(index)
                },
                modifier = Modifier
                    .background(if (menu.marked == index) colors.surfaceSelected else Color.Transparent)
                    .placedIn(menu, index)
                    .semantics {
                        contentDescription = label
                        selected = isShown
                    },
            )
            DisposableEffect(menu, index) { onDispose { menu.rows.remove(index) } }
        }
    }
}

/** Tells [menu] where its row [index] is on the screen. */
private fun Modifier.placedIn(menu: AccountsMenuState, index: Int): Modifier = onGloballyPositioned { at ->
    menu.rows[index] = { if (at.isAttached) at.boundsOnScreen() else null }
}

private fun LayoutCoordinates.boundsOnScreen(): Rect = Rect(positionOnScreen(), size.toSize().let { Size(it.width, it.height) })

/** Every account of [space]: its glyph in its colour, or Home's house without Spaces. */
@Composable
internal fun AllAccountsGlyph(space: Space?) {
    val colors = NimbraTheme.colors
    val side = SpacesBarMeasures.glyph.dp
    if (space == null) {
        Icon(NimbraIcon.House, size = side, tint = colors.accent)
    } else {
        SpaceGlyph(space.icon, space.name, spaceInk(spaceColor(space.color), colors.surfaceRaised, colors.isDark), side)
    }
}
