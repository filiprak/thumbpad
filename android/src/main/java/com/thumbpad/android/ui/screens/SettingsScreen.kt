package com.thumbpad.android.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thumbpad.android.BuildConfig
import com.thumbpad.android.ui.state.AppViewModel
import com.thumbpad.android.ui.state.UpdateState
import com.thumbpad.android.ui.state.UpdateViewModel
import com.thumbpad.android.update.AndroidUpdater
import com.thumbpad.core.crypto.keyId
import com.thumbpad.core.update.Updater
import com.thumbpad.ui.components.ButtonStyle
import com.thumbpad.ui.components.Card
import com.thumbpad.ui.components.ListRow
import com.thumbpad.ui.components.PillButton
import com.thumbpad.ui.components.ProgressBar
import com.thumbpad.ui.components.RowDivider
import com.thumbpad.ui.components.SectionHeader
import com.thumbpad.ui.components.SliderRow
import com.thumbpad.ui.components.Spinner
import com.thumbpad.ui.components.SwitchRow
import com.thumbpad.ui.components.TopBar
import com.thumbpad.ui.theme.ThumbpadIcons
import com.thumbpad.ui.theme.ThumbpadTheme

@Composable
fun SettingsScreen(vm: AppViewModel, updates: UpdateViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val update by updates.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        updates.recheckPermission()
        onPauseOrDispose {}
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBar("Settings", vm::back)
        Column(
            Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = ThumbpadTheme.sizes.contentMaxWidth)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ThumbpadTheme.spacing.screen),
        ) {
            SectionHeader("Touchpad")
            Card {
                SliderRow(
                    "Pointer speed", settings.pointerSpeed, { v -> vm.updateSettings { it.copy(pointerSpeed = v) } },
                    0.5f..4f, "%.1f×".format(settings.pointerSpeed),
                )
                RowDivider()
                SliderRow(
                    "Pointer acceleration", settings.acceleration, { v -> vm.updateSettings { it.copy(acceleration = v) } },
                    0f..3f, if (settings.acceleration < 0.05f) "Off" else "%.1f×".format(settings.acceleration),
                    description = "Faster finger moves carry the pointer further",
                )
                RowDivider()
                SliderRow(
                    "Scroll speed", settings.scrollSpeed, { v -> vm.updateSettings { it.copy(scrollSpeed = v) } },
                    0.25f..3f, "%.1f×".format(settings.scrollSpeed),
                )
                RowDivider()
                SwitchRow("Natural scrolling", settings.naturalScroll, { v -> vm.updateSettings { it.copy(naturalScroll = v) } },
                    description = "Content moves with your fingers, like on the phone")
                RowDivider()
                SwitchRow("Tap to click", settings.tapToClick, { v -> vm.updateSettings { it.copy(tapToClick = v) } },
                    description = "One finger: left · two: right · three: middle. Three quick taps: click and type.")
                RowDivider()
                SwitchRow("Tap and drag", settings.tapAndDrag, { v -> vm.updateSettings { it.copy(tapAndDrag = v) } },
                    description = "Tap, then touch again and move to drag. Single taps click a moment later.")
                RowDivider()
                SwitchRow("Scroll strip", settings.scrollStrip, { v -> vm.updateSettings { it.copy(scrollStrip = v) } },
                    description = "Slide one finger along the pad's left edge to scroll")
            }

            SectionHeader("Updates")
            Card { UpdateRow(update, updates, context) }

            SectionHeader("About")
            Card {
                // Hidden until asked for: it's only needed to compare with the computer's list
                var showKey by remember { mutableStateOf(false) }
                ListRow(
                    title = "This phone's key",
                    subtitle = if (showKey) keyId(vm.store.identity.publicKey).chunked(4).joinToString(" ") else "Hidden · tap to show",
                    leading = ThumbpadIcons.Lock,
                    leadingTint = ThumbpadTheme.colors.accent,
                    onClick = { showKey = !showKey },
                )
                RowDivider()
                ListRow(
                    title = "Source code & help",
                    subtitle = "github.com/${Updater.REPO}",
                    leading = Icons.Filled.Info,
                    onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, "https://github.com/${Updater.REPO}".toUri()))
                    },
                )
            }
            Spacer(Modifier.height(ThumbpadTheme.spacing.xl))
        }
    }
}

@Composable
private fun UpdateRow(update: UpdateState, updates: UpdateViewModel, context: android.content.Context) {
    val version = "Version ${BuildConfig.VERSION_NAME}"
    if (!AndroidUpdater.isEnabled) {
        ListRow(version, subtitle = "Updates are off in debug builds", leading = ThumbpadIcons.Download)
        return
    }
    val subtitle = when (update) {
        UpdateState.Idle -> "Check GitHub for a newer version"
        UpdateState.Checking -> "Checking…"
        UpdateState.UpToDate -> "You have the latest version"
        is UpdateState.Available -> "Version ${update.release.version} is available"
        is UpdateState.Downloading -> "Downloading… ${(update.progress * 100).toInt()}%"
        is UpdateState.NeedsPermission -> "Allow Thumbpad to install apps, then come back"
        is UpdateState.Ready -> "Downloaded, ready to install"
        is UpdateState.Failed -> update.message
    }
    ListRow(
        title = version,
        subtitle = subtitle,
        subtitleColor = when (update) {
            is UpdateState.Available, is UpdateState.Ready -> ThumbpadTheme.colors.accent
            is UpdateState.Failed -> ThumbpadTheme.colors.error
            else -> ThumbpadTheme.colors.textSecondary
        },
        leading = ThumbpadIcons.Download,
    ) {
        when (update) {
            is UpdateState.Available -> PillButton("Download", { updates.download(update.release) })
            is UpdateState.NeedsPermission -> PillButton("Allow", { context.startActivity(AndroidUpdater.allowInstallsIntent(context)) })
            is UpdateState.Ready -> PillButton("Install", { context.startActivity(AndroidUpdater.installIntent(context, update.apk)) })
            UpdateState.Checking, is UpdateState.Downloading -> Spinner()
            else -> PillButton("Check", { updates.check() }, style = ButtonStyle.Secondary)
        }
    }
    if (update is UpdateState.Downloading) {
        ProgressBar(update.progress, Modifier.padding(horizontal = ThumbpadTheme.spacing.lg).padding(bottom = ThumbpadTheme.spacing.md))
    }
}
