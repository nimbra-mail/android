package com.riangle.nimbra.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.Space
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.FloatingChrome
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.ReorderHandle
import com.riangle.nimbra.design.SpaceChip
import com.riangle.nimbra.design.SpaceItem
import com.riangle.nimbra.design.SpaceLabel
import com.riangle.nimbra.design.SpaceWash
import com.riangle.nimbra.design.glass
import com.riangle.nimbra.features.spaces.SpaceEditing
import com.riangle.nimbra.features.spaces.SpaceEditingHost
import com.riangle.nimbra.features.spaces.SpaceSwitcherHeight
import com.riangle.nimbra.features.spaces.SpacesBarMeasures
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.accountsIn
import com.riangle.nimbra.model.moveSpace
import com.riangle.nimbra.model.setAccountSpace
import com.riangle.nimbra.model.space
import com.riangle.nimbra.model.spaceOf

/**
 * Settings › Spaces (18 · Spaces · Settings): before there are Spaces, what they are (the
 * switcher, three points) and New Space; with them, a card per Space (its chip, name, how
 * many accounts and whether it is muted, its accounts) with Edit, and New Space. Edit at the
 * top puts the Spaces in order (Settings · Reorder) and offers Delete. New Space here doesn't
 * show the Space it makes.
 */
@Composable
fun SpacesSettingsScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    val colors = NimbraTheme.colors
    var editing by remember { mutableStateOf<SpaceEditing?>(null) }
    var reorders by rememberSaveable { mutableStateOf(false) }
    if (state.spaces.isEmpty() && reorders) reorders = false

    Column(Modifier.fillMaxSize()) {
        // The nav bar, with Edit (or Done) on the trailing side while there are Spaces.
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(NimbraIcon.Back, stringResource(R.string.back), onBack)
            Text(
                stringResource(R.string.settings_tab_spaces),
                style = NimbraTextStyle.Headline.style,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (state.spaces.isNotEmpty()) {
                Box(
                    Modifier
                        .height(FloatingChrome.itemSize)
                        .glass(CircleShape)
                        .background(if (reorders) colors.accent.copy(alpha = 0.22f) else androidx.compose.ui.graphics.Color.Transparent, CircleShape)
                        .clickable(role = Role.Button) { reorders = !reorders }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(if (reorders) R.string.done else R.string.edit),
                        style = NimbraTextStyle.BodyMedium.style,
                        color = if (reorders) colors.accent else colors.textPrimary,
                    )
                }
            } else {
                Spacer(Modifier.size(FloatingChrome.itemSize))
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                state.spaces.isEmpty() -> NoSpaces { editing = SpaceEditing.New }
                reorders -> SpaceOrder(
                    state,
                    onMoveSpace = { space, to -> model.moveSpace(space, to) },
                    onMoveAccount = { account, space -> model.setAccountSpace(account, space) },
                    onDelete = { editing = SpaceEditing.Delete(it) },
                )
                else -> {
                    GroupFootnote(stringResource(R.string.settings_spaces_intro))
                    for (space in state.spaces) {
                        key(space.id) { SpaceCard(state, space) { editing = SpaceEditing.Edit(space.id) } }
                    }
                    GroupCard {
                        ListRow(
                            stringResource(R.string.spaces_new),
                            icon = NimbraIcon.Plus,
                            titleColor = colors.accent,
                            divider = false,
                            onClick = { editing = SpaceEditing.New },
                        )
                    }
                }
            }
        }
    }
    SpaceEditingHost(model, state, editing, switches = false) { editing = null }
}

/** Before there are Spaces: the lede, a glimpse of the switcher, the three points, and New Space. */
@Composable
private fun NoSpaces(onNew: () -> Unit) {
    val colors = NimbraTheme.colors
    Text(stringResource(R.string.settings_spaces_lede), style = NimbraTextStyle.Body.style, color = colors.textSecondary)
    // The switcher as it will be: Work shown, Home beside it.
    GroupCard {
        Box(Modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 44.dp), contentAlignment = Alignment.Center) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(SpaceSwitcherHeight)
                    .glass(CircleShape)
                    .padding(horizontal = SpacesBarMeasures.inset.dp)
                    .semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(SpacesBarMeasures.itemGap.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SpaceItem("briefcase", stringResource(R.string.spaces_sample_work), "#4a86e8", isActive = true)
                SpaceItem("house", stringResource(R.string.spaces_home), null, isActive = false, dot = true)
                Spacer(Modifier.weight(1f))
                Box(Modifier.width(SpacesBarMeasures.item.dp), contentAlignment = Alignment.Center) {
                    Icon(NimbraIcon.Plus, size = SpacesBarMeasures.glyph.dp, tint = colors.textSecondary)
                }
            }
        }
    }
    GroupCard {
        Point(NimbraIcon.Inbox, stringResource(R.string.settings_spaces_point_inbox), stringResource(R.string.settings_spaces_point_inbox_detail), divider = false)
        Point(NimbraIcon.Zap, stringResource(R.string.settings_spaces_point_switch), stringResource(R.string.settings_spaces_point_switch_detail))
        Point(NimbraIcon.BellOff, stringResource(R.string.settings_spaces_point_mute), stringResource(R.string.settings_spaces_point_mute_detail))
    }
    PrimaryButton(stringResource(R.string.spaces_new), onNew, Modifier.padding(top = 8.dp))
    GroupFootnote(stringResource(R.string.settings_spaces_new_note))
}

