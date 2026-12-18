package com.thumbpad.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import com.thumbpad.ui.theme.ThumbpadTheme

/**
 * One-line text field holding [state], with a label above it, a [placeholder] while empty and an
 * optional [error] below (which also turns the border red). The border is accent while focused.
 */
@Composable
fun TextInput(
    label: String,
    state: TextFieldState,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
) {
    val colors = ThumbpadTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val border = when {
        error != null -> colors.error
        focused -> colors.accent
        else -> colors.outlineStrong
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ThumbpadTheme.spacing.xs)) {
        Text(label, style = ThumbpadTheme.type.label, color = colors.textSecondary)
        BasicTextField(
            state = state,
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = ThumbpadTheme.type.body.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth(),
            decorator = { field ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ThumbpadTheme.sizes.buttonHeight)
                        .clip(ThumbpadTheme.shapes.small)
                        .background(colors.surface)
                        .border(ThumbpadTheme.sizes.border, border, ThumbpadTheme.shapes.small)
                        .padding(horizontal = ThumbpadTheme.spacing.md),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (state.text.isEmpty()) Text(placeholder, style = ThumbpadTheme.type.body, color = colors.textTertiary)
                    field()
                }
            },
        )
        if (error != null) Text(error, style = ThumbpadTheme.type.caption, color = colors.error)
    }
}
