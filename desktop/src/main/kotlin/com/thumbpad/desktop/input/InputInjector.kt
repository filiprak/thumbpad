package com.thumbpad.desktop.input

import com.thumbpad.core.net.InputSink

/** Moves the real mouse. One implementation per OS ([forThisOs]). */
interface InputInjector : InputSink, AutoCloseable {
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
    override fun button(button: com.thumbpad.core.protocol.MouseButton, down: Boolean) {}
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
