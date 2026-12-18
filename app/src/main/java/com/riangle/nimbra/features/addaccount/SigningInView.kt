package com.riangle.nimbra.features.addaccount

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme

/**
 * What the add-account sheet shows in place of the form once Sign in is tapped (iOS:
 * SigningInView): the app's icon in a turning ring of the accent over Welcome's glow, the
 * [email], and what Nimbra is doing (checking the password or the API token, then loading
 * the mail once [isLoadingMail]) until the inbox is up and the sheet closes. A refusal brings
 * the form back with its notice. With animations off, the ring pulses instead of turning.
 */
@Composable
fun SigningInView(email: String, isLoadingMail: Boolean, usesToken: Boolean, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    val reduceMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    val arrival = remember { Animatable(0f) }
    LaunchedEffect(Unit) { arrival.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
    val motion = rememberInfiniteTransition(label = "signing in")
    val angle = motion.animateFloat(
        0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "turn",
    )
    val breath = motion.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow",
    )
    val pulse = motion.animateFloat(
        1f, 0.5f, infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse",
    )
    val density = LocalDensity.current
    val glowRadius = with(density) { GlowRadius.toPx() }
    val rise = with(density) { 6.dp.roundToPx() }

    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp)
            .graphicsLayer { alpha = arrival.value },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.fillMaxWidth().height(200.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            // Welcome's soft sky, breathing.
            Box(
                Modifier
                    .requiredSize(GlowSize)
                    .graphicsLayer {
                        val scale = if (reduceMotion) 0.94f else 0.94f + 0.14f * breath.value
                        scaleX = scale
                        scaleY = scale
                    }
                    .blur(30.dp)
                    .background(
                        Brush.radialGradient(
                            0f to colors.accent.copy(alpha = 0.32f),
                            0.5f to colors.accentRose.copy(alpha = 0.10f),
                            1f to Color.Transparent,
                            radius = glowRadius,
                        ),
                    ),
            )
            Canvas(
                Modifier
                    .size(RingSize)
                    .graphicsLayer { alpha = if (reduceMotion) pulse.value else 1f },
            ) {
                val stroke = RingWidth.toPx()
                val inset = stroke / 2
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val topLeft = Offset(inset, inset)
                drawCircle(colors.borderSubtle, radius = (size.minDimension - stroke) / 2, style = Stroke(stroke))
                rotate(if (reduceMotion) 0f else angle.value) {
                    // 72% of the circle, fading in from nothing to the accent.
                    drawArc(
                        Brush.sweepGradient(
                            0f to colors.accent.copy(alpha = 0f),
                            0.36f to colors.accent.copy(alpha = 0.6f),
                            ArcShare to colors.accent,
                            1f to colors.accent,
                        ),
                        startAngle = 0f,
                        sweepAngle = 360f * ArcShare,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
            }
            Image(
                painterResource(R.drawable.app_icon_preview),
                contentDescription = null,
                modifier = Modifier
                    .size(88.dp)
                    .graphicsLayer {
                        val scale = 0.86f + 0.14f * arrival.value
                        scaleX = scale
                        scaleY = scale
                    },
            )
        }

        Column(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                email,
                style = NimbraTextStyle.Headline.style,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            AnimatedContent(
                targetState = isLoadingMail,
                transitionSpec = {
                    (fadeIn(tween(350)) + slideInVertically(tween(350)) { rise })
                        .togetherWith(fadeOut(tween(350)) + slideOutVertically(tween(350)) { -rise })
                },
                label = "status",
            ) { loading ->
                Text(
                    stringResource(
                        when {
                            loading -> R.string.first_sync_mail
                            usesToken -> R.string.imap_checking_token
                            else -> R.string.imap_checking_password
                        },
                    ),
                    style = NimbraTextStyle.Subhead.style,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private val RingSize = 124.dp
private val RingWidth = 3.dp
private val GlowSize = 320.dp
private val GlowRadius = 150.dp

/** How much of the circle the turning arc covers. */
private const val ArcShare = 0.72f
