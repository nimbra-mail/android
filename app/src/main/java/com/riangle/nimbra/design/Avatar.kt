package com.riangle.nimbra.design

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riangle.nimbra.model.initials
import com.riangle.nimbra.model.show

/**
 * A person's initials on their tone's gradient, as the desktop and iOS draw them, until their
 * picture ([image]) arrives; then the picture alone, crossfading in (no fade when the system's
 * animations are off). The kit's hairline ring (white at 18%) over both. Decorative: the name
 * beside it is what is read. [initialsSize] keeps the initials at a size of their own (the
 * header's account). The colour picked for [colorAddress], if one was, takes the tone's place.
 */
@Composable
fun Avatar(
    name: String,
    address: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    initialsSize: Float? = null,
    image: ImageBitmap? = null,
    colorAddress: String = address,
) {
    val colors = NimbraTheme.colors
    val key = address.ifEmpty { name }
    val picked = LocalAvatarColors.current
    LaunchedEffect(picked, colorAddress) { picked?.show(colorAddress) }
    val color = engineColor(picked?.of(colorAddress))
    // Only a picture that comes once the letters are drawn fades in: most are there at first, or
    // never come, and a list draws an avatar for every row scrolled by.
    val lettersFirst = remember { image == null }
    Box(modifier.size(size).clearAndSetSemantics {}) {
        val fade = if (lettersFirst && image != null) fadeIn() else null
        val covered by remember(fade) { derivedStateOf { fade == null || fade.value >= 1f } }
        if (image == null || !covered) {
            Box(
                Modifier
                    .size(size)
                    .background(color?.let(::pickedGradient) ?: Tone.of(key).gradient, CircleShape)
                    .border(size / 28, colors.onAccent.copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initials(name, address),
                    style = NimbraTextStyle.Sender.style.merge(
                        (initialsSize ?: (size.value * 0.36f)).let { TextStyle(fontSize = it.sp, letterSpacing = 0.sp, lineHeight = it.sp) },
                    ),
                    color = colors.onAccent,
                )
            }
        }
        if (image != null) {
            // The picture with no tone behind it; a logo with clear parts sits on white, as it was drawn to.
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .then(if (fade == null) Modifier else Modifier.graphicsLayer { alpha = fade.value })
                    .size(size)
                    .clip(CircleShape)
                    .background(colors.onAccent, CircleShape)
                    .border(size / 28, colors.onAccent.copy(alpha = 0.18f), CircleShape),
            )
        }
    }
}

/** From nothing to whole once, or at once where the phone's animations are off. */
@Composable
private fun fadeIn(): State<Float> {
    val resolver = LocalContext.current.contentResolver
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        val animates = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        if (animates) shown.animateTo(1f, tween(200)) else shown.snapTo(1f)
    }
    return shown.asState()
}
