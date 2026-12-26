package com.riangle.nimbra.design

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Space
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// A Space's look (the kit's iOS/Space Item and Space Pill; desktop's spaces.rs): its glyph
// (one of the Mac's icon names, or its name's first letter) in its colour, over that colour at
// 16%. A Space with no colour wears the accent. The glyph's colour is moved along its own hue
// until it stands out 3:1 from the wash in Light and Dark alike (`space_ink_of`), so yellow
// still reads on white.

/** The icons a Space can wear, by the names the engine keeps (shared with the Mac), in the picker's order. */
val SpaceIcons: List<Pair<String, NimbraIcon>> = listOf(
    "house" to NimbraIcon.House,
    "briefcase" to NimbraIcon.Briefcase,
    "user" to NimbraIcon.User,
    "users" to NimbraIcon.Users,
    "heart" to NimbraIcon.Heart,
    "star" to NimbraIcon.Star,
    "rocket" to NimbraIcon.Rocket,
    "code" to NimbraIcon.Code,
    "book-open" to NimbraIcon.BookOpen,
    "sparkles" to NimbraIcon.Sparkles,
    "layers" to NimbraIcon.Layers,
    "zap" to NimbraIcon.Zap,
    "mail" to NimbraIcon.Mail,
    "palette" to NimbraIcon.Palette,
)

/** An icon's name for TalkBack ("Briefcase"); null is the letter. */
@StringRes
fun spaceIconName(icon: String?): Int = when (icon) {
    "house" -> R.string.spaces_icon_house
    "briefcase" -> R.string.spaces_icon_briefcase
    "user" -> R.string.spaces_icon_user
    "users" -> R.string.spaces_icon_users
    "heart" -> R.string.spaces_icon_heart
    "star" -> R.string.spaces_icon_star
    "rocket" -> R.string.spaces_icon_rocket
    "code" -> R.string.spaces_icon_code
    "book-open" -> R.string.spaces_icon_book_open
    "sparkles" -> R.string.spaces_icon_sparkles
    "layers" -> R.string.spaces_icon_layers
    "zap" -> R.string.spaces_icon_zap
    "mail" -> R.string.spaces_icon_mail
    "palette" -> R.string.spaces_icon_palette
    else -> R.string.spaces_icon_letter
}

/** A palette colour's name for TalkBack, by the engine's English name ("Red"); null for none. */
@StringRes
fun spaceColorName(name: String?): Int = when (name) {
    "Red" -> R.string.spaces_color_red
    "Orange" -> R.string.spaces_color_orange
    "Yellow" -> R.string.spaces_color_yellow
    "Green" -> R.string.spaces_color_green
    "Mint" -> R.string.spaces_color_mint
    "Teal" -> R.string.spaces_color_teal
    "Blue" -> R.string.spaces_color_blue
    "Purple" -> R.string.spaces_color_purple
    "Pink" -> R.string.spaces_color_pink
    "Gray" -> R.string.spaces_color_gray
    else -> R.string.spaces_color_none
}

/** The glyph a Space shows: its icon, else (null) its name's first letter. */
fun spaceIcon(icon: String?, name: String): NimbraIcon? =
    SpaceIcons.firstOrNull { it.first == icon }?.second ?: if (name.isBlank()) NimbraIcon.Layers else null

/** A Space's name's first letter (a whole code point, never half an emoji), upper-cased. */
fun spaceLetter(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return ""
    return trimmed.substring(0, trimmed.offsetByCodePoints(0, 1)).uppercase()
}


/** A Space's colour, or the accent for one with none. */
@Composable
fun spaceColor(color: String?): Color = engineColor(color) ?: NimbraTheme.colors.accent

/** How much of its colour a Space's wash is. */
const val SpaceWash = 0.16f

/**
 * [color] as a glyph on its own 16% wash over [base], readable: as it is when it stands out
 * 3:1, else darkened (Light) or lightened (Dark) along its own hue just enough to.
 */
fun spaceInk(color: Color, base: Color, dark: Boolean): Color {
    val behind = Color(
        red = base.red + (color.red - base.red) * SpaceWash,
        green = base.green + (color.green - base.green) * SpaceWash,
        blue = base.blue + (color.blue - base.blue) * SpaceWash,
    )
    return readableOn(color, behind, dark)
}

/** The contrast WCAG asks of icons and other marks that are not text. */
private const val NonTextContrast = 3f

private fun channel(c: Float): Float = if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()

private fun luminance(color: Color): Float = 0.2126f * channel(color.red) + 0.7152f * channel(color.green) + 0.0722f * channel(color.blue)

/** The contrast ratio of two colours, 1 to 21, as WCAG defines it. */
internal fun contrast(a: Color, b: Color): Float {
    val (la, lb) = luminance(a) to luminance(b)
    return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
}

/** [ink] moved along its lightness until it stands out 3:1 from [behind], or as far as it goes. */
internal fun readableOn(ink: Color, behind: Color, dark: Boolean): Color {
    if (contrast(ink, behind) >= NonTextContrast) return ink
    val (h, s, l) = hsl(ink)
    fun lit(lightness: Float) = Color.hsl(h, s, lightness)
    val end = if (dark) 1f else 0f
    if (contrast(lit(end), behind) < NonTextContrast) return lit(end)
    var faint = l
    var reads = end
    repeat(24) {
        val mid = (faint + reads) / 2f
        if (contrast(lit(mid), behind) >= NonTextContrast) reads = mid else faint = mid
    }
    return lit(reads)
}

