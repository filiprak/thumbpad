package com.thumbpad.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import com.thumbpad.ui.theme.ThumbpadTheme

/**
 * On/off setting: optional leading icon (lines up with [ListRow]s in the same card), title,
 * optional description, switch; the whole row toggles.
 */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    leading: ImageVector? = null,
) {
    val colors = ThumbpadTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ThumbpadTheme.sizes.rowMinHeight)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .padding(horizontal = ThumbpadTheme.spacing.lg, vertical = ThumbpadTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Icon(leading, null, Modifier.size(ThumbpadTheme.sizes.icon), tint = colors.textSecondary)
            Spacer(Modifier.width(ThumbpadTheme.spacing.lg))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = ThumbpadTheme.type.body, color = colors.textPrimary)
            if (description != null) Text(description, style = ThumbpadTheme.type.bodySmall, color = colors.textSecondary)
        }
        Spacer(Modifier.width(ThumbpadTheme.spacing.md))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.surfaceHigh,
                uncheckedBorderColor = colors.outlineStrong,
            ),
        )
    }
}

/**
 * Labelled slider with the current value shown on the right ([valueLabel]). The handle is a round
 * dot on a thin pill track (not Material 3's vertical bar).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SliderRow(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    val colors = ThumbpadTheme.colors
    val sizes = ThumbpadTheme.sizes
    Column(modifier.fillMaxWidth().padding(horizontal = ThumbpadTheme.spacing.lg, vertical = ThumbpadTheme.spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = ThumbpadTheme.type.body, color = colors.textPrimary, modifier = Modifier.weight(1f))
            Text(valueLabel, style = ThumbpadTheme.type.label, color = colors.textSecondary)
        }
        if (description != null) Text(description, style = ThumbpadTheme.type.bodySmall, color = colors.textSecondary)
        val state = remember(valueRange) { SliderState(value, 0, valueRange) }
        LaunchedEffect(value) { if (state.value != value) state.value = value }
        Slider(
            state = state,
            onValueChange = { state.value = it; onValueChange(it) },
            thumb = {
                Box(Modifier.size(sizes.sliderThumb).clip(ThumbpadTheme.shapes.circle).background(colors.accent))
            },
            track = { s ->
                val span = valueRange.endInclusive - valueRange.start
                val fraction = if (span > 0f) ((s.value - valueRange.start) / span).coerceIn(0f, 1f) else 0f
                Box(Modifier.fillMaxWidth().height(sizes.sliderTrack).clip(ThumbpadTheme.shapes.pill).background(colors.outline)) {
                    Box(Modifier.fillMaxWidth(fraction).height(sizes.sliderTrack).background(colors.accent))
                }
            },
        )
    }
}
