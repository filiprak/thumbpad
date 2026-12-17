package com.thumbpad.android.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thumbpad.android.ui.state.AppViewModel
import com.thumbpad.android.ui.state.PcItem
import com.thumbpad.android.ui.state.Screen
import com.thumbpad.android.ui.state.UpdateState
import com.thumbpad.android.ui.state.UpdateViewModel
import com.thumbpad.ui.components.Banner
import com.thumbpad.ui.components.Card
import com.thumbpad.ui.components.ConfirmDialog
import com.thumbpad.ui.components.EmptyState
import com.thumbpad.ui.components.IconAction
import com.thumbpad.ui.components.ListRow
import com.thumbpad.ui.components.PillButton
import com.thumbpad.ui.components.RowDivider
import com.thumbpad.ui.components.SectionHeader
import com.thumbpad.ui.components.StatusDot
import com.thumbpad.ui.components.Tone
import com.thumbpad.ui.theme.ThumbpadIcons
import com.thumbpad.ui.theme.ThumbpadTheme

@Composable
fun HomeScreen(vm: AppViewModel, updates: UpdateViewModel, networkAllowed: Boolean, onAllowNetwork: () -> Unit) {
    val computers by vm.computers.collectAsStateWithLifecycle()
    val update by updates.state.collectAsStateWithLifecycle()
    HomeContent(
        computers = computers,
        updateAvailable = (update as? UpdateState.Available)?.release?.version?.toString(),
        networkAllowed = networkAllowed,
        onAllowNetwork = onAllowNetwork,
        onOpen = { vm.open(Screen.Touchpad(it.keyId)) },
        onForget = { vm.forget(it.keyId) },
        onPair = { vm.open(Screen.Scan) },
        onSettings = { vm.open(Screen.Settings) },
    )
}

@Composable
fun HomeContent(
    computers: List<PcItem>,
    updateAvailable: String?,
    networkAllowed: Boolean,
    onAllowNetwork: () -> Unit,
    onOpen: (PcItem) -> Unit,
    onForget: (PcItem) -> Unit,
    onPair: () -> Unit,
    onSettings: () -> Unit,
) {
    val s = ThumbpadTheme.spacing
    var forgetting by remember { mutableStateOf<PcItem?>(null) }
    val paired = computers.filter { it.paired != null }
    val nearby = computers.filter { it.paired == null }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Column(
                Modifier
                    .weight(1f)
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = ThumbpadTheme.sizes.contentMaxWidth)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = s.screen),
            ) {
                Row(Modifier.padding(top = s.lg), verticalAlignment = Alignment.CenterVertically) {
                    Icon(ThumbpadIcons.Touchpad, null, Modifier.size(ThumbpadTheme.sizes.iconLarge), tint = ThumbpadTheme.colors.accent)
                    Spacer(Modifier.size(s.md))
                    Text("Thumbpad", style = ThumbpadTheme.type.display, color = ThumbpadTheme.colors.textPrimary, modifier = Modifier.weight(1f))
                    IconAction(Icons.Filled.Settings, "Settings", onSettings)
                }

                if (!networkAllowed) {
                    Spacer(Modifier.height(s.lg))
                    Banner(
                        title = "Local network access needed",
                        message = "Thumbpad talks to your computer over the local network. Allow it to find and control your PCs.",
                        tone = Tone.Error,
                        icon = Icons.Filled.Warning,
                    ) { PillButton("Allow", onAllowNetwork) }
                }
                if (updateAvailable != null) {
                    Spacer(Modifier.height(s.lg))
                    Banner(
                        title = "Update available",
                        message = "Version $updateAvailable is ready to install.",
                        tone = Tone.Active,
                        icon = ThumbpadIcons.Download,
                    ) { PillButton("Open settings", onSettings) }
                }

                SectionHeader("Your computers")
                Card {
                    if (paired.isEmpty()) {
                        EmptyState(
                            icon = ThumbpadIcons.Computer,
                            title = "No computers yet",
                            message = "Install Thumbpad on your Linux or Windows PC, click “Pair a phone” there, then scan the code with “Pair a computer” below.",
                        )
                    }
                    paired.forEachIndexed { i, pc ->
                        if (i > 0) RowDivider()
                        val online = pc.found != null
                        ListRow(
                            title = pc.name,
                            subtitle = if (online) "On this network" else "Not found right now · tap to try",
                            subtitleColor = if (online) ThumbpadTheme.colors.accent else ThumbpadTheme.colors.textTertiary,
                            leading = ThumbpadIcons.Computer,
                            leadingTint = if (online) ThumbpadTheme.colors.accent else ThumbpadTheme.colors.textSecondary,
                            onClick = { onOpen(pc) },
                        ) {
                            StatusDot(if (online) Tone.Active else Tone.Idle)
                            IconAction(Icons.Filled.Delete, "Forget ${pc.name}", { forgetting = pc }, tint = ThumbpadTheme.colors.textTertiary)
                        }
                    }
                }

                if (nearby.isNotEmpty()) {
                    SectionHeader("Nearby, not paired")
                    Card {
                        nearby.forEachIndexed { i, pc ->
                            if (i > 0) RowDivider()
                            ListRow(
                                title = pc.name,
                                subtitle = "Show its pairing code and scan it",
                                leading = ThumbpadIcons.Computer,
                                onClick = onPair,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(s.xl))
            }
            PillButton(
                "Pair a computer",
                onPair,
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = ThumbpadTheme.sizes.contentMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = s.screen, vertical = s.lg),
                icon = ThumbpadIcons.QrCode,
            )
        }

        forgetting?.let { pc ->
            ConfirmDialog(
                title = "Forget ${pc.name}?",
                message = "This phone stops connecting to it. To use it again, pair again with a new code from the computer.",
                confirmText = "Forget",
                onConfirm = { onForget(pc); forgetting = null },
                onDismiss = { forgetting = null },
            )
        }
    }
}
