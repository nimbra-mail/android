package com.riangle.nimbra.features.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.riangle.nimbra.R
import com.riangle.nimbra.app.ToastHost
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.Space
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.ListRowChevron
import com.riangle.nimbra.design.ListRowValue
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.ReorderHandle
import com.riangle.nimbra.design.SectionHeader
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.SpaceGlyph
import com.riangle.nimbra.design.color
import com.riangle.nimbra.design.fill
import com.riangle.nimbra.design.spaceColor
import com.riangle.nimbra.design.spaceInk
import com.riangle.nimbra.design.text
import com.riangle.nimbra.features.mailboxes.AccountLines
import com.riangle.nimbra.features.spaces.SpaceEditing
import com.riangle.nimbra.features.spaces.SpaceEditingHost
import com.riangle.nimbra.model.AccountArrangement
import com.riangle.nimbra.model.AccountArrangement.Row
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.addAccountFromSettings
import com.riangle.nimbra.model.arrange
import com.riangle.nimbra.model.arrangement
import com.riangle.nimbra.model.cancelToast
import com.riangle.nimbra.model.needsSignIn
import com.riangle.nimbra.model.signIn
import com.riangle.nimbra.model.space
import com.riangle.nimbra.model.undoToast
import kotlinx.coroutines.launch

/**
 * Settings › Accounts and Spaces (iOS: AccountsSettingsView): every account under its Space, in
 * order, each row with its handle. A Space dragged takes its accounts along; an account dragged
 * under another Space moves to it; TalkBack has Move up and Move down on every row. A tap opens
 * the account's page or the Space's. Without Spaces, the accounts alone, and what makes the
 * first Space.
 */
@Composable
fun AccountsSettingsScreen(model: AppModel, state: AppState, open: (SettingsPage) -> Unit, onBack: () -> Unit) {
    var editing by remember { mutableStateOf<SpaceEditing?>(null) }
    val scroll = rememberScrollState()
    var page by remember { mutableStateOf(Rect.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { page = it.boundsInRoot() }) {
        SettingsScreen(accountsTitle(state), SheetLeading.Back, onBack, scroll) {
            AddHeader(onAccount = { model.addAccountFromSettings() }, onSpace = { editing = SpaceEditing.New })
            ArrangedAccounts(model, state, scroll, page, open)
            val many = state.allAccounts.size > 1
            if (state.spaces.isNotEmpty()) {
                GroupFootnote(stringResource(R.string.settings_spaces_reorder_hint), Modifier.padding(top = 6.dp))
            } else if (many) {
                GroupFootnote(stringResource(R.string.drag_accounts_footnote))
                GroupCard(Modifier.padding(top = 10.dp)) { SplitRow { editing = SpaceEditing.New } }
            }
            // Room for the toast over the last row.
            if (state.toast != null) Spacer(Modifier.height(64.dp))
        }
        SettingsToast(model, state, Modifier.align(Alignment.BottomCenter))
    }
    SpaceEditingHost(model, state, editing, switches = false) { editing = null }
}

/** The page's name, and its row's in Settings. */
@Composable
internal fun accountsTitle(state: AppState): String =
    stringResource(if (state.allAccounts.size > 1 || state.spaces.isNotEmpty()) R.string.settings_accounts_and_spaces else R.string.settings_account)

/** ACCOUNTS, with Add beside it: an account or a Space. */
@Composable
private fun AddHeader(onAccount: () -> Unit, onSpace: () -> Unit) {
    val colors = NimbraTheme.colors
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.Bottom) {
        SectionHeader(stringResource(R.string.accounts_header), Modifier.weight(1f).padding(start = 4.dp, bottom = 14.dp))
        Box {
            Row(
                Modifier
                    .clip(CircleShape)
                    .clickable(role = Role.DropdownList) { open = true }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(NimbraIcon.Plus, size = 16.dp, tint = colors.accent)
                Text(stringResource(R.string.add), style = NimbraTextStyle.SubheadMedium.style, color = colors.accent)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.surfaceRaised) {
                @Composable
                fun item(icon: NimbraIcon, title: Int, action: () -> Unit) = DropdownMenuItem(
                    text = { Text(stringResource(title), style = NimbraTextStyle.Body.style, color = colors.textPrimary) },
                    leadingIcon = { Icon(icon, size = 18.dp, tint = colors.textSecondary) },
                    onClick = {
                        open = false
                        action()
                    },
                )
                item(NimbraIcon.Mail, R.string.settings_account, onAccount)
                item(NimbraIcon.Layers, R.string.settings_account_space, onSpace)
            }
        }
    }
}