/** One of the three points: its glyph on the accent's wash, its title and what it means. */
@Composable
private fun Point(icon: NimbraIcon, title: String, detail: String, divider: Boolean = true) {
    val colors = NimbraTheme.colors
    Column {
        if (divider) HorizontalDivider(color = colors.borderSubtle)
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.size(36.dp).background(colors.accent.copy(alpha = SpaceWash), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, size = 18.dp, tint = colors.accent) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = NimbraTextStyle.Body.style, color = colors.textPrimary)
                Text(detail, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
            }
        }
    }
}

/** "2 accounts", "No accounts", with " · Muted" for a muted Space and " · Not on badge" for one the badge leaves out. */
@Composable
private fun spaceSummary(count: Int, space: Space): String {
    val accounts = if (count == 0) {
        stringResource(R.string.settings_spaces_no_accounts)
    } else {
        pluralStringResource(R.plurals.settings_spaces_count, count, count)
    }
    val marks = listOfNotNull(
        R.string.settings_spaces_muted.takeIf { space.muted },
        R.string.settings_spaces_off_badge.takeIf { space.hiddenFromBadge },
    )
    return marks.fold(accounts) { said, mark -> stringResource(R.string.settings_spaces_count_muted, said, stringResource(mark)) }
}

/** A Space's card: its chip, name and summary, Edit (the pencil), then its accounts. */
@Composable
private fun SpaceCard(state: AppState, space: Space, onEdit: () -> Unit) {
    val colors = NimbraTheme.colors
    val accounts = state.accountsIn(space.id)
    GroupCard {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpaceChip(space)
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                Text(space.name, style = NimbraTextStyle.BodyMedium.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(spaceSummary(accounts.size, space), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
            }
            GlassIconButton(NimbraIcon.Pencil, stringResource(R.string.spaces_edit_title), onEdit, tint = colors.textSecondary)
        }
        for (account in accounts) SpaceAccountRow(account)
    }
}

