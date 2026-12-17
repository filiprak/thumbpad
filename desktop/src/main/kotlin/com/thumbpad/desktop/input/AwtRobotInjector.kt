package com.thumbpad.desktop.input

import com.thumbpad.core.protocol.MouseButton
import java.awt.MouseInfo
import java.awt.Robot
import java.awt.event.InputEvent

/** Fallback for other systems (and X11 without uinput): java.awt.Robot, notch-only scrolling. */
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
}
