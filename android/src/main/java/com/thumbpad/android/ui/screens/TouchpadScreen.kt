package com.thumbpad.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thumbpad.android.data.Shortcut
import com.thumbpad.android.touchpad.GestureDetector
import com.thumbpad.android.touchpad.KeyCaptureView
import com.thumbpad.android.touchpad.KeyOutput
import com.thumbpad.android.touchpad.KeyboardRelay
import com.thumbpad.android.touchpad.PadOutput
import com.thumbpad.android.ui.state.AppViewModel
import com.thumbpad.android.ui.state.Screen
import com.thumbpad.core.net.ClientState
import com.thumbpad.core.protocol.BtDevice
import com.thumbpad.core.protocol.BtKind
import com.thumbpad.core.protocol.BtSnapshot
import com.thumbpad.core.protocol.BtStatus
import com.thumbpad.core.protocol.KeyCode
import com.thumbpad.core.protocol.MouseButton
import com.thumbpad.core.protocol.PowerAction
import com.thumbpad.core.protocol.Protocol
import com.thumbpad.core.protocol.WebUrl
import com.thumbpad.ui.components.AppDialog
import com.thumbpad.ui.components.Banner
import com.thumbpad.ui.components.ButtonStyle
import com.thumbpad.ui.components.IconAction
import com.thumbpad.ui.components.ListRow
import com.thumbpad.ui.components.RowDivider
import com.thumbpad.ui.components.Spinner
import com.thumbpad.ui.components.Notice
import com.thumbpad.ui.components.TextInput
import com.thumbpad.ui.components.PillButton
import com.thumbpad.ui.components.StatusPill
import com.thumbpad.ui.components.Tone
import com.thumbpad.ui.components.TopBar
import com.thumbpad.ui.theme.ThumbpadIcons
import com.thumbpad.ui.theme.ThumbpadTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    var volumeOpen by remember { mutableStateOf(false) }
    var shortcutsOpen by remember { mutableStateOf(false) }
    var bluetoothOpen by remember { mutableStateOf(false) }
    // The bottom row's height, which the popups above it clear
    val padButtonHeight = ThumbpadTheme.sizes.padButtonHeight
    var actionSize by remember { mutableStateOf(padButtonHeight) }
    // The shortcut being edited: null = none, NEW_SHORTCUT = adding one
    var editing by remember { mutableStateOf<Shortcut?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(NOTICE_MS)
            notice = null
        }
    }
    val shortcuts by vm.shortcuts.collectAsStateWithLifecycle()
    // Text copied on the PC goes on the phone's clipboard. Android 13+ confirms that itself.
    LaunchedEffect(vm) {
        vm.copied.collect { copied ->
            val pc = vm.session.value?.pcName ?: "the computer"
            if (copied.text.isEmpty()) {
                notice = "Nothing selected on $pc"
                return@collect
            }
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard.setPrimaryClip(ClipData.newPlainText("Thumbpad", copied.text))
            notice = when {
                copied.truncated -> "Copied the first ${Protocol.MAX_CLIP_BYTES / 1024} KB from $pc"
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> "Copied from $pc"
                else -> null
            }
        }
    }
    val icons by vm.icons.collectAsStateWithLifecycle()
    val bluetooth by vm.bluetooth.collectAsStateWithLifecycle()
    LaunchedEffect(vm) {
        vm.bluetoothFailed.collect { device ->
            notice = if (device.connected) "Couldn't disconnect ${device.name}" else "Couldn't connect ${device.name}"
        }
    }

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
                IconAction(
                    ThumbpadIcons.Copy, "Copy the selected text from the computer", vm::copyFromPc,
                    tint = ThumbpadTheme.colors.textSecondary, enabled = connected,
                )
                when (state) {
                    is ClientState.Connected -> StatusPill("Connected", Tone.Active)
                    is ClientState.Failed -> StatusPill(if (state.reason == ClientState.Reason.PairingFailed) "Not paired" else "Can't reach", Tone.Error)
                    else -> StatusPill("Connecting…", Tone.Pending)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = ThumbpadTheme.spacing.screen)) {
                Pad(detector, strip = settings.scrollStrip, keyboardOpen = keyboardOpen) { keyboardOpen = false }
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
            // Everything to tap sits in one row at the bottom, within the thumb's reach. Tapping the
            // pad is the left click, so that button's place goes to these actions: square ones (as
            // big as fits, at most the pad button height) and the wider Right button. Actions
            // beyond the first few scroll sideways.
            BoxWithConstraints(Modifier.fillMaxWidth().padding(ThumbpadTheme.spacing.screen)) {
                val gap = ThumbpadTheme.spacing.sm
                val side = minOf(ThumbpadTheme.sizes.padButtonHeight, (maxWidth - gap * VISIBLE_ACTIONS) / (VISIBLE_ACTIONS + RIGHT_SHARE))
                LaunchedEffect(side) { actionSize = side }
                val strip = minOf(side * ACTIONS + gap * (ACTIONS - 1), maxWidth - gap - side * RIGHT_SHARE)
                Row(
                    Modifier.fillMaxWidth().height(side),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    ActionStrip(Modifier.width(strip).fillMaxHeight(), gap) {
                        ActionButton(ThumbpadIcons.Power, "Shut down or sleep", Modifier.size(side), active = powerDialog, enabled = connected) {
                            powerDialog = true
                        }
                        ActionButton(
                            ThumbpadIcons.Keyboard, if (keyboardOpen) "Hide keyboard" else "Type on the computer", Modifier.size(side),
                            active = keyboardOpen, enabled = connected || keyboardOpen,
                        ) { keyboardOpen = !keyboardOpen }
                        ActionButton(ThumbpadIcons.VolumeUp, "Volume controls", Modifier.size(side), active = volumeOpen, enabled = connected) {
                            volumeOpen = !volumeOpen
                        }
                        ActionButton(ThumbpadIcons.Link, "Web shortcuts", Modifier.size(side), active = shortcutsOpen, enabled = connected) {
                            keyboardOpen = false
                            shortcutsOpen = !shortcutsOpen
                        }
                        ActionButton(ThumbpadIcons.Bluetooth, "Bluetooth devices", Modifier.size(side), active = bluetoothOpen, enabled = connected) {
                            keyboardOpen = false
                            bluetoothOpen = !bluetoothOpen
                        }
                    }
                    PadButton("Right", Modifier.weight(1f)) { down -> output.button(MouseButton.Right, down) }
                }
            }
            // Holds the keyboard's focus; draws nothing
            AndroidView({ keyCapture })
        }

        if (volumeOpen && connected) {
            BackHandler { volumeOpen = false }
            VolumePopup(barHeight = actionSize, onKey = { key -> vm.activeClient?.key(key) }, onDismiss = { volumeOpen = false })
        }

        if (shortcutsOpen && connected) {
            BackHandler { shortcutsOpen = false }
            LaunchedEffect(shortcuts) { vm.loadIcons() }
            ShortcutsPopup(
                barHeight = actionSize,
                shortcuts = shortcuts,
                icons = icons,
                pcName = name,
                onOpen = { shortcut ->
                    vm.openShortcut(shortcut)
                    shortcutsOpen = false
                    notice = "Opening ${WebUrl.host(shortcut.url)}"
                },
                onEdit = { editing = it },
                onAdd = { editing = NEW_SHORTCUT },
                onDismiss = { shortcutsOpen = false },
            )
        }

        if (bluetoothOpen && connected) {
            BackHandler { bluetoothOpen = false }
            // The PC answers with its devices; asked again now and then, to follow changes made there
            LaunchedEffect(Unit) {
                while (true) {
                    vm.refreshBluetooth()
                    delay(BLUETOOTH_REFRESH_MS)
                }
            }
            BluetoothPopup(
                barHeight = actionSize,
                snapshot = bluetooth,
                pcName = name,
                onToggle = vm::toggleBluetooth,
                onDismiss = { bluetoothOpen = false },
            )
        }

        notice?.let {
            Notice(
                it,
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = actionSize + ThumbpadTheme.spacing.screen * 2),
            )
        }

        editing?.let { shortcut ->
            BackHandler { editing = null }
            Box(Modifier.fillMaxSize().imePadding()) {
                ShortcutDialog(
                    shortcut = shortcut.takeIf { it !== NEW_SHORTCUT },
                    onSave = { shortcutName, url ->
                        vm.saveShortcut(shortcut.id.takeIf { shortcut !== NEW_SHORTCUT }, shortcutName, url)
                        editing = null
                    },
                    onDelete = {
                        vm.removeShortcut(shortcut.id)
                        editing = null
                    },
                    onDismiss = { editing = null },
                )
            }
        }

        if (powerDialog) {
            BackHandler { powerDialog = false }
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

/**
 * Saved web shortcuts in a grid, just above the bottom buttons: tapping one opens it in the PC's
 * default browser, holding it edits it, the plus adds one. Tapping anywhere else closes it.
 */
@Composable
private fun ShortcutsPopup(
    barHeight: Dp,
    shortcuts: List<Shortcut>,
    icons: Map<String, Bitmap>,
    pcName: String,
    onOpen: (Shortcut) -> Unit,
    onEdit: (Shortcut) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = ThumbpadTheme.spacing
    val colors = ThumbpadTheme.colors
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
    ) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = spacing.screen, end = spacing.screen, top = spacing.screen, bottom = barHeight + spacing.screen + spacing.sm)
                .fillMaxWidth()
                .clip(ThumbpadTheme.shapes.dialog)
                .background(colors.surfaceHigh)
                .clickable(remember { MutableInteractionSource() }, indication = null) {} // swallow
                .padding(start = spacing.lg, end = spacing.xs, top = spacing.xs, bottom = spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            // The plus sits near the corner; everything below keeps the usual margin
            val inset = Modifier.padding(end = spacing.md)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Open on $pcName".uppercase(),
                    style = ThumbpadTheme.type.overline,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (shortcuts.isNotEmpty()) Text("Hold to edit", style = ThumbpadTheme.type.caption, color = colors.textTertiary)
                IconAction(Icons.Filled.Add, "Add shortcut", onAdd)
            }
            if (shortcuts.isEmpty()) {
                Text(
                    "Save websites you use often, then tap one to open it in the computer's browser.",
                    style = ThumbpadTheme.type.bodySmall,
                    color = colors.textSecondary,
                    modifier = inset,
                )
                PillButton("Add shortcut", onAdd, icon = Icons.Filled.Add, style = ButtonStyle.Secondary)
            }
            Column(
                Modifier.weight(1f, fill = false).then(inset).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                for (row in shortcuts.chunked(SHORTCUT_COLUMNS)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        for (shortcut in row) {
                            ShortcutTile(
                                shortcut.name, Modifier.weight(1f),
                                onClick = { onOpen(shortcut) },
                                onLongClick = { onEdit(shortcut) },
                            ) { SiteIcon(shortcut, icons[shortcut.id]) }
                        }
                        repeat(SHORTCUT_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** A square tile with [icon] and a one-line [label] below; [onLongClick] edits. */
@Composable
private fun ShortcutTile(
    label: String,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val colors = ThumbpadTheme.colors
    Column(
        modifier
            .clip(ThumbpadTheme.shapes.card)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Edit")
            .semantics { contentDescription = label; role = Role.Button },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ThumbpadTheme.spacing.xs),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(ThumbpadTheme.shapes.card)
                .background(colors.surface)
                .border(ThumbpadTheme.sizes.border, colors.outline, ThumbpadTheme.shapes.card),
            contentAlignment = Alignment.Center,
        ) { icon() }
        Text(
            label,
            style = ThumbpadTheme.type.caption,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The site's icon, or the shortcut's first letter while there is none. */
@Composable
private fun SiteIcon(shortcut: Shortcut, bitmap: Bitmap?) {
    if (bitmap != null) {
        val image = remember(bitmap) { bitmap.asImageBitmap() }
        Image(image, null, Modifier.size(ThumbpadTheme.sizes.iconLarge).clip(ThumbpadTheme.shapes.small))
    } else {
        Text(
            shortcut.name.firstOrNull()?.uppercase() ?: "?",
            style = ThumbpadTheme.type.title,
            color = ThumbpadTheme.colors.textSecondary,
        )
    }
}

/** Adds ([shortcut] null) or edits a web shortcut: a name and an address, checked on save. */
@Composable
private fun ShortcutDialog(
    shortcut: Shortcut?,
    onSave: (name: String, url: String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val name = rememberTextFieldState(shortcut?.name.orEmpty())
    val address = rememberTextFieldState(shortcut?.url.orEmpty())
    var tried by remember { mutableStateOf(false) }
    val url = WebUrl.normalize(address.text.toString())
    val save = {
        tried = true
        if (url != null) onSave(name.text.toString(), url)
    }
    AppDialog(
        title = if (shortcut == null) "Add shortcut" else "Edit shortcut",
        onDismiss = onDismiss,
        buttons = {
            PillButton("Cancel", onDismiss, style = ButtonStyle.Secondary)
            PillButton("Save", save)
        },
    ) {
        TextInput(
            "Name", name,
            placeholder = "News",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
        )
        TextInput(
            "Address", address,
            placeholder = "example.com",
            error = if (tried && url == null) "Enter a web address, like example.com" else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            onKeyboardAction = { save() },
        )
        if (shortcut != null) {
            PillButton("Delete shortcut", onDelete, Modifier.fillMaxWidth(), style = ButtonStyle.Danger)
        }
    }
}

/**
 * The touch surface: every pointer event goes to the [GestureDetector]. While the keyboard is
 * open, touching the pad closes it instead, like tapping outside a text field: that gesture
 * (until every finger is up) reaches the PC as nothing.
 */
@Composable
private fun Pad(detector: GestureDetector, strip: Boolean, keyboardOpen: Boolean, onCloseKeyboard: () -> Unit) {
    var fingers by remember { mutableIntStateOf(0) }
    val closeKeyboard by rememberUpdatedState(if (keyboardOpen) onCloseKeyboard else null)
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
                    var down = 0
                    var swallowing = false
                    while (true) {
                        detector.padWidth = size.width / density
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                            .associate { it.id.value to (it.position.x / density to it.position.y / density) }
                        if (down == 0 && pressed.isNotEmpty()) {
                            closeKeyboard?.let { close -> close(); swallowing = true }
                        }
                        if (swallowing) {
                            if (pressed.isEmpty()) swallowing = false
                        } else {
                            detector.update(event.changes.first().uptimeMillis, pressed)
                        }
                        down = pressed.size
                        fingers = pressed.size
                        event.changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (strip) ScrollStrip(Modifier.align(Alignment.CenterEnd))
    }
}

/** The scroll strip along the pad's right edge: a hairline and up/down arrows. */
@Composable
private fun ScrollStrip(modifier: Modifier) {
    val colors = ThumbpadTheme.colors
    Row(modifier.fillMaxHeight()) {
        Box(Modifier.width(ThumbpadTheme.sizes.divider).fillMaxHeight().background(colors.outline))
        Column(
            Modifier.width(ThumbpadTheme.sizes.scrollStrip).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Filled.KeyboardArrowUp, null, Modifier.size(ThumbpadTheme.sizes.iconSmall), tint = colors.textTertiary)
            Spacer(Modifier.height(ThumbpadTheme.spacing.xxl))
            Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(ThumbpadTheme.sizes.iconSmall), tint = colors.textTertiary)
        }
    }
}

/**
 * The bottom row's square actions, scrolling sideways when they don't all fit; the edge that has
 * more beyond it fades out.
 */
@Composable
private fun ActionStrip(modifier: Modifier, gap: Dp, content: @Composable RowScope.() -> Unit) {
    val scroll = rememberScrollState()
    val background = ThumbpadTheme.colors.background
    val fade = ThumbpadTheme.spacing.xl
    Box(modifier) {
        Row(Modifier.fillMaxSize().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(gap), content = content)
        if (scroll.canScrollBackward) {
            Box(
                Modifier.align(Alignment.CenterStart).fillMaxHeight().width(fade)
                    .background(Brush.horizontalGradient(listOf(background, background.copy(alpha = 0f)))),
            )
        }
        if (scroll.canScrollForward) {
            Box(
                Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(fade)
                    .background(Brush.horizontalGradient(listOf(background.copy(alpha = 0f), background))),
            )
        }
    }
}

/**
 * The PC's paired Bluetooth devices, just above the bottom buttons: tapping one connects or
 * disconnects it. Tapping anywhere else closes it.
 */
@Composable
private fun BluetoothPopup(
    barHeight: Dp,
    snapshot: BtSnapshot?,
    pcName: String,
    onToggle: (BtDevice) -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = ThumbpadTheme.spacing
    val colors = ThumbpadTheme.colors
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
    ) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = spacing.screen, end = spacing.screen, top = spacing.screen, bottom = barHeight + spacing.screen + spacing.sm)
                .fillMaxWidth()
                .clip(ThumbpadTheme.shapes.dialog)
                .background(colors.surfaceHigh)
                .clickable(remember { MutableInteractionSource() }, indication = null) {} // swallow
                .padding(vertical = spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            val inset = Modifier.padding(horizontal = spacing.lg)
            Text(
                "Bluetooth on $pcName".uppercase(),
                style = ThumbpadTheme.type.overline,
                color = colors.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = inset,
            )
            val message = when {
                snapshot == null -> null
                snapshot.status == BtStatus.Unavailable -> "Bluetooth is off or not available on $pcName."
                snapshot.status == BtStatus.Off -> "Bluetooth is off on $pcName. Turn it on there to connect devices."
                snapshot.devices.isEmpty() -> "No devices are paired with $pcName yet. Pair them in its Bluetooth settings."
                else -> null
            }
            when {
                snapshot == null -> Box(Modifier.fillMaxWidth().height(ThumbpadTheme.sizes.rowMinHeight), contentAlignment = Alignment.Center) { Spinner() }
                message != null -> Text(message, style = ThumbpadTheme.type.bodySmall, color = colors.textSecondary, modifier = inset)
                else -> Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    snapshot.devices.forEachIndexed { i, device ->
                        if (i > 0) RowDivider()
                        BluetoothRow(device, onToggle)
                    }
                }
            }
        }
    }
}

