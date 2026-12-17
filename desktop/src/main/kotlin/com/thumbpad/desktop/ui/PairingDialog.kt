package com.thumbpad.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.thumbpad.desktop.PairingUi
import com.thumbpad.ui.components.AppDialog
import com.thumbpad.ui.components.ButtonStyle
import com.thumbpad.ui.components.PillButton
import com.thumbpad.ui.components.QrCode
import com.thumbpad.ui.theme.ThumbpadTheme
import kotlinx.coroutines.delay

/** Shows the pairing QR code with its countdown; it closes itself when a phone pairs. */
@Composable
fun PairingDialog(pairing: PairingUi, pcName: String, onCancel: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(250)
            now = System.currentTimeMillis()
        }
    }
    val left = ((pairing.expiresAt - now) / 1000).coerceAtLeast(0)
    AppDialog(
        title = "Pair a phone",
        onDismiss = onCancel,
        buttons = { PillButton("Cancel", onCancel, style = ButtonStyle.Secondary) },
    ) {
        Text(
            "In the Thumbpad app on your phone, tap “Pair a computer” and scan this code.",
            style = ThumbpadTheme.type.bodySmall,
            color = ThumbpadTheme.colors.textSecondary,
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { QrCode(pairing.matrix) }
        Text(
            "New code in ${left / 60}:${"%02d".format(left % 60)} · works once",
            style = ThumbpadTheme.type.caption,
            color = if (left < 20) ThumbpadTheme.colors.warning else ThumbpadTheme.colors.textTertiary,
        )
        Text(
            "$pcName · key ${pairing.fingerprint}",
            style = ThumbpadTheme.type.mono,
            color = ThumbpadTheme.colors.textTertiary,
        )
    }
}
