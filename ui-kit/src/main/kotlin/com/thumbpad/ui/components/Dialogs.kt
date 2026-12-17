package com.thumbpad.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import com.thumbpad.ui.theme.ThumbpadTheme

/**
 * Centered dialog card over a scrim, drawn in-window (fill the screen/window with it). Tapping
 * the scrim calls [onDismiss]. Buttons go in [buttons], right-aligned; with [centered] the title,
 * content and buttons are centered instead (dialogs built around a picture, like a QR code).
 */
@Composable
fun AppDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    centered: Boolean = false,
    buttons: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(ThumbpadTheme.colors.scrim)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier
                .padding(ThumbpadTheme.spacing.xl)
                .widthIn(max = ThumbpadTheme.sizes.contentMaxWidth)
                .clip(ThumbpadTheme.shapes.dialog)
                .background(ThumbpadTheme.colors.surfaceHigh)
                .clickable(remember { MutableInteractionSource() }, indication = null) {} // swallow
                .padding(ThumbpadTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(ThumbpadTheme.spacing.md),
            horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            Text(
                title,
                style = ThumbpadTheme.type.title,
                color = ThumbpadTheme.colors.textPrimary,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            )
            content()
            Row(
                Modifier.fillMaxWidth().padding(top = ThumbpadTheme.spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(ThumbpadTheme.spacing.sm, if (centered) Alignment.CenterHorizontally else Alignment.End),
                content = buttons,
            )
        }
    }
}

/** [AppDialog] asking to confirm a destructive action. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    cancelText: String = "Cancel",
) {
    AppDialog(
        title = title,
        onDismiss = onDismiss,
        buttons = {
            PillButton(cancelText, onDismiss, style = ButtonStyle.Secondary)
            PillButton(confirmText, onConfirm, style = ButtonStyle.Danger)
        },
    ) {
        Text(message, style = ThumbpadTheme.type.bodySmall, color = ThumbpadTheme.colors.textSecondary)
    }
}
