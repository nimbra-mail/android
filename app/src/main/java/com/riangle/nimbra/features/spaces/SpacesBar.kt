package com.riangle.nimbra.features.spaces

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Space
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
import com.riangle.nimbra.model.SpaceDot
import com.riangle.nimbra.model.spaceDot
import com.riangle.nimbra.model.switchSpace
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

/**
 * The phone's bottom bar with Spaces (iOS: SpacesBar): the tabs and Compose in one capsule, and
 * the Space shown as a round button beside it. Opening the button folds the tabs into a circle
 * with the open tab's icon and spreads the Spaces into a row, "+" at its end. A tap opens it; a
 * press that slides picks a Space in one movement; holding still opens a Space's menu. It has
 * the sheet and the confirm those open too. Not for an account list without Spaces: that has
 * the plain [com.riangle.nimbra.design.TabBar].
 */
@Composable
fun SpacesBar(
    model: AppModel,
    state: AppState,
    bar: SpacesBarState,
    tabs: List<TabBarItem>,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    compose: TabBarItem,
    onCompose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf<SpaceEditing?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val spaces = state.spaces
    val ids = spaces.map { it.id }
    val shown = ids.indexOf(state.activeSpace)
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
    DisposableEffect(bar) { onDispose { bar.fold() } }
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
        val geometry = remember(width) { SpacesBarGeometry(width) }
        val named = namedWidths(spaces, geometry)
        SideEffect { bar.measured(geometry, named) }

        val haptics = LocalHapticFeedback.current
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val pick: (Int) -> Unit = { index ->
            spaces.getOrNull(index)?.let { space ->
                bar.pick(index)
                if (space.id != state.activeSpace) model.switchSpace(space.id)
            }
        }
        val add: () -> Unit = {
            bar.keepOpen()
            editing = SpaceEditing.New
        }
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
                onMenuLeft = { menuFor = null },
                onChange = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) },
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
                .pointerInput(bar, isRtl) { spacesGestures(bar, isRtl) { touches } },
            content = {
                // The one place that puts Compose among the tabs: without it here they are the tabs alone.
                FoldingTabs(bar, geometry, tabs, selectedTab, onSelectTab, action = compose, onAction = onCompose)
                SpacesPill(
                    state = state,
                    bar = bar,
                    geometry = geometry,
                    named = named,
                    onPick = pick,
                    onAdd = add,
                    onMenu = { menuFor = it },
                    menu = { space ->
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
        ) { (tabsPill, spacesPill, dot), constraints ->
            val progress = bar.progress
            val tabsAt = geometry.tabs(progress)
            val spacesAt = geometry.spaces(progress)
            val tabsPlaced = tabsPill.measure(Constraints.fixed(px(tabsAt.width), constraints.maxHeight))
            val spacesPlaced = spacesPill.measure(Constraints.fixed(px(spacesAt.width), constraints.maxHeight))
            val dotPlaced = dot.measure(Constraints())
            layout(constraints.maxWidth, constraints.maxHeight) {
                tabsPlaced.placeRelative(0, 0)
                spacesPlaced.placeRelative(constraints.maxWidth - spacesPlaced.width, 0)
                dotPlaced.placeRelative(constraints.maxWidth - dotPlaced.width - 2.5.dp.roundToPx(), 0.5.dp.roundToPx())
            }
        }
    }
    SpaceEditingHost(model, state, editing, switches = true) { editing = null }
}

/** [dp] of the geometry's in whole pixels, never less than none. */
internal fun Density.px(dp: Float): Int = (dp * density).roundToInt().coerceAtLeast(0)

/** Each Space's width with its name, cut at what the row has for one. */
@Composable
internal fun namedWidths(spaces: List<Space>, geometry: SpacesBarGeometry): List<Float> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val names = spaces.map { it.name }
    return remember(names, geometry, density) {
        names.map { name ->
            val text = measurer.measure(name, NimbraTextStyle.SubheadMedium.style, maxLines = 1).size.width / density.density
            // A pixel more, so a name that just fits is not cut for the rounding.
            (text + 1f + SpacesBarMeasures.aroundName).coerceAtMost(geometry.named)
        }
    }
}

// The tabs

/**
 * The tabs, folding into the open one's icon. [action] follows them as one more item that is
 * never selected: a button, not a tab. Their names show when all of them fit, else none does.
 */
