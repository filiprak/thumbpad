package com.thumbpad.desktop.ui

import java.awt.Font
import java.awt.Image
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.Window
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JDialog
import javax.swing.JMenuItem
import javax.swing.JPopupMenu
import javax.swing.SwingUtilities
import javax.swing.UIManager
import javax.swing.event.PopupMenuEvent
import javax.swing.event.PopupMenuListener

/**
 * Tray icon with a menu in the system's look: a Swing popup in the native look-and-feel (GTK on
 * Linux, Windows on Windows) instead of AWT's PopupMenu, which X11 draws in a Motif style and
 * Windows in the Java font. Left click (or double click) calls [onOpen]. Call on the AWT thread.
 */
class TrayMenu(image: Image, tooltip: String, private val onOpen: () -> Unit) : AutoCloseable {
    sealed interface Entry {
        /** [default] is shown bold, as Windows does for the action a click on the icon runs. */
        data class Item(val label: String, val default: Boolean = false, val onClick: () -> Unit) : Entry
        data object Separator : Entry
    }

    private val icon = TrayIcon(image, tooltip).apply { isImageAutoSize = true }
    private var popup: JPopupMenu? = null
    private var host: JDialog? = null

    init {
        useNativeLookAndFeel()
        icon.addActionListener { onOpen() }
        icon.addMouseListener(object : MouseAdapter() {
            // The popup trigger comes on press (Linux) or release (Windows)
            override fun mousePressed(e: MouseEvent) = maybeShow(e)
            override fun mouseReleased(e: MouseEvent) = maybeShow(e)
            override fun mouseClicked(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e) && !e.isPopupTrigger) onOpen()
            }
        })
        SystemTray.getSystemTray().add(icon)
    }

    fun setEntries(entries: List<Entry>) {
        popup = JPopupMenu().apply {
            for (entry in entries) when (entry) {
                Entry.Separator -> addSeparator()
                is Entry.Item -> add(JMenuItem(entry.label).apply {
                    if (entry.default) font = font.deriveFont(Font.BOLD)
                    addActionListener { entry.onClick() }
                })
            }
        }
    }

    private fun maybeShow(e: MouseEvent) {
        if (!e.isPopupTrigger || host != null) return
        val menu = popup ?: return
        // A popup needs a focused window to close when the user clicks elsewhere: an invisible
        // 1×1 dialog at the pointer hosts it, and goes away with it
        val dialog = JDialog().apply {
            isUndecorated = true
            type = Window.Type.UTILITY
            isAlwaysOnTop = true
            setSize(1, 1)
            setLocation(e.locationOnScreen)
        }
        host = dialog
        menu.addPopupMenuListener(object : PopupMenuListener {
            override fun popupMenuWillBecomeVisible(e: PopupMenuEvent) {}
            override fun popupMenuWillBecomeInvisible(e: PopupMenuEvent) {
                menu.removePopupMenuListener(this)
                dialog.dispose()
                if (host === dialog) host = null
            }
            override fun popupMenuCanceled(e: PopupMenuEvent) {}
        })
        dialog.isVisible = true
        dialog.toFront()
        // Swing moves the popup so it stays on screen (above a bottom taskbar, left of a right edge)
        menu.show(dialog.contentPane, 0, 0)
    }

    override fun close() {
        popup?.isVisible = false
        host?.dispose()
        SystemTray.getSystemTray().remove(icon)
    }

    private companion object {
        private var lookAndFeelSet = false

        fun useNativeLookAndFeel() {
            if (lookAndFeelSet) return
            lookAndFeelSet = true
            val linux = System.getProperty("os.name").lowercase().contains("linux")
            val candidates = buildList {
                // The JDK only picks GTK by itself on GNOME; it matches KDE/Xfce themes too
                if (linux) add("com.sun.java.swing.plaf.gtk.GTKLookAndFeel")
                add(UIManager.getSystemLookAndFeelClassName())
            }
            for (name in candidates) if (runCatching { UIManager.setLookAndFeel(name) }.isSuccess) return
        }
    }
}
