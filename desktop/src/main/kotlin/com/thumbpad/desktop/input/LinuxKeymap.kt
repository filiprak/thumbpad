package com.thumbpad.desktop.input

import com.thumbpad.core.protocol.KeyCode

/**
 * Linux input key codes (linux/input-event-codes.h) for typing through uinput, which sends key
 * positions, not characters: the desktop maps them through the active keyboard layout. Printable
 * ASCII is mapped as on a US layout (also right for US-based layouts such as Polish programmer);
 * other characters are entered as Unicode with Ctrl+Shift+U (GTK / IBus input).
 */
internal object LinuxKeymap {
    const val KEY_ESC = 1
    const val KEY_BACKSPACE = 14
    const val KEY_TAB = 15
    const val KEY_ENTER = 28
    const val KEY_LEFTCTRL = 29
    const val KEY_LEFTSHIFT = 42
    const val KEY_SPACE = 57
    const val KEY_HOME = 102
    const val KEY_UP = 103
    const val KEY_PAGEUP = 104
    const val KEY_LEFT = 105
    const val KEY_RIGHT = 106
    const val KEY_END = 107
    const val KEY_DOWN = 108
    const val KEY_PAGEDOWN = 109
    const val KEY_DELETE = 111
    const val KEY_MUTE = 113
    const val KEY_VOLUMEDOWN = 114
    const val KEY_VOLUMEUP = 115
    const val KEY_U = 22
    const val KEY_C = 46

    /** A key press: [code] with or without Shift. */
    data class Stroke(val code: Int, val shift: Boolean = false)

    private val ascii: Map<Char, Stroke> = buildMap {
        fun row(chars: String, shifted: String, firstCode: Int) {
            chars.forEachIndexed { i, c -> put(c, Stroke(firstCode + i)) }
            shifted.forEachIndexed { i, c -> put(c, Stroke(firstCode + i, shift = true)) }
        }
        row("1234567890-=", "!@#$%^&*()_+", 2)
        row("qwertyuiop[]", "QWERTYUIOP{}", 16)
        row("asdfghjkl;'`", "ASDFGHJKL:\"~", 30)
        put('\\', Stroke(43)); put('|', Stroke(43, shift = true))
        row("zxcvbnm,./", "ZXCVBNM<>?", 44)
        put(' ', Stroke(KEY_SPACE))
        put('\n', Stroke(KEY_ENTER))
        put('\t', Stroke(KEY_TAB))
    }

    /** The stroke typing [c], or null when it isn't on a US keyboard. */
    fun stroke(c: Char): Stroke? = ascii[c]

    fun code(key: KeyCode): Int = when (key) {
        KeyCode.Backspace -> KEY_BACKSPACE
        KeyCode.Enter -> KEY_ENTER
        KeyCode.Tab -> KEY_TAB
        KeyCode.Escape -> KEY_ESC
        KeyCode.Delete -> KEY_DELETE
        KeyCode.Left -> KEY_LEFT
        KeyCode.Right -> KEY_RIGHT
        KeyCode.Up -> KEY_UP
        KeyCode.Down -> KEY_DOWN
        KeyCode.Home -> KEY_HOME
        KeyCode.End -> KEY_END
        KeyCode.PageUp -> KEY_PAGEUP
        KeyCode.PageDown -> KEY_PAGEDOWN
        KeyCode.VolumeUp -> KEY_VOLUMEUP
        KeyCode.VolumeDown -> KEY_VOLUMEDOWN
        KeyCode.Mute -> KEY_MUTE
    }

    /** Every key the virtual device may press (declared to uinput up front). */
    val allCodes: Set<Int> = ascii.values.map { it.code }.toSet() + KeyCode.entries.map(::code) + KEY_LEFTSHIFT + KEY_LEFTCTRL

    /**
     * Strokes typing [text]: one list of keys held together per step (modifiers first). Unknown
     * characters become Ctrl+Shift+U, their hex code point, Space.
     */
    fun strokes(text: String): List<List<Int>> {
        val out = ArrayList<List<Int>>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            val s = if (cp < 0x80) stroke(cp.toChar()) else null
            when {
                s != null -> out += if (s.shift) listOf(KEY_LEFTSHIFT, s.code) else listOf(s.code)
                cp == '\r'.code -> Unit
                else -> {
                    out += listOf(KEY_LEFTCTRL, KEY_LEFTSHIFT, KEY_U)
                    cp.toString(16).forEach { h -> out += listOf(ascii.getValue(h).code) }
                    out += listOf(KEY_SPACE)
                }
            }
        }
        return out
    }
}
