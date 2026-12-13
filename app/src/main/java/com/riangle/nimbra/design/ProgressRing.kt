package com.riangle.nimbra.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R

/**
 * How much of something has gone, as a ring (Figma: Action queue · Toast, the ring before
 * "Moving 600 to Receipts"; iOS: ProgressRing): the accent over a faint track, filling
 * clockwise from the top. TalkBack reads the percentage.
 */
@Composable
fun ProgressRing(progress: Float, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    val colors = NimbraTheme.colors
    val shown = progress.coerceIn(0f, 1f)
    // A sliver at first, so the ring shows it has started.
    val sweep by animateFloatAsState(maxOf(shown, ProgressLeast), tween(300), label = "progress")
    val label = stringResource(R.string.progress)
    Canvas(
        modifier
            .size(size)
            .padding(ProgressLineWidth / 2)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
            },
    ) {
        val stroke = ProgressLineWidth.toPx()
        drawCircle(colors.borderStrong, style = Stroke(stroke))
        drawArc(colors.accent, startAngle = -90f, sweepAngle = 360f * sweep, useCenter = false, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

private val ProgressLineWidth = 2.dp
private const val ProgressLeast = 0.08f
