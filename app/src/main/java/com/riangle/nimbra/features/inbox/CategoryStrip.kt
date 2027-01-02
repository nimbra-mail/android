package com.riangle.nimbra.features.inbox

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.features.inbox.CategoryStripMetrics.Companion.mix
import com.riangle.nimbra.features.mailboxes.icon
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.InboxSplit
import com.riangle.nimbra.model.inboxSplits
import com.riangle.nimbra.model.shownSplit
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/** Between the strip and the screen's edges. */
private const val MARGIN = 16f

/** The strip's sizes at the text size in use. */
@Composable
fun categoryStripMetrics(): CategoryStripMetrics {
    val density = LocalDensity.current
    val line = NimbraTextStyle.SubheadMedium.style.lineHeight
    return remember(density) { CategoryStripMetrics(line = with(density) { line.toDp().value }) }
}

/** What the inbox's list leaves at its top for the open strip, which lies over it: folding never moves the list. */
val CategoryStripMetrics.room: Dp get() = total(0f).dp

/** Whether the strip over [list] is folded: open at the list's top, folded to a line once it scrolls. */
@Composable
fun rememberStripFolded(list: LazyListState): State<Boolean> {
    val density = LocalDensity.current
    val folded = rememberSaveable(list) { mutableStateOf(false) }
    LaunchedEffect(list, density) {
        snapshotFlow {
            // How far its first item is from where it rests; out of sight, far enough.
            val first = list.layoutInfo.visibleItemsInfo.firstOrNull()
            when {
                first == null -> 0f
                first.index > 0 -> Float.MAX_VALUE
                else -> -first.offset / density.density
            }
        }.collect { folded.value = CategoryStripMetrics.folds(it, folded.value) }
    }
    return folded
}

/**
 * The boxes the inbox is divided in, All first: each one's icon over its name and unread count.
 * Folded, once the list scrolls under it, one line: the icons and counts, and the name of the
 * box shown. It scrolls sideways only when the boxes do not fit. Tabs for TalkBack, which has
 * every name, folded or not. (iOS: CategoryStrip.)
 *
 * It lies over the list ([room]), on the list's own background but over Inbox zero ([overSky]).
 */
@Composable
fun CategoryStrip(
    state: AppState,
    isFolded: Boolean,
    metrics: CategoryStripMetrics,
    onSplit: (InboxSplit?) -> Unit,
    modifier: Modifier = Modifier,
    overSky: Boolean = false,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = NimbraTextStyle.SubheadMedium.style
    val ground = NimbraTheme.colors.bgList
    val boxes = listOf<InboxSplit?>(null) + state.inboxSplits
    val shown = boxes.indexOf(state.shownSplit).coerceAtLeast(0)
    val names = boxes.map { stringResource(it?.title ?: R.string.filter_all) }
    val unread = remember(state) { boxes.map { state.unreadCount(it) } }
    val counts = unread.map { if (it > 99) "99+" else if (it > 0) "$it" else "" }
    // As wide as each is at full size.
    fun wide(text: String) = if (text.isEmpty()) 0f else measurer.measure(text, style, maxLines = 1, softWrap = false).size.width / density.density
    val nameWidths = remember(names, density) { names.map(::wide) }
    val countWidths = remember(counts, density) { counts.map(::wide) }
    val fold = animateFloatAsState(if (isFolded) 1f else 0f, tween(FOLD_MS), label = "fold")

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            // Read before the list it lies over.
            .semantics {
                isTraversalGroup = true
                traversalIndex = -1f
            }
            .drawBehind {
                if (overSky) return@drawBehind
                drawRect(ground)
                // The mail fades as it goes under the folded strip, with no edge.
                val reach = 14.dp.toPx() * fold.value
                if (reach > 0) {
                    drawRect(
                        Brush.verticalGradient(listOf(ground, ground.copy(alpha = 0f)), startY = size.height, endY = size.height + reach),
                        topLeft = Offset(0f, size.height),
                        size = Size(size.width, reach),
                    )
                }
            }
            .padding(vertical = (CategoryStripMetrics.AROUND - CategoryStripMetrics.TOUCH_MARGIN).dp),
    ) {
        val room = maxWidth.value - 2 * MARGIN
        val open = remember(nameWidths, countWidths, room) {
            CategoryStripMetrics.widths(nameWidths.zip(countWidths, CategoryStripMetrics::openContent), room, MARGIN)
        }
        val folded = remember(nameWidths, countWidths, room, shown) {
            CategoryStripMetrics.widths(
                nameWidths.indices.map { CategoryStripMetrics.foldedContent(nameWidths[it], countWidths[it], isShown = it == shown) }, room, MARGIN,
            )
        }
        // Choosing another box while folded, each one's width follows.
        val foldedNow = folded.map { animateFloatAsState(it, tween(FOLD_MS), label = "box") }
        val scroll = rememberScrollState()
        var hasRevealed by remember { mutableStateOf(false) }
        // The box shown comes to the middle, or as near as the strip goes, once its widths have settled.
        LaunchedEffect(shown, isFolded, open, folded) {
            val isFirst = !hasRevealed
            hasRevealed = true
            val end = if (isFolded) 1f else 0f
            if (!isFirst) snapshotFlow { fold.value == end && foldedNow.indices.all { foldedNow[it].value == folded[it] } }.first { it }
            val x = (CategoryStripMetrics.reveal(shown, if (isFolded) folded else open, room) * density.density).roundToInt()
            if (isFirst) scroll.scrollTo(x) else scroll.animateScrollTo(x)
        }
        Box(Modifier.horizontalScroll(scroll).padding(horizontal = MARGIN.dp)) {
            Layout(
                content = {
                    boxes.forEachIndexed { index, category ->
                        key(category) {
                            CategoryBox(
                                category = category,
                                name = names[index],
                                count = counts[index],
                                unread = unread[index],
                                nameWidth = nameWidths[index],
                                countWidth = countWidths[index],
                                isShown = index == shown,
                                fold = fold,
                                metrics = metrics,
                                onClick = { onSplit(category) },
                            )
                        }
                    }
                },
                modifier = Modifier.selectableGroup(),
            ) { measurables, _ ->
                // Whole pixels from one edge to the next, so nothing drifts.
                val edges = open.indices.runningFold(0f) { x, i -> x + mix(open[i], foldedNow[i].value, fold.value) }.map { (it * density.density).roundToInt() }
                val height = metrics.touch(fold.value).dp.roundToPx()
                val placed = measurables.mapIndexed { i, box -> box.measure(Constraints.fixed(edges[i + 1] - edges[i], height)) }
                layout(edges.last(), height) { placed.forEachIndexed { i, box -> box.placeRelative(edges[i], 0) } }
            }
        }
    }
}

