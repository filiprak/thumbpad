package com.thumbpad.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.thumbpad.ui.theme.ThumbpadTheme

/** On/off setting: title, optional description, switch; the whole row toggles. */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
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

@OptIn(ExperimentalMaterial3Api::class)
/** Labelled slider with the current value shown on the right ([valueLabel]). */
@Composable
fun SliderRow(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    modifier: Modifier = Modifier,
) {
    val colors = ThumbpadTheme.colors
    Column(modifier.fillMaxWidth().padding(horizontal = ThumbpadTheme.spacing.lg, vertical = ThumbpadTheme.spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = ThumbpadTheme.type.body, color = colors.textPrimary, modifier = Modifier.weight(1f))
            Text(valueLabel, style = ThumbpadTheme.type.label, color = colors.textSecondary)
        }
        val state = remember(valueRange) { SliderState(value, 0, valueRange) }
        LaunchedEffect(value) { if (state.value != value) state.value = value }
        Slider(
            state = state,
            onValueChange = { state.value = it; onValueChange(it) },
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.outline,
            ),
        )
    }
}
