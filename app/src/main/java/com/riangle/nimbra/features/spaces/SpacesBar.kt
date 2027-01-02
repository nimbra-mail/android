package com.riangle.nimbra.features.spaces

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.horizontalScrollAxisRange
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.Space
import com.riangle.nimbra.design.AccountAvatar
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SpaceGlyph
import com.riangle.nimbra.design.SpaceUnreadDot
import com.riangle.nimbra.design.SpaceWash
import com.riangle.nimbra.design.TabBarItem
import com.riangle.nimbra.design.glass
import com.riangle.nimbra.design.spaceColor
import com.riangle.nimbra.design.spaceInk
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.SpaceButtonSide
import com.riangle.nimbra.model.SpaceDot
import com.riangle.nimbra.model.accountStops
import com.riangle.nimbra.model.distinctName
import com.riangle.nimbra.model.showAccount
import com.riangle.nimbra.model.spaceDot
import com.riangle.nimbra.model.switchSpace
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The phone's bottom bar (iOS: PhoneTabBarView): the open folder's button, Search and Compose in
 * one capsule, and the Space shown as a round button beside it. Opening the button folds the
 * capsule into a circle with the folder's icon and spreads the Spaces into a row, "+" after them. A tap opens it; a
 * press that slides picks a Space in one movement; holding still in the row opens a Space's
 * menu. It has the sheet and the confirm those open too.
 *
 * The round button chooses the account as well ([AccountsMenu]): the Space shown, tapped again in
 * the open row, opens its accounts, and so do holding the button and sliding up from it, where the
 * same finger picks. It wears the picture of the one account shown. Without Spaces, with several
 * accounts, it is a house that opens them at a tap; with one account it is not there. Its side is
 * a setting ([SpaceButtonSide]).
 */
