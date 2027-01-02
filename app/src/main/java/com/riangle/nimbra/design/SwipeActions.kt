package com.riangle.nimbra.design

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What colour a swipe button is: what it does, the same on every list. */
enum class SwipeRole {
    /** Done: out of the inbox. */
    Done,
    /** Snooze: back later. */
    Snooze,
    /** Move to trash, Delete forever. */
    Destructive,
    /** Mark as read or unread. */
    Read,
    /** Star or unstar. */
    Star;

    val tint: Color
        @Composable get() = when (this) {
            Done -> NimbraTheme.colors.accentMint
            Snooze -> NimbraTheme.colors.accentAmber
            Destructive -> NimbraTheme.colors.accentRose
            Read -> NimbraTheme.colors.accentSky
            Star -> NimbraTheme.colors.accent
        }
}

/**
 * One button behind a swiped row: a 20 dp glyph over a short label, on its role's colour, with
 * the full name for TalkBack. (iOS: SwipeAction, ported from DIA's swipe actions.)
 */
data class SwipeAction(
    val id: String,
    val icon: NimbraIcon,
    val title: String,
    val accessibilityName: String = title,
    val role: SwipeRole,
    /** It takes the row out of its list: the row slides on out the way it was swiped, then the action runs. */
    val leaves: Boolean = false,
    /** What the button, a full swipe and TalkBack's action run. */
    val run: () -> Unit,
)

/** The swipe's sizes and decisions, in dp, apart from the view so they can be tested. */
object SwipeMetrics {
    /** A button at full width, and the space between two. */
    const val BUTTON_WIDTH = 72f
    const val BUTTON_GAP = 6f
    /** From the row's content to the nearest button. */
    const val CONTENT_GAP = 12f
    /** From the row's top and bottom. */
    const val VERTICAL_INSET = 4f
    /** From the screen's edge, the list's rows running edge to edge. */
    const val EDGE_INSET = 8f

    /** How far the row moves to show [count] buttons at full width. */
    fun openDistance(count: Int, edgeInset: Float): Float =
        count * BUTTON_WIDTH + (count - 1) * BUTTON_GAP + CONTENT_GAP + edgeInset

    /** Past this, a full swipe runs the outermost action: about 60% of the row, and always well past the open row. */
    fun fullThreshold(width: Float, count: Int, edgeInset: Float): Float =
        max(width * 0.6f, openDistance(count, edgeInset) + 48f)

    /**
     * The buttons share what is out: at full width 72 and 6 apart; less out, narrower and
     * closer (down to a gap of an eighth of the width).
     */
    fun buttonSize(available: Float, count: Int): Pair<Float, Float> {
        val width = (available - (count - 1) * BUTTON_GAP) / count
        if (width >= BUTTON_GAP * 8) return width to BUTTON_GAP
        val narrow = available / (count + (count - 1) / 8f)
        return narrow to narrow / 8
    }

    /**
     * Follows the finger up to the actions (to the row's width where a full swipe runs one),
     * then rubber-bands. [count] is the buttons on the side being swiped to.
     */
    fun resisted(raw: Float, width: Float, count: Int, canFullSwipe: Boolean, edgeInset: Float): Float {
        val sign = if (raw > 0) 1f else -1f
        val distance = abs(raw)
        if (count <= 0) return sign * rubberBand(distance, width)
        val free = if (canFullSwipe) width else openDistance(count, edgeInset)
        if (distance <= free) return raw
        return sign * (free + rubberBand(distance - free, width))
    }

    /** Ever slower the further it goes, never past [dimension]. */
    fun rubberBand(distance: Float, dimension: Float): Float {
        val d = max(dimension, 1f)
        return (1 - 1 / (distance * 0.55f / d + 1)) * d
    }

    /** How far a row leaving its list slides, so its button ends [edgeInset] from both edges. */
    fun leaveDistance(width: Float, edgeInset: Float): Float = width + CONTENT_GAP - edgeInset

