package com.riangle.nimbra.design

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The Figma file's `Nimbra` color variables, in its Light and Dark modes. Named as the
 * variables are (`bg/list` is [bgList]), the same as the iOS app's color sets. Screens read
 * them through [NimbraTheme.colors], never as raw values. Another theme (Settings ›
 * Appearance › Colors, [ThemeColors]) changes the ones it has values for ([of]); the borders,
 * glass and scrim are the same in every theme.
 */
@Immutable
data class NimbraColors(
    val accent: Color,
    val accentAmber: Color,
    val accentMint: Color,
    val accentRose: Color,
    val accentSky: Color,
    val bgApp: Color,
    val bgList: Color,
    val borderStrong: Color,
    val borderSubtle: Color,
    val horizon: Color,
    val onAccent: Color,
    val scrim: Color,
    val surfaceGlass: Color,
    val surfaceHover: Color,
    val surfaceRaised: Color,
    val surfaceSelected: Color,
    val textFaint: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val isDark: Boolean,
    /** The kit's primary Button: violet, orchid at 55%, rose (or the theme's two ends and the step between). */
    val brandViolet: Color = Color(0xFF8B7CFF),
    val brandOrchid: Color = Color(0xFFC06BE0),
    val brandRose: Color = Color(0xFFFF7AB6),
    /** The theme these colors are the light or dark side of. */
    val theme: ThemeColors = ThemeColors.Nimbra,
) {
    /**
     * A progress bar's fill (Undo send's countdown): the accent, or in Mono, whose accent is
     * grey in dark mode, the text color, so the bar shows as on the Mac (`bar_fill`).
     */
    val progress: Color get() = if (theme == ThemeColors.Mono) textPrimary else accent

    /**
     * A label's tag tint, by place (violet, amber, rose, sky, mint). Mono tints every label
     * with secondary text, as the Mac does.
     */
    val labelTints: List<Color>
        get() = if (theme == ThemeColors.Mono) {
            List(5) { textSecondary }
        } else {
            listOf(accent, accentAmber, accentRose, accentSky, accentMint)
        }

    companion object {
        val Light = NimbraColors(
            accent = Color(0xFF6E5CF6),
            accentAmber = Color(0xFFE58A2E),
            accentMint = Color(0xFF1FAF7C),
            accentRose = Color(0xFFE4528F),
            accentSky = Color(0xFF2B93E0),
            bgApp = Color(0xFFE7E3DD),
            bgList = Color(0xFFFFFFFF),
            borderStrong = Color(0x1F000000),
            borderSubtle = Color(0x12000000),
            horizon = Color(0x59FFFFFF),
            onAccent = Color(0xFFFFFFFF),
            scrim = Color(0x80000000),
            surfaceGlass = Color(0x0617161C),
            surfaceHover = Color(0x0A000000),
            surfaceRaised = Color(0xFFFFFFFF),
            surfaceSelected = Color(0x176E5CF6),
            textFaint = Color(0xFFBCBAC3),
            textPrimary = Color(0xFF17161C),
            textSecondary = Color(0xFF55535E),
            textTertiary = Color(0xFF8C8A95),
            isDark = false,
        )

        val Dark = NimbraColors(
            accent = Color(0xFF8B7CFF),
            accentAmber = Color(0xFFFFB86B),
            accentMint = Color(0xFF5EE6B0),
            accentRose = Color(0xFFFF7AB6),
            accentSky = Color(0xFF6CC4FF),
            bgApp = Color(0xFF050508),
            bgList = Color(0xFF0E0E14),
            borderStrong = Color(0x21FFFFFF),
            borderSubtle = Color(0x12FFFFFF),
            horizon = Color(0x59FFFFFF),
            onAccent = Color(0xFFFFFFFF),
            scrim = Color(0x80000000),
            surfaceGlass = Color(0x09FFFFFF),
            surfaceHover = Color(0x0DFFFFFF),
            surfaceRaised = Color(0xFF17171F),
            surfaceSelected = Color(0x218B7CFF),
            textFaint = Color(0xFF4A4955),
            textPrimary = Color(0xFFF5F3EF),
            textSecondary = Color(0xFFB4B2BC),
            textTertiary = Color(0xFF77757F),
            isDark = true,
        )

        /** [theme]'s colors on its light or [dark] side. */
        fun of(theme: ThemeColors, dark: Boolean): NimbraColors {
            val base = if (dark) Dark else Light
            if (theme == ThemeColors.Nimbra) return base
            val values = theme.values(dark)
            fun color(rgb: Int, alpha: Float = 1f) = Color(0xFF000000.toInt() or rgb).copy(alpha = alpha)
            return base.copy(
                accent = color(values.accents.violet),
                accentAmber = color(values.accents.amber),
                accentMint = color(values.accents.mint),
                accentRose = color(values.accents.rose),
                accentSky = color(values.accents.sky),
                bgApp = color(values.app),
                bgList = color(values.list),
                surfaceRaised = color(values.raised),
                // The accent at 9% (light) or 13% (dark), as the Mac selects.
                surfaceSelected = color(values.accents.violet, if (dark) 0.13f else 0.09f),
                textFaint = color(values.text.faint),
                textPrimary = color(values.text.primary),
                textSecondary = color(values.text.secondary),
                textTertiary = color(values.text.tertiary),
                brandViolet = color(values.brandFrom),
                brandOrchid = color(mix(values.brandFrom, values.brandTo)),
                brandRose = color(values.brandTo),
                theme = theme,
            )
        }
    }
}

val LocalNimbraColors = staticCompositionLocalOf { NimbraColors.Dark }
