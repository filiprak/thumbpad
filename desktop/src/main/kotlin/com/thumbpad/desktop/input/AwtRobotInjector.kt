package com.thumbpad.desktop.input

import com.thumbpad.core.protocol.KeyCode
import com.thumbpad.core.protocol.MouseButton
import java.awt.MouseInfo
import java.awt.Robot
import java.awt.event.InputEvent
import java.awt.event.KeyEvent

/**
 * Fallback for other systems: java.awt.Robot, notch-only scrolling, editing keys and plain
 * letters/digits only (no volume keys or other text).
 */
class AwtRobotInjector : InputInjector {
    private val robot = Robot()
    private val x = Accumulator()
    private val y = Accumulator()
    private val wheel = Accumulator()

    override fun move(dx: Float, dy: Float) {
        val ix = x.take(dx)
        val iy = y.take(dy)
        if (ix == 0 && iy == 0) return
        val p = MouseInfo.getPointerInfo()?.location ?: return
        robot.mouseMove(p.x + ix, p.y + iy)
    }

    override fun scroll(dx: Float, dy: Float) {
        wheel.take(dy).takeIf { it != 0 }?.let { robot.mouseWheel(-it) } // AWT: positive = down
    }

    override fun button(button: MouseButton, down: Boolean) {
        val mask = when (button) {
            MouseButton.Left -> InputEvent.BUTTON1_DOWN_MASK
            MouseButton.Right -> InputEvent.BUTTON3_DOWN_MASK
            MouseButton.Middle -> InputEvent.BUTTON2_DOWN_MASK
        }
        if (down) robot.mousePress(mask) else robot.mouseRelease(mask)
    }

    override fun key(key: KeyCode) {
        val vk = when (key) {
            KeyCode.Backspace -> KeyEvent.VK_BACK_SPACE
            KeyCode.Enter -> KeyEvent.VK_ENTER
            KeyCode.Tab -> KeyEvent.VK_TAB
            KeyCode.Escape -> KeyEvent.VK_ESCAPE
            KeyCode.Delete -> KeyEvent.VK_DELETE
            KeyCode.Left -> KeyEvent.VK_LEFT
            KeyCode.Right -> KeyEvent.VK_RIGHT
            KeyCode.Up -> KeyEvent.VK_UP
            KeyCode.Down -> KeyEvent.VK_DOWN
            KeyCode.Home -> KeyEvent.VK_HOME
            KeyCode.End -> KeyEvent.VK_END
            KeyCode.PageUp -> KeyEvent.VK_PAGE_UP
            KeyCode.PageDown -> KeyEvent.VK_PAGE_DOWN
            KeyCode.VolumeUp, KeyCode.VolumeDown, KeyCode.Mute -> return
        }
        tap(vk)
    }

    override fun text(text: String) {
        for (c in text) {
            when {
                c in 'a'..'z' -> tap(KeyEvent.VK_A + (c - 'a'))
                c in 'A'..'Z' -> tap(KeyEvent.VK_A + (c - 'A'), shift = true)
                c in '0'..'9' -> tap(KeyEvent.VK_0 + (c - '0'))
                c == ' ' -> tap(KeyEvent.VK_SPACE)
                c == '\n' -> tap(KeyEvent.VK_ENTER)
            }
        }
    }

    override fun copy() {
        robot.keyPress(KeyEvent.VK_CONTROL)
        tap(KeyEvent.VK_C)
        robot.keyRelease(KeyEvent.VK_CONTROL)
    }

    private fun tap(vk: Int, shift: Boolean = false) {
        if (shift) robot.keyPress(KeyEvent.VK_SHIFT)
        robot.keyPress(vk)
        robot.keyRelease(vk)
        if (shift) robot.keyRelease(KeyEvent.VK_SHIFT)
    }
}