/** A colour's hue (0 to 360), saturation and lightness (0 to 1). */
private fun hsl(color: Color): Triple<Float, Float, Float> {
    val r = color.red
    val g = color.green
    val b = color.blue
    val high = max(r, max(g, b))
    val low = min(r, min(g, b))
    val l = (high + low) / 2f
    if (high == low) return Triple(0f, 0f, l)
    val d = high - low
    val s = if (l > 0.5f) d / (2f - high - low) else d / (high + low)
    val h = when (high) {
        r -> (g - b) / d + (if (g < b) 6f else 0f)
        g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    } * 60f
    return Triple(h.coerceIn(0f, 360f), s.coerceIn(0f, 1f), l)
}

/** A Space's glyph or letter in [ink], at [size]. */
@Composable
fun SpaceGlyph(icon: String?, name: String, ink: Color, size: Dp = 16.dp) {
    val glyph = spaceIcon(icon, name)
    if (glyph != null) {
        Icon(glyph, size = size, tint = ink)
    } else {
        // The Letter at about three quarters of the icon's size (iOS: `letterStyle`).
        val style = when {
            size >= 28.dp -> NimbraTextStyle.Subject
            size >= 20.dp -> NimbraTextStyle.SubheadMedium
            else -> NimbraTextStyle.Caption
        }
        Text(spaceLetter(name), style = style.style, color = ink)
    }
}

/**
 * A Space's square chip (Settings › Spaces, lists): its glyph in its colour on its wash,
 * [side] square. Decorative: the row beside it names the Space.
 */
@Composable
fun SpaceChip(icon: String?, name: String, color: String?, modifier: Modifier = Modifier, side: Dp = 32.dp, glyph: Dp = 16.dp, radius: Dp = 9.dp) {
    val colors = NimbraTheme.colors
    val tint = spaceColor(color)
    Box(
        modifier
            .size(side)
            .background(tint.copy(alpha = SpaceWash), RoundedCornerShape(radius)),
        contentAlignment = Alignment.Center,
    ) {
        SpaceGlyph(icon, name, spaceInk(tint, colors.surfaceRaised, colors.isDark), glyph)
    }
}

/** [SpaceChip] for a Space. */
@Composable
fun SpaceChip(space: Space, modifier: Modifier = Modifier, side: Dp = 32.dp, glyph: Dp = 16.dp, radius: Dp = 9.dp) =
    SpaceChip(space.icon, space.name, space.color, modifier, side, glyph, radius)

/**
 * A Space in the switcher (the kit's iOS/Space Item): the shown one ([isActive]) is its glyph
 * and name on its colour's wash; the others their glyph alone, in text/secondary, with a dot
 * at the top right when they have unread mail (violet, grey when [dotMuted]). Only the look:
 * the switcher makes it a tab.
 */
@Composable
fun SpaceItem(
    icon: String?,
    name: String,
    color: String?,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    dot: Boolean = false,
    dotMuted: Boolean = false,
    /** What the dot's ring is cut from: the band's colour. */
    ring: Color = NimbraTheme.colors.surfaceRaised,
) {
    val colors = NimbraTheme.colors
    val tint = spaceColor(color)
    val shape = RoundedCornerShape(9.dp)
    Box(modifier) {
        if (isActive) {
            Row(
                Modifier
                    .height(28.dp)
                    .background(tint.copy(alpha = SpaceWash), shape)
                    .padding(start = 6.dp, end = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                    SpaceGlyph(icon, name, spaceInk(tint, colors.surfaceRaised, colors.isDark))
                }
                Text(
                    name,
                    style = NimbraTextStyle.SubheadMedium.style,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                SpaceGlyph(icon, name, colors.textSecondary)
            }
        }
        if (dot && !isActive) {
            SpaceUnreadDot(dotMuted, Modifier.align(Alignment.TopEnd).offset(x = 1.dp, y = (-1).dp), ring)
        }
    }
}

/** The dot of a Space with unread mail: the accent, grey when [muted], cut out of what is under it by its [ring]. */
@Composable
fun SpaceUnreadDot(muted: Boolean, modifier: Modifier = Modifier, ring: Color = NimbraTheme.colors.surfaceRaised, size: Dp = 6.dp, stroke: Dp = 1.dp) {
    val colors = NimbraTheme.colors
    Box(
        modifier
            .size(size + stroke * 2)
            .background(ring, CircleShape)
            .padding(stroke)
            .background(if (muted) colors.textTertiary else colors.accent, CircleShape),
    )
}

/** Home: the switcher's one item before there are Spaces, standing for every account (a house on the accent's wash). */
@Composable
fun HomeItem(modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    Box(
        modifier
            .size(28.dp)
            .background(colors.accent.copy(alpha = SpaceWash), RoundedCornerShape(9.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(NimbraIcon.House, size = 16.dp, tint = spaceInk(colors.accent, colors.surfaceRaised, colors.isDark))
    }
}

/**
 * A Space's pill (the kit's iOS/Space Pill): a dot in its colour and its name, on its wash. In
 * the empty Space's list, beside each account.
 */
@Composable
fun SpacePill(name: String, color: String?, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    val tint = spaceColor(color)
    Row(
        modifier
            .height(22.dp)
            .background(tint.copy(alpha = SpaceWash), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).background(tint, CircleShape))
        Text(name, style = NimbraTextStyle.Caption.style, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A Space as its glyph and name on its wash (the account page's Space, the sheet's preview). */
@Composable
fun SpaceLabel(space: Space, modifier: Modifier = Modifier) {
    val colors = NimbraTheme.colors
    val tint = spaceColor(space.color)
    Row(
        modifier
            .height(28.dp)
            .background(tint.copy(alpha = SpaceWash), RoundedCornerShape(8.dp))
            .padding(start = 6.dp, end = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
            SpaceGlyph(space.icon, space.name, spaceInk(tint, colors.surfaceRaised, colors.isDark))
        }
        Text(space.name, style = NimbraTextStyle.SubheadMedium.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
