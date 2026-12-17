package com.thumbpad.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.thumbpad.desktop.store.DesktopStore
import com.thumbpad.desktop.system.Autostart
import com.thumbpad.desktop.store.PairedPhone
import com.thumbpad.desktop.ui.MainActions
import com.thumbpad.desktop.ui.MainScreen
import com.thumbpad.desktop.ui.TrayMenu
import com.thumbpad.ui.theme.ThumbpadColors
import com.thumbpad.ui.theme.ThumbpadIcons
import com.thumbpad.ui.theme.ThumbpadTheme
import java.awt.SystemTray
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import javax.swing.JOptionPane
import kotlin.system.exitProcess
import kotlinx.coroutines.delay

fun main(args: Array<String>) {
    val store = DesktopStore()
    val showRequest = File(store.dir, "show.request")
    val lock = acquireSingleInstance(store.dir) ?: run {
        // Already running (maybe hidden in the tray): ask that instance to show its window
        runCatching { showRequest.writeText("show") }.onFailure {
            JOptionPane.showMessageDialog(null, "Thumbpad is already running.", "Thumbpad", JOptionPane.INFORMATION_MESSAGE)
        }
        exitProcess(0)
    }
    showRequest.delete()
    val controller = DesktopController(store).apply { start() }
    val startHidden = Autostart.HIDDEN_ARG in args
    val hasTray = SystemTray.isSupported()

    application {
        var visible by remember { mutableStateOf(!startHidden || !hasTray) }
        // Bumped by every "show" request: the window then also comes to the front
        var showRequests by remember { mutableIntStateOf(0) }
        fun show() {
            visible = true
            showRequests++
        }
        fun quit() {
            controller.close()
            lock.release()
            exitApplication()
        }

        LaunchedEffect(Unit) {
            while (true) {
                delay(1_000)
                if (showRequest.delete()) show()
            }
        }

        val ui by controller.ui.collectAsState()
        val phones by controller.phones.collectAsState()
        val connected by controller.connected.collectAsState()

        // The glyph is black: tint it with the accent so it shows on dark and light panels
        val glyph = rememberVectorPainter(ThumbpadIcons.Touchpad)
        val iconImage = remember(glyph) { renderIcon(glyph, ICON_PX) }
        val icon = remember(iconImage) { BitmapPainter(iconImage) }

        if (hasTray) {
            val latestShow by rememberUpdatedState(::show)
            val latestQuit by rememberUpdatedState(::quit)
            DisposableEffect(iconImage) {
                val tray = TrayMenu(iconImage.toAwtImage(), "Thumbpad") { latestShow() }
                tray.setEntries(
                    listOf(
                        TrayMenu.Entry.Item("Show Thumbpad", default = true) { latestShow() },
                        TrayMenu.Entry.Item("Pair a phone…") { latestShow(); controller.startPairing() },
                        TrayMenu.Entry.Separator,
                        TrayMenu.Entry.Item("Quit Thumbpad") { latestQuit() },
                    )
                )
                onDispose { tray.close() }
            }
        }

        val windowState = rememberWindowState(size = DpSize(520.dp, 760.dp))
        Window(
            // Closing hides to the tray (the phone keeps working); without a tray it quits
            onCloseRequest = { if (hasTray) visible = false else quit() },
            visible = visible,
            title = "Thumbpad",
            icon = icon,
            state = windowState,
        ) {
            LaunchedEffect(showRequests) {
                if (showRequests == 0) return@LaunchedEffect
                windowState.isMinimized = false
                delay(50) // let the window become visible first
                // toFront alone is often refused (focus-stealing prevention); briefly staying
                // on top lifts the window above the others on both X11 and Windows
                window.isAlwaysOnTop = true
                window.toFront()
                window.requestFocus()
                window.isAlwaysOnTop = false
            }
            ThumbpadTheme {
                MainScreen(ui, phones, connected, object : MainActions {
                    override fun pair() = controller.startPairing()
                    override fun cancelPairing() = controller.stopPairing()
                    override fun remove(phone: PairedPhone) = controller.removePhone(phone.keyId)
                    override fun grantInputAccess() = controller.grantInputAccess()
                    override fun retryInput() = controller.retryInput()
                    override fun checkForUpdates() = controller.checkForUpdates()
                    override fun installUpdate(update: UpdateUi.Available) = controller.installUpdate(update.release, ::quit)
                    override fun setAutostart(enabled: Boolean) = controller.setAutostart(enabled)
                })
            }
        }
    }
}

/** Tray and window icon size; the tray scales it down smoothly to its slot. */
private const val ICON_PX = 64

/** Rasterizes [painter] tinted with the accent color. */
private fun renderIcon(painter: androidx.compose.ui.graphics.painter.Painter, px: Int): ImageBitmap {
    val bitmap = ImageBitmap(px, px)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(px.toFloat(), px.toFloat())) {
        with(painter) { draw(size, colorFilter = ColorFilter.tint(ThumbpadColors().accent)) }
    }
    return bitmap
}

/** One app per user: the UDP port, mDNS name and pairing state belong to a single instance. */
private fun acquireSingleInstance(dir: File): FileLock? {
    val channel = RandomAccessFile(File(dir, "instance.lock"), "rw").channel
    // An update relaunches the app while the old instance is still exiting: wait a little
    repeat(20) {
        runCatching { channel.tryLock() }.getOrNull()?.let { return it }
        Thread.sleep(250)
    }
    return null
}
