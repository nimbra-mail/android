package com.riangle.nimbra.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb

/**
 * Nimbra's brand colors, which are not Figma variables (as `Design/BrandGradient.swift` and
 * `Model/Tone.swift` on iOS).
 */
object Brand {
    /**
     * The kit's primary Button (iOS/Button, Kind=Primary): violet, orchid at 55%, rose; in
     * another theme its two ends and the step between, as the Mac's `primary()`.
     */
    val button: Brush
        @Composable @ReadOnlyComposable
        get() {
            val colors = NimbraTheme.colors
            return Brush.horizontalGradient(0f to colors.brandViolet, 0.55f to colors.brandOrchid, 1f to colors.brandRose)
        }

    /**
     * A progress bar's moving fill (the first-sync card's), spanning the moving piece
     * ([width] wide): the primary Button's gradient, or in Mono the text color, as the Mac's
     * `bar_fill`.
     */
    fun barFill(colors: NimbraColors, width: Float): Brush =
        if (colors.theme == ThemeColors.Mono) {
            SolidColor(colors.textPrimary)
        } else {
            Brush.horizontalGradient(
                0f to colors.brandViolet, 0.55f to colors.brandOrchid, 1f to colors.brandRose,
                startX = 0f, endX = width,
            )
        }

    /** Microsoft's four squares. */
    val microsoft = listOf(Color(0xFFF25022), Color(0xFF7FBA00), Color(0xFF00A4EF), Color(0xFFFFB900))

    /**
     * The sun's and the moon's light over Inbox zero, as the Mac draws them (iOS:
     * `DaylightColors.swift`): light, not theme colors, the same in every theme and mode. The
     * sun's face goes warm white into amber.
     */
    val sunTop = Color(0xFFFFFAF0)
    val sunBottom = Color(0xFFFFC27A)
    val sunGlow = Color(0xFFFFC98A)
    val moonGlow = Color(0xFFF3EEFF)
}

/**
 * An avatar's gradient in a colour picked for someone, made as the [Tone]s run: a pale tint at
 * the top left, and at the bottom right the colour deeper and as vivid, so the initials read
 * on a light colour too (the Mac's `Tone::Picked`).
 */
fun pickedGradient(color: Color): Brush {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color.toArgb(), hsl)
    hsl[1] = (hsl[1] + 0.2f).coerceAtMost(1f)
    hsl[2] = (hsl[2] - 0.1f).coerceAtLeast(0f)
    fun pale(part: Float) = part + (1f - part) * 0.4f
    return Brush.linearGradient(listOf(Color(pale(color.red), pale(color.green), pale(color.blue)), Color(ColorUtils.HSLToColor(hsl))))
}

/** An avatar's colors, the same six the desktop and iOS apps use. */
enum class Tone(private val top: Long, private val bottom: Long) {
    Violet(0xFF9B8CFF, 0xFF5B47E0),
    Rose(0xFFFF9CC8, 0xFFE0457F),
    Amber(0xFFFFD08A, 0xFFF07D2E),
    Mint(0xFF8BF0C7, 0xFF16A979),
    Sky(0xFF9DD8FF, 0xFF2F7FE0),
    Graphite(0xFF6D6C78, 0xFF2A2A33);

    /** Light at the top left, deep at the bottom right. */
    val gradient: Brush get() = Brush.linearGradient(listOf(Color(top), Color(bottom)))

    companion object {
        /** The same tone for the same name, every time (the sum of its code points). */
        fun of(name: String): Tone {
            var sum = 0
            name.codePoints().forEach { sum += it }
            return entries[Math.floorMod(sum, entries.size)]
        }
    }
}
