package com.thumbpad.desktop.input

import java.io.File
import java.util.concurrent.TimeUnit

/** Grants the logged-in user access to /dev/uinput (Linux), the same way the .deb does. */
object UinputAccess {
    const val DEVICE = "/dev/uinput"

    /** udev rule: `uaccess` gives the user at the active seat an ACL on the device. */
    const val RULE =
        "KERNEL==\"uinput\", SUBSYSTEM==\"misc\", TAG+=\"uaccess\", OPTIONS+=\"static_node=uinput\""

    /** The shell command the user can run themselves (shown in the UI). */
    const val MANUAL_COMMAND =
        "echo '$RULE' | sudo tee /etc/udev/rules.d/60-thumbpad-uinput.rules && " +
            "sudo udevadm control --reload-rules && sudo udevadm trigger --name-match=uinput"

    val isLinux: Boolean get() = System.getProperty("os.name").lowercase().contains("linux")

    /**
     * Installs the rule through polkit (`pkexec` shows the system password prompt). Blocking;
     * returns true when the command succeeded.
     */
    fun grant(): Boolean {
        if (!File("/usr/bin/pkexec").exists()) return false
        val script = "modprobe uinput 2>/dev/null; " +
            "printf '%s\\n' '$RULE' > /etc/udev/rules.d/60-thumbpad-uinput.rules && " +
            "udevadm control --reload-rules && udevadm trigger --name-match=uinput && udevadm settle"
        return runCatching {
            val p = ProcessBuilder("pkexec", "sh", "-c", script).inheritIO().start()
            p.waitFor(5, TimeUnit.MINUTES) && p.exitValue() == 0
        }.getOrDefault(false)
    }
}
