package com.riangle.nimbra.design

import android.animation.ValueAnimator
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * The card over the tab bar while an account's mail comes down for the first time (the Mac's
 * update card, `bar_card`): [text] in Footnote, and under it a bar with no end it knows, whose
 * piece slides there and back. TalkBack reads it as one indeterminate progress, as it comes;
 * it never takes focus. With animations off the piece stays still in the middle.
 */
@Composable
fun FirstSyncCard(text: String, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .shadow(16.dp, shape, ambientColor = colors.scrim, spotColor = colors.scrim)
            .clip(shape)
            .background(colors.surfaceRaised, shape)
            .border(1.dp, colors.borderStrong, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .clearAndSetSemantics {
                contentDescription = text
                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                liveRegion = LiveRegionMode.Polite
            },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text,
            style = NimbraTextStyle.Footnote.style,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        SlidingBar()
    }
}

/**
 * A 4 dp track in surface/hover with a piece 30% of it wide, in the brand's fill, going from
 * the start to the end and back every 1.1 s, easing at each end.
 */
@Composable
private fun SlidingBar() {
    val animates = remember { ValueAnimator.areAnimatorsEnabled() }
    // Where the piece is, 0 at the start and 1 at the end; read when drawn, so the bar moves
    // without composing again.
    val at: () -> Float = if (animates) {
        val round = rememberInfiniteTransition(label = "first sync").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(BarRoundMs, easing = LinearEasing), RepeatMode.Restart),
            label = "round",
        )
        // There and back over one round: 0, 1, 0.
        val there: () -> Float = { EaseInOut.transform(1f - abs(2f * round.value - 1f)) }
        there
    } else {
        val still: () -> Float = { 0.5f }
        still
    }
    val colors = NimbraTheme.colors
    Box(
        Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(CircleShape)
            .background(colors.surfaceHover)
            .drawBehind {
                val piece = Size(size.width * BarPiece, size.height)
                translate(left = size.width * (1f - BarPiece) * at()) {
                    drawRoundRect(Brand.barFill(colors, piece.width), size = piece, cornerRadius = CornerRadius(size.height / 2))
                }
            },
    )
}

/** How much of the track the moving piece covers. */
private const val BarPiece = 0.3f

/** One round there and back, as the Mac's. */
private const val BarRoundMs = 1100