@Composable
private fun FoldingTabs(
    bar: SpacesBarState,
    geometry: SpacesBarGeometry,
    tabs: List<TabBarItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    action: TabBarItem?,
    onAction: () -> Unit,
) {
    val items = tabs + listOfNotNull(action)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val showsNames = remember(items, geometry, density) {
        geometry.showsNames(items.map { measurer.measure(it.title, NimbraTextStyle.Tab.style, maxLines = 1).size.width / density.density })
    }
    val showTabs = stringResource(R.string.show_tabs)
    Layout(
        modifier = Modifier.glass(CircleShape).selectableGroup(),
        content = {
            items.forEachIndexed { index, item ->
                val isSelected = index == selected
                val a11y = when {
                    // The circle is the open tab: it brings the others back.
                    bar.isOpen && isSelected -> Modifier
                        .clickable { bar.fold() }
                        .clearAndSetSemantics {
                            role = Role.Button
                            contentDescription = showTabs
                        }
                    bar.isOpen -> Modifier.clearAndSetSemantics { }
                    else -> Modifier
                        .clickable { if (index < tabs.size) onSelect(index) else onAction() }
                        .clearAndSetSemantics {
                            contentDescription = item.title
                            if (index < tabs.size) {
                                role = Role.Tab
                                this.selected = isSelected
                            } else {
                                role = Role.Button
                            }
                        }
                }
                FoldingTab(bar, geometry, item, isSelected, showsNames, Modifier.clip(CircleShape).then(a11y))
            }
        },
    ) { children, constraints ->
        val places = children.indices.map { geometry.tab(it, it == selected, children.size, bar.progress) }
        val placed = children.mapIndexed { index, tab -> tab.measure(Constraints.fixed(px(places[index].width), constraints.maxHeight)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placed.forEachIndexed { index, tab ->
                tab.placeRelativeWithLayer((places[index].start * density.density).roundToInt(), 0) { alpha = places[index].alpha }
            }
        }
    }
}

/** A tab: its icon over its name, or alone, on the selected one's tint; folded, its icon alone in the middle. */
@Composable
private fun FoldingTab(
    bar: SpacesBarState,
    geometry: SpacesBarGeometry,
    item: TabBarItem,
    isSelected: Boolean,
    showsName: Boolean,
    modifier: Modifier,
) {
    val colors = NimbraTheme.colors
    val background by animateColorAsState(if (isSelected) colors.surfaceSelected else Color.Transparent, label = "tab")
    val tint by animateColorAsState(if (isSelected) colors.accent else colors.textPrimary, label = "tint")
    Layout(
        modifier = modifier.drawBehind {
            val inset = SpacesBarMeasures.inset.dp.toPx()
            val side = if (bar.progress > 0f) inset * bar.progress.coerceAtMost(1f) else 0f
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
                item.icon,
                size = SpacesBarMeasures.glyph.dp,
                tint = tint,
                modifier = Modifier.graphicsLayer {
                    val scale = mix(1f, SpacesBarMeasures.foldedGlyph / SpacesBarMeasures.glyph, bar.progress.coerceIn(0f, 1f))
                    scaleX = scale
                    scaleY = scale
                },
            )
            if (showsName) {
                Text(
                    item.title,
                    style = NimbraTextStyle.Tab.style,
                    color = tint,
                    maxLines = 1,
                    modifier = Modifier.graphicsLayer { alpha = geometry.leaving(bar.progress) },
                )
            }
        },
    ) { children, constraints ->
        val glyph = children[0].measure(Constraints())
        val words = children.getOrNull(1)?.measure(Constraints())
        val between = 3.dp.roundToPx()
        val middle = (constraints.maxHeight - glyph.height) / 2f
        val top = if (words == null) middle else middle - (between + words.height) / 2f
        layout(constraints.maxWidth, constraints.maxHeight) {
            glyph.placeRelative((constraints.maxWidth - glyph.width) / 2, mix(top, middle, bar.progress.coerceIn(0f, 1f)).roundToInt())
            words?.placeRelative((constraints.maxWidth - words.width) / 2, top.roundToInt() + glyph.height + between)
        }
    }
}

// The Spaces

