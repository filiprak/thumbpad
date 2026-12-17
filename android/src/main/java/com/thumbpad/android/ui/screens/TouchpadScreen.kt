package com.thumbpad.android.ui.screens

import android.os.SystemClock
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thumbpad.android.touchpad.GestureDetector
import com.thumbpad.android.touchpad.KeyCaptureView
import com.thumbpad.android.touchpad.KeyOutput
import com.thumbpad.android.touchpad.KeyboardRelay
import com.thumbpad.android.touchpad.PadOutput
import com.thumbpad.android.ui.state.AppViewModel
import com.thumbpad.android.ui.state.Screen
import com.thumbpad.core.net.ClientState
import com.thumbpad.core.protocol.KeyCode
import com.thumbpad.core.protocol.MouseButton
import com.thumbpad.core.protocol.PowerAction
import com.thumbpad.ui.components.AppDialog
import com.thumbpad.ui.components.Banner
import com.thumbpad.ui.components.ButtonStyle
import com.thumbpad.ui.components.IconAction
import com.thumbpad.ui.components.PillButton
import com.thumbpad.ui.components.StatusPill
import com.thumbpad.ui.components.Tone
import com.thumbpad.ui.components.TopBar
import com.thumbpad.ui.theme.ThumbpadIcons
import com.thumbpad.ui.theme.ThumbpadTheme
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TouchpadScreen(vm: AppViewModel, screen: Screen.Touchpad, onScanAgain: () -> Unit) {
    val session by vm.session.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val view = LocalView.current
    val context = LocalContext.current

    // Connected while visible; leaving or backgrounding the app ends the session (the PC
    // releases any held button)
    LifecycleStartEffect(screen.keyId) {
        vm.connect()
        onStopOrDispose { vm.disconnect() }
    }
    // Keep the screen on while using the touchpad
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    var keyboardOpen by remember { mutableStateOf(false) }
    val output = remember(vm) {
        object : PadOutput {
            override fun move(dx: Float, dy: Float) { vm.activeClient?.move(dx, dy) }
            override fun scroll(dx: Float, dy: Float) { vm.activeClient?.scroll(dx, dy) }
            override fun click(button: MouseButton) { vm.activeClient?.click(button) }
            override fun button(button: MouseButton, down: Boolean) { vm.activeClient?.button(button, down) }
            override fun keyboard() { if (vm.activeClient != null) keyboardOpen = true }
        }
    }
    val stripWidth = ThumbpadTheme.sizes.scrollStrip.value
    val detector = remember(output) { GestureDetector(settings.toConfig(stripWidth), output) }
    detector.config = settings.toConfig(stripWidth)

    // Typing: the phone keyboard writes into an invisible view that forwards to the PC
    val keyCapture = remember(vm) {
        KeyCaptureView(context, KeyboardRelay(object : KeyOutput {
            override fun text(text: String) { vm.activeClient?.text(text) }
            override fun key(key: KeyCode) { vm.activeClient?.key(key) }
        }))
    }
    LaunchedEffect(keyboardOpen) { if (keyboardOpen) keyCapture.show() else keyCapture.hide() }
    // Closed with the system back gesture or the keyboard's own button
    val imeVisible = WindowInsets.isImeVisible
    var imeWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if (imeWasVisible && !imeVisible) keyboardOpen = false
        imeWasVisible = imeVisible
    }

    var powerDialog by remember { mutableStateOf(false) }

    val state = session?.state
    val connected = state is ClientState.Connected
    val name = session?.pcName ?: screen.pairing?.name ?: vm.store.pc(screen.keyId)?.name ?: "Computer"

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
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
            Toolbar(
                enabled = connected,
                keyboardOpen = keyboardOpen,
                onKeyboard = { keyboardOpen = !keyboardOpen },
                onKey = { key -> vm.activeClient?.key(key) },
                onPower = { powerDialog = true },
            )
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = ThumbpadTheme.spacing.screen)) {
                Pad(detector, enabled = connected, strip = settings.scrollStrip)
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
                Modifier.fillMaxWidth().padding(ThumbpadTheme.spacing.screen),
                horizontalArrangement = Arrangement.spacedBy(ThumbpadTheme.spacing.sm),
            ) {
                PadButton("Left", Modifier.weight(1f)) { down -> output.button(MouseButton.Left, down) }
                PadButton("Right", Modifier.weight(1f)) { down -> output.button(MouseButton.Right, down) }
            }
            // Holds the keyboard's focus; draws nothing
            AndroidView({ keyCapture })
        }

        if (powerDialog) {
            PowerDialog(
                pcName = name,
                onAction = { action ->
                    vm.activeClient?.power(action)
                    powerDialog = false
                },
                onDismiss = { powerDialog = false },
            )
        }
    }
}