@Composable
fun SpacesBar(
    model: AppModel,
    state: AppState,
    bar: SpacesBarState,
    /** The folder open, which the bar's wide button names and opens the others from. */
    folder: TabBarItem,
    onFolder: () -> Unit,
    onSearch: () -> Unit,
    onCompose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf<SpaceEditing?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val spaces = state.spaces
    val ids = spaces.map { it.id }
    val shown = ids.indexOf(state.activeSpace)
    val accounts = remember { AccountsMenuState() }
    val stops = state.accountStops
    val hasAccounts = stops.size > 1
    val hasButton = spaces.isNotEmpty() || hasAccounts
    remember(ids, bar) { bar.reset(shown) }
    // Another Space shown, from here, a swipe on Mailboxes or a notification. One a switch
    // failed to show (its alert is up) gives the button back to the one that still is.
    LaunchedEffect(ids, shown, state.alert) { bar.show(shown) }
    // One just made is seen in the row, once its sheet is gone, before the bar folds.
    var settledOn by remember { mutableStateOf(state.activeSpace) }
    LaunchedEffect(state.activeSpace, editing == null) {
        if (editing != null || settledOn == state.activeSpace) return@LaunchedEffect
        settledOn = state.activeSpace
        if (bar.isOpen && !bar.isFoldingSoon) bar.foldSoon()
    }
    DisposableEffect(bar) {
        onDispose {
            bar.fold()
            accounts.close()
        }
    }
    // Composed as it opens, so it is asked before the page's own.
    if (bar.isOpen) {
        PredictiveBackHandler { events ->
            try {
                events.collect { bar.peek(it.progress) }
                bar.fold()
            } catch (gone: CancellationException) {
                bar.unpeek()
                throw gone
            }
        }
    }

    BoxWithConstraints(
        modifier.fillMaxWidth().padding(horizontal = SpacesBarMeasures.margin.dp),
        contentAlignment = Alignment.Center,
    ) {
        val width = maxWidth.value.coerceAtMost(SpacesBarMeasures.maxWidth)
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        // The thumb's side is the phone's, whichever way the language reads.
        val leads = (state.spaceButtonSide == SpaceButtonSide.Left) != isRtl
        val geometry = remember(width, leads, hasButton) { SpacesBarGeometry(width, leads, hasButton) }
        val detail = if (hasAccounts) shownAccountName(state) else null
        val named = namedWidths(spaces, geometry, geometry.named(spaces.size), shown, detail)
        SideEffect { bar.measured(geometry, named) }

        val haptics = LocalHapticFeedback.current
        val pick: (Int) -> Unit = { index ->
            spaces.getOrNull(index)?.let { space ->
                when {
                    space.id != state.activeSpace -> {
                        bar.pick(index)
                        model.switchSpace(space.id)
                    }
                    !bar.isSettled -> Unit
                    hasAccounts -> {
                        bar.keepOpen()
                        accounts.open()
                    }
                    else -> bar.pick(index)
                }
            }
        }
        val pickAccount: (Int) -> Unit = { index ->
            if (index in stops.indices) model.showAccount(stops[index])
            if (bar.isOpen) bar.foldSoon()
        }
        val add: () -> Unit = {
            if (bar.isSettled) {
                bar.keepOpen()
                editing = SpaceEditing.New
            }
        }
        val press: () -> Unit = { if (spaces.isEmpty()) accounts.open() else bar.open() }
        var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy()) }
        val touches by rememberUpdatedState(
            SpacesTouches(
                onTap = { target ->
                    when (target) {
                        is BarTarget.Space -> pick(target.index)
                        BarTarget.Add -> add()
                        BarTarget.Away -> Unit
                    }
                },
                onMenu = { index ->
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    menuFor = ids.getOrNull(index)
                },
                onMenuLeft = {
                    menuFor = null
                    accounts.close()
                },
                onChange = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) },
                hasSpaces = spaces.isNotEmpty(),
                hasAccounts = hasAccounts,
                onPress = press,
                onAccounts = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    accounts.open()
                },
                onAccountsSlide = { at ->
                    coordinates?.takeIf { it.isAttached }?.let { bar ->
                        accounts.slide(bar.localToScreen(at)) { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
                    }
                },
                onAccountsLift = { accounts.lift()?.let(pickAccount) },
            ),
        )
        Layout(
            modifier = Modifier
                .width(width.dp)
                .height(SpacesBarMeasures.height.dp)
                .onPreviewKeyEvent { event ->
                    val folds = event.key == Key.Escape && event.type == KeyEventType.KeyDown && bar.isOpen
                    if (folds) bar.fold()
                    folds
                }
                .onGloballyPositioned { coordinates = it }
                .pointerInput(bar, isRtl) { spacesGestures(bar, isRtl) { touches } },
            content = {
                FoldingFolder(bar, geometry, folder, onFolder, onSearch, onCompose)
                if (!hasButton) {
                    Box(Modifier)
                } else if (spaces.isEmpty()) {
                    HomeButton(state, onPress = press) { AccountsMenu(state, accounts, pickAccount) }
                } else SpacesPill(
                    state = state,
                    detail = detail,
                    onAccounts = { accounts.open() },
                    bar = bar,
                    geometry = geometry,
                    named = named,
                    onPick = pick,
                    onAdd = add,
                    onMenu = { menuFor = it },
                    menu = { space ->
                        if (space.id == state.activeSpace) AccountsMenu(state, accounts, pickAccount)
                        if (menuFor == space.id) {
                            SpaceMenu(
                                model = model,
                                space = space,
                                onRename = {
                                    menuFor = null
                                    editing = SpaceEditing.Edit(space.id)
                                },
                                onDelete = {
                                    menuFor = null
                                    editing = SpaceEditing.Delete(space.id)
                                },
                                onDismiss = { menuFor = null },
                            )
                        }
                    },
                )
                val otherUnread = spaces.any { state.spaceDot(it.id)?.muted == false }
                Box(Modifier.graphicsLayer { alpha = if (otherUnread) geometry.leaving(bar.progress) else 0f }) {
                    SpaceUnreadDot(muted = false, ring = NimbraTheme.colors.bgList, size = 10.dp, stroke = 1.5.dp)
                }
            },
        ) { (folderPill, spacesPill, dot), constraints ->
            val progress = bar.progress
            val folderAt = geometry.capsule(progress)
            val spacesAt = geometry.spaces(progress)
            val folderPlaced = folderPill.measure(Constraints.fixed(px(folderAt.width), constraints.maxHeight))
            val spacesPlaced = spacesPill.measure(Constraints.fixed(px(spacesAt.width), constraints.maxHeight))
            val dotPlaced = dot.measure(Constraints())
            layout(constraints.maxWidth, constraints.maxHeight) {
                val end = constraints.maxWidth
                folderPlaced.placeRelative(if (geometry.leads) end - folderPlaced.width else 0, 0)
                spacesPlaced.placeRelative(if (geometry.leads) 0 else end - spacesPlaced.width, 0)
                // On the button's shoulder, which stays at the bar's side only while it is closed.
                val buttonEnd = if (geometry.leads) SpacesBarMeasures.height.dp.roundToPx() else end
                dotPlaced.placeRelative(buttonEnd - dotPlaced.width - 2.5.dp.roundToPx(), 0.5.dp.roundToPx())
            }
        }
    }
    SpaceEditingHost(model, state, editing, switches = true) { editing = null }
}

