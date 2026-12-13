package com.riangle.nimbra.features.thread

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.BlockKind
import com.riangle.nimbra.core.TextBlock
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A message in the reader: the engine's blocks drawn natively (paragraphs, headings, lists,
 * code, rules, quotes and images), as the Mac's reader (iOS: ReaderBlocks). Quoted history is
 * indented with a bar, up to four levels. Remote images show only once allowed ([images]);
 * until then, a placeholder with their description. With images left out of the reader
 * ([showsImages] false: Show images in reader mode off), none is drawn or fetched. [textScale]
 * is the mail text size.
 */
@Composable
fun ReaderBlocks(
    blocks: List<TextBlock>,
    images: Boolean,
    textScale: Float,
    fetch: suspend (String) -> ByteArray?,
    open: (String) -> Unit,
    showsImages: Boolean = true,
) {
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (block in blocks) {
                if (showsImages || block.kind !is BlockKind.Image) Quoted(block, images, textScale, fetch, open)
            }
        }
    }
}

@Composable
private fun Quoted(block: TextBlock, images: Boolean, textScale: Float, fetch: suspend (String) -> ByteArray?, open: (String) -> Unit) {
    val colors = NimbraTheme.colors
    val depth = minOf(block.quoteDepth.toInt(), 4)
    if (depth > 0) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            repeat(depth) {
                Box(Modifier.padding(end = 12.dp).width(2.dp).fillMaxHeight().background(colors.borderStrong))
            }
            Content(block, colors.textTertiary, images, textScale, fetch, open)
        }
    } else {
        Content(block, colors.textSecondary, images, textScale, fetch, open)
    }
}

@Composable
private fun Content(block: TextBlock, color: Color, images: Boolean, textScale: Float, fetch: suspend (String) -> ByteArray?, open: (String) -> Unit) {
    val colors = NimbraTheme.colors
    val reading = NimbraTextStyle.Reading.style.scaled(textScale)
    fun annotated() = ReaderText.annotated(block, colors.accent, open = open)
    when (val kind = block.kind) {
        BlockKind.Paragraph -> Text(annotated(), style = reading, color = color)
        is BlockKind.Heading -> Text(
            annotated(),
            style = NimbraTextStyle.Headline.style.scaled(textScale),
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        is BlockKind.ListItem -> Row(
            Modifier.padding(start = (minOf(kind.depth.toInt(), 6) * 16).dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(kind.marker, style = reading, color = colors.textTertiary)
            Text(annotated(), style = reading, color = color)
        }
        BlockKind.Code -> Box(
            Modifier
                .fillMaxWidth()
                .background(colors.surfaceHover, RoundedCornerShape(10.dp))
                .horizontalScroll(rememberScrollState()),
        ) {
            Text(block.text, style = NimbraTextStyle.Mono.style.scaled(textScale), color = color, softWrap = false, modifier = Modifier.padding(12.dp))
        }
        BlockKind.Rule -> HorizontalDivider(color = colors.borderSubtle)
        is BlockKind.Image -> ReaderImage(kind.src, kind.alt, images, fetch)
    }
}

/** A remote image in the reader, fetched by the engine once allowed; else its description. */
@Composable
private fun ReaderImage(src: String, alt: String, loads: Boolean, fetch: suspend (String) -> ByteArray?) {
    val colors = NimbraTheme.colors
    var image by remember(src) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(src, loads) {
        if (!loads || image != null) return@LaunchedEffect
        val data = fetch(src) ?: return@LaunchedEffect
        image = withContext(Dispatchers.Default) { decode(data) }
    }
    val shown = image
    if (shown != null) {
        // As wide as its pixels in points, as the reader on iOS lays it out, up to the column's width.
        Image(
            bitmap = shown,
            contentDescription = alt.ifEmpty { null },
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .widthIn(max = shown.width.dp)
                .fillMaxWidth()
                .then(if (alt.isEmpty()) Modifier.semantics { hideFromAccessibility() } else Modifier),
        )
    } else {
        val label = if (alt.isEmpty()) stringResource(R.string.image) else stringResource(R.string.image_alt, alt)
        Row(
            Modifier
                .background(colors.surfaceHover, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .semantics(mergeDescendants = true) { contentDescription = label },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(NimbraIcon.Image, size = 16.dp, tint = colors.textTertiary)
            Text(label, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary)
        }
    }
}

/** Decodes untrusted image bytes with the system's decoder, no larger than the phone needs. */
private fun decode(data: ByteArray): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > MAX_IMAGE_SIDE || bounds.outHeight / sample > MAX_IMAGE_SIDE) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(data, 0, data.size, options)?.asImageBitmap()
}

private const val MAX_IMAGE_SIDE = 2048

/** A text style at the mail text size. */
internal fun TextStyle.scaled(scale: Float): TextStyle =
    if (scale == 1f) this else copy(fontSize = fontSize * scale, lineHeight = lineHeight * scale, letterSpacing = letterSpacing)
