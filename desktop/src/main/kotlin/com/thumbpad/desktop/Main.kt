package com.thumbpad.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.thumbpad.desktop.store.DesktopStore
import com.thumbpad.desktop.store.PairedPhone
import com.thumbpad.desktop.ui.MainActions
import com.thumbpad.desktop.ui.MainScreen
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
    val startHidden = "--hidden" in args
    val hasTray = SystemTray.isSupported()

    application {
        var visible by remember { mutableStateOf(!startHidden || !hasTray) }
        fun quit() {
            controller.close()
            lock.release()
            exitApplication()
        }

        LaunchedEffect(Unit) {
            while (true) {
                delay(1_000)
                if (showRequest.delete()) visible = true
            }
        }

        val ui by controller.ui.collectAsState()
        val phones by controller.phones.collectAsState()
        val connected by controller.connected.collectAsState()
        val icon = rememberVectorPainter(ThumbpadIcons.Touchpad)

        if (hasTray) {
            Tray(
                icon = icon,
                tooltip = "Thumbpad",
                onAction = { visible = true },
                menu = {
                    Item("Show Thumbpad", onClick = { visible = true })
                    Item("Pair a phone", onClick = { visible = true; controller.startPairing() })
                    Separator()
                    Item("Quit", onClick = ::quit)
                },
            )
        }

        Window(
            // Closing hides to the tray (the phone keeps working); without a tray it quits
            onCloseRequest = { if (hasTray) visible = false else quit() },
            visible = visible,
            title = "Thumbpad",
            icon = icon,
            state = rememberWindowState(size = DpSize(520.dp, 760.dp)),
        ) {
            ThumbpadTheme {
                MainScreen(ui, phones, connected, object : MainActions {
                    override fun pair() = controller.startPairing()
                    override fun cancelPairing() = controller.stopPairing()
                    override fun remove(phone: PairedPhone) = controller.removePhone(phone.keyId)
                    override fun grantInputAccess() = controller.grantInputAccess()
                    override fun retryInput() = controller.retryInput()
                    override fun checkForUpdates() = controller.checkForUpdates()
                    override fun installUpdate(update: UpdateUi.Available) = controller.installUpdate(update.release, ::quit)
                })
            }
        }
    }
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
