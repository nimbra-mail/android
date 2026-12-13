package com.riangle.nimbra.app

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import com.riangle.nimbra.app.duo.DuoPosture
import com.riangle.nimbra.app.duo.Hinge
import kotlinx.coroutines.flow.emptyFlow

/**
 * The window the app is laid out in: its whole size in dp (system bars included, as iOS
 * measures it with the safe areas), a foldable's [hinge] while it shapes the screen (half
 * open, or a hinge between two screens), whether the device is a foldable at all, and
 * whether it is a tablet (no fold, its shorter side 600 dp or more).
 */
@Immutable
data class WindowShape(
    val width: Float,
    val height: Float,
    val hinge: Hinge? = null,
    val isFoldable: Boolean = false,
    val isTablet: Boolean = false,
) {
    /** The signed-in layout the window's width gets. */
    val layout: AppLayout get() = AppLayout.of(width)

    /** How a foldable's open screen is held; null under the two columns' width. */
    val posture: DuoPosture? get() = DuoPosture.of(width, height, hinge)
}

/** The window's [WindowShape], as it changes (resized, turned, folded). */
@Composable
fun rememberWindowShape(): WindowShape {
    val density = LocalDensity.current
    val size = LocalWindowInfo.current.containerSize
    val configuration = LocalConfiguration.current
    val activity = LocalActivity.current
    val layouts = remember(activity) {
        activity?.let { WindowInfoTracker.getOrCreate(it).windowLayoutInfo(it) } ?: emptyFlow()
    }
    val info by layouts.collectAsStateWithLifecycle(WindowLayoutInfo(emptyList()))
    val fold = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
    val hinge = fold?.takeIf { it.state == FoldingFeature.State.HALF_OPENED || it.isSeparating }?.let {
        val vertical = it.orientation == FoldingFeature.Orientation.VERTICAL
        with(density) {
            Hinge(
                isVertical = vertical,
                start = (if (vertical) it.bounds.left else it.bounds.top).toDp().value,
                end = (if (vertical) it.bounds.right else it.bounds.bottom).toDp().value,
            )
        }
    }
    return with(density) {
        WindowShape(
            width = size.width.toDp().value,
            height = size.height.toDp().value,
            hinge = hinge,
            isFoldable = fold != null,
            isTablet = fold == null && configuration.smallestScreenWidthDp >= TABLET_SMALLEST_WIDTH,
        )
    }
}

/** A tablet's shorter side, at least (Android's sw600dp). */
private const val TABLET_SMALLEST_WIDTH = 600
