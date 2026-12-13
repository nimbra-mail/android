package com.riangle.nimbra.design

/**
 * The colors picked in Settings › Appearance › Colors, as on the Mac (core's `theme_colors`)
 * and iOS (`ThemeColors.swift`): Nimbra, Mono, One, Nord, JetBrains or Meridian, each with a
 * light and a dark side, which Theme ([com.riangle.nimbra.model.Appearance]) picks between.
 * Kept on this device by its [key].
 */
enum class ThemeColors(val key: String) {
    Nimbra("nimbra"),
    Mono("mono"),
    One("one"),
    Nord("nord"),
    JetBrains("jetbrains"),
    Meridian("meridian");

    /** Its name, the same in every language (the Mac's `ThemeColors::name`). */
    val title: String
        get() = when (this) {
            Nimbra -> "Nimbra"
            Mono -> "Mono"
            One -> "One"
            Nord -> "Nord"
            JetBrains -> "JetBrains"
            Meridian -> "Meridian"
        }

    /**
     * Its values for one side, from the Mac's palettes (`desktop/src/theme.rs`). Nimbra's are
     * the Figma `Nimbra` collection's, which [NimbraColors.Light] and [NimbraColors.Dark] hold.
     */
    fun values(dark: Boolean): ThemeValues = when (this) {
        Nimbra -> if (dark) {
            ThemeValues(0x0E0E14, 0x17171F, Texts(0xF5F3EF, 0xB4B2BC, 0x77757F, 0x4A4955), Accents(0x8B7CFF, 0xFF7AB6, 0xFFB86B, 0x5EE6B0, 0x6CC4FF), 0x050508, 0x9788FF, 0xFF88BD)
        } else {
            ThemeValues(0xFFFFFF, 0xFFFFFF, Texts(0x17161C, 0x55535E, 0x8C8A95, 0xBCBAC3), Accents(0x6E5CF6, 0xE4528F, 0xE58A2E, 0x1FAF7C, 0x2B93E0), 0xE7E3DD, 0x9788FF, 0xFF88BD)
        }
        Mono -> if (dark) {
            ThemeValues(0x000000, 0x111111, Texts(0xEDEDED, 0xB4B4B4, 0x8F8F8F, 0x5A5A5A), Accents(0x808080, 0xE5484D, 0xA1A1A1, 0x8F8F8F, 0xB4B4B4), 0x000000, 0x404040, 0x262626)
        } else {
            ThemeValues(0xFFFFFF, 0xFFFFFF, Texts(0x0A0A0A, 0x404040, 0x737373, 0xA3A3A3), Accents(0x171717, 0xDC2626, 0x737373, 0x525252, 0x8A8A8A), 0xF5F5F5, 0x404040, 0x262626)
        }
        One -> if (dark) {
            ThemeValues(0x282C34, 0x2C313A, Texts(0xD7DAE0, 0xABB2BF, 0x7F848E, 0x5C6370), Accents(0x61AFEF, 0xE06C75, 0xD19A66, 0x98C379, 0x56B6C2), 0x181A1F, 0x61AFEF, 0xC678DD)
        } else {
            ThemeValues(0xFAFAFA, 0xFFFFFF, Texts(0x232324, 0x383A42, 0x696C77, 0xA0A1A7), Accents(0x4078F2, 0xE45649, 0xC18401, 0x50A14F, 0x0184BC), 0xE5E5E6, 0x61AFEF, 0xC678DD)
        }
        Nord -> if (dark) {
            ThemeValues(0x2E3440, 0x3B4252, Texts(0xECEFF4, 0xD8DEE9, 0x9AA5BA, 0x667084), Accents(0x88C0D0, 0xBF616A, 0xD08770, 0xA3BE8C, 0x81A1C1), 0x242933, 0x5E81AC, 0x81A1C1)
        } else {
            ThemeValues(0xECEFF4, 0xF8F9FB, Texts(0x2E3440, 0x3B4252, 0x4C566A, 0x8A93A6), Accents(0x5E81AC, 0xBF616A, 0xD08770, 0x7B9A62, 0x4C8BA3), 0xD8DEE9, 0x5E81AC, 0x81A1C1)
        }
        JetBrains -> if (dark) {
            ThemeValues(0x1E1F22, 0x2B2D30, Texts(0xDFE1E5, 0xCED0D6, 0x868A91, 0x6F737A), Accents(0x548AF7, 0xDB5C5C, 0xD6AE58, 0x5FAD65, 0x2FC3D2), 0x111214, 0x3574F0, 0x3574F0)
        } else {
            ThemeValues(0xFFFFFF, 0xFFFFFF, Texts(0x000000, 0x494B57, 0x6C707E, 0xA8ADBD), Accents(0x3574F0, 0xE55233, 0xC27D04, 0x208A3C, 0x1A9EAD), 0xEBECF0, 0x3574F0, 0x3574F0)
        }
        Meridian -> if (dark) {
            ThemeValues(0x111418, 0x1C2027, Texts(0xE8EBEF, 0xC0C6CF, 0x8A929E, 0x5C6470), Accents(0x6B8DB8, 0xD18866, 0xD9A55B, 0x6FAE8E, 0x6FA8D6), 0x0B0D10, 0x3B608F, 0x6B8DB8)
        } else {
            ThemeValues(0xF8F9FB, 0xFFFFFF, Texts(0x1B2330, 0x3C4656, 0x6A7383, 0xA2A9B4), Accents(0x3B608F, 0xB8694A, 0xB7862F, 0x3F8A64, 0x3F7FB5), 0xE2E5EA, 0x3B608F, 0x6B8DB8)
        }
    }

    companion object {
        /** The theme kept under [key]; Nimbra for none, or one this version does not know. */
        fun of(key: String?): ThemeColors = entries.firstOrNull { it.key == key } ?: Nimbra
    }
}

/** One side of a theme's colors, as `0xRRGGBB`. */
data class ThemeValues(
    /** `bg/list`. */
    val list: Int,
    /** `surface/raised`. */
    val raised: Int,
    val text: Texts,
    val accents: Accents,
    /** `bg/app`. */
    val app: Int,
    /** The primary fill's two ends (Compose, the primary button). */
    val brandFrom: Int,
    val brandTo: Int,
)

/** `text/primary`, `text/secondary`, `text/tertiary`, `text/faint`. */
data class Texts(val primary: Int, val secondary: Int, val tertiary: Int, val faint: Int)

/** `accent/violet` (the accent), `accent/rose`, `accent/amber`, `accent/mint`, `accent/sky`. */
data class Accents(val violet: Int, val rose: Int, val amber: Int, val mint: Int, val sky: Int)

/** Halfway between two colors, channel by channel (`0xRRGGBB`). */
fun mix(a: Int, b: Int): Int {
    fun channel(shift: Int) = (((a shr shift) and 0xFF) + ((b shr shift) and 0xFF)) / 2
    return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}
