package com.riangle.nimbra.features.spaces

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The folding bar as it moves: how far it is open, how far its row is scrolled and which Space
 * is highlighted. Layout and drawing read these, so a frame of the animation recomposes nothing;
 * only [isOpen], which changes what TalkBack finds, is read by composition. Every movement can be
 * taken over by the next one where it is. With the system's animations off they jump.
 */
@Stable
class SpacesBarState(private val scope: CoroutineScope) {
    /** Whether the row is open, or opening. */
    var isOpen by mutableStateOf(false)
        private set

    /** Whether a sliding finger is on "+". */
    var isOnAdd by mutableStateOf(false)
        private set

    private val opening = Animatable(0f, visibilityThreshold = 0.001f)

    /** 0 the button, 1 the open row; a little past either as it springs. */
    val progress: Float get() = opening.value

    /** The row's scroll, in dp. */
    var scroll by mutableFloatStateOf(0f)
        private set

    /** The Space highlighted: the one shown, or the one a finger is over. */
    var highlighted by mutableIntStateOf(0)
        private set

    // The highlight moves from where it was (which can be between two Spaces) to [highlighted].
    private var from by mutableStateOf(listOf<Float>())
    private var moved by mutableFloatStateOf(1f)

    private var geometry = SpacesBarGeometry(0f)
    private var named = listOf<Float>()
    /** The Space the bar goes back to when nothing is picked. */
    private var shown = 0

    private var foldJob: Job? = null
    private var highlightJob: Job? = null
    private var scrollJob: Job? = null
    private var slideJob: Job? = null
    private var finger by mutableStateOf(0f to 0f)
    private var isAddReached = false
    private var isEdgeReached = false
    private var isFlinging = false

    /** How much [index] is the highlighted one, 0 to 1. */
    fun weight(index: Int): Float = mix(from.getOrElse(index) { 0f }, if (index == highlighted) 1f else 0f, moved)

    /** The row once the highlight has arrived: what a finger is over does not depend on the animation. */
    private val settled: SpacesRow get() = SpacesRow(named, geometry.view) { if (it == highlighted) 1f else 0f }

    val canScroll: Boolean get() = settled.maxScroll > 0f

    /** The bar's measures, after it is composed with them. */
    internal fun measured(geometry: SpacesBarGeometry, named: List<Float>) {
        this.geometry = geometry
        this.named = named
    }

    /** Other Spaces, or in another order: [index] is the one shown, with no animation. */
    internal fun reset(index: Int) {
        slideJob?.cancel()
        slideJob = null
        isOnAdd = false
        highlightJob?.cancel()
        shown = index.coerceAtLeast(0)
        highlighted = shown
        from = emptyList()
        moved = 1f
    }

    /** The Space shown is now [index]: the highlight goes there, and the row brings it into view. */
    internal fun show(index: Int) {
        if (index < 0) return
        shown = index
        if (slideJob != null) return
        highlight(index)
        if (isOpen) reveal(index)
    }

    /** The second tap of a double tap on the button lands on the row it opened: it is not one on "+" or a menu. */
    internal var isSettled = true
        private set
    private var settleJob: Job? = null

    fun open() {
        foldJob?.cancel()
        if (!isOpen) {
            isSettled = false
            settleJob?.cancel()
            settleJob = scope.launch {
                delay(DoubleTap)
                isSettled = true
            }
            stopScroll()
            scroll = settled.centered(highlighted)
        }
        isOpen = true
        springTo(1f)
    }

    /** Folds back to the button, on the Space shown (or the one just picked). */
    fun fold() {
        foldJob?.cancel()
        endSlide()
        highlight(shown)
        if (!isOpen && progress == 0f) return
        isOpen = false
        springTo(0f)
    }

    /** Folds once the picked Space has been seen in the row. */
    internal fun foldSoon() {
        foldJob?.cancel()
        foldJob = scope.launch {
            delay(FoldDelay)
            fold()
        }
    }

