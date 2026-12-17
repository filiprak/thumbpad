package com.thumbpad.desktop.system

import com.sun.jna.Library
import com.sun.jna.Native
import com.thumbpad.core.protocol.PowerAction
import java.util.concurrent.TimeUnit

/**
 * Shuts down or suspends the PC as the logged-in user, without extra privileges: on Linux through
 * systemd-logind (allowed for the active local session by its default polkit rules), on Windows
 * with `shutdown` and PowrProf's SetSuspendState.
 */
object PowerControl {
    private val os = System.getProperty("os.name").lowercase()
    private val isWindows = os.contains("win")
    private val isLinux = os.contains("linux")

    @Suppress("FunctionName")
    private interface PowrProf : Library {
        fun SetSuspendState(hibernate: Byte, force: Byte, wakeupEventsDisabled: Byte): Byte
    }

    /** Runs [action]; false if the system refused (or this OS isn't supported). */
    fun run(action: PowerAction): Boolean = runCatching {
        when {
            isLinux -> exec(
                "systemctl", if (action == PowerAction.Shutdown) "poweroff" else "suspend",
            )
            isWindows -> when (action) {
                PowerAction.Shutdown -> exec("shutdown", "/s", "/t", "0")
                // Sleep, not hibernate (hibernate = 0)
                PowerAction.Sleep -> Native.load("PowrProf", PowrProf::class.java).SetSuspendState(0, 0, 0) != 0.toByte()
            }
            else -> false
        }
    }.getOrDefault(false)

    private fun exec(vararg command: String): Boolean {
        val p = ProcessBuilder(*command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        return p.waitFor(30, TimeUnit.SECONDS) && p.exitValue() == 0
    }
}
