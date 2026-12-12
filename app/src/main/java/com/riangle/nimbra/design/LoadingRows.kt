package com.riangle.nimbra.design

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import android.animation.ValueAnimator
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Rows standing in for a list's threads while it first loads: each a thread row's shape
 * (the avatar, the sender and time, the subject, two lines of text) in quiet bars that
 * breathe. They come in after a moment, so a quick load never flashes them, and stay still
 * when the system turns animations off. [label] is what TalkBack reads ("Loading mail").
 */
@Composable
fun LoadingRows(label: String, modifier: Modifier = Modifier, count: Int = 7) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(250)
        shown.animateTo(1f, tween(350))
    }
    val animates = remember { ValueAnimator.areAnimatorsEnabled() }
    val breath by rememberInfiniteTransition(label = "loading").animateFloat(
        initialValue = 1f,
        targetValue = if (animates) 0.45f else 1f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "breath",
    )
    Column(
        modifier
            .alpha(shown.value * breath)
            .clearAndSetSemantics { contentDescription = label },
    ) {
        repeat(count) { LoadingRow(it) }
    }
}

/** One row, at the thread row's measures (a 40 dp avatar, 20 dp in, 12 dp above and below). */
@Composable
private fun LoadingRow(index: Int) {
    Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(40.dp).background(NimbraTheme.colors.surfaceHover, CircleShape))
        Column(Modifier.weight(1f).padding(top = 3.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LoadingBar(width = senders[index % senders.size], height = 12.dp)
                Spacer(Modifier.weight(1f).padding(start = 16.dp))
                LoadingBar(width = 40.dp, height = 10.dp)
            }
            LoadingBar(width = subjects[index % subjects.size], height = 11.dp)
            LoadingBar(height = 9.dp)
            LoadingBar(height = 9.dp, modifier = Modifier.padding(end = lastLines[index % lastLines.size]))
        }
    }
}

/** One bar of a placeholder: a capsule [height] tall, [width] long or as wide as it may. */
@Composable
fun LoadingBar(height: Dp, modifier: Modifier = Modifier, width: Dp? = null) {
    Box(
        modifier
            .then(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth())
            .height(height)
            .background(NimbraTheme.colors.surfaceHover, CircleShape),
    )
}

// The bars' lengths vary from row to row, as text would.
private val senders = listOf(118.dp, 92.dp, 140.dp, 104.dp, 126.dp, 86.dp, 132.dp)
private val subjects = listOf(190.dp, 230.dp, 160.dp, 210.dp, 176.dp, 240.dp, 150.dp)
private val lastLines = listOf(48.dp, 96.dp, 24.dp, 72.dp, 120.dp, 40.dp, 88.dp)

/**
 * Three lines standing in for a message's text while it loads (iOS: LoadingLines): they come
 * in after a moment and breathe, as [LoadingRows] do. [label] is what TalkBack reads.
 */
@Composable
fun LoadingLines(label: String, modifier: Modifier = Modifier) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(250)
        shown.animateTo(1f, tween(350))
    }
    val animates = remember { ValueAnimator.areAnimatorsEnabled() }
    val breath by rememberInfiniteTransition(label = "loading").animateFloat(
        initialValue = 1f,
        targetValue = if (animates) 0.45f else 1f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "breath",
    )
    Column(
        modifier.fillMaxWidth().alpha(shown.value * breath).clearAndSetSemantics { contentDescription = label },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LoadingBar(height = 11.dp)
        LoadingBar(height = 11.dp)
        LoadingBar(height = 11.dp, modifier = Modifier.padding(end = 90.dp))
    }
}
