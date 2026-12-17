package com.thumbpad.desktop

import com.thumbpad.desktop.system.Autostart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutostartTest {
    private fun line(entry: String, key: String) = entry.lines().single { it.startsWith("$key=") }.removePrefix("$key=")

    @Test
    fun plainPathIsUnquoted() {
        val entry = Autostart.desktopEntry("/opt/thumbpad/bin/Thumbpad")
        assertTrue(entry.startsWith("[Desktop Entry]\n"))
        assertEquals("/opt/thumbpad/bin/Thumbpad --hidden", line(entry, "Exec"))
        assertEquals("/opt/thumbpad/bin/Thumbpad", line(entry, "TryExec"))
    }

    @Test
    fun reservedCharactersAreQuotedAndEscaped() {
        // Exec quoting escapes " ` $ \ with a backslash; the desktop file then escapes each backslash
        val entry = Autostart.desktopEntry("/home/x/my apps/\$Thumb\"pad")
        assertEquals("\"/home/x/my apps/\\\\\$Thumb\\\\\"pad\" --hidden", line(entry, "Exec"))
    }

    @Test
    fun windowsCommandQuotesThePath() {
        assertEquals(
            "\"C:\\Users\\Me\\AppData\\Local\\Thumbpad\\Thumbpad.exe\" --hidden",
            Autostart.windowsCommand("C:\\Users\\Me\\AppData\\Local\\Thumbpad\\Thumbpad.exe"),
        )
    }
}
