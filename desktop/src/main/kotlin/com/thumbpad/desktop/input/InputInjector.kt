package com.thumbpad.desktop.input

import com.thumbpad.core.protocol.KeyCode
import com.thumbpad.core.protocol.MouseButton

/** Drives the real mouse and keyboard. One implementation per OS ([forThisOs]). */
interface InputInjector : AutoCloseable {
    fun move(dx: Float, dy: Float)
    fun scroll(dx: Float, dy: Float)
    fun button(button: MouseButton, down: Boolean)
    /** Taps [key]. */
    fun key(key: KeyCode)
    /** Types [text]; "\n" is Enter. */
    fun text(text: String)
    /** Presses Ctrl+C (copies the selection in the focused app). */
    fun copy()

    override fun close() {}

    companion object {
        /**
         * The injector for this OS, or an [Unavailable] explaining why mouse control can't work
         * (on Linux: no write access to /dev/uinput).
         */
        fun forThisOs(): InputInjector {
            val os = System.getProperty("os.name").lowercase()
            return try {
                when {
                    os.contains("win") -> WindowsInjector()
                    os.contains("linux") -> LinuxUinputInjector()
                    else -> AwtRobotInjector()
                }
            } catch (e: Exception) {
                Unavailable(e.message ?: e.toString())
            }
        }
    }
}

/** Drops events; [reason] is shown to the user. */
class Unavailable(val reason: String) : InputInjector {
    override fun move(dx: Float, dy: Float) {}
    override fun scroll(dx: Float, dy: Float) {}
    override fun button(button: MouseButton, down: Boolean) {}
    override fun key(key: KeyCode) {}
    override fun text(text: String) {}
    override fun copy() {}
}

/**
 * Turns fractional deltas into whole units, carrying the remainder, so slow finger motion still
 * moves the pointer and nothing is lost to rounding.
 */
internal class Accumulator(private val unit: Float = 1f) {
    private var rest = 0f

    fun take(delta: Float): Int {
        rest += delta / unit
        val whole = rest.toInt()
        rest -= whole
        return whole
    }
}