    /** How long a leaving row slides out, in ms, before its action runs and the list closes its place. */
    const val LEAVE_SLIDE = 200
    /** A row still listed this long after its action (it was refused) comes back, in ms. */
    const val COME_BACK = 1_000L

    /** Where a row goes when the finger lets go. */
    sealed interface Release {
        data object Close : Release
        /** Held open, the buttons showing at this offset. */
        data class Open(val offset: Float) : Release
        /** Past the full swipe's threshold: the outermost action runs. */
        data object Run : Release
    }

    /**
     * Let go past the threshold, it runs; else it opens when (with the flick's momentum, in dp
     * a second) it is past half way, and closes otherwise.
     */
    fun release(offset: Float, velocity: Float, count: Int, isPastThreshold: Boolean, edgeInset: Float): Release {
        if (isPastThreshold) return Release.Run
        val projected = offset + velocity * 0.15f
        val open = openDistance(count, edgeInset)
        if (count == 0 || offset == 0f || sign(projected) != sign(offset) || abs(projected) < open / 2) return Release.Close
        return Release.Open(if (offset > 0) open else -open)
    }
}

/**
 * A row that swipes both ways to its actions, Mail style (iOS: SwipeActionsRow). The row
 * follows the finger and the buttons grow in from the edge, their labels fading in at full
 * width; let go under half way and it springs back. A full swipe runs the outermost action.
 * One row is open at a time ([openRow]); a tap on the open row closes it. The actions are
 * TalkBack's custom actions too.
 *
 * An action that takes the row out of its list ([SwipeAction.leaves]) carries it on out the way
 * it was swiped, then runs; the list closes its place (`animateItem`). With animations off it
 * runs at once.
 *
 * [leading] runs from the leading edge in (the outermost first); [trailing] from the content
 * out (the outermost last). [announcesActions] off: the row inside offers them to TalkBack
 * itself (with its menu's), on the element TalkBack reads.
 */
