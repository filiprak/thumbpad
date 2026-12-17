package com.thumbpad.desktop

import com.thumbpad.core.protocol.KeyCode
import com.thumbpad.desktop.input.LinuxKeymap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinuxKeymapTest {
    @Test
    fun `ascii types as on a US keyboard`() {
        val shift = LinuxKeymap.KEY_LEFTSHIFT
        assertEquals(listOf(listOf(30), listOf(shift, 30), listOf(shift, 2), listOf(LinuxKeymap.KEY_ENTER), listOf(LinuxKeymap.KEY_SPACE)), LinuxKeymap.strokes("aA!\n "))
        assertEquals(listOf(listOf(43), listOf(shift, 43), listOf(53), listOf(shift, 53)), LinuxKeymap.strokes("\\|/?"))
    }

    @Test
    fun `other characters use ctrl shift u entry`() {
        // ż = U+017C
        val expected = listOf(
            listOf(LinuxKeymap.KEY_LEFTCTRL, LinuxKeymap.KEY_LEFTSHIFT, LinuxKeymap.KEY_U),
            listOf(2), listOf(8), listOf(46), // 1 7 c
            listOf(LinuxKeymap.KEY_SPACE),
        )
        assertEquals(expected, LinuxKeymap.strokes("ż"))
        assertEquals(7, LinuxKeymap.strokes("👍").size) // U+1F44D: Ctrl+Shift+U, 5 hex digits, Space
    }

    @Test
    fun `every key is declared to uinput`() {
        val used = KeyCode.entries.map(LinuxKeymap::code) + LinuxKeymap.strokes((32..126).map { it.toChar() }.joinToString("") + "ż").flatten()
        assertTrue(LinuxKeymap.allCodes.containsAll(used))
    }
}
