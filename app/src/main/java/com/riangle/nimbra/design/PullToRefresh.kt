package com.riangle.nimbra.design

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Pull to refresh's sizes (iOS: PullToRefresh). */
object PullToCheck {
    /** Pulled this far, letting go checks the mail; the list keeps about this much open while it does. */
    val Threshold: Dp = 88.dp

    /** The glass circle. */
    val Circle: Dp = 44.dp

    /** The check is on screen at least this long, in ms, when it is quick. */
    const val SHOWN_AT_LEAST_MS = 800L

    /** How long "Up to date" or "3 new" stays before the list slides back up, in ms. */
    const val RESULT_MS = 900L
}

/**
 * How far the list is pulled down, the space held open while checking included, for what sits
 * behind it to come down with it (Inbox zero's words).
 */
@OptIn(ExperimentalMaterial3Api::class)
val PullToRefreshState.gap: Dp get() = PullToCheck.Threshold * distanceFraction

/** Where a pull to refresh is: pulled (or at rest), checking, or saying how it went. */
private sealed interface CheckPhase {
    data object Idle : CheckPhase
    data object Checking : CheckPhase
    /** How many threads came in, when known. */
    data class Done(val new: Int?) : CheckPhase
}

/**
 * Pull to refresh, Nimbra's own in place of the system's spinner (iOS: PullToRefresh): as the
 * list is pulled down, a glass circle with the inbox glyph comes out from under the bar and a
 * ring in the brand's colors draws around it; past the point where letting go checks the mail,
 * the glyph gives a little jump and a tap is felt. Let go, the list keeps the circle in sight
 * while the ring spins ("Checking mail"), then a check mark says how it went ("Up to date",
 * "3 new") with a success tap, and the list slides back up.
 *
 * [onCheck] checks for mail and says how many threads came in (null when it cannot tell).
 * TalkBack checks with the list's "Check for new mail" action. With animations off the ring
 * does not spin.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullToCheckBox(
    onCheck: suspend () -> Int?,
    modifier: Modifier = Modifier,
    state: PullToRefreshState = rememberPullToRefreshState(),
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    var phase by remember { mutableStateOf<CheckPhase>(CheckPhase.Idle) }
    // The space held open above the list, from letting go until the result has been seen.
    var holding by remember { mutableStateOf(false) }
    val checkLabel = stringResource(R.string.check_for_new_mail)

    fun check() {
        if (phase != CheckPhase.Idle) return
        holding = true
        phase = CheckPhase.Checking
        scope.launch {
            val began = System.currentTimeMillis()
            val new = onCheck()
            // Long enough to be seen, when the check is quick.
            val left = PullToCheck.SHOWN_AT_LEAST_MS - (System.currentTimeMillis() - began)
            if (left > 0) delay(left)
            phase = CheckPhase.Done(new)
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            delay(PullToCheck.RESULT_MS)
            holding = false
            snapshotFlow { state.distanceFraction }.first { it == 0f }
            phase = CheckPhase.Idle
        }
    }

    // Pulled far enough, still held: a tap is felt once.
    val armed = phase == CheckPhase.Idle && !holding && state.distanceFraction >= 1f
    LaunchedEffect(armed) { if (armed) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }

    Box(
        modifier
            .clipToBounds()
            .pullToRefresh(isRefreshing = holding, state = state, threshold = PullToCheck.Threshold, onRefresh = ::check)
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(checkLabel) {
                        check()
                        true
                    },
                )
            },
    ) {
        Box(Modifier.offset { IntOffset(0, with(density) { state.gap.toPx() }.roundToInt()) }) {
            content()
        }
        PullIndicator(phase, state.distanceFraction, armed, Modifier.fillMaxWidth().height(state.gap))
    }
}

/** The circle, its ring and glyph, and the words under it, in the space the pull opens. */
@Composable
private fun PullIndicator(phase: CheckPhase, fraction: Float, armed: Boolean, modifier: Modifier) {
    val colors = NimbraTheme.colors
    val reduceMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    val progress = min(fraction, 1f)
    // While pulled it follows the finger; checking and closing, it fades and shrinks with the held space.
    val opacity = if (phase == CheckPhase.Idle) min(1f, fraction / 0.55f) else progress
    if (opacity <= 0f) return
    val ring by animateFloatAsState(
        targetValue = when (phase) {
            CheckPhase.Idle -> progress * 0.999f
            CheckPhase.Checking -> 0.3f
            is CheckPhase.Done -> 0.999f
        },
        animationSpec = if (phase == CheckPhase.Idle) snap() else tween(350),
        label = "ring",
    )
    val jump by animateFloatAsState(
        targetValue = if (armed && !reduceMotion) 1.18f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "jump",
    )
    Box(modifier.clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Column(
            Modifier.wrapContentHeight(unbounded = true).alpha(opacity),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(PullToCheck.Circle).scale(0.7f + 0.3f * progress).glass(), contentAlignment = Alignment.Center) {
                Ring(ring, spins = phase == CheckPhase.Checking && !reduceMotion)
                AnimatedContent(
                    targetState = phase is CheckPhase.Done,
                    transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(300)) },
                    label = "glyph",
                ) { done ->
                    Icon(if (done) NimbraIcon.Check else NimbraIcon.Inbox, Modifier.scale(jump), size = 18.dp, tint = colors.textPrimary)
                }
            }
            AnimatedContent(
                targetState = labelOf(phase, progress),
                transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(250)) },
                label = "label",
            ) { label ->
                Text(label.text(), style = NimbraTextStyle.Caption.style, color = colors.textTertiary)
            }
        }
    }
}

/** The ring in the brand's colors, drawn [length] of the way round; spinning while checking. */
@Composable
private fun Ring(length: Float, spins: Boolean) {
    val colors = NimbraTheme.colors
    val turn = if (spins) {
        val spin = rememberInfiniteTransition(label = "spin")
        spin.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "turn").value
    } else {
        0f
    }
    val brush = Brush.sweepGradient(listOf(colors.brandViolet, colors.brandOrchid, colors.brandRose, colors.brandViolet))
    Canvas(Modifier.size(PullToCheck.Circle - 6.dp).rotate(turn - 90f)) {
        drawArc(brush, startAngle = 0f, sweepAngle = 360f * length, useCenter = false, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** What the words under the circle say. */
private sealed interface PullLabel {
    data object Pull : PullLabel
    data object Release : PullLabel
    data object Checking : PullLabel
    data class New(val count: Int) : PullLabel
    data object UpToDate : PullLabel

    @Composable
    fun text(): String = when (this) {
        Pull -> stringResource(R.string.pull_to_check_mail)
        Release -> stringResource(R.string.release_to_check_mail)
        Checking -> stringResource(R.string.checking_mail)
        is New -> pluralStringResource(R.plurals.n_new, count, count)
        UpToDate -> stringResource(R.string.up_to_date)
    }
}

private fun labelOf(phase: CheckPhase, progress: Float): PullLabel = when (phase) {
    CheckPhase.Idle -> if (progress < 1f) PullLabel.Pull else PullLabel.Release
    CheckPhase.Checking -> PullLabel.Checking
    is CheckPhase.Done -> phase.new?.takeIf { it > 0 }?.let { PullLabel.New(it) } ?: PullLabel.UpToDate
}