/** Without Spaces: makes the first one. */
@Composable
private fun SplitRow(onClick: () -> Unit) {
    val colors = NimbraTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) { Icon(NimbraIcon.Layers, tint = colors.accent) }
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_split), style = NimbraTextStyle.Body.style, color = colors.textPrimary)
            Text(stringResource(R.string.settings_split_detail), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
        }
        ListRowChevron()
    }
}

/** How near the page's top or bottom a dragged row scrolls it, and how fast at the very edge (a frame). */
private val ScrollEdge = 72.dp
private val ScrollStep = 9.dp

/**
 * The rows with their handles. What is dragged moves under the finger, the others making room;
 * let go, the engine is asked, and the rows it has are back when it refuses.
 */
@Composable
private fun ArrangedAccounts(model: AppModel, state: AppState, scroll: ScrollState, page: Rect, open: (SettingsPage) -> Unit) {
    val fresh = state.arrangement
    var shown by remember { mutableStateOf(fresh) }
    val latest by rememberUpdatedState(fresh)
    val page by rememberUpdatedState(page)
    var dragged by remember { mutableStateOf<Row?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    var isKeeping by remember { mutableStateOf(false) }
    val heights = remember { mutableMapOf<String, Float>() }
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)
    LaunchedEffect(fresh) { if (dragged == null && !isKeeping) shown = fresh }

    fun height(rows: List<Row>) = rows.sumOf { (heights[it.key] ?: 1f).toDouble() }.toFloat()

    fun keep(change: AccountArrangement.Change?) {
        if (change == null || isKeeping) {
            shown = latest
            return
        }
        isKeeping = true
        shown = latest.applying(change)
        model.work.launch {
            try {
                model.arrange(change)
            } finally {
                isKeeping = false
                // Refused, the engine's rows did not change: they are put back.
                shown = model.state.value.arrangement
            }
        }
    }

    /** Past its neighbour when far enough: an account by a row, a Space by another with its accounts. */
    fun step(row: Row) {
        val rows = shown.rows
        if (row is Row.OfSpace) {
            val groups = AccountArrangement.groups(rows).toMutableList()
            val at = groups.indexOfFirst { it.first() == row }
            for (to in listOf(at + 1, at - 1)) {
                val across = groups.getOrNull(to)?.let(::height) ?: continue
                val past = if (to > at) offset > across / 2 else offset < -across / 2
                if (!past) continue
                offset += if (to > at) -across else across
                groups.add(to, groups.removeAt(at))
                shown = AccountArrangement(groups.flatten())
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                return
            }
            return
        }
        val at = rows.indexOf(row)
        // Never above the first Space: an account is always under one.
        val first = if (rows.first() is Row.OfSpace) 1 else 0
        for (to in listOf(at + 1, at - 1)) {
            if (to < first || to > rows.lastIndex) continue
            val across = height(listOf(rows[to]))
            val past = if (to > at) offset > across / 2 else offset < -across / 2
            if (!past) continue
            offset += if (to > at) -across else across
            shown = AccountArrangement(rows.toMutableList().apply { add(to, removeAt(at)) })
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            return
        }
    }

    fun drop(row: Row) {
        val change = when (row) {
            is Row.OfSpace -> {
                fun place(rows: List<Row>) = rows.filterIsInstance<Row.OfSpace>().indexOf(row)
                val place = place(shown.rows)
                if (place < 0 || place == place(latest.rows)) null else AccountArrangement.Change.MoveSpace(row.id, place)
            }
            else -> latest.change(latest.rows.indexOf(row), shown.rows.indexOf(row))
        }
        dragged = null
        offset = 0f
        keep(change)
    }

    // Held near the page's top or bottom, it scrolls, the row staying under the finger.
    var pull by remember { mutableFloatStateOf(0f) }
    val held = dragged
    LaunchedEffect(held) {
        if (held == null) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            if (pull != 0f) {
                offset += scroll.scrollBy(pull)
                step(held)
            }
        }
    }

    val rows = shown.rows
    var isUnderHeld = false
    // One column, so its rows sit together where the page spaces its groups.
    Column {
        rows.forEachIndexed { index, row ->
            if (row is Row.OfSpace) isUnderHeld = dragged == row
            val isMoving = dragged == row || (isUnderHeld && row !is Row.OfSpace)
            key(row.key) {
                val at = latest.rows.indexOf(row)
                val places = remember(latest, row) { neighbours(latest, row) }
                val moves = Modifier.semantics {
                    customActions = listOfNotNull(
                        places.first?.let { change -> CustomAccessibilityAction(moveUp) { keep(change); true } },
                        places.second?.let { change -> CustomAccessibilityAction(moveDown) { keep(change); true } },
                    )
                }
                val canMove = if (row is Row.OfSpace) state.spaces.size > 1 else at >= 0 && rows.size > 1
                var place by remember { mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy()) }
                val handle = @Composable {
                    if (canMove) {
                        Box(
                            Modifier
                                .size(48.dp)
                                .onGloballyPositioned { place = it }
                                .pointerInput(row.key) {
                                    val edge = ScrollEdge.toPx()
                                    val most = ScrollStep.toPx()
                                    detectDragGestures(
                                        onDragStart = {
                                            if (isKeeping) return@detectDragGestures
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            offset = 0f
                                            dragged = row
                                        },
                                        onDrag = { change, amount ->
                                            if (dragged != row) return@detectDragGestures
                                            change.consume()
                                            offset += amount.y
                                            step(row)
                                            // How deep in either edge of the page the finger is.
                                            val y = place?.takeIf { it.isAttached }?.localToRoot(change.position)?.y ?: return@detectDragGestures
                                            val top = page.top + edge
                                            val bottom = page.bottom - edge
                                            pull = when {
                                                y < top -> -most * ((top - y) / edge).coerceAtMost(1f)
                                                y > bottom -> most * ((y - bottom) / edge).coerceAtMost(1f)
                                                else -> 0f
                                            }
                                        },
                                        onDragEnd = {
                                            pull = 0f
                                            if (dragged == row) drop(row)
                                        },
                                        onDragCancel = {
                                            pull = 0f
                                            if (dragged != row) return@detectDragGestures
                                            dragged = null
                                            offset = 0f
                                            shown = latest
                                        },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) { ReorderHandle() }
                    }
                }
                Box(
                    Modifier
                        .zIndex(if (isMoving) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isMoving) offset else 0f
                            shadowElevation = if (dragged == row && row is Row.OfAccount) with(density) { 8.dp.toPx() } else 0f
                            shape = RoundedCornerShape(18.dp)
                        }
                        .onSizeChanged { heights[row.key] = it.height.toFloat().coerceAtLeast(1f) },
                ) {
                    when (row) {
                        is Row.OfSpace -> state.space(row.id)?.let { space ->
                            SpaceHeaderRow(space, moves, handle) { open(SettingsPage.Space(space.id)) }
                        }
                        is Row.OfAccount -> state.account(row.id)?.let { account ->
                            val asks = state.needsSignIn(account)
                            val isHeld = dragged == row
                            CardPiece(
                                isFirst = isHeld || rows.getOrNull(index - 1) !is Row.OfAccount,
                                isLast = isHeld || rows.getOrNull(index + 1) !is Row.OfAccount,
                                isAmber = asks,
                                isRaised = isHeld,
                            ) {
                                SettingsAccountRow(
                                    account = account,
                                    modifier = moves,
                                    isSigningIn = state.isSigningIn,
                                    signIn = if (asks) ({ signInAgain(model, account, open) }) else null,
                                    trailing = handle,
                                ) { open(SettingsPage.Account(account.id)) }
                            }
                        }
                        is Row.Empty -> CardPiece(isFirst = true, isLast = true) {
                            Text(
                                stringResource(R.string.settings_space_empty),
                                style = NimbraTextStyle.Subhead.style,
                                color = NimbraTheme.colors.textTertiary,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** What Move up and Move down do to [row]; null where they would change nothing. */
private fun neighbours(arrangement: AccountArrangement, row: Row): Pair<AccountArrangement.Change?, AccountArrangement.Change?> {
    val at = arrangement.rows.indexOf(row)
    return when (row) {
        is Row.OfSpace -> {
            val spaces = arrangement.rows.filterIsInstance<Row.OfSpace>()
            val place = spaces.indexOf(row)
            fun to(place: Int) = if (place in spaces.indices) AccountArrangement.Change.MoveSpace(row.id, place) else null
            to(place - 1) to to(place + 1)
        }
        is Row.OfAccount -> arrangement.change(at, at - 1) to arrangement.change(at, at + 1)
        is Row.Empty -> null to null
    }
}

/** Signs [account] in again: its provider's page, or its own, where its password is asked for. */
internal fun signInAgain(model: AppModel, account: Account, open: (SettingsPage) -> Unit) {
    val provider = account.provider
    if (provider != null) model.signIn(provider, again = account.id) else open(SettingsPage.Account(account.id))
}

/** A Space over its accounts: its glyph and name, opening its page, and what it keeps quiet. */
@Composable
private fun SpaceHeaderRow(space: Space, modifier: Modifier, handle: @Composable () -> Unit, onClick: () -> Unit) {
    val colors = NimbraTheme.colors
    val quiet = when {
        space.muted -> R.string.settings_spaces_muted
        space.hiddenFromBadge -> R.string.settings_spaces_off_badge
        else -> null
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        Row(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .then(modifier)
                .semantics(mergeDescendants = true) { heading() }
                .heightIn(min = 48.dp)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpaceGlyph(space.icon, space.name, spaceInk(spaceColor(space.color), colors.surfaceRaised, colors.isDark), size = 20.dp)
            Text(
                space.name,
                style = NimbraTextStyle.SubheadMedium.style,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            ListRowChevron()
            if (quiet != null) {
                Spacer(Modifier.weight(1f))
                Icon(NimbraIcon.BellOff, size = 14.dp, tint = colors.textTertiary)
                Text(stringResource(quiet), style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1)
            }
        }
        handle()
    }
}

/** A row's piece of its card: round where the card starts and ends, amber when it asks for something. */
@Composable
private fun CardPiece(isFirst: Boolean, isLast: Boolean, isAmber: Boolean = false, isRaised: Boolean = false, content: @Composable () -> Unit) {
    val colors = NimbraTheme.colors
    val top = if (isFirst) 18.dp else 0.dp
    val bottom = if (isLast) 18.dp else 0.dp
    val shape = RoundedCornerShape(top, top, bottom, bottom)
    val under = if (isRaised) colors.surfaceRaised else Color.Transparent
    val amber = if (isAmber) colors.accentAmber.copy(alpha = AmberWash) else Color.Transparent
    val line = colors.borderSubtle
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(under)
            .background(colors.surfaceHover)
            .background(amber)
            .drawWithContent {
                drawContent()
                val width = 1.dp.toPx()
                val radius = 18.dp.toPx()
                // The card's own outline, going on past the row where the card does.
                val from = if (isFirst) width / 2 else -radius * 2
                val to = if (isLast) size.height - width / 2 else size.height + radius * 2
                clipRect {
                    drawRoundRect(line, Offset(width / 2, from), Size(size.width - width, to - from), CornerRadius(radius - width / 2), style = Stroke(width))
                    if (!isFirst) drawRect(line, size = Size(size.width, width))
                }
            },
    ) { content() }
}

/** How much amber a row that asks to be signed in to again has. */
internal const val AmberWash = 0.14f

/**
 * The kit's Account Row in Settings: the photo (28), name and address, opening its page. Signed
 * out, it says so, with Sign in again beside it, under it with larger text.
 */
@Composable
internal fun SettingsAccountRow(
    account: Account,
    modifier: Modifier = Modifier,
    isSigningIn: Boolean = false,
    /** Signs it in again; null while it is signed in. */
    signIn: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
    onClick: () -> Unit,
) {
    val colors = NimbraTheme.colors
    val isLarge = LocalDensity.current.fontScale > LargeText
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .clickable(role = Role.Button, onClick = onClick)
                    .then(modifier)
                    .semantics(mergeDescendants = true) {}
                    .heightIn(min = 56.dp)
                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccountAvatar(account, size = 28.dp)
                Column(Modifier.weight(1f)) {
                    AccountLines(account)
                    if (signIn != null) {
                        Text(stringResource(R.string.settings_signed_out), style = NimbraTextStyle.Footnote.style, color = colors.textSecondary)
                    }
                }
                if (signIn == null && account.off) ListRowValue(stringResource(R.string.setting_off))
            }
            if (signIn != null && !isLarge) SignInAgainButton(account, isSigningIn, signIn, Modifier.padding(end = 8.dp))
            trailing()
        }
        if (signIn != null && isLarge) SignInAgainButton(account, isSigningIn, signIn, Modifier.padding(start = 56.dp, end = 16.dp, bottom = 8.dp))
    }
}

@Composable
private fun SignInAgainButton(account: Account, isSigningIn: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val label = stringResource(R.string.settings_sign_in_again)
    Box(
        modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .background(NimbraTheme.colors.accentAmber)
            .clickable(enabled = !isSigningIn, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "$label, ${account.email}" }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        // Dark on amber in both themes, where white would not read.
        Text(label, style = NimbraTextStyle.SubheadMedium.style, color = Color.Black, maxLines = 1, modifier = Modifier.clearAndSetSemantics { })
    }
}

/** From this text size on, a row's name takes the width its value had. */
internal const val LargeText = 1.3f

/** What just happened, over a page of Settings: the app's own toast is under the sheet. */
@Composable
internal fun SettingsToast(model: AppModel, state: AppState, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = state.toast,
        modifier = modifier.navigationBarsPadding().padding(bottom = 16.dp),
        transitionSpec = {
            (slideInVertically { it } + fadeIn(tween(250))) togetherWith (slideOutVertically { it } + fadeOut(tween(200)))
        },
        contentKey = { it?.id },
        label = "toast",
    ) { toast ->
        if (toast != null) ToastHost(toast, onUndo = { model.undoToast() }, onCancel = { model.cancelToast() })
    }
}
