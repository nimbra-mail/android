package com.riangle.nimbra.features.spaces

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Space
import com.riangle.nimbra.design.HomeItem
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SpaceWash
import com.riangle.nimbra.design.glass
import com.riangle.nimbra.design.spaceColor
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.removeSpace
import com.riangle.nimbra.model.spaceDot
import com.riangle.nimbra.model.switchSpace
import kotlin.math.roundToInt

/** The switcher's height, and the room the band takes above what it floats over (with its gap). */
val SpaceSwitcherHeight = SpacesBarMeasures.height.dp
val SpaceSwitcherGap = 12.dp

/** What the Spaces UI shows over the screen: the New Space sheet, a Space's sheet, the delete confirm. */
sealed interface SpaceEditing {
    data object New : SpaceEditing
    /** A new one, with an account of another Space to go there. */
    data class NewWith(val accountId: String) : SpaceEditing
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
        is SpaceEditing.NewWith -> SpaceSheet(model, state, spaceId = null, switches = switches, moves = listOf(editing.accountId), onDone = onDone)
        is SpaceEditing.Edit -> SpaceSheet(model, state, spaceId = editing.spaceId, switches = false, onDone = onDone)
        is SpaceEditing.Delete -> {
            val space = state.spaces.firstOrNull { it.id == editing.spaceId }
            if (space == null) {
                LaunchedEffect(Unit) { onDone() }
            } else {
                // Its accounts go to the first Space left, or Home (every account) after the last.
                val first = state.spaces.firstOrNull { it.id != space.id }
                SpaceDeleteDialog(space.name, first?.name ?: stringResource(R.string.spaces_home), onConfirm = {
                    model.removeSpace(space.id)
                    onDone()
                }, onDismiss = onDone)
            }
        }
    }
}

/**
 * The Spaces' row where it is always open (18 · Spaces · Mailboxes), looking and working as the
 * open row of the phone's bar ([SpacesBar]): the shown one with its name on its colour's wash,
 * which slides from one to the next, the others by their glyph, "+" fixed at the end. A drag
 * scrolls a row that overflows, by finger or wheel, and otherwise picks the Space it ends on.
 * Without Spaces, Home and "+", Home's long press doing nothing. Each item is a tab TalkBack
 * names ("Work, 3 unread"), selected as its state; a long press opens its menu ([menu]).
 */
@Composable
fun SpaceSwitcher(
    state: AppState,
    onSwitch: (String) -> Unit,
    onNew: () -> Unit,
    menu: @Composable (space: Space, dismiss: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val newLabel = stringResource(R.string.spaces_new)
    val colors = NimbraTheme.colors
    BoxWithConstraints(modifier.height(SpaceSwitcherHeight).glass(CircleShape)) {
        val geometry = remember(maxWidth) { SpacesBarGeometry.ofRow(maxWidth.value) }
        var slidOn by remember { mutableStateOf<BarTarget?>(null) }
        if (state.spaces.isEmpty()) {
            val home = stringResource(R.string.spaces_home_a11y)
            // Not a control: Home does nothing until there are Spaces.
            Box(Modifier.align(Alignment.CenterStart).padding(start = SpacesBarMeasures.inset.dp).semantics { contentDescription = home }) { HomeItem() }
        } else {
            OpenRow(state, geometry, slidOn, { slidOn = it }, onSwitch, onNew, menu)
        }
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = SpacesBarMeasures.inset.dp)
                .size(SpacesBarMeasures.item.dp, SpaceSwitcherHeight)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onNew)
                .semantics { contentDescription = newLabel },
            contentAlignment = Alignment.Center,
        ) {
            Icon(NimbraIcon.Plus, size = SpacesBarMeasures.glyph.dp, tint = if (slidOn == BarTarget.Add) colors.accent else colors.textSecondary)
        }
    }
}

