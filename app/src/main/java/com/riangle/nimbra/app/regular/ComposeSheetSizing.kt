package com.riangle.nimbra.app.regular

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.design.NimbraTheme

/**
 * The composer's sheet on a tablet (iOS: ComposeSheetSizing, 04 · Compose): the system's page,
 * at most 720 wide and 820 tall (1040 standing up), centred. The phone's sheet stays the
 * usual one.
 */
object ComposeSheetSizing {
    const val WIDTH = 720f
    const val HEIGHT = 820f
    const val TALL_HEIGHT = 1040f

    /** The page's room in a window [width] by [height] dp: its sides and top and bottom clear. */
    private const val PAGE_MARGIN = 24f

    /** The sheet's width and height in a window [width] by [height] dp. */
    fun size(width: Float, height: Float): Pair<Float, Float> {
        val pageWidth = minOf(width - 2 * PAGE_MARGIN, WIDTH)
        val pageHeight = height - 2 * PAGE_MARGIN
        // Standing up, the page is taller than it is wide.
        return pageWidth to minOf(pageHeight, if (height > width) TALL_HEIGHT else HEIGHT)
    }
}

/**
 * [content] (the composer) as the tablet's centred page over the dimmed app, its corners
 * rounded as a sheet's. The window's bars are outside it, so the page does not keep room for
 * them; the keyboard's room it keeps.
 */
@Composable
fun ComposeSheet(width: Float, height: Float, content: @Composable () -> Unit) {
    val (sheetWidth, sheetHeight) = ComposeSheetSizing.size(width, height)
    Box(
        Modifier
            .fillMaxSize()
            .background(NimbraTheme.colors.scrim)
            // A tap beside the page does nothing, as beside iOS's page sheet.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(sheetWidth.dp, sheetHeight.dp)
                .clip(RoundedCornerShape(26.dp))
                .consumeWindowInsets(WindowInsets.statusBars.union(WindowInsets.navigationBars)),
        ) { content() }
    }
}
