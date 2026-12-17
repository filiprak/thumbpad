package com.thumbpad.android.ui.screens

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thumbpad.android.touchpad.GestureDetector
import com.thumbpad.android.touchpad.PadOutput
import com.thumbpad.android.ui.state.AppViewModel
import com.thumbpad.android.ui.state.Screen
import com.thumbpad.core.net.ClientState
import com.thumbpad.core.protocol.MouseButton
import com.thumbpad.ui.components.Banner
import com.thumbpad.ui.components.PillButton
import com.thumbpad.ui.components.StatusPill
import com.thumbpad.ui.components.Tone
import com.thumbpad.ui.components.TopBar
import com.thumbpad.ui.theme.ThumbpadTheme
import kotlinx.coroutines.delay

@Composable
fun TouchpadScreen(vm: AppViewModel, screen: Screen.Touchpad, onScanAgain: () -> Unit) {
    val session by vm.session.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val view = LocalView.current

    // Connected while visible; leaving or backgrounding the app ends the session (the PC
    // releases any held button)
    LifecycleStartEffect(screen.keyId) {
        vm.connect()
        onStopOrDispose { vm.disconnect() }
    }
    // Keep the screen on while using the touchpad
    androidx.compose.runtime.DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val haptics by rememberUpdatedState(settings.haptics)
    fun tick() {
        if (haptics) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    val output = remember(vm) {
        object : PadOutput {
            override fun move(dx: Float, dy: Float) { vm.activeClient?.move(dx, dy) }
            override fun scroll(dx: Float, dy: Float) { vm.activeClient?.scroll(dx, dy) }
            override fun click(button: MouseButton) { vm.activeClient?.click(button); tick() }
            override fun button(button: MouseButton, down: Boolean) {
                vm.activeClient?.button(button, down)
                if (down) tick()
            }
        }
    }
    val detector = remember(output) { GestureDetector(settings.toConfig(), output) }
    detector.config = settings.toConfig()

    val state = session?.state
    val name = session?.pcName ?: screen.pairing?.name ?: vm.store.pc(screen.keyId)?.name ?: "Computer"

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBar(
            title = name,
            onBack = vm::back,
            subtitle = if (screen.pairing != null) "Pairing…" else null,
        ) {
            when (state) {
                is ClientState.Connected -> StatusPill("Connected", Tone.Active)
                is ClientState.Failed -> StatusPill(if (state.reason == ClientState.Reason.PairingFailed) "Not paired" else "Can't reach", Tone.Error)
                else -> StatusPill("Connecting…", Tone.Pending)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(ThumbpadTheme.spacing.screen)) {
            Pad(detector, enabled = state is ClientState.Connected)
            if (state is ClientState.Failed) {
                Box(Modifier.align(Alignment.Center).padding(ThumbpadTheme.spacing.lg)) {
                    if (state.reason == ClientState.Reason.PairingFailed) {
                        Banner(
                            title = "Pairing didn't complete",
                            message = "The code may have expired or already been used. Show a new code on the computer and scan it again.",
                            tone = Tone.Error,
                            icon = Icons.Filled.Warning,
                        ) { PillButton("Scan again", onScanAgain) }
                    } else {
                        Banner(
                            title = "Can't reach $name",
                            message = "Check that Thumbpad is running on the computer and both are on the same network. Still trying… If you removed this phone on the computer, pair again.",
                            tone = Tone.Error,
                            icon = Icons.Filled.Warning,
                        ) { PillButton("Pair again", onScanAgain) }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = ThumbpadTheme.spacing.screen).padding(bottom = ThumbpadTheme.spacing.screen),
            horizontalArrangement = Arrangement.spacedBy(ThumbpadTheme.spacing.sm),
        ) {
            PadButton("Left", Modifier.weight(1f)) { down -> output.button(MouseButton.Left, down) }
            PadButton("Right", Modifier.weight(1f)) { down -> output.button(MouseButton.Right, down) }
        }
    }
}

/** The touch surface: every pointer event goes to the [GestureDetector]. */
@Composable
private fun Pad(detector: GestureDetector, enabled: Boolean) {
    var fingers by remember { mutableIntStateOf(0) }
    val color by animateColorAsState(
        if (fingers > 0) ThumbpadTheme.colors.surfacePressed else ThumbpadTheme.colors.surface,
        tween(ThumbpadTheme.sizes.motionFast),
        label = "pad",
    )
    LaunchedEffect(detector) {
        while (true) {
            delay(TICK_MS)
            detector.tick(SystemClock.uptimeMillis())
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .clip(ThumbpadTheme.shapes.pad)
            .background(color)
            .border(ThumbpadTheme.sizes.border, ThumbpadTheme.colors.outline, ThumbpadTheme.shapes.pad)
            .pointerInput(detector) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                            .associate { it.id.value to (it.position.x / density to it.position.y / density) }
                        detector.update(event.changes.first().uptimeMillis, pressed)
                        fingers = pressed.size
                        event.changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (enabled) "Move one finger to point\nTap to click · two fingers to scroll\nTap twice and hold to drag" else "",
            style = ThumbpadTheme.type.bodySmall,
            color = ThumbpadTheme.colors.textTertiary,
            textAlign = TextAlign.Center,
        )
    }
}

/** A physical-style button: pressed while the finger is down (so it can be held to drag). */
@Composable
private fun PadButton(label: String, modifier: Modifier, onPress: (Boolean) -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(onPress)
    Box(
        modifier
            .height(ThumbpadTheme.sizes.padButtonHeight)
            .clip(ThumbpadTheme.shapes.card)
            .background(if (pressed) ThumbpadTheme.colors.outlineStrong else ThumbpadTheme.colors.surfaceHigh)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    pressed = true
                    latest(true)
                    waitForUpOrCancellation()?.consume()
                    pressed = false
                    latest(false)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = ThumbpadTheme.type.label, color = ThumbpadTheme.colors.textSecondary)
    }
}

private const val TICK_MS = 20L