/** The Spaces: the shown one as the button, the row with "+" once open. */
@Composable
private fun SpacesPill(
    state: AppState,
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
    val row = remember(named, geometry, bar) { SpacesRow(named, geometry.view, bar::weight) }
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
                        SpaceInBar(state, space, index, bar, geometry, onPick, onMenu) { menu(space) }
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
            plusPlaced.placeRelative(constraints.maxWidth - plusPlaced.width, 0)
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
    onPick: (Int) -> Unit,
    onMenu: (String) -> Unit,
    menu: @Composable () -> Unit,
) {
    val isShown = space.id == state.activeSpace
    val isOpen = bar.isOpen
    val dot = state.spaceDot(space.id)
    val name = if (isOpen) spaceInRowName(space, dot) else spacesButtonName(state, space)
    val menuLabel = stringResource(R.string.more)
    val a11y = if (isOpen || isShown) {
        Modifier
            .onFocusChanged { if (it.isFocused && bar.isOpen) bar.reveal(index) }
            .combinedClickable(
                onLongClickLabel = menuLabel,
                onLongClick = { onMenu(space.id) },
                onClick = { if (bar.isOpen) onPick(index) else bar.open() },
            )
            .clearAndSetSemantics {
                contentDescription = name
                role = if (isOpen) Role.Tab else Role.Button
                if (isOpen) selected = isShown
                if (isShown && isOpen) collapse { bar.fold(); true }
                if (isShown && !isOpen) expand { bar.open(); true }
            }
    } else {
        Modifier.clearAndSetSemantics { }
    }
    Box(Modifier.clip(CircleShape).then(a11y), propagateMinConstraints = true) {
        SpaceFace(space, dot, weight = { bar.weight(index) }, progress = { bar.progress }, geometry = geometry)
        menu()
    }
}

/** A Space's glyph, its name beside it when highlighted in the open row, and its unread dot when not. */
@Composable
internal fun SpaceFace(space: Space, dot: SpaceDot?, weight: () -> Float, progress: () -> Float, geometry: SpacesBarGeometry) {
    val colors = NimbraTheme.colors
    val ink = spaceInk(spaceColor(space.color), colors.surfaceRaised, colors.isDark)
    Layout(
        content = {
            Box(Modifier.graphicsLayer { alpha = weight() }) { SpaceGlyph(space.icon, space.name, ink, SpacesBarMeasures.glyph.dp) }
            Box(Modifier.graphicsLayer { alpha = 1f - weight() }) { SpaceGlyph(space.icon, space.name, colors.textSecondary, SpacesBarMeasures.glyph.dp) }
            Text(
                space.name,
                style = NimbraTextStyle.SubheadMedium.style,
                color = colors.textPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = weight() * geometry.arriving(progress()) },
            )
            Box(Modifier.graphicsLayer { alpha = if (dot == null) 0f else (1f - weight()) * geometry.arriving(progress()) }) {
                SpaceUnreadDot(dot?.muted == true, ring = colors.bgList, size = 7.dp, stroke = 1.5.dp)
            }
        },
    ) { (lit, plain, title, unread), constraints ->
        val litGlyph = lit.measure(Constraints())
        val plainGlyph = plain.measure(Constraints())
        val words = title.measure(Constraints(maxWidth = px(geometry.named - SpacesBarMeasures.aroundName)))
        val dotPlaced = unread.measure(Constraints())
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        layout(width, height) {
            // The glyph in the middle, making room for the name as it comes.
            val named = weight() * progress().coerceIn(0f, 1f)
            val room = named * (SpacesBarMeasures.glyphGap.dp.toPx() + words.width)
            val glyphSide = SpacesBarMeasures.glyph.dp.toPx()
            // Its sides are uneven with a name, which stands further from the end.
            val uneven = named * (SpacesBarMeasures.itemEnd - SpacesBarMeasures.itemStart).dp.toPx()
            val middle = (width - room - uneven) / 2f
            for (glyph in listOf(litGlyph, plainGlyph)) {
                glyph.placeRelative((middle - glyph.width / 2f).roundToInt(), (height - glyph.height) / 2)
            }
            words.placeRelative((middle + glyphSide / 2 + SpacesBarMeasures.glyphGap.dp.toPx()).roundToInt(), (height - words.height) / 2)
            dotPlaced.placeRelative((middle + 6.5.dp.toPx()).roundToInt(), 13.5.dp.roundToPx())
        }
    }
}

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
    val touch = BarTouch(wasOpen, bar.canScroll, x(down.position), y(down.position))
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
            touch.held()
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
                else -> Unit
            }
            return@awaitEachGesture
        }
        change.consume()
        val at = change.position
        if (change.pressed) {
            when (touch.moved(x(at), y(at))) {
                BarGesture.Scroll -> bar.drag(x(at) - x(last.position))
                BarGesture.Slide -> {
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
                !wasOpen -> bar.open()
                wasFlinging -> bar.release(0f)
                else -> touches().onTap(bar.target(x(at), y(at)))
            }
            BarGesture.Scroll -> bar.release(-velocity.calculateVelocity().x)
            BarGesture.Slide -> when (val target = bar.endOfSlide()) {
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