/** Keyboard on the left; volume and power on the right. Quiet: the pad is the content. */
@Composable
private fun Toolbar(
    enabled: Boolean,
    keyboardOpen: Boolean,
    onKeyboard: () -> Unit,
    onKey: (KeyCode) -> Unit,
    onPower: () -> Unit,
) {
    val tint = ThumbpadTheme.colors.textSecondary
    Row(
        Modifier.fillMaxWidth().padding(horizontal = ThumbpadTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(
            ThumbpadIcons.Keyboard,
            if (keyboardOpen) "Hide keyboard" else "Type on the computer",
            onKeyboard,
            tint = if (keyboardOpen) ThumbpadTheme.colors.accent else tint,
            enabled = enabled || keyboardOpen,
        )
        Spacer(Modifier.weight(1f))
        IconAction(ThumbpadIcons.VolumeDown, "Volume down", { onKey(KeyCode.VolumeDown) }, tint = tint, enabled = enabled)
        IconAction(ThumbpadIcons.VolumeMute, "Mute", { onKey(KeyCode.Mute) }, tint = tint, enabled = enabled)
        IconAction(ThumbpadIcons.VolumeUp, "Volume up", { onKey(KeyCode.VolumeUp) }, tint = tint, enabled = enabled)
        IconAction(ThumbpadIcons.Power, "Shut down or sleep", onPower, tint = tint, enabled = enabled)
    }
}

/** Asks before the PC sleeps or shuts down; picking an action is the confirmation. */
@Composable
private fun PowerDialog(pcName: String, onAction: (PowerAction) -> Unit, onDismiss: () -> Unit) {
    AppDialog(
        title = "Turn off $pcName?",
        onDismiss = onDismiss,
        buttons = { PillButton("Cancel", onDismiss, style = ButtonStyle.Secondary) },
    ) {
        Text(
            "Unsaved work on the computer may be lost when it shuts down.",
            style = ThumbpadTheme.type.bodySmall,
            color = ThumbpadTheme.colors.textSecondary,
        )
        PillButton("Sleep", { onAction(PowerAction.Sleep) }, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary)
        PillButton("Shut down", { onAction(PowerAction.Shutdown) }, Modifier.fillMaxWidth(), style = ButtonStyle.Danger)
    }
}

/** The touch surface: every pointer event goes to the [GestureDetector]. */
@Composable
private fun Pad(detector: GestureDetector, enabled: Boolean, strip: Boolean) {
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
        if (strip) ScrollStrip(Modifier.align(Alignment.CenterStart))
        Text(
            if (enabled) {
                "Move one finger to point\nTap to click · two fingers to scroll\nTap twice and hold to drag\nTap three times to type" +
                    if (strip) "\nSlide along the left edge to scroll" else ""
            } else "",
            style = ThumbpadTheme.type.bodySmall,
            color = ThumbpadTheme.colors.textTertiary,
            textAlign = TextAlign.Center,
        )
    }
}

/** The scroll strip along the pad's left edge: a hairline and up/down arrows. */
@Composable
private fun ScrollStrip(modifier: Modifier) {
    val colors = ThumbpadTheme.colors
    Row(modifier.fillMaxHeight()) {
        Column(
            Modifier.width(ThumbpadTheme.sizes.scrollStrip).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Filled.KeyboardArrowUp, null, Modifier.size(ThumbpadTheme.sizes.iconSmall), tint = colors.textTertiary)
            Spacer(Modifier.height(ThumbpadTheme.spacing.xxl))
            Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(ThumbpadTheme.sizes.iconSmall), tint = colors.textTertiary)
        }
        Box(Modifier.width(ThumbpadTheme.sizes.divider).fillMaxHeight().background(colors.outline))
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
