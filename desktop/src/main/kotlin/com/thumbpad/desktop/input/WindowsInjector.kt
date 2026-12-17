package com.thumbpad.desktop.input

import com.sun.jna.platform.win32.BaseTSD.ULONG_PTR
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.DWORD
import com.sun.jna.platform.win32.WinDef.LONG
import com.sun.jna.platform.win32.WinUser.INPUT
import com.thumbpad.core.protocol.MouseButton

/** Windows: SendInput with relative mouse input. */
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
    }
}