/** [dp] of the geometry's in whole pixels, never less than none. */
internal fun Density.px(dp: Float): Int = (dp * density).roundToInt().coerceAtLeast(0)

/**
 * Each Space's width with its name, cut at what the row has for one ([widest]); the one [shown]
 * has room for [detail] under its name, the account it shows, and the mark that it opens.
 */
@Composable
internal fun namedWidths(
    spaces: List<Space>,
    geometry: SpacesBarGeometry,
    widest: Float = geometry.named,
    shown: Int = -1,
    detail: String? = null,
): List<Float> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val names = spaces.map { it.name }
    return remember(names, geometry, density, widest, shown, detail) {
        names.mapIndexed { index, name ->
            var text = measurer.measure(name, NimbraTextStyle.SubheadMedium.style, maxLines = 1).size.width / density.density
            if (index == shown && detail != null) {
                text = max(text, measurer.measure(detail, NimbraTextStyle.Caption.style, maxLines = 1).size.width / density.density) + SpacesBarMeasures.opens
            }
            // A pixel more, so a name that just fits is not cut for the rounding.
            (text + 1f + SpacesBarMeasures.aroundName).coerceAtMost(widest)
        }
    }
}

// The folder

/**
 * The open folder's name with Search and Compose, folding into the folder's icon while the
 * Spaces are open: the circle then brings the capsule back.
 */
