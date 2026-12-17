package com.thumbpad.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import com.thumbpad.ui.theme.ThumbpadTheme

enum class ButtonStyle { Primary, Secondary, Danger }

/**
 * Pill button. Primary: accent fill (one per screen, the main action). Secondary: outlined.
 * Danger: outlined in the error color (remove, forget).
 */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val colors = ThumbpadTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val (container, content, border) = when (style) {
        ButtonStyle.Primary -> Triple(if (pressed) colors.accentPressed else colors.accent, colors.onAccent, Color.Transparent)
        ButtonStyle.Secondary -> Triple(if (pressed) colors.surfaceHigh else Color.Transparent, colors.textPrimary, colors.outlineStrong)
        ButtonStyle.Danger -> Triple(if (pressed) colors.surfaceHigh else Color.Transparent, colors.error, colors.error)
    }
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = ThumbpadTheme.sizes.buttonHeight)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(ThumbpadTheme.shapes.pill)
            .background(container)
            .border(ThumbpadTheme.sizes.border, border, ThumbpadTheme.shapes.pill)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = ThumbpadTheme.spacing.xl),
        horizontalArrangement = Arrangement.spacedBy(ThumbpadTheme.spacing.sm, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(ThumbpadTheme.sizes.iconSmall), tint = content)
        Text(text, style = ThumbpadTheme.type.label, color = content)
    }
}

/** Flat 48dp icon button; [tint] defaults to the primary text color. */
@Composable
fun IconAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = ThumbpadTheme.colors.textPrimary,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .size(ThumbpadTheme.sizes.touchTarget)
            .clip(ThumbpadTheme.shapes.circle)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, Modifier.size(ThumbpadTheme.sizes.icon), tint = tint)
    }
}