    internal val isFoldingSoon: Boolean get() = foldJob?.isActive == true

    /** Stays open: a finger is on the row, or its menu or sheet is up. */
    internal fun keepOpen() {
        foldJob?.cancel()
    }

    /** The back gesture under way ([by], 0 to 1) starts to fold it. */
    internal fun peek(by: Float) {
        scope.launch { opening.snapTo(1f - by * PeekDepth) }
    }

    /** The back gesture was given up. */
    internal fun unpeek() {
        if (isOpen) springTo(1f)
    }

    /** [index] picked: highlighted and in view, then the bar folds; at once for the one shown. */
    internal fun pick(index: Int) {
        endSlide()
        val isShown = index == shown
        shown = index
        highlight(index)
        reveal(index)
        if (isShown) fold() else foldSoon()
    }

    /** The row glides until [index] is in view. */
    internal fun reveal(index: Int) {
        glide(settled.centered(index))
    }

    private fun glide(goal: Float) {
        stopScroll()
        scrollJob = scope.launch { animate(scroll, goal, animationSpec = Glide) { value, _ -> scroll = value } }
    }

    /** TalkBack's scroll, in dp: whether there was any left. */
    internal fun scrollBy(amount: Float): Boolean {
        val goal = settled.clamp(scroll + amount)
        if (goal == scroll) return false
        stopScroll()
        scroll = goal
        return true
    }

    internal val maxScroll: Float get() = settled.maxScroll

    // A finger on the row

    /** A finger down: the row stops where it is. Whether it was coasting, so this is no tap. */
    internal fun press(): Boolean {
        val wasFlinging = isFlinging
        foldJob?.cancel()
        stopScroll()
        return wasFlinging
    }

    /** The row follows the finger, giving way less past its ends. */
    internal fun drag(by: Float) {
        val isOut = scroll < 0f || scroll > maxScroll
        scroll = stretched(scroll - by * if (isOut) OutsideDrag else 1f)
    }

    /** No further past an end than the row stretches. */
    private fun stretched(value: Float): Float =
        value.coerceIn(-SpacesBarMeasures.stretch, maxScroll + SpacesBarMeasures.stretch)

    /** Let go at [velocity] (dp a second): it coasts, and springs back from an end. */
    internal fun release(velocity: Float) {
        stopScroll()
        isFlinging = abs(velocity) > SlowFling
        scrollJob = scope.launch {
            val coasting = AnimationState(scroll, initialVelocity = velocity)
            if (scroll == settled.clamp(scroll)) {
                coasting.animateDecay(exponentialDecay(frictionMultiplier = CoastFriction)) {
                    scroll = stretched(value)
                    if (abs(this.velocity) < SlowFling) isFlinging = false
                    if (value != settled.clamp(value)) cancelAnimation()
                }
            }
            isFlinging = false
            val end = settled.clamp(scroll)
            if (scroll == end) return@launch
            animate(scroll, end, coasting.velocity, Glide) { value, _ ->
                scroll = stretched(value)
            }
        }
    }

    /**
     * A sliding finger at [x], [y]: the Space under it is highlighted, [onChange] called for each
     * new one, and the row scrolls by itself near its ends. From the button ([fromButton]) the
     * finger starts where "+" and the row's end come, which count only once it has been off them.
     */
    internal fun slide(x: Float, y: Float, fromButton: Boolean, onChange: () -> Unit) {
        finger = x to y
        if (slideJob != null) return
        isAddReached = !fromButton
        isEdgeReached = !fromButton
        open()
        stopScroll()
        slideJob = scope.launch {
            var last = 0L
            while (isActive) {
                val seen = finger
                val now = withFrameNanos { it }
                val seconds = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
                if (!geometry.isAtButton(finger.first)) isEdgeReached = true
                val scrolls = progress > EdgeScrollFrom && isEdgeReached
                val speed = if (scrolls) geometry.edgeSpeed(finger.first, scroll, maxScroll) else 0f
                if (speed != 0f) {
                    stopScroll()
                    scroll = settled.clamp(scroll + speed * seconds)
                }
                if (progress > PickFrom && follow()) onChange()
                // Nothing moves while the finger rests: no frames until it does.
                if (speed == 0f && !opening.isRunning) {
                    snapshotFlow { finger }.first { it != seen }
                    last = 0L
                }
            }
        }
    }

