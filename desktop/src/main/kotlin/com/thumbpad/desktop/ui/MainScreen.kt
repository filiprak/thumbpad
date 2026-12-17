package com.thumbpad.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.thumbpad.desktop.DesktopUi
import com.thumbpad.desktop.UpdateUi
import com.thumbpad.desktop.input.UinputAccess
import com.thumbpad.desktop.store.PairedPhone
import com.thumbpad.desktop.update.DesktopUpdater
import com.thumbpad.ui.components.Banner
import com.thumbpad.ui.components.ButtonStyle
import com.thumbpad.ui.components.Card
import com.thumbpad.ui.components.ConfirmDialog
import com.thumbpad.ui.components.EmptyState
import com.thumbpad.ui.components.IconAction
import com.thumbpad.ui.components.ListRow
import com.thumbpad.ui.components.Notice
import com.thumbpad.ui.components.PillButton
import com.thumbpad.ui.components.ProgressBar
import com.thumbpad.ui.components.RowDivider
import com.thumbpad.ui.components.SectionHeader
import com.thumbpad.ui.components.Spinner
import com.thumbpad.ui.components.StatusPill
import com.thumbpad.ui.components.SwitchRow
import com.thumbpad.ui.components.Tone
import com.thumbpad.ui.theme.ThumbpadIcons
import com.thumbpad.ui.theme.ThumbpadTheme
import java.text.DateFormat
import java.util.Date

/** Everything the main window can do; implemented by the controller. */
interface MainActions {
    fun pair()
    fun cancelPairing()
    fun remove(phone: PairedPhone)
    fun grantInputAccess()
    fun retryInput()
    fun checkForUpdates()
    fun installUpdate(update: UpdateUi.Available)
    fun setAutostart(enabled: Boolean)
}

@Composable
fun MainScreen(ui: DesktopUi, phones: List<PairedPhone>, connected: Set<String>, actions: MainActions) {
    var removing by remember { mutableStateOf<PairedPhone?>(null) }
    val s = ThumbpadTheme.spacing

    Box(Modifier.fillMaxSize().background(ThumbpadTheme.colors.background)) {
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = ThumbpadTheme.sizes.contentMaxWidth)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = s.xl, vertical = s.xl),
        ) {
            Header(ui, connected.isNotEmpty())

            if (ui.inputProblem != null) {
                Spacer(Modifier.height(s.lg))
                InputProblem(ui, actions)
            }

            SectionHeader("Phones")
            Card {
                if (phones.isEmpty()) {
                    EmptyState(
                        icon = ThumbpadIcons.Phone,
                        title = "No phones yet",
                        message = "Pair your phone once; afterwards it connects by itself whenever both are on the same network.",
                    )
                } else {
                    phones.forEachIndexed { i, phone ->
                        if (i > 0) RowDivider()
                        val online = phone.keyId in connected
                        ListRow(
                            title = phone.name,
                            subtitle = if (online) "Connected" else "Paired ${DateFormat.getDateInstance().format(Date(phone.pairedAt))}",
                            subtitleColor = if (online) ThumbpadTheme.colors.accent else ThumbpadTheme.colors.textSecondary,
                            leading = ThumbpadIcons.Phone,
                            leadingTint = if (online) ThumbpadTheme.colors.accent else ThumbpadTheme.colors.textSecondary,
                        ) {
                            IconAction(Icons.Filled.Delete, "Remove ${phone.name}", { removing = phone }, tint = ThumbpadTheme.colors.textSecondary)
                        }
                    }
                }
            }
            Spacer(Modifier.height(s.lg))
            PillButton("Pair a phone", actions::pair, Modifier.fillMaxWidth(), icon = ThumbpadIcons.QrCode)

            SectionHeader("Updates")
            Card { UpdateSection(ui.update, actions) }

            SectionHeader("This computer")
            Card {
                ListRow(
                    title = ui.pcName,
                    subtitle = ui.addresses.joinToString(", ").ifEmpty { "No network" } + " · UDP ${ui.port}",
                    leading = ThumbpadIcons.Computer,
                )
                RowDivider()
                ListRow(
                    title = "End-to-end encrypted",
                    subtitle = "Only paired phones can move this mouse. Traffic is encrypted and authenticated (Noise IK, ChaCha20-Poly1305).",
                    leading = ThumbpadIcons.Lock,
                    leadingTint = ThumbpadTheme.colors.accent,
                )
                RowDivider()
                if (ui.autostart != null) {
                    SwitchRow(
                        "Start with the computer",
                        ui.autostart,
                        actions::setAutostart,
                        description = "Opens in the tray when you log in, ready for your phone",
                        leading = ThumbpadIcons.Power,
                    )
                } else {
                    ListRow(
                        title = "Start with the computer",
                        subtitle = "Available in the installed app",
                        leading = ThumbpadIcons.Power,
                    )
                }
            }
            Spacer(Modifier.height(s.xl))
        }

        ui.notice?.let { Notice(it, Modifier.align(Alignment.BottomCenter).padding(bottom = s.xl)) }

        ui.pairing?.let { PairingDialog(it, ui.pcName, actions::cancelPairing) }

        removing?.let { phone ->
            ConfirmDialog(
                title = "Remove ${phone.name}?",
                message = "It will no longer be able to control this computer until you pair it again.",
                confirmText = "Remove",
                onConfirm = { actions.remove(phone); removing = null },
                onDismiss = { removing = null },
            )
        }
    }
}

