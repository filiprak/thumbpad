package com.thumbpad.desktop.system

import com.thumbpad.core.protocol.WebUrl
import java.awt.Desktop
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Opens a web address in the user's default browser: on Linux with `xdg-open` (works on every
 * desktop, X11 and Wayland), elsewhere through the shell (`Desktop.browse`). Only addresses
 * [WebUrl.isAllowed] accepts get here, and none goes through a shell.
 */
object Browser {
    private val isLinux = System.getProperty("os.name").lowercase().contains("linux")

    /** False if it couldn't be opened. */
    fun open(url: String): Boolean {
        if (!WebUrl.isAllowed(url)) return false
        return runCatching {
            if (isLinux) {
                val p = ProcessBuilder("xdg-open", url)
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
                // xdg-open returns once the browser has the address; don't wait for a slow start
                !p.waitFor(10, TimeUnit.SECONDS) || p.exitValue() == 0
            } else {
                Desktop.getDesktop().browse(URI(url))
                true
            }
        }.getOrDefault(false)
    }
}