@Composable
fun SwipeActionsRow(
    id: String,
    openRow: MutableState<String?>,
    leading: List<SwipeAction> = emptyList(),
    trailing: List<SwipeAction> = emptyList(),
    fullSwipeLeading: Boolean = false,
    fullSwipeTrailing: Boolean = false,
    edgeInset: Float = SwipeMetrics.EDGE_INSET,
    announcesActions: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    val reduceMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    // Positive with the leading actions out, negative with the trailing; in dp.
    val offset = remember { Animatable(0f) }
    var origin by remember { mutableFloatStateOf(0f) }
    var dragged by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var width by remember { mutableFloatStateOf(0f) }
    var isPastThreshold by remember { mutableStateOf(false) }
    // The action taking the row out of its list, from the moment it is chosen; and what is still to run.
    var leaving by remember { mutableStateOf<String?>(null) }
    val pending = remember { mutableStateOf<(() -> Unit)?>(null) }
    val stretch by animateFloatAsState(
        targetValue = if (isPastThreshold) 1f else 0f,
        animationSpec = if (reduceMotion) tween(150) else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 700f),
        label = "stretch",
    )
    val motion: AnimationSpec<Float> = if (reduceMotion) tween(200) else spring(dampingRatio = 0.85f, stiffness = 500f)

    fun actions(toward: Float) = if (toward > 0) leading else trailing
    fun canFullSwipe(toward: Float) = if (toward > 0) fullSwipeLeading else fullSwipeTrailing
    fun settle(target: Float) {
        isPastThreshold = false
        scope.launch { offset.animateTo(target, motion) }
    }
    val isMoved by remember { derivedStateOf { offset.value != 0f } }
    fun close() {
        settle(0f)
        if (openRow.value == id) openRow.value = null
    }
    fun runPending() {
        val run = pending.value
        pending.value = null
        run?.invoke()
    }
    /** Runs [action]: at once with the row springing back, or once the row is out. */
    fun take(action: SwipeAction) {
        if (leaving != null) return
        if (!action.leaves || reduceMotion) {
            close()
            action.run()
            return
        }
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        val way = if (offset.value < 0) -1 else 1
        leaving = action.id
        pending.value = action.run
        isPastThreshold = true
        if (openRow.value == id) openRow.value = null
        scope.launch { offset.animateTo(way * SwipeMetrics.leaveDistance(width, edgeInset), tween(SwipeMetrics.LEAVE_SLIDE, easing = LinearOutSlowInEasing)) }
        scope.launch {
            // Timed rather than after the slide, which waits while the app is in the background.
            delay(SwipeMetrics.LEAVE_SLIDE.toLong())
            runPending()
            delay(SwipeMetrics.COME_BACK)
            leaving = null
            settle(0f)
        }
    }
    // Gone before it was all out (another screen, scrolled away): what was chosen still happens.
    DisposableEffect(Unit) { onDispose { runPending() } }

    // Another row opened: this one closes.
    LaunchedEffect(openRow.value) {
        if (openRow.value != id && offset.value != 0f && !isDragging && leaving == null) settle(0f)
    }

    val hasActions = leading.isNotEmpty() || trailing.isNotEmpty()
    val drag = rememberDraggableState { deltaPx ->
        // The finger moves right to left on screen in a right-to-left layout's leading direction.
        val delta = (if (rtl) -deltaPx else deltaPx) / density.density
        dragged += delta
        val raw = origin + dragged
        val toward = actions(raw)
        val resisted = SwipeMetrics.resisted(raw, width, toward.size, canFullSwipe(raw), edgeInset)
        scope.launch { offset.snapTo(resisted) }
        val threshold = SwipeMetrics.fullThreshold(width, toward.size, edgeInset)
        val past = canFullSwipe(raw) && toward.isNotEmpty() && abs(resisted) >= threshold
        if (past != isPastThreshold) {
            // Once at the threshold, and again on the way back under it.
            haptics.performHapticFeedback(if (past) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentTick)
            isPastThreshold = past
        }
    }

    Box(
        modifier
            .onSizeChanged { width = it.width / density.density }
            .semantics {
                if (!announcesActions) return@semantics
                customActions = (leading + trailing).map { action ->
                    CustomAccessibilityAction(action.accessibilityName) {
                        action.run()
                        true
                    }
                }
            },
    ) {
        SwipeButtons(
            offset = { offset.value },
            stretch = { stretch },
            // A leaving row keeps only the button that takes it out.
            leading = leading.filter { leaving == null || it.id == leaving },
            trailing = trailing.filter { leaving == null || it.id == leaving },
            edgeInset = edgeInset,
            tap = ::take,
        )
        Box(
            Modifier
                .offset { IntOffset((offset.value * density.density * if (rtl) -1 else 1).roundToInt(), 0) }
                .draggable(
                    state = drag,
                    orientation = Orientation.Horizontal,
                    enabled = hasActions && leaving == null,
                    onDragStarted = {
                        isDragging = true
                        origin = offset.value
                        dragged = 0f
                        if (openRow.value != id) openRow.value = id
                    },
                    onDragStopped = { velocityPx ->
                        isDragging = false
                        // Its action was chosen: the drag this ended has no say in it.
                        if (leaving != null) return@draggable
                        val velocity = (if (rtl) -velocityPx else velocityPx) / density.density
                        val at = offset.value
                        when (val release = SwipeMetrics.release(at, velocity, actions(at).size, isPastThreshold, edgeInset)) {
                            SwipeMetrics.Release.Run -> {
                                val action = if (at < 0) trailing.lastOrNull() else leading.firstOrNull()
                                if (action != null) take(action) else close()
                            }
                            is SwipeMetrics.Release.Open -> {
                                settle(release.offset)
                                openRow.value = id
                            }
                            SwipeMetrics.Release.Close -> close()
                        }
                    },
                ),
        ) {
            content()
            // A tap on the open row closes it instead of opening the thread.
            if (isMoved) {
                Box(
                    Modifier
                        .matchParentSize()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (leaving == null) close() }
                        .clearAndSetSemantics {},
                )
            }
        }
    }
}