/** A paired device: its kind, name and state; tapping it connects or disconnects it. */
@Composable
private fun BluetoothRow(device: BtDevice, onToggle: (BtDevice) -> Unit) {
    val colors = ThumbpadTheme.colors
    val state = when {
        device.busy -> if (device.connected) "Disconnecting…" else "Connecting…"
        device.connected -> "Connected"
        else -> "Not connected"
    }
    val battery = device.battery?.let { " · $it %" }.orEmpty()
    ListRow(
        title = device.name,
        subtitle = state + battery,
        subtitleColor = if (device.connected && !device.busy) colors.accent else colors.textSecondary,
        leading = device.kind.icon(),
        leadingTint = if (device.connected) colors.accent else colors.textSecondary,
        onClick = if (device.controllable && !device.busy) ({ onToggle(device) }) else null,
    ) {
        when {
            device.busy -> Spinner()
            device.controllable -> Text(
                if (device.connected) "Disconnect" else "Connect",
                style = ThumbpadTheme.type.label,
                color = colors.textSecondary,
            )
        }
    }
}

private fun BtKind.icon(): ImageVector = when (this) {
    BtKind.Headphones -> ThumbpadIcons.Headphones
    BtKind.Speaker -> ThumbpadIcons.Speaker
    BtKind.Keyboard -> ThumbpadIcons.Keyboard
    BtKind.Mouse -> ThumbpadIcons.Mouse
    BtKind.Gamepad -> ThumbpadIcons.Gamepad
    BtKind.Phone -> ThumbpadIcons.Phone
    BtKind.Computer -> ThumbpadIcons.Computer
    BtKind.Other -> ThumbpadIcons.Bluetooth
}