@Composable
private fun Header(ui: DesktopUi, anyConnected: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(ThumbpadIcons.Touchpad, null, Modifier.size(ThumbpadTheme.sizes.iconLarge), tint = ThumbpadTheme.colors.accent)
        Spacer(Modifier.size(ThumbpadTheme.spacing.md))
        Text("Thumbpad", style = ThumbpadTheme.type.display, color = ThumbpadTheme.colors.textPrimary, modifier = Modifier.weight(1f))
        when {
            ui.inputProblem != null -> StatusPill("No mouse access", Tone.Error)
            anyConnected -> StatusPill("Connected", Tone.Active)
            else -> StatusPill("Ready", Tone.Idle)
        }
    }
}

@Composable
private fun InputProblem(ui: DesktopUi, actions: MainActions) {
    val linux = UinputAccess.isLinux
    Banner(
        title = "Thumbpad can't move the mouse yet",
        message = if (linux) {
            "It needs access to the virtual input device (${UinputAccess.DEVICE}). Grant it once with your password, or run:"
        } else {
            ui.inputProblem ?: ""
        },
        tone = Tone.Error,
        icon = Icons.Filled.Warning,
    ) {
        if (linux) {
            SelectionContainer {
                Text(UinputAccess.MANUAL_COMMAND, style = ThumbpadTheme.type.mono, color = ThumbpadTheme.colors.textSecondary)
            }
        }
        Spacer(Modifier.height(ThumbpadTheme.spacing.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(ThumbpadTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            if (linux) PillButton("Grant access", actions::grantInputAccess, enabled = !ui.grantingAccess)
            PillButton("Try again", actions::retryInput, style = ButtonStyle.Secondary, icon = Icons.Filled.Refresh)
            if (ui.grantingAccess) Spinner()
        }
    }
}

@Composable
private fun UpdateSection(update: UpdateUi, actions: MainActions) {
    val version = "Version ${DesktopUpdater.currentVersion}"
    if (!DesktopUpdater.isSupported) {
        ListRow(title = version, subtitle = "Updates are available in the installed app", leading = ThumbpadIcons.Download)
        return
    }
    val subtitle = when (update) {
        UpdateUi.Idle -> "Check GitHub for a newer version"
        UpdateUi.Checking -> "Checking…"
        UpdateUi.UpToDate -> "You have the latest version"
        is UpdateUi.Available -> "Version ${update.release.version} is available"
        is UpdateUi.Downloading -> "Downloading… ${(update.progress * 100).toInt()}%"
        UpdateUi.Installing -> "Installing… the app restarts when done"
        is UpdateUi.Failed -> update.message
    }
    ListRow(
        title = version,
        subtitle = subtitle,
        subtitleColor = when (update) {
            is UpdateUi.Available -> ThumbpadTheme.colors.accent
            is UpdateUi.Failed -> ThumbpadTheme.colors.error
            else -> ThumbpadTheme.colors.textSecondary
        },
        leading = ThumbpadIcons.Download,
    ) {
        when (update) {
            is UpdateUi.Available -> PillButton("Update", { actions.installUpdate(update) })
            UpdateUi.Checking, UpdateUi.Installing, is UpdateUi.Downloading -> Spinner()
            else -> PillButton("Check", actions::checkForUpdates, style = ButtonStyle.Secondary)
        }
    }
    if (update is UpdateUi.Downloading) {
        ProgressBar(update.progress, Modifier.padding(horizontal = ThumbpadTheme.spacing.lg).padding(bottom = ThumbpadTheme.spacing.md))
    }
}