/** The Spaces, up to "+": [slidOn] is what a finger sliding along them is on. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OpenRow(
    state: AppState,
    geometry: SpacesBarGeometry,
    slidOn: BarTarget?,
    onSlide: (BarTarget?) -> Unit,
    onSwitch: (String) -> Unit,
    onNew: () -> Unit,
    menu: @Composable (space: Space, dismiss: () -> Unit) -> Unit,
) {
    val spaces = state.spaces
    val density = LocalDensity.current.density
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptics = LocalHapticFeedback.current
    val scroll = rememberScrollState()
    var menuFor by remember { mutableStateOf<String?>(null) }
    // Picked, and highlighted until it is shown; given back when a switch fails (its alert is up).
    var picked by remember(state.activeSpace, state.alert) { mutableStateOf<String?>(null) }
    val shown = spaces.indexOfFirst { it.id == (picked ?: state.activeSpace) }.coerceAtLeast(0)
    val highlighted = (slidOn as? BarTarget.Space)?.index?.takeIf { it in spaces.indices } ?: shown
    val named = namedWidths(spaces, geometry)
    // One spring for all of them, so what one gives up the next takes.
    val weights = spaces.mapIndexed { index, space ->
        key(space.id) { animateFloatAsState(if (index == highlighted) 1f else 0f, Highlight, label = "space") }
    }
    val weight: (Int) -> Float = { weights.getOrNull(it)?.value ?: 0f }
    val row = SpacesRow(named, geometry.view, addAtEnd = true, weight)
    val settled = SpacesRow(named, geometry.view, addAtEnd = true) { if (it == highlighted) 1f else 0f }
    LaunchedEffect(shown, spaces.size, geometry) {
        val goal = (settled.centered(shown) * density).roundToInt()
        if (goal != scroll.value) scroll.animateScrollTo(goal)
    }
    val pick: (Int) -> Unit = { index ->
        spaces.getOrNull(index)?.takeIf { it.id != state.activeSpace }?.let {
            picked = it.id
            onSwitch(it.id)
        }
    }
    // A long name under the finger can take the row past its room: the slide goes on.
    val slides = slidOn != null || settled.maxScroll == 0f
    val slide by rememberUpdatedState(
        SwitcherSlide(
            target = { x, y -> geometry.target(SpacesBarGeometry.rowStart + x, y, settled, scroll = 0f) },
            on = { target ->
                if (target != slidOn) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onSlide(target)
            },
            end = { target ->
                onSlide(null)
                when (target) {
                    is BarTarget.Space -> pick(target.index)
                    BarTarget.Add -> onNew()
                    BarTarget.Away, null -> Unit
                }
            },
        ),
    )
    val tints = spaces.map { spaceColor(it.color) }
    Box(
        Modifier
            .fillMaxSize()
            .then(if (slides) Modifier.pointerInput(isRtl) { slidesAlong(isRtl) { slide } } else Modifier),
    ) {
        Layout(
            modifier = Modifier
                .width(geometry.view.dp)
                .fillMaxHeight()
                .fadesAtEnds(
                    fades = { scroll.maxValue > 0 },
                    before = { scroll.value > 3 * density },
                    after = { scroll.value < scroll.maxValue - 3 * density },
                    isRtl = isRtl,
                )
                .horizontalScroll(scroll, enabled = !slides)
                .selectableGroup(),
            content = {
                Box(
                    Modifier.drawBehind {
                        drawRoundRect(blended(tints, weight).copy(alpha = SpaceWash), cornerRadius = CornerRadius(size.height / 2))
                    },
                )
                spaces.forEachIndexed { index, space ->
                    key(space.id) {
                        val isShown = space.id == state.activeSpace
                        val dot = state.spaceDot(space.id)
                        val name = spaceInRowName(space, dot)
                        val menuLabel = stringResource(R.string.more)
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .combinedClickable(
                                    role = Role.Tab,
                                    onLongClickLabel = menuLabel,
                                    onLongClick = { menuFor = space.id },
                                    onClick = { pick(index) },
                                )
                                .clearAndSetSemantics {
                                    role = Role.Tab
                                    selected = isShown
                                    contentDescription = name
                                },
                            propagateMinConstraints = true,
                        ) {
                            SpaceFace(space, dot, weight = { weight(index) }, progress = { 1f }, geometry = geometry)
                            if (menuFor == space.id) menu(space) { menuFor = null }
                        }
                    }
                }
            },
        ) { children, constraints ->
            val inset = SpacesBarMeasures.inset
            val height = constraints.maxHeight
            val wash = geometry.highlight(row, weight, scroll = 0f, progress = 1f)
            val washPlaced = children[0].measure(Constraints.fixed(px(wash.width), px(SpacesBarMeasures.height - inset * 2)))
            val placed = spaces.indices.map { children[it + 1].measure(Constraints.fixed(px(row.width(it)), height)) }
            layout(px(geometry.view + row.maxScroll), height) {
                washPlaced.placeRelative(px(wash.start), px(inset))
                placed.forEachIndexed { index, item -> item.placeRelative(px(row.start(index)), 0) }
            }
        }
    }
}

/** The highlight's move from one Space to the next, as in the phone's bar. */
private val Highlight = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 500f)

/** What a slide along the row asks of it. */
private class SwitcherSlide(
    val target: (x: Float, y: Float) -> BarTarget,
    val on: (BarTarget) -> Unit,
    val end: (BarTarget?) -> Unit,
)

/** A finger moving sideways along a row that fits: the Space under it, picked as it lifts. */
private suspend fun PointerInputScope.slidesAlong(isRtl: Boolean, slide: () -> SwitcherSlide) {
    var last: BarTarget? = null
    detectHorizontalDragGestures(
        onDragStart = { last = null },
        onDragEnd = { slide().end(last) },
        onDragCancel = { slide().end(null) },
    ) { change, _ ->
        change.consume()
        val x = logicalX(change.position.x, size.width.toFloat(), isRtl) / density
        slide().target(x, change.position.y / density).let {
            last = it
            slide().on(it)
        }
    }
}