/** A bottom-row action (keyboard, volume, shortcuts, power, Bluetooth): an icon, accent-tinted while [active]. */
@Composable
private fun ActionButton(
    icon: ImageVector,
    description: String,
    modifier: Modifier,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThumbpadTheme.colors
    val tint = when {
        !enabled -> colors.textTertiary
        active -> colors.accent
        else -> colors.textSecondary
    }
    Box(
        modifier
            .clip(ThumbpadTheme.shapes.card)
            .background(colors.surfaceHigh)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(ThumbpadTheme.sizes.icon), tint = tint)
    }
}

/**
 * Volume down, mute and up, just above the bottom buttons (within the thumb's reach). Down and
 * up repeat while held. Tapping anywhere else closes it.
 */
@Composable
private fun VolumePopup(barHeight: Dp, onKey: (KeyCode) -> Unit, onDismiss: () -> Unit) {
    val spacing = ThumbpadTheme.spacing
    Box(
        Modifier
            .fillMaxSize()
            .background(ThumbpadTheme.colors.scrim)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
    ) {
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = spacing.screen, end = spacing.screen, bottom = barHeight + spacing.screen + spacing.sm)
                .fillMaxWidth()
                .clip(ThumbpadTheme.shapes.dialog)
                .background(ThumbpadTheme.colors.surfaceHigh)
                .clickable(remember { MutableInteractionSource() }, indication = null) {} // swallow
                .padding(spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            RepeatButton(ThumbpadIcons.VolumeDown, "Volume down", Modifier.weight(1f), repeat = true) { onKey(KeyCode.VolumeDown) }
            RepeatButton(ThumbpadIcons.VolumeMute, "Mute", Modifier.weight(1f), repeat = false) { onKey(KeyCode.Mute) }
            RepeatButton(ThumbpadIcons.VolumeUp, "Volume up", Modifier.weight(1f), repeat = true) { onKey(KeyCode.VolumeUp) }
        }
    }
}

