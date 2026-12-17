package com.thumbpad.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thumbpad.design.TextStyleToken
import com.thumbpad.design.Tokens

// Adapters from the toolkit-free tokens (design module) to Compose types. No values are defined
// here: change them in design/src/main/kotlin/com/thumbpad/design/Tokens.kt.

private fun c(argb: Long) = Color(argb.toInt())

@Immutable
class ThumbpadColors(t: com.thumbpad.design.ColorRoles = Tokens.colors) {
    val background = c(t.background)
    val surface = c(t.surface)
    val surfaceHigh = c(t.surfaceHigh)
    val surfacePressed = c(t.surfacePressed)
    val outline = c(t.outline)
    val outlineStrong = c(t.outlineStrong)
    val textPrimary = c(t.textPrimary)
    val textSecondary = c(t.textSecondary)
    val textTertiary = c(t.textTertiary)
    val accent = c(t.accent)
    val accentPressed = c(t.accentPressed)
    val onAccent = c(t.onAccent)
    val warning = c(t.warning)
    val error = c(t.error)
    val qrForeground = c(t.qrForeground)
    val qrBackground = c(t.qrBackground)
    val scrim = c(t.scrim)
}

private fun TextStyleToken.toStyle() = TextStyle(
    fontSize = sizeSp.sp,
    lineHeight = lineHeightSp.sp,
    fontWeight = FontWeight(weight.value),
    letterSpacing = letterSpacingSp.sp,
    fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
)

@Immutable
class ThumbpadType(t: com.thumbpad.design.TypeScale = Tokens.type) {
    val display = t.display.toStyle()
    val title = t.title.toStyle()
    val body = t.body.toStyle()
    val bodySmall = t.bodySmall.toStyle()
    val label = t.label.toStyle()
    val overline = t.overline.toStyle()
    val caption = t.caption.toStyle()
    val mono = t.mono.toStyle()
}

@Immutable
class ThumbpadSpacing(t: com.thumbpad.design.Spacing = Tokens.spacing) {
    val xxs: Dp = t.xxs.dp
    val xs: Dp = t.xs.dp
    val sm: Dp = t.sm.dp
    val md: Dp = t.md.dp
    val lg: Dp = t.lg.dp
    val xl: Dp = t.xl.dp
    val xxl: Dp = t.xxl.dp
    val xxxl: Dp = t.xxxl.dp
    val screen: Dp = t.screen.dp
}

@Immutable
class ThumbpadShapes(t: com.thumbpad.design.Radii = Tokens.radii) {
    val small: Shape = RoundedCornerShape(t.small.dp)
    val card: Shape = RoundedCornerShape(t.card.dp)
    val pad: Shape = RoundedCornerShape(t.pad.dp)
    val dialog: Shape = RoundedCornerShape(t.dialog.dp)
    val pill: Shape = RoundedCornerShape(percent = 50)
    val circle: Shape = CircleShape
}

@Immutable
class ThumbpadSizes(t: com.thumbpad.design.Sizes = Tokens.sizes) {
    val touchTarget: Dp = t.touchTarget.dp
    val iconSmall: Dp = t.iconSmall.dp
    val icon: Dp = t.icon.dp
    val iconLarge: Dp = t.iconLarge.dp
    val emptyStateIcon: Dp = t.emptyStateIcon.dp
    val statusDot: Dp = t.statusDot.dp
    val buttonHeight: Dp = t.buttonHeight.dp
    val rowMinHeight: Dp = t.rowMinHeight.dp
    val padButtonHeight: Dp = t.padButtonHeight.dp
    val divider: Dp = t.divider.dp
    val border: Dp = t.border.dp
    val qrCode: Dp = t.qrCode.dp
    val scanFrame: Dp = t.scanFrame.dp
    val progressStroke: Dp = t.progressStroke.dp
    val sliderTrack: Dp = t.sliderTrack.dp
    val sliderThumb: Dp = t.sliderThumb.dp
    val scrollStrip: Dp = t.scrollStrip.dp
    val contentMaxWidth: Dp = t.contentMaxWidth.dp
    val motionFast: Int = Tokens.motion.fast
    val motionNormal: Int = Tokens.motion.normal
}
