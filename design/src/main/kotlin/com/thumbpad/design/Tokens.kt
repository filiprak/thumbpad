package com.thumbpad.design

/**
 * Thumbpad design tokens: the single source of every color, size, radius and type value used by
 * both apps. Change the look here; `android/.../ui/theme` and `desktop/.../ui/theme` only adapt
 * these values to Compose types (see DESIGN.md).
 *
 * Units: colors are 0xAARRGGBB, lengths are dp, font sizes are sp, durations are ms.
 */
object Tokens {
    val colors = ColorRoles()
    val spacing = Spacing()
    val radii = Radii()
    val sizes = Sizes()
    val type = TypeScale()
    val motion = Motion()
}

/** Raw palette. Only [ColorRoles] reads it; UI code uses roles. */
internal object Palette {
    const val ink950 = 0xFF0C0E12
    const val ink900 = 0xFF12151B
    const val ink850 = 0xFF181C24
    const val ink800 = 0xFF1F2430
    const val ink700 = 0xFF2C3242
    const val ink600 = 0xFF3A4255
    const val ink400 = 0xFF6B7487
    const val ink300 = 0xFFA3ABBC
    const val ink050 = 0xFFF1F3F7
    const val mint400 = 0xFF3DD9B3
    const val mint600 = 0xFF22A887
    const val mint950 = 0xFF00140F
    const val amber400 = 0xFFF5B544
    const val coral400 = 0xFFFF6B6B
    const val white = 0xFFFFFFFF
    const val black = 0xFF000000
}

/** Color roles: what a color is for, not what it looks like. */
data class ColorRoles(
    /** Window / screen background. */
    val background: Long = Palette.ink950,
    /** Cards, list rows, the touchpad surface. */
    val surface: Long = Palette.ink900,
    /** Raised surfaces: dialogs, pressed rows, touchpad buttons. */
    val surfaceHigh: Long = Palette.ink800,
    /** Touchpad surface while a finger is on it. */
    val surfacePressed: Long = Palette.ink850,
    /** Hairlines, borders, inactive tracks. */
    val outline: Long = Palette.ink700,
    /** Stronger border (focused input, pad edge). */
    val outlineStrong: Long = Palette.ink600,
    val textPrimary: Long = Palette.ink050,
    val textSecondary: Long = Palette.ink300,
    val textTertiary: Long = Palette.ink400,
    /** The one accent: primary actions, selected/active state, "connected". */
    val accent: Long = Palette.mint400,
    val accentPressed: Long = Palette.mint600,
    val onAccent: Long = Palette.mint950,
    /** In-between states: connecting, pairing countdown. */
    val warning: Long = Palette.amber400,
    val error: Long = Palette.coral400,
    /** QR code modules and their quiet zone (must stay high-contrast for scanners). */
    val qrForeground: Long = Palette.black,
    val qrBackground: Long = Palette.white,
    /** Dimmed backdrop behind dialogs (and the camera frame). */
    val scrim: Long = 0xB3000000,
)

/** 4 dp grid. */
data class Spacing(
    val xxs: Float = 2f,
    val xs: Float = 4f,
    val sm: Float = 8f,
    val md: Float = 12f,
    val lg: Float = 16f,
    val xl: Float = 24f,
    val xxl: Float = 32f,
    val xxxl: Float = 48f,
    /** Page margin. */
    val screen: Float = 16f,
)

/** Corner radii in dp. [pill] means "fully rounded". */
data class Radii(
    val small: Float = 6f,
    val card: Float = 12f,
    val pad: Float = 20f,
    val dialog: Float = 16f,
    val pill: Float = 999f,
)

data class Sizes(
    val touchTarget: Float = 48f,
    val iconSmall: Float = 18f,
    val icon: Float = 24f,
    val iconLarge: Float = 32f,
    val emptyStateIcon: Float = 56f,
    val statusDot: Float = 8f,
    val buttonHeight: Float = 48f,
    val rowMinHeight: Float = 64f,
    val padButtonHeight: Float = 72f,
    val divider: Float = 1f,
    val border: Float = 1f,
    val qrCode: Float = 240f,
    val scanFrame: Float = 240f,
    val progressStroke: Float = 3f,
    val sliderTrack: Float = 4f,
    /** Round slider handle. */
    val sliderThumb: Float = 20f,
    /** Width of the scroll strip along the touchpad's right edge. */
    val scrollStrip: Float = 40f,
    /** Max content width on wide screens (desktop window, tablets). */
    val contentMaxWidth: Float = 560f,
)

enum class Weight(val value: Int) { Regular(400), Medium(500), SemiBold(600), Bold(700) }

data class TextStyleToken(
    val sizeSp: Float,
    val lineHeightSp: Float,
    val weight: Weight,
    val monospace: Boolean = false,
    val letterSpacingSp: Float = 0f,
)

data class TypeScale(
    /** Screen / window title. */
    val display: TextStyleToken = TextStyleToken(28f, 34f, Weight.Bold),
    /** Section and dialog titles. */
    val title: TextStyleToken = TextStyleToken(20f, 26f, Weight.SemiBold),
    /** List row titles, button text on large buttons. */
    val body: TextStyleToken = TextStyleToken(16f, 22f, Weight.Medium),
    /** Secondary lines, descriptions. */
    val bodySmall: TextStyleToken = TextStyleToken(14f, 20f, Weight.Regular),
    /** Buttons, chips, status pills. */
    val label: TextStyleToken = TextStyleToken(14f, 18f, Weight.SemiBold, letterSpacingSp = 0.2f),
    /** Section headers above lists (rendered uppercase). */
    val overline: TextStyleToken = TextStyleToken(12f, 16f, Weight.SemiBold, letterSpacingSp = 1.0f),
    /** Hints, versions, timestamps. */
    val caption: TextStyleToken = TextStyleToken(12f, 16f, Weight.Regular),
    /** Addresses, fingerprints, commands. */
    val mono: TextStyleToken = TextStyleToken(13f, 18f, Weight.Regular, monospace = true),
)

data class Motion(
    val fast: Int = 120,
    val normal: Int = 220,
)
