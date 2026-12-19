package com.riangle.nimbra.features.inboxzero

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.runtime.withFrameNanos

/**
 * What moves in Inbox zero's night ([Sky]), as iOS's `NightSky`: a falling star now and then,
 * and the artwork's stars glinting one at a time, drawn over the aurora at [artwork] (its
 * frame on screen, in px). Still with animations off, and started over each time the app is
 * back in front, as the Mac rests its sky while the window is not in front. Its light is the
 * artwork's own white, as on iOS. [night]: how much of the night shows ([Daylight.stars]); the
 * stars glint less as the sun climbs.
 */
@Composable
fun NightSky(artwork: Rect, modifier: Modifier = Modifier, night: Float = 1f) {
    val still = rememberAnimationsOff()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val resumed = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val sky = remember { Sky() }
    val time = remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(still, resumed) {
        time.doubleValue = 0.0
        if (still || !resumed) return@LaunchedEffect
        val born = withFrameNanos { it }
        while (true) withFrameNanos { time.doubleValue = (it - born) / 1e9 }
    }
    Canvas(modifier.clearAndSetSemantics {}) {
        if (still) return@Canvas
        val now = time.doubleValue
        drawGlints(sky, now, artwork, night)
        drawFall(sky, now, artwork)
    }
}

/** Whether the system's animations are off (Remove animations): the sky stays still. */
@Composable
internal fun rememberAnimationsOff(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

private fun DrawScope.drawFall(sky: Sky, time: Double, artwork: Rect) {
    val (fall, streak) = sky.streak(time) ?: return
    // The night a star falls in: the band of stars above the glow, the width of the screen.
    val top = artwork.top - 140.dp.toPx()
    val height = artwork.top + artwork.height * 0.34f - top
    val origin = Offset((fall.x * size.width).toFloat(), (top + fall.y * height).toFloat())
    val unit = 1.dp.toPx()
    val head = origin + Offset((streak.headX * unit).toFloat(), (streak.headY * unit).toFloat())
    val tailEnd = origin + Offset((streak.tailX * unit).toFloat(), (streak.tailY * unit).toFloat())
    val opacity = streak.opacity.toFloat()
    // Faint along the tail, bright at the head.
    drawLine(
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.55f * opacity)), tailEnd, head),
        tailEnd, head, strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round,
    )
    drawCircle(Color.White.copy(alpha = opacity), radius = 2.5.dp.toPx(), center = head)
}

private fun DrawScope.drawGlints(sky: Sky, time: Double, artwork: Rect, night: Float) {
    if (night <= 0f) return
    for (glint in sky.glints(time)) {
        val (x, y) = Sky.stars[glint.star]
        val center = Offset(artwork.left + (x * artwork.width).toFloat(), artwork.top + (y * artwork.height).toFloat())
        val strength = glint.strength.toFloat() * night
        // A soft halo, and a four-pointed sparkle across it.
        val halo = 3.5.dp.toPx() * strength
        if (halo > 0f) {
            drawCircle(
                Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f * strength), Color.White.copy(alpha = 0f)), center, halo),
                radius = halo, center = center,
            )
        }
        val reach = 7.dp.toPx() * strength
        val line = Color.White.copy(alpha = 0.7f * strength)
        val width = 0.8.dp.toPx()
        drawLine(line, Offset(center.x - reach, center.y), Offset(center.x + reach, center.y), width, StrokeCap.Round)
        drawLine(line, Offset(center.x, center.y - reach), Offset(center.x, center.y + reach), width, StrokeCap.Round)
    }
}
