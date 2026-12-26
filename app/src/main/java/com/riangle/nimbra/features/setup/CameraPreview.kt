package com.riangle.nimbra.features.setup

import androidx.compose.foundation.AndroidExternalSurface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.core.content.ContextCompat
import kotlinx.coroutines.awaitCancellation
import kotlin.math.ceil

/**
 * What the camera sees, filling the space and cut at its edges, and the QR codes in it
 * ([onCode]). On only while it is on screen. [onUnavailable] when there is no camera to use.
 */
@Composable
fun CameraPreview(onCode: (String) -> Unit, onUnavailable: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lens = remember { CodeLens.of(context) }
    val code by rememberUpdatedState(onCode)
    val unavailable by rememberUpdatedState(onUnavailable)
    if (lens == null) {
        LaunchedEffect(Unit) { unavailable() }
        return
    }
    // Read again when the screen turns: the system turns the picture, its shape turns here.
    val configuration = LocalConfiguration.current
    val sideways = remember(configuration) { lens.isSideways(ContextCompat.getDisplayOrDefault(context).rotation * 90) }
    val shape = if (sideways) IntSize(lens.size.height, lens.size.width) else IntSize(lens.size.width, lens.size.height)
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidExternalSurface(
            Modifier.layout { measurable, constraints ->
                val scale = maxOf(constraints.maxWidth / shape.width.toFloat(), constraints.maxHeight / shape.height.toFloat())
                val picture = measurable.measure(Constraints.fixed(ceil(shape.width * scale).toInt(), ceil(shape.height * scale).toInt()))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    picture.place((constraints.maxWidth - picture.width) / 2, (constraints.maxHeight - picture.height) / 2)
                }
            },
            surfaceSize = IntSize(lens.size.width, lens.size.height),
        ) {
            onSurface { surface, _, _ ->
                val camera = CodeCamera(context, lens, surface, ContextCompat.getMainExecutor(context), { code(it) }, { unavailable() })
                try {
                    awaitCancellation()
                } finally {
                    camera.close()
                }
            }
        }
    }
}
