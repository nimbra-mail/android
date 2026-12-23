package com.riangle.nimbra.design

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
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
    val resolver = LocalContext.current.contentResolver
    val animates = remember(resolver) {
        android.provider.Settings.Global.getFloat(resolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    Box(modifier.size(size).clearAndSetSemantics {}) {
        // On whether there is a picture, not on the image itself.
        Crossfade(targetState = image != null, animationSpec = if (animates) tween(200) else snap(), label = "avatar") { pictured ->
            val picture = image
            if (pictured && picture != null) {
                // The picture with no tone behind it; a logo with clear parts sits on white, as it was drawn to.
                Image(
                    bitmap = picture,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(size)
                        .clip(CircleShape)
                        .background(colors.onAccent, CircleShape)
                        .border(size / 28, colors.onAccent.copy(alpha = 0.18f), CircleShape),
                )
            } else {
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
        }
    }
}
