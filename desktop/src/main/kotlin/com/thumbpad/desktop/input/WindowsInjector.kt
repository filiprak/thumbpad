package com.thumbpad.desktop.input

import com.sun.jna.platform.win32.BaseTSD.ULONG_PTR
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.DWORD
import com.sun.jna.platform.win32.WinDef.LONG
import com.sun.jna.platform.win32.WinDef.WORD
import com.sun.jna.platform.win32.WinUser.INPUT
import com.thumbpad.core.protocol.KeyCode
import com.thumbpad.core.protocol.MouseButton

/** Windows: SendInput with relative mouse input, virtual keys and Unicode text. */
class WindowsInjector : InputInjector {
    private val x = Accumulator()
    private val y = Accumulator()
    private val wheel = Accumulator()
    private val hwheel = Accumulator()

    override fun move(dx: Float, dy: Float) {
        val ix = x.take(dx)
        val iy = y.take(dy)
        if (ix != 0 || iy != 0) send(MOUSEEVENTF_MOVE, dx = ix, dy = iy)
    }

    override fun scroll(dx: Float, dy: Float) {
        // WHEEL_DELTA = 120 per notch; smaller values give smooth scrolling in modern apps
        wheel.take(dy * 120).takeIf { it != 0 }?.let { send(MOUSEEVENTF_WHEEL, data = it) }
        hwheel.take(dx * 120).takeIf { it != 0 }?.let { send(MOUSEEVENTF_HWHEEL, data = it) }
    }

    override fun button(button: MouseButton, down: Boolean) {
        val flag = when (button) {
            MouseButton.Left -> if (down) MOUSEEVENTF_LEFTDOWN else MOUSEEVENTF_LEFTUP
            MouseButton.Right -> if (down) MOUSEEVENTF_RIGHTDOWN else MOUSEEVENTF_RIGHTUP
            MouseButton.Middle -> if (down) MOUSEEVENTF_MIDDLEDOWN else MOUSEEVENTF_MIDDLEUP
        }
        send(flag)
    }

    override fun key(key: KeyCode) {
        val (vk, extended) = when (key) {
            KeyCode.Backspace -> 0x08 to false
            KeyCode.Tab -> 0x09 to false
            KeyCode.Enter -> 0x0D to false
            KeyCode.Escape -> 0x1B to false
            KeyCode.PageUp -> 0x21 to true
            KeyCode.PageDown -> 0x22 to true
            KeyCode.End -> 0x23 to true
            KeyCode.Home -> 0x24 to true
            KeyCode.Left -> 0x25 to true
            KeyCode.Up -> 0x26 to true
            KeyCode.Right -> 0x27 to true
            KeyCode.Down -> 0x28 to true
            KeyCode.Delete -> 0x2E to true
            KeyCode.Mute -> 0xAD to true
            KeyCode.VolumeDown -> 0xAE to true
            KeyCode.VolumeUp -> 0xAF to true
        }
        val flags = if (extended) KEYEVENTF_EXTENDEDKEY else 0
        sendKeys(listOf(KeyStroke(vk, 0, flags), KeyStroke(vk, 0, flags or KEYEVENTF_KEYUP)))
    }

    override fun copy() {
        sendKeys(listOf(KeyStroke(VK_CONTROL, 0, 0), KeyStroke(VK_C, 0, 0), KeyStroke(VK_C, 0, KEYEVENTF_KEYUP), KeyStroke(VK_CONTROL, 0, KEYEVENTF_KEYUP)))
    }

    override fun text(text: String) {
        val strokes = ArrayList<KeyStroke>()
        fun tap(vk: Int) { strokes += KeyStroke(vk, 0, 0); strokes += KeyStroke(vk, 0, KEYEVENTF_KEYUP) }
        for (c in text) {
            when (c) {
                '\r' -> Unit
                // Apps treat Enter and Tab as keys, not characters
                '\n' -> tap(0x0D)
                '\t' -> tap(0x09)
                // One UTF-16 unit per event; a surrogate pair is two events, as Windows expects
                else -> {
                    strokes += KeyStroke(0, c.code, KEYEVENTF_UNICODE)
                    strokes += KeyStroke(0, c.code, KEYEVENTF_UNICODE or KEYEVENTF_KEYUP)
                }
            }
        }
        if (strokes.isNotEmpty()) sendKeys(strokes)
    }

    private class KeyStroke(val vk: Int, val scan: Int, val flags: Int)

    @Synchronized
    private fun sendKeys(strokes: List<KeyStroke>) {
        // SendInput wants a contiguous array of INPUT structures
        @Suppress("UNCHECKED_CAST")
        val inputs = INPUT().toArray(strokes.size) as Array<INPUT>
        strokes.forEachIndexed { i, k ->
            val input = inputs[i]
            input.type = DWORD(INPUT.INPUT_KEYBOARD.toLong())
            input.input.setType("ki")
            input.input.ki.wVk = WORD(k.vk.toLong())
            input.input.ki.wScan = WORD(k.scan.toLong())
            input.input.ki.dwFlags = DWORD(k.flags.toLong())
            input.input.ki.time = DWORD(0)
            input.input.ki.dwExtraInfo = ULONG_PTR(0)
        }
        User32.INSTANCE.SendInput(DWORD(inputs.size.toLong()), inputs, inputs[0].size())
    }

    @Synchronized
    private fun send(flags: Int, dx: Int = 0, dy: Int = 0, data: Int = 0) {
        val input = INPUT()
        input.type = DWORD(INPUT.INPUT_MOUSE.toLong())
        input.input.setType("mi")
        input.input.mi.dx = LONG(dx.toLong())
        input.input.mi.dy = LONG(dy.toLong())
        input.input.mi.mouseData = DWORD(data.toLong() and 0xFFFFFFFFL)
        input.input.mi.dwFlags = DWORD(flags.toLong())
        input.input.mi.time = DWORD(0)
        input.input.mi.dwExtraInfo = ULONG_PTR(0)
        User32.INSTANCE.SendInput(DWORD(1), arrayOf(input), input.size())
    }

    private companion object {
        const val MOUSEEVENTF_MOVE = 0x0001
        const val MOUSEEVENTF_LEFTDOWN = 0x0002
        const val MOUSEEVENTF_LEFTUP = 0x0004
        const val MOUSEEVENTF_RIGHTDOWN = 0x0008
        const val MOUSEEVENTF_RIGHTUP = 0x0010
        const val MOUSEEVENTF_MIDDLEDOWN = 0x0020
        const val MOUSEEVENTF_MIDDLEUP = 0x0040
        const val MOUSEEVENTF_WHEEL = 0x0800
        const val MOUSEEVENTF_HWHEEL = 0x1000
        const val KEYEVENTF_EXTENDEDKEY = 0x0001
        const val KEYEVENTF_KEYUP = 0x0002
        const val KEYEVENTF_UNICODE = 0x0004
        const val VK_CONTROL = 0x11
        const val VK_C = 0x43
    }
}