    /** Highlights what the finger is over. Whether that is something else than before. */
    private fun follow(): Boolean {
        val before = highlighted to isOnAdd
        when (val target = target(finger.first, finger.second)) {
            is BarTarget.Space -> {
                isAddReached = true
                isOnAdd = false
                val isNew = target.index != highlighted
                highlight(target.index)
                // Until the row scrolls by itself, one cut off at the end the slide starts from comes in whole.
                if (isNew && !isEdgeReached && !geometry.leads) glide(settled.showingEnd(target.index, scroll))
            }
            BarTarget.Add -> if (isAddReached) {
                isOnAdd = true
                highlight(shown)
            }
            BarTarget.Away -> {
                isOnAdd = false
                highlight(shown)
            }
        }
        return before != highlighted to isOnAdd
    }

    /** The slide let go: what it was on, or null when the row had not opened yet and stays open. */
    internal fun endOfSlide(): BarTarget? {
        if (progress <= PickFrom) {
            endSlide()
            return null
        }
        follow()
        val target = when {
            isOnAdd -> BarTarget.Add
            target(finger.first, finger.second) == BarTarget.Away -> BarTarget.Away
            else -> BarTarget.Space(highlighted)
        }
        endSlide()
        return target
    }

    internal fun target(x: Float, y: Float): BarTarget = geometry.target(x, y, settled, scroll)

    /** Whether [x] is on the Spaces, not the tabs, as the bar is now. */
    internal fun isOnSpaces(x: Float): Boolean = geometry.isOnSpaces(x, progress)

    private fun endSlide() {
        slideJob?.cancel()
        slideJob = null
        isOnAdd = false
    }

    private fun highlight(index: Int) {
        if (index == highlighted || index !in named.indices) return
        from = named.indices.map(::weight)
        moved = 0f
        highlighted = index
        highlightJob?.cancel()
        highlightJob = scope.launch { animate(0f, 1f, animationSpec = Glide) { value, _ -> moved = value } }
    }

    private fun springTo(to: Float) {
        scope.launch { opening.animateTo(to, Opening) }
    }

    private fun stopScroll() {
        scrollJob?.cancel()
        scrollJob = null
        isFlinging = false
    }

    private companion object {
        /** A response of 0.36 s, damped 0.72 (iOS's spring). */
        val Opening = spring(dampingRatio = 0.72f, stiffness = 305f, visibilityThreshold = 0.001f)
        val Glide = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 500f, visibilityThreshold = 0.001f)
        const val FoldDelay = 400L
        /** Android's double tap, at the longest. */
        const val DoubleTap = 400L
        /** How far back's gesture folds the bar before it is let go. */
        const val PeekDepth = 0.35f
        const val OutsideDrag = 0.35f
        const val CoastFriction = 1.1f
        /** Slower than this (dp a second), a tap on the coasting row is a tap. */
        const val SlowFling = 40f
        /** How open the row is before a slide highlights, and before it scrolls by itself. */
        const val PickFrom = 0.6f
        const val EdgeScrollFrom = 0.9f
    }
}

@Composable
fun rememberSpacesBarState(): SpacesBarState {
    val scope = rememberCoroutineScope()
    return remember(scope) { SpacesBarState(scope) }
}

/**
 * On the page above the bar: touching it folds the open bar. A scroll goes on as if the bar had
 * been closed; a tap only folds, and opens nothing under it.
 */
fun Modifier.foldsSpaces(bar: SpacesBarState): Modifier = pointerInput(bar) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (!bar.isOpen) return@awaitEachGesture
        bar.fold()
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
            if (!change.pressed) {
                change.consume()
                break
            }
        }
    }
}
