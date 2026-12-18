package com.thumbpad.desktop.system

import com.thumbpad.core.protocol.Protocol
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Reads the text on the system clipboard. In a Wayland session this app runs under XWayland,
 * whose copy of the clipboard may lag behind Wayland apps, so there it asks `wl-paste`
 * (wl-clipboard, which the .deb recommends) first; elsewhere, or without it, AWT's clipboard.
 */
object Clipboard {
    private val isLinux = System.getProperty("os.name").lowercase().contains("linux")
    private val isWayland = isLinux && !System.getenv("WAYLAND_DISPLAY").isNullOrEmpty()

    /** The clipboard's text, or null if it holds none (or can't be read). */
    fun readText(): String? {
        if (isWayland) wlPaste()?.let { return it }
        return runCatching {
            Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
        }.getOrNull()?.ifEmpty { null }
    }

    /** wl-paste's text output; null if it isn't installed, failed or found no text. */
    private fun wlPaste(): String? {
        val exe = System.getenv("PATH").orEmpty().split(File.pathSeparator)
            .map { File(it, "wl-paste") }.firstOrNull { it.canExecute() } ?: return null
        return runCatching {
            val p = ProcessBuilder(exe.path, "--no-newline", "--type", "text")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start()
            // A long text fills the pipe and wl-paste waits: stopping it keeps what it wrote,
            // which is more than is ever sent
            val finished = p.waitFor(2, TimeUnit.SECONDS)
            if (!finished) p.destroyForcibly().waitFor()
            if (finished && p.exitValue() != 0) return null
            val bytes = p.inputStream.use { it.readNBytes(Protocol.MAX_CLIP_BYTES + 4) }
            String(bytes, Charsets.UTF_8).ifEmpty { null }
        }.getOrNull()
    }
}