/** Acts on touch down; with [repeat], keeps acting while held (after a short pause). */
@Composable
private fun RepeatButton(icon: ImageVector, description: String, modifier: Modifier, repeat: Boolean, onPress: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(onPress)
    Box(
        modifier
            .height(ThumbpadTheme.sizes.padButtonHeight)
            .clip(ThumbpadTheme.shapes.card)
            .background(if (pressed) ThumbpadTheme.colors.outlineStrong else ThumbpadTheme.colors.surface)
            .semantics { contentDescription = description; role = Role.Button }
            .pointerInput(repeat) {
                coroutineScope {
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        pressed = true
                        latest()
                        val repeater = if (repeat) {
                            launch {
                                delay(REPEAT_DELAY_MS)
                                while (true) {
                                    latest()
                                    delay(REPEAT_EVERY_MS)
                                }
                            }
                        } else null
                        waitForUpOrCancellation()?.consume()
                        repeater?.cancel()
                        pressed = false
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(ThumbpadTheme.sizes.icon), tint = ThumbpadTheme.colors.textPrimary)
    }
}

/** A physical-style button: pressed while the finger is down (so it can be held to drag). */
@Composable
private fun PadButton(label: String, modifier: Modifier, onPress: (Boolean) -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(onPress)
    Box(
        modifier
            .fillMaxHeight()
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

/** Marks [ShortcutDialog] adding a new shortcut (compared by identity). */
private val NEW_SHORTCUT = Shortcut("", "", "")

private const val TICK_MS = 20L
private const val NOTICE_MS = 1_500L
private const val SHORTCUT_COLUMNS = 4
/** Square action buttons in the bottom row, how many show before it scrolls, and the Right button's width in their widths. */
private const val ACTIONS = 5
private const val VISIBLE_ACTIONS = 4
private const val RIGHT_SHARE = 1.6f
private const val BLUETOOTH_REFRESH_MS = 3_000L
private const val REPEAT_DELAY_MS = 400L
private const val REPEAT_EVERY_MS = 120L