@Composable
private fun FoldingFolder(
    bar: SpacesBarState,
    geometry: SpacesBarGeometry,
    folder: TabBarItem,
    onFolder: () -> Unit,
    onSearch: () -> Unit,
    onCompose: () -> Unit,
) {
    val open = bar.isOpen
    val label = stringResource(if (open) R.string.show_tabs else R.string.mailboxes)
    val name = folder.title
    val button = Modifier
        .clickable { if (bar.isOpen) bar.fold() else onFolder() }
        .clearAndSetSemantics {
            role = if (open) Role.Button else Role.DropdownList
            contentDescription = label
            stateDescription = name
        }
    Layout(
        modifier = Modifier.glass(CircleShape),
        content = {
            FolderButton(bar, geometry, folder, Modifier.clip(CircleShape).then(button))
            BarAction(NimbraIcon.Search, stringResource(R.string.search), open, onSearch)
            BarAction(NimbraIcon.Compose, stringResource(R.string.compose), open, onCompose)
        },
    ) { children, constraints ->
        val places = listOf(geometry.folder(bar.progress), geometry.action(0, bar.progress), geometry.action(1, bar.progress))
        val placed = children.mapIndexed { index, part -> part.measure(Constraints.fixed(px(places[index].width), constraints.maxHeight)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placed.forEachIndexed { index, part ->
                part.placeRelativeWithLayer(px(places[index].start), 0) { alpha = places[index].alpha }
            }
        }
    }
}

/** Search or Compose; not there for TalkBack or a tap while the Spaces are open. */
@Composable
private fun BarAction(icon: NimbraIcon, label: String, isAway: Boolean, onClick: () -> Unit) {
    val a11y = if (isAway) {
        Modifier.clearAndSetSemantics { }
    } else {
        Modifier.clickable(onClick = onClick).clearAndSetSemantics {
            role = Role.Button
            contentDescription = label
        }
    }
    Box(Modifier.clip(CircleShape).then(a11y), contentAlignment = Alignment.Center) { Icon(icon, size = SpacesBarMeasures.glyph.dp) }
}

/** The folder open: its icon, its name and the mark that others are a tap away, on the selected tint; folded, its icon alone in the middle. */
@Composable
private fun FolderButton(bar: SpacesBarState, geometry: SpacesBarGeometry, folder: TabBarItem, modifier: Modifier) {
    val colors = NimbraTheme.colors
    val background = colors.surfaceSelected
    val tint = colors.accent
    Layout(
        modifier = modifier.drawBehind {
            val inset = SpacesBarMeasures.inset.dp.toPx()
            val side = inset * bar.progress.coerceIn(0f, 1f)
            drawRoundRect(
                background,
                topLeft = Offset(side, inset),
                size = Size(size.width - side * 2, size.height - inset * 2),
                cornerRadius = CornerRadius(size.height / 2),
                alpha = geometry.leaving(bar.progress),
            )
        },
        content = {
            Icon(
                folder.icon,
                size = SpacesBarMeasures.glyph.dp,
                tint = tint,
                modifier = Modifier.graphicsLayer {
                    val scale = mix(1f, SpacesBarMeasures.foldedGlyph / SpacesBarMeasures.glyph, bar.progress.coerceIn(0f, 1f))
                    scaleX = scale
                    scaleY = scale
                },
            )
            Row(
                Modifier.graphicsLayer { alpha = geometry.leaving(bar.progress) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(folder.title, style = NimbraTextStyle.SubheadMedium.style, color = tint, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(NimbraIcon.Up, size = 16.dp, tint = tint)
            }
        },
    ) { (icon, words), constraints ->
        val glyph = icon.measure(Constraints())
        val start = 16.dp.toPx()
        val gap = SpacesBarMeasures.glyphGap.dp.toPx()
        // As wide as while closed, so the name is not cut shorter and shorter as it folds.
        val room = geometry.folder(0f).width.dp.toPx() - start * 2 - glyph.width - gap
        val name = words.measure(Constraints(maxWidth = room.roundToInt().coerceAtLeast(0)))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val by = bar.progress.coerceIn(0f, 1f)
            glyph.placeRelative(mix(start, (constraints.maxWidth - glyph.width) / 2f, by).roundToInt(), (constraints.maxHeight - glyph.height) / 2)
            name.placeRelative((start + glyph.width + gap).roundToInt(), (constraints.maxHeight - name.height) / 2)
        }
    }
}

// The Spaces

/** The Spaces: the shown one as the button, the row with "+" once open. */
@Composable
private fun SpacesPill(
    state: AppState,
    detail: String?,
    onAccounts: () -> Unit,
    bar: SpacesBarState,
    geometry: SpacesBarGeometry,
    named: List<Float>,
    onPick: (Int) -> Unit,
    onAdd: () -> Unit,
    onMenu: (String) -> Unit,
    menu: @Composable (Space) -> Unit,
) {
    val colors = NimbraTheme.colors
    val newLabel = stringResource(R.string.spaces_new)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val row = remember(named, geometry, bar) { SpacesRow(named, geometry.view, weight = bar::weight) }
    val dpScale = LocalDensity.current.density
    val tints = state.spaces.map { spaceColor(it.color) }
    val reads = if (bar.isOpen) {
        Modifier.semantics {
            horizontalScrollAxisRange = ScrollAxisRange({ bar.scroll }, { bar.maxScroll })
            scrollBy { x, _ -> bar.scrollBy(x / dpScale) }
        }
    } else {
        Modifier
    }
    Layout(
        modifier = Modifier.glass(CircleShape),
        content = {
            Layout(
                modifier = Modifier
                    .clipToBounds()
                    .fadesAtEnds(bar, row, isRtl)
                    .then(reads)
                    .selectableGroup(),
                content = {
                    Box(
                        Modifier.drawBehind {
                            drawRoundRect(
                                blended(tints, bar::weight).copy(alpha = SpaceWash),
                                cornerRadius = CornerRadius(size.height / 2),
                            )
                        },
                    )
                    state.spaces.forEachIndexed { index, space ->
                        SpaceInBar(state, space, index, bar, geometry, named[index], detail, onPick, onMenu, onAccounts) { menu(space) }
                    }
                },
            ) { children, constraints ->
                val progress = bar.progress
                val inset = SpacesBarMeasures.inset
                val wash = geometry.highlight(row, bar::weight, bar.scroll, progress)
                val washPlaced = children[0].measure(Constraints.fixed(px(wash.width), px(SpacesBarMeasures.height - inset * 2)))
                val places = named.indices.map { geometry.item(it, row, bar.weight(it), bar.scroll, progress) }
                val placed = places.mapIndexed { index, place -> children[index + 1].measure(Constraints.fixed(px(place.width), constraints.maxHeight)) }
                layout(constraints.maxWidth, constraints.maxHeight) {
                    washPlaced.placeRelative((wash.start * density).roundToInt(), px(inset))
                    placed.forEachIndexed { index, item ->
                        item.placeRelativeWithLayer((places[index].start * density).roundToInt(), 0) { alpha = places[index].alpha }
                    }
                }
            }
            val plus = if (bar.isOpen) {
                Modifier.clickable(onClick = onAdd).clearAndSetSemantics {
                    role = Role.Button
                    contentDescription = newLabel
                }
            } else {
                Modifier.clearAndSetSemantics { }
            }
            Box(
                Modifier.graphicsLayer { alpha = geometry.arriving(bar.progress) }.clip(CircleShape).then(plus),
                contentAlignment = Alignment.Center,
            ) {
                Icon(NimbraIcon.Plus, Modifier.padding(end = SpacesBarMeasures.inset.dp), size = SpacesBarMeasures.glyph.dp, tint = if (bar.isOnAdd) colors.accent else colors.textSecondary)
            }
        },
    ) { (window, plus), constraints ->
        val windowPlaced = window.measure(Constraints.fixed(px(geometry.window(bar.progress)).coerceAtMost(constraints.maxWidth), constraints.maxHeight))
        val plusPlaced = plus.measure(Constraints.fixed(px(SpacesBarMeasures.add), constraints.maxHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            windowPlaced.placeRelative(0, 0)
            // After the last Space, coming with the pill's end as it opens.
            plusPlaced.placeRelative(px(row.add).coerceAtMost(constraints.maxWidth - plusPlaced.width), 0)
        }
    }
}

/** The Spaces' colours by how much each is highlighted: one, or two on the way between them. */
internal fun blended(tints: List<Color>, weight: (Int) -> Float): Color {
    var red = 0f
    var green = 0f
    var blue = 0f
    tints.forEachIndexed { index, tint ->
        red += tint.red * weight(index)
        green += tint.green * weight(index)
        blue += tint.blue * weight(index)
    }
    return Color(red.coerceIn(0f, 1f), green.coerceIn(0f, 1f), blue.coerceIn(0f, 1f))
}

/** The open row fades out at an end with more Spaces behind it. */
private fun Modifier.fadesAtEnds(bar: SpacesBarState, row: SpacesRow, isRtl: Boolean): Modifier = fadesAtEnds(
    fades = { bar.progress > 0.7f && row.maxScroll > 0f },
    before = { bar.scroll > 3f },
    after = { bar.scroll < row.maxScroll - 3f },
    isRtl = isRtl,
)

/** Fades out at the start with more [before] it and at the end with more [after] it, while it [fades] at all. */
internal fun Modifier.fadesAtEnds(fades: () -> Boolean, before: () -> Boolean, after: () -> Boolean, isRtl: Boolean): Modifier = this
    // A layer of its own only while there is something to fade.
    .graphicsLayer { compositingStrategy = if (fades()) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
    .drawWithContent {
        drawContent()
        if (!fades()) return@drawWithContent
        val start = if (before()) Color.Transparent else Color.Black
        val end = if (after()) Color.Transparent else Color.Black
        val fade = (26.dp.toPx() / size.width).coerceAtMost(0.5f)
        drawRect(
            Brush.horizontalGradient(
                0f to if (isRtl) end else start,
                fade to Color.Black,
                1f - fade to Color.Black,
                1f to if (isRtl) start else end,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

/**
 * A Space in the bar. While closed, the shown one is the button ("Spaces, Work") and the others
 * are not there for TalkBack; open, each is a tab it names, with its menu as its long press.
 * Touches never get here ([spacesGestures] takes them): its clicks are TalkBack's and the
 * keyboard's.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SpaceInBar(
    state: AppState,
    space: Space,
    index: Int,
    bar: SpacesBarState,
    geometry: SpacesBarGeometry,
    widest: Float,
    detail: String?,
    onPick: (Int) -> Unit,
    onMenu: (String) -> Unit,
    onAccounts: () -> Unit,
    menu: @Composable () -> Unit,
) {
    val isShown = space.id == state.activeSpace
    val isOpen = bar.isOpen
    val dot = state.spaceDot(space.id)
    val name = if (isOpen) spaceInRowName(space, dot) else spacesButtonName(state, space)
    val menuLabel = stringResource(R.string.more)
    val accountsLabel = stringResource(R.string.accounts)
    val account = detail?.takeIf { isShown }
    val a11y = if (isOpen || isShown) {
        Modifier
            .onFocusChanged { if (it.isFocused && bar.isOpen) bar.reveal(index) }
            .combinedClickable(
                onClickLabel = accountsLabel.takeIf { isOpen && account != null },
                onLongClickLabel = if (isOpen || account == null) menuLabel else accountsLabel,
                onLongClick = { if (isOpen || account == null) onMenu(space.id) else onAccounts() },
                onClick = { if (bar.isOpen) onPick(index) else bar.open() },
            )
            .clearAndSetSemantics {
                contentDescription = name
                if (account != null) stateDescription = account
                role = if (isOpen) Role.Tab else Role.Button
                if (isOpen) selected = isShown
                if (isShown && isOpen) collapse { bar.fold(); true }
                if (isShown && !isOpen) expand { bar.open(); true }
            }
    } else {
        Modifier.clearAndSetSemantics { }
    }
    Box(Modifier.clip(CircleShape).then(a11y), propagateMinConstraints = true) {
        SpaceFace(
            space, dot, weight = { bar.weight(index) }, progress = { bar.progress }, geometry = geometry, widest = widest,
            detail = account, picture = if (isShown) shownPicture(state) else null,
        )
        menu()
    }
}

/** A Space's glyph, its name beside it when highlighted in the open row, and its unread dot when not. */
@Composable
internal fun SpaceFace(
    space: Space,
    dot: SpaceDot?,
    weight: () -> Float,
    progress: () -> Float,
    geometry: SpacesBarGeometry,
    widest: Float = geometry.named,
    detail: String? = null,
    picture: Account? = null,
) {
    // Too narrow for its name: the glyph alone.
    val showsName = widest > SpacesBarMeasures.item
    val colors = NimbraTheme.colors
    val ink = spaceInk(spaceColor(space.color), colors.surfaceRaised, colors.isDark)
    Layout(
        content = {
            // Closed, the picture of the one account shown takes the glyph's place.
            Box(Modifier.graphicsLayer { alpha = weight() * if (picture == null) 1f else progress().coerceIn(0f, 1f) }) { SpaceGlyph(space.icon, space.name, ink, SpacesBarMeasures.glyph.dp) }
            Box(Modifier.graphicsLayer { alpha = 1f - weight() }) { SpaceGlyph(space.icon, space.name, colors.textSecondary, SpacesBarMeasures.glyph.dp) }
            Box(Modifier.graphicsLayer { alpha = if (showsName) weight() * geometry.arriving(progress()) else 0f }) {
                if (showsName) SpaceNameInBar(space.name, detail)
            }
            Box(Modifier.graphicsLayer { alpha = if (dot == null) 0f else (1f - weight()) * geometry.arriving(progress()) }) {
                SpaceUnreadDot(dot?.muted == true, ring = colors.bgList, size = 7.dp, stroke = 1.5.dp)
            }
            Box(Modifier.graphicsLayer { alpha = weight() * (1f - progress()).coerceIn(0f, 1f) }) {
                if (picture != null) AccountAvatar(picture, size = ButtonPicture)
            }
        },
    ) { (lit, plain, title, unread, photo), constraints ->
        val litGlyph = lit.measure(Constraints())
        val plainGlyph = plain.measure(Constraints())
        val words = title.measure(Constraints(maxWidth = px(widest - SpacesBarMeasures.aroundName)))
        val dotPlaced = unread.measure(Constraints())
        val photoPlaced = photo.measure(Constraints())
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        layout(width, height) {
            // The glyph in the middle, making room for the name as it comes.
            val named = if (showsName) weight() * progress().coerceIn(0f, 1f) else 0f
            val room = named * (SpacesBarMeasures.glyphGap.dp.toPx() + words.width)
            val glyphSide = SpacesBarMeasures.glyph.dp.toPx()
            // Its sides are uneven with a name, which stands further from the end.
            val uneven = named * (SpacesBarMeasures.itemEnd - SpacesBarMeasures.itemStart).dp.toPx()
            val middle = (width - room - uneven) / 2f
            for (glyph in listOf(litGlyph, plainGlyph)) {
                glyph.placeRelative((middle - glyph.width / 2f).roundToInt(), (height - glyph.height) / 2)
            }
            words.placeRelative((middle + glyphSide / 2 + SpacesBarMeasures.glyphGap.dp.toPx()).roundToInt(), (height - words.height) / 2)
            photoPlaced.placeRelative((width - photoPlaced.width) / 2, (height - photoPlaced.height) / 2)
            dotPlaced.placeRelative((middle + 6.5.dp.toPx()).roundToInt(), 13.5.dp.roundToPx())
        }
    }
}

/** A Space's name in the open row; the shown one's with [detail] under it, the account it shows, and the mark that a tap changes it. */
@Composable
private fun SpaceNameInBar(name: String, detail: String?) {
    val colors = NimbraTheme.colors
    val words: @Composable (Modifier) -> Unit = { modifier ->
        Text(name, style = NimbraTextStyle.SubheadMedium.style, color = colors.textPrimary, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = modifier)
    }
    if (detail == null) return words(Modifier)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f, fill = false)) {
            words(Modifier)
            // Two lines of larger text don't fit the bar; the page's title says the account too.
            if (LocalDensity.current.fontScale <= 1.3f) Text(detail, style = NimbraTextStyle.Caption.style, color = colors.textTertiary, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
        Icon(NimbraIcon.UpDown, Modifier.padding(start = 4.dp), size = 14.dp, tint = colors.textTertiary)
    }
}

/** Without Spaces: the accounts' button, a house while all of them show, the picture of the one that does. */
@Composable
private fun HomeButton(state: AppState, onPress: () -> Unit, menu: @Composable () -> Unit) {
    val colors = NimbraTheme.colors
    val label = stringResource(R.string.accounts)
    val shown = shownAccountName(state)
    val picture = shownPicture(state)
    Box(
        Modifier
            .glass(CircleShape)
            .clip(CircleShape)
            .clickable(onClick = onPress)
            .clearAndSetSemantics {
                role = Role.DropdownList
                contentDescription = label
                stateDescription = shown
            },
        contentAlignment = Alignment.Center,
    ) {
        if (picture != null) {
            AccountAvatar(picture, size = ButtonPicture)
        } else {
            Box(Modifier.fillMaxSize().padding(SpacesBarMeasures.inset.dp).background(colors.accent.copy(alpha = SpaceWash), CircleShape))
            AllAccountsGlyph(null)
        }
        menu()
    }
}

/** The account's picture in the round button. */
private val ButtonPicture = 40.dp

/** The one account shown when there are others to choose from; null while all of them show. */
private fun shownPicture(state: AppState): Account? = if (state.accountStops.size > 1 && !state.isInboxMerged) state.account else null

/** Whose mail shows: "All accounts", or the account's name. */
@Composable
internal fun shownAccountName(state: AppState): String =
    if (state.isInboxMerged) stringResource(R.string.all_accounts) else state.account?.let { state.distinctName(it) }.orEmpty()

/** "Work, 3 unread", as the switcher reads it. */
@Composable
internal fun spaceInRowName(space: Space, dot: SpaceDot?): String = when {
    dot == null -> space.name
    dot.muted -> pluralStringResource(R.plurals.spaces_item_unread_muted, dot.unread, space.name, dot.unread)
    else -> pluralStringResource(R.plurals.spaces_item_unread, dot.unread, space.name, dot.unread)
}

/** "Spaces, Work, 3 unread in others". */
@Composable
private fun spacesButtonName(state: AppState, space: Space): String {
    val others = state.spaces.sumOf { other -> state.spaceDot(other.id)?.takeIf { !it.muted }?.unread ?: 0 }
    return if (others > 0) {
        pluralStringResource(R.plurals.spaces_button_unread, others, space.name, others)
    } else {
        stringResource(R.string.spaces_button, space.name)
    }
}

// Touches

/** What the row's touches ask of the bar's host. */
private class SpacesTouches(
    val onTap: (BarTarget) -> Unit,
    val onMenu: (Int) -> Unit,
    val onMenuLeft: () -> Unit,
    /** Another Space under a sliding finger. */
    val onChange: () -> Unit,
    val hasSpaces: Boolean,
    /** Whether there are accounts to choose from. */
    val hasAccounts: Boolean,
    /** The closed button tapped. */
    val onPress: () -> Unit,
    /** The accounts come up under the finger, which then moves, at a point of the bar, and lifts. */
    val onAccounts: () -> Unit,
    val onAccountsSlide: (Offset) -> Unit,
    val onAccountsLift: () -> Unit,
)

/**
 * Every touch that starts on the Spaces, taken before the items see it: a tap, the row's scroll,
 * a slide or a hold ([BarTouch] tells which). Listened for on the whole bar, which stays where it
 * is while the Spaces grow under the finger.
 */
private suspend fun PointerInputScope.spacesGestures(
    bar: SpacesBarState,
    isRtl: Boolean,
    touches: () -> SpacesTouches,
) = awaitEachGesture {
    fun x(at: Offset) = logicalX(at.x, size.width.toFloat(), isRtl) / density
    fun y(at: Offset) = at.y / density
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    if (!bar.isOnSpaces(x(down.position))) return@awaitEachGesture
    down.consume()
    val wasOpen = bar.isOpen
    val wasFlinging = bar.press()
    val touch = BarTouch(wasOpen, bar.canScroll, x(down.position), y(down.position), hasAccounts = touches().hasAccounts)
    val velocity = VelocityTracker()
    velocity.addPosition(down.uptimeMillis, Offset(x(down.position), 0f))
    var last = down
    var isMenuShown = false
    while (true) {
        val change = if (touch.gesture == BarGesture.Tap) {
            val left = BarTouch.HoldMillis - (last.uptimeMillis - down.uptimeMillis)
            nextChange(down.id, left)
        } else {
            nextChange(down.id, null)
        }
        if (change == null) {
            // Held still: the menu of the Space under the finger; "+" has none.
            val target = if (wasOpen) bar.target(x(last.position), y(last.position)) else BarTarget.Space(bar.highlighted)
            if (touch.held() == BarGesture.Accounts) {
                touches().onAccounts()
                continue
            }
            if (target is BarTarget.Space) {
                isMenuShown = true
                touches().onMenu(target.index)
            }
            continue
        }
        // Taken away by the system: nothing is picked.
        if (!change.pressed && change.isConsumed) {
            when (touch.gesture) {
                BarGesture.Scroll -> bar.release(0f)
                BarGesture.Slide -> bar.fold()
                BarGesture.Accounts -> touches().onMenuLeft()
                else -> Unit
            }
            return@awaitEachGesture
        }
        change.consume()
        val at = change.position
        if (change.pressed) {
            val before = touch.gesture
            when (touch.moved(x(at), y(at))) {
                BarGesture.Accounts -> {
                    if (before != BarGesture.Accounts) touches().onAccounts()
                    touches().onAccountsSlide(at)
                }
                BarGesture.Scroll -> bar.drag(x(at) - x(last.position))
                BarGesture.Slide -> if (touches().hasSpaces) {
                    if (isMenuShown) {
                        isMenuShown = false
                        touches().onMenuLeft()
                    }
                    bar.slide(x(at), y(at), fromButton = !wasOpen) { touches().onChange() }
                }
                else -> Unit
            }
            velocity.addPosition(change.uptimeMillis, Offset(x(at), 0f))
            last = change
            continue
        }
        when (touch.gesture) {
            BarGesture.Tap -> when {
                !wasOpen -> touches().onPress()
                wasFlinging -> bar.release(0f)
                else -> touches().onTap(bar.target(x(at), y(at)))
            }
            BarGesture.Scroll -> bar.release(-velocity.calculateVelocity().x)
            BarGesture.Accounts -> touches().onAccountsLift()
            BarGesture.Slide -> if (touches().hasSpaces) when (val target = bar.endOfSlide()) {
                null -> Unit
                BarTarget.Away -> bar.fold()
                else -> touches().onTap(target)
            }
            BarGesture.Menu, BarGesture.None -> Unit
        }
        return@awaitEachGesture
    }
}

/** The finger's next change before anything else sees it, or null when it stays still for [millis]. */
private suspend fun AwaitPointerEventScope.nextChange(
    id: PointerId,
    millis: Long?,
): PointerInputChange? {
    while (true) {
        val event = if (millis == null) {
            awaitPointerEvent(PointerEventPass.Initial)
        } else {
            withTimeoutOrNull(millis.coerceAtLeast(1)) { awaitPointerEvent(PointerEventPass.Initial) } ?: return null
        }
        event.changes.firstOrNull { it.id == id }?.let { return it }
    }
}
