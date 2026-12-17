package com.thumbpad.desktop.system

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.io.File

/**
 * Starting the installed app, hidden in the tray, when the user logs in: on Linux an XDG autostart
 * entry (`~/.config/autostart/thumbpad.desktop`), on Windows a value under the user's `Run` key.
 * Both are per-user and need no extra privileges.
 */
object Autostart {
    private val os = System.getProperty("os.name").lowercase()
    private val isWindows = os.contains("win")
    private val isLinux = os.contains("linux")

    /** The installed launcher; jpackage sets it. Null when run from Gradle (no autostart then). */
    private val launcher: String? = System.getProperty("jpackage.app-path")

    /** Starts the app in the tray instead of showing its window (see Main.kt). */
    const val HIDDEN_ARG = "--hidden"

    private const val RUN_KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Run"
    private const val RUN_VALUE = "Thumbpad"

    val isSupported: Boolean get() = launcher != null && (isWindows || isLinux)

    private val desktopFile: File
        get() {
            val config = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: "${System.getProperty("user.home")}/.config"
            return File(config, "autostart/thumbpad.desktop")
        }

    fun isEnabled(): Boolean = runCatching {
        when {
            !isSupported -> false
            isWindows -> Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, RUN_KEY, RUN_VALUE)
            else -> desktopFile.isFile
        }
    }.getOrDefault(false)

    /** Turns autostart on or off; false if that failed. */
    fun setEnabled(enabled: Boolean): Boolean = runCatching {
        val app = launcher ?: return false
        when {
            isWindows -> if (enabled) {
                Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, RUN_KEY, RUN_VALUE, windowsCommand(app))
            } else if (Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, RUN_KEY, RUN_VALUE)) {
                Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER, RUN_KEY, RUN_VALUE)
            }
            isLinux -> if (enabled) {
                desktopFile.parentFile.mkdirs()
                desktopFile.writeText(desktopEntry(app))
            } else {
                desktopFile.delete()
            }
            else -> return false
        }
        true
    }.getOrDefault(false)

    /** Points an enabled entry at the current launcher (it may have moved since it was written). */
    fun refresh() {
        if (isEnabled()) setEnabled(true)
    }

    /** The `Run` value: the quoted launcher path plus [HIDDEN_ARG]. */
    internal fun windowsCommand(app: String): String = "\"$app\" $HIDDEN_ARG"

    /**
     * The XDG autostart entry. `TryExec` makes the session skip it once the app is uninstalled
     * (the .deb can't remove files from users' home folders).
     */
    internal fun desktopEntry(app: String): String = buildString {
        appendLine("[Desktop Entry]")
        appendLine("Type=Application")
        appendLine("Name=Thumbpad")
        appendLine("Comment=Use your phone as a touchpad for this computer")
        appendLine("TryExec=${escapeValue(app)}")
        appendLine("Exec=${escapeValue(quoteExecArg(app))} $HIDDEN_ARG")
        // jpackage installs the icon next to the launcher: <dir>/bin/Thumbpad, <dir>/lib/Thumbpad.png
        File(app).let { File(it.parentFile?.parentFile, "lib/${it.name}.png") }.takeIf { it.isFile }
            ?.let { appendLine("Icon=${escapeValue(it.path)}") }
        appendLine("Terminal=false")
        appendLine("X-GNOME-Autostart-enabled=true")
    }

    /** Quotes an `Exec` argument when needed, per the Desktop Entry spec. */
    private fun quoteExecArg(arg: String): String {
        val reserved = " \t\n\"'\\><~|&;$*?#()`"
        if (arg.none { it in reserved }) return arg
        return "\"" + arg.replace(Regex("""(["`$\\])"""), """\\$1""") + "\""
    }

    /** Escapes a string value for a desktop file (backslash first, then control characters). */
    private fun escapeValue(value: String): String =
        value.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t").replace("\r", "\\r")
}