/** How long the strip folds, and its boxes change width, in ms. */
private const val FOLD_MS = 250

/**
 * One box: its icon, name and unread count. Open, the icon is centred over "People 3"; folded,
 * they are on one line, without the name unless the box is the one shown.
 */
@Composable
private fun CategoryBox(
    category: InboxSplit?,
    name: String,
    count: String,
    unread: Int,
    nameWidth: Float,
    countWidth: Float,
    isShown: Boolean,
    fold: State<Float>,
    metrics: CategoryStripMetrics,
    onClick: () -> Unit,
) {
    val colors = NimbraTheme.colors
    val style = NimbraTextStyle.SubheadMedium.style
    val interaction = remember { MutableInteractionSource() }
    val ink by animateColorAsState(if (isShown) colors.textPrimary else colors.textSecondary, tween(FOLD_MS), label = "ink")
    val fill by animateColorAsState(if (isShown) colors.surfaceHover else colors.surfaceHover.copy(alpha = 0f), tween(FOLD_MS), label = "fill")
    val shownNow = animateFloatAsState(if (isShown) 1f else 0f, tween(FOLD_MS), label = "shown")
    val said = if (unread > 0) "$name, ${pluralStringResource(R.plurals.strip_unread, unread, unread)}" else name
    Box(
        Modifier
            .selectable(selected = isShown, interactionSource = interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = said }
            .padding(vertical = CategoryStripMetrics.TOUCH_MARGIN.dp),
    ) {
        Layout(
            content = {
                Icon(category.icon, size = CategoryStripMetrics.ICON.dp, tint = ink)
                for (text in listOf(name, count)) {
                    Text(
                        text, style = style, color = if (text === name) ink else colors.textPrimary, maxLines = 1, softWrap = false,
                        modifier = Modifier.graphicsLayer {
                            val scale = metrics.textScale(fold.value)
                            scaleX = scale
                            scaleY = scale
                            // Folded, only the box shown has its name.
                            if (text === name) alpha = mix(1f, shownNow.value, fold.value)
                        },
                    )
                }
            },
            modifier = Modifier
                .clearAndSetSemantics {}
                .graphicsLayer {
                    shape = RoundedCornerShape(mix(16f, metrics.folded / 2, fold.value).dp)
                    clip = true
                }
                .drawBehind { drawRect(fill) }
                .indication(interaction, ripple()),
        ) { parts, constraints ->
            val at = fold.value
            val (icon, title, number) = parts.map { it.measure(Constraints()) }
            layout(constraints.maxWidth, constraints.maxHeight) {
                val middle = constraints.maxWidth / 2f / density
                val scale = metrics.textScale(at)
                val counted = if (countWidth > 0) CategoryStripMetrics.BEFORE_COUNT + countWidth * scale else 0f
                // Open: the name and count under the icon. Folded: the icon, the name if shown, the count.
                val openWidth = nameWidth * scale + counted
                val foldedWidth = CategoryStripMetrics.ICON + shownNow.value * (CategoryStripMetrics.AFTER_ICON + nameWidth * scale) + counted
                val openLeft = middle - openWidth / 2
                val foldedLeft = middle - foldedWidth / 2
                val iconAt = mix(middle, foldedLeft + CategoryStripMetrics.ICON / 2, at)
                // Not shown, the name fades where its icon is.
                val besideIcon = foldedLeft + CategoryStripMetrics.ICON + CategoryStripMetrics.AFTER_ICON + nameWidth * scale / 2
                val nameAt = mix(openLeft + nameWidth * scale / 2, mix(foldedLeft + CategoryStripMetrics.ICON / 2, besideIcon, shownNow.value), at)
                val countAt = mix(openLeft + openWidth, foldedLeft + foldedWidth, at) - countWidth * scale / 2
                fun put(part: Placeable, x: Float, y: Float) =
                    part.placeRelative((x * density - part.width / 2f).roundToInt(), (y * density - part.height / 2f).roundToInt())
                put(icon, iconAt, metrics.iconMiddle(at))
                put(title, nameAt, metrics.nameMiddle(at))
                put(number, countAt, metrics.nameMiddle(at))
            }
        }
    }
}