/** An account in a Space's card: its avatar, address and what it is (Gmail), under the Space's name. */
@Composable
private fun SpaceAccountRow(account: Account) {
    val colors = NimbraTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .padding(start = 60.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccountAvatar(account, size = 28.dp)
        Column(Modifier.weight(1f)) {
            Text(account.email, style = NimbraTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(account.providerLabel), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
        }
    }
}

/** A row of Settings · Reorder: a Space, or an account under it. */
private sealed interface OrderRow {
    val key: String

    data class SpaceRow(val id: String) : OrderRow {
        override val key: String get() = "space:$id"
    }

    data class AccountRow(val id: String) : OrderRow {
        override val key: String get() = "account:$id"
    }
}

/** Each Space, then its accounts, as the model has them. */
private fun orderRows(state: AppState): List<OrderRow> =
    state.spaces.flatMap { space -> listOf<OrderRow>(OrderRow.SpaceRow(space.id)) + state.accountsIn(space.id).map { OrderRow.AccountRow(it.id) } }

/** The rows of [rows] from [start]: its Space's row and its accounts, up to the next Space. */
private fun blockAt(rows: List<OrderRow>, start: Int): Int {
    var end = start + 1
    while (end < rows.size && rows[end] is OrderRow.AccountRow) end++
    return end - start
}

/**
 * Settings · Reorder: every Space with its accounts under it, in one list with handles (iOS:
 * SpacesReorderList). A Space dragged moves in the switcher, its accounts along; an account
 * dragged under another Space moves there. TalkBack has Move up and Move down on a Space, and
 * Move to each other Space on an account. Delete beside each Space asks first.
 */
@Composable
private fun SpaceOrder(
    state: AppState,
    onMoveSpace: (String, Int) -> Unit,
    onMoveAccount: (accountId: String, spaceId: String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val colors = NimbraTheme.colors
    val fresh = orderRows(state)
    // The rows as last dragged, until the model's order comes back. One state for the list's
    // life: the handles' gestures keep their first closures, so they read it, the state and
    // the model's order through these.
    var rows by remember { mutableStateOf(fresh) }
    val shown by rememberUpdatedState(state)
    val model by rememberUpdatedState(fresh)
    /** The row dragged (a Space drags its accounts along). */
    var dragged by remember { mutableStateOf<OrderRow?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableMapOf<String, Float>() }
    val moveSpace by rememberUpdatedState(onMoveSpace)
    val moveAccount by rememberUpdatedState(onMoveAccount)
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)
    val reorder = stringResource(R.string.spaces_reorder)
    val delete = stringResource(R.string.spaces_menu_delete)

    fun height(row: OrderRow) = heights[row.key] ?: 1f
    fun spacesOf(list: List<OrderRow>) = list.filterIsInstance<OrderRow.SpaceRow>().map { it.id }
    /** The Space an account's row sits under. */
    fun spaceAbove(list: List<OrderRow>, at: Int) = list.subList(0, at).lastOrNull { it is OrderRow.SpaceRow } as OrderRow.SpaceRow?

    /** One step of a drag: the dragged row (or Space with its accounts) past its neighbour, when far enough. */
    fun step(row: OrderRow) {
        val at = rows.indexOf(row)
        if (at < 0) return
        when (row) {
            is OrderRow.AccountRow -> {
                // Never above the first Space: an account is always under one.
                val next = rows.getOrNull(at + 1)
                if (next != null && offset > height(next) / 2) {
                    offset -= height(next)
                    rows = rows.toMutableList().apply { add(at + 1, removeAt(at)) }
                } else if (at > 1 && offset < -height(rows[at - 1]) / 2) {
                    offset += height(rows[at - 1])
                    rows = rows.toMutableList().apply { add(at - 1, removeAt(at)) }
                }
            }
            is OrderRow.SpaceRow -> {
                val size = blockAt(rows, at)
                val block = rows.subList(at, at + size).toList()
                val rest = rows.toMutableList().apply { repeat(size) { removeAt(at) } }
                if (at + size < rows.size) {
                    // Past the next Space and its accounts.
                    val next = blockAt(rows, at + size)
                    val nextHeight = rows.subList(at + size, at + size + next).sumOf { height(it).toDouble() }.toFloat()
                    if (offset > nextHeight / 2) {
                        offset -= nextHeight
                        rows = rest.apply { addAll(at + next, block) }
                        return
                    }
                }
                if (at > 0) {
                    val previousStart = rows.subList(0, at).indexOfLast { it is OrderRow.SpaceRow }
                    val previousHeight = rows.subList(previousStart, at).sumOf { height(it).toDouble() }.toFloat()
                    if (offset < -previousHeight / 2) {
                        offset += previousHeight
                        rows = rest.apply { addAll(previousStart, block) }
                    }
                }
            }
        }
    }

    /** The drag ended: a Space's new place, or an account's new Space. */
    fun drop(row: OrderRow) {
        val at = rows.indexOf(row)
        when (row) {
            is OrderRow.SpaceRow -> {
                val place = spacesOf(rows).indexOf(row.id)
                if (place >= 0 && place != spacesOf(model).indexOf(row.id)) moveSpace(row.id, place)
            }
            is OrderRow.AccountRow -> {
                val under = spaceAbove(rows, at) ?: return
                if (shown.account(row.id)?.space != under.id) moveAccount(row.id, under.id)
            }
        }
    }

    /** Whether [row] moves with the drag: the row dragged, or an account of the Space dragged. */
    fun moves(row: OrderRow): Boolean {
        val held = dragged ?: return false
        if (held == row) return true
        if (held !is OrderRow.SpaceRow || row !is OrderRow.AccountRow) return false
        return spaceAbove(rows, rows.indexOf(row)) == held
    }

    // The model's order once it changes (after a drop), unless a row is held.
    LaunchedEffect(fresh) { if (dragged == null) rows = fresh }

    GroupFootnote(stringResource(R.string.settings_spaces_reorder_intro))
    GroupCard {
        rows.forEachIndexed { index, row ->
            key(row.key) {
                val isMoving = moves(row)
                // An account's TalkBack actions: Move it to each other Space.
                val moveTo = (row as? OrderRow.AccountRow)?.let { accountRow ->
                    val account = state.account(accountRow.id)
                    state.spaces.filter { it.id != account?.space }.map { space ->
                        space.id to stringResource(R.string.spaces_empty_move_a11y, account?.email.orEmpty(), space.name)
                    }
                }.orEmpty()
                Box(
                    Modifier
                        .zIndex(if (isMoving) 1f else 0f)
                        .graphicsLayer { translationY = if (isMoving) offset else 0f }
                        .then(if (dragged == row) Modifier.shadow(8.dp).background(colors.surfaceRaised) else if (isMoving) Modifier.background(colors.surfaceRaised) else Modifier)
                        .onSizeChanged { heights[row.key] = it.height.toFloat().coerceAtLeast(1f) }
                        .semantics(mergeDescendants = true) {
                            customActions = when (row) {
                                is OrderRow.SpaceRow -> {
                                    val place = state.spaces.indexOfFirst { it.id == row.id }
                                    listOfNotNull(
                                        if (place > 0) CustomAccessibilityAction(moveUp) { moveSpace(row.id, place - 1); true } else null,
                                        if (place in 0 until state.spaces.lastIndex) CustomAccessibilityAction(moveDown) { moveSpace(row.id, place + 1); true } else null,
                                    )
                                }
                                is OrderRow.AccountRow -> moveTo.map { (space, label) ->
                                    CustomAccessibilityAction(label) { moveAccount(row.id, space); true }
                                }
                            }
                        },
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = if (row is OrderRow.AccountRow) 60.dp else 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (row) {
                            is OrderRow.SpaceRow -> {
                                val space = state.space(row.id)
                                if (space != null) {
                                    SpaceChip(space)
                                    Column(Modifier.weight(1f)) {
                                        Text(space.name, style = NimbraTextStyle.BodyMedium.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(spaceSummary(state.accountsIn(space.id).size, space), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
                                    }
                                    GlassIconButton(NimbraIcon.Trash, delete, { onDelete(space.id) }, tint = colors.accentRose)
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                            is OrderRow.AccountRow -> {
                                val account = state.account(row.id)
                                if (account != null) {
                                    AccountAvatar(account, size = 28.dp)
                                    Column(Modifier.weight(1f)) {
                                        Text(account.email, style = NimbraTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(stringResource(account.providerLabel), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
                                    }
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                        Box(
                            Modifier
                                .size(44.dp)
                                .semantics { contentDescription = reorder }
                                .pointerInput(row.key) {
                                    detectDragGestures(
                                        onDragStart = {
                                            dragged = row
                                            offset = 0f
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            offset += amount.y
                                            step(row)
                                        },
                                        onDragEnd = {
                                            dragged = null
                                            offset = 0f
                                            drop(row)
                                        },
                                        onDragCancel = {
                                            dragged = null
                                            offset = 0f
                                            rows = model
                                        },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            ReorderHandle()
                        }
                    }
                    if (index > 0) HorizontalDivider(color = colors.borderSubtle)
                }
            }
        }
    }
}

/**
 * The account page's Space (08 · Settings · Account, with Spaces only): the Space it is in,
 * as its chip and name, a menu of the Spaces to move it to, and what that means.
 */
@Composable
fun AccountSpaceGroup(model: AppModel, state: AppState, account: Account) {
    if (state.spaces.isEmpty()) return
    val colors = NimbraTheme.colors
    val current = state.spaceOf(account.id)
    var open by remember { mutableStateOf(false) }
    SettingsHeader(stringResource(R.string.settings_account_space_header))
    GroupCard {
        Box {
            ListRow(
                stringResource(R.string.settings_account_space),
                icon = NimbraIcon.Layers,
                divider = false,
                onClick = { open = true },
            ) {
                if (current != null) SpaceLabel(current)
                Icon(NimbraIcon.UpDown, size = 16.dp, tint = colors.textTertiary)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.surfaceRaised) {
                for (space in state.spaces) {
                    val picked = space.id == current?.id
                    DropdownMenuItem(
                        text = { Text(space.name, style = NimbraTextStyle.Body.style, color = colors.textPrimary) },
                        leadingIcon = { SpaceChip(space, side = 24.dp, glyph = 14.dp, radius = 7.dp) },
                        trailingIcon = { if (picked) Icon(NimbraIcon.Check, size = 18.dp, tint = colors.accent) },
                        onClick = {
                            open = false
                            if (!picked) model.setAccountSpace(account.id, space.id)
                        },
                        modifier = Modifier.semantics { selected = picked },
                    )
                }
            }
        }
    }
    GroupFootnote(stringResource(R.string.settings_account_space_detail))
}