/** The buttons behind a row for a given [offset] and [stretch] (0 to 1 as a full swipe stretches the outermost). */
@Composable
private fun BoxScope.SwipeButtons(
    offset: () -> Float,
    stretch: () -> Float,
    leading: List<SwipeAction>,
    trailing: List<SwipeAction>,
    edgeInset: Float,
    tap: (SwipeAction) -> Unit,
) {
    // Read here, so a drag draws the buttons again at each frame and not the row over them.
    val offset = offset()
    val isLeading = offset > 0
    val actions = if (isLeading) leading else trailing
    val available = max(0f, abs(offset) - SwipeMetrics.CONTENT_GAP - edgeInset)
    if (available <= 0f || actions.isEmpty()) return
    val (width, gap) = SwipeMetrics.buttonSize(available, actions.size)
    val progress = min(max(stretch(), 0f), 1f)
    val alignment = if (isLeading) Alignment.CenterStart else Alignment.CenterEnd
    Box(
        Modifier
            .matchParentSize()
            .padding(
                start = if (isLeading) edgeInset.dp else 0.dp,
                end = if (isLeading) 0.dp else edgeInset.dp,
                top = SwipeMetrics.VERTICAL_INSET.dp,
                bottom = SwipeMetrics.VERTICAL_INSET.dp,
            ),
    ) {
        actions.forEachIndexed { index, action ->
            // 0 is the outermost, at the row's edge.
            val outer = if (isLeading) index else actions.size - 1 - index
            val own = if (outer == 0) progress else 0f
            val inset = outer * (width + gap) * (1 - progress)
            SwipeButton(
                action = action,
                width = width + (available - width) * own,
                stretch = own,
                isLeading = isLeading,
                tap = { tap(action) },
                modifier = Modifier
                    .align(alignment)
                    .padding(start = if (isLeading) inset.dp else 0.dp, end = if (isLeading) 0.dp else inset.dp),
            )
        }
    }
}

/**
 * A swipe button: a capsule (so a narrow button stays one), the icon over its Caption label in
 * On Accent, the label fading in from 56 dp to its full 72. Stretched by a full swipe, the icon
 * and label sit side by side, 20 in from the content's side.
 */
@Composable
private fun SwipeButton(action: SwipeAction, width: Float, stretch: Float, isLeading: Boolean, tap: () -> Unit, modifier: Modifier) {
    val colors = NimbraTheme.colors
    val grown = min(max(width / 36f, 0f), 1f)
    val labelShown = min(max((width - 56f) / (SwipeMetrics.BUTTON_WIDTH - 56f), 0f), 1f)
    Box(
        modifier
            .width(max(width, 0f).dp)
            .fillMaxHeight()
            .clip(CircleShape)
            .background(action.role.tint, CircleShape)
            .clickable(role = Role.Button, onClick = tap)
            .semantics { contentDescription = action.accessibilityName },
        contentAlignment = Alignment.Center,
    ) {
        // Stacked: the icon over the label, centred.
        Column(
            Modifier.alpha(1 - stretch).clearAndSetSemantics {},
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Icon(action.icon, size = 20.dp, tint = colors.onAccent, modifier = Modifier.scale(0.5f + 0.5f * grown))
            if (labelShown > 0f) {
                Text(action.title, style = NimbraTextStyle.Caption.style, color = colors.onAccent, maxLines = 1, softWrap = false, modifier = Modifier.alpha(labelShown))
            }
        }
        // Stretched: side by side, by the content.
        if (stretch > 0f) {
            Row(
                Modifier
                    .align(if (isLeading) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 20.dp)
                    .alpha(stretch)
                    .clearAndSetSemantics {},
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(action.icon, size = 20.dp, tint = colors.onAccent)
                Text(action.title, style = NimbraTextStyle.Footnote.style, color = colors.onAccent, maxLines = 1, softWrap = false)
            }
        }
    }
}
