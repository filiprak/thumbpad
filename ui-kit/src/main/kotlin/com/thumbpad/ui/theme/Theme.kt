package com.thumbpad.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

private val LocalColors = staticCompositionLocalOf { ThumbpadColors() }
private val LocalType = staticCompositionLocalOf { ThumbpadType() }
private val LocalSpacing = staticCompositionLocalOf { ThumbpadSpacing() }
private val LocalShapes = staticCompositionLocalOf { ThumbpadShapes() }
private val LocalSizes = staticCompositionLocalOf { ThumbpadSizes() }

/**
 * Entry point of the Thumbpad design system, used by both apps. Wrap each app once and read
 * tokens through [ThumbpadTheme] (`ThumbpadTheme.colors.accent`, `ThumbpadTheme.spacing.lg`).
 * Values come from the `design` module ([com.thumbpad.design.Tokens]); see DESIGN.md.
 *
 * Material 3 is configured underneath so stock widgets (Slider, Switch, ripple) match, but UI code
 * should use Thumbpad tokens and `com.thumbpad.ui.components`.
 */
@Composable
fun ThumbpadTheme(content: @Composable () -> Unit) {
    val colors = ThumbpadColors()
    val scheme = darkColorScheme(
        primary = colors.accent,
        onPrimary = colors.onAccent,
        background = colors.background,
        onBackground = colors.textPrimary,
        surface = colors.surface,
        onSurface = colors.textPrimary,
        surfaceVariant = colors.surfaceHigh,
        onSurfaceVariant = colors.textSecondary,
        surfaceContainerHighest = colors.surfaceHigh,
        outline = colors.outline,
        error = colors.error,
    )
    CompositionLocalProvider(
        LocalColors provides colors,
        LocalType provides ThumbpadType(),
        LocalSpacing provides ThumbpadSpacing(),
        LocalShapes provides ThumbpadShapes(),
        LocalSizes provides ThumbpadSizes(),
    ) {
        MaterialTheme(colorScheme = scheme) {
            CompositionLocalProvider(LocalIndication provides ripple(color = colors.textPrimary)) {
                content()
            }
        }
    }
}

object ThumbpadTheme {
    val colors: ThumbpadColors @Composable @ReadOnlyComposable get() = LocalColors.current
    val type: ThumbpadType @Composable @ReadOnlyComposable get() = LocalType.current
    val spacing: ThumbpadSpacing @Composable @ReadOnlyComposable get() = LocalSpacing.current
    val shapes: ThumbpadShapes @Composable @ReadOnlyComposable get() = LocalShapes.current
    val sizes: ThumbpadSizes @Composable @ReadOnlyComposable get() = LocalSizes.current
}
