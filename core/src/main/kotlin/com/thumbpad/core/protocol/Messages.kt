package com.thumbpad.core.protocol

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/**
 * Messages inside a transport payload; one payload carries any number of them, back to back.
 * Moves and scrolls are best-effort (a lost one is a few pixels); button presses are [Button]s
 * with a sequence number, resent until acknowledged, so a press or release is never lost.
 */
sealed interface Message {
    /** Relative pointer motion in PC pixels. */
    data class Move(val dx: Float, val dy: Float) : Message

    /** Wheel motion in notches (1 = one wheel click); +dy scrolls up, +dx scrolls right. */
    data class Scroll(val dx: Float, val dy: Float) : Message

    /** Reliable, in order: applied once each, by [seq]. */
    data class Button(val seq: Int, val button: MouseButton, val down: Boolean) : Message

    /** Every [Button] up to and including [seq] arrived. */
    data class Ack(val seq: Int) : Message

    data class Ping(val id: Int) : Message
    data class Pong(val id: Int) : Message

    /** The phone is leaving (screen closed); the PC drops the session at once. */
    data object Bye : Message

    companion object {
        private const val MOVE: Byte = 1
        private const val SCROLL: Byte = 2
        private const val BUTTON: Byte = 3
        private const val ACK: Byte = 4
        private const val PING: Byte = 5
        private const val PONG: Byte = 6
        private const val BYE: Byte = 7

        fun encode(messages: List<Message>): ByteArray {
            val buf = ByteBuffer.allocate(messages.size * 9)
            for (m in messages) when (m) {
                is Move -> buf.put(MOVE).putFloat(m.dx).putFloat(m.dy)
                is Scroll -> buf.put(SCROLL).putFloat(m.dx).putFloat(m.dy)
                is Button -> buf.put(BUTTON).putInt(m.seq).put(m.button.code.toByte()).put(if (m.down) 1 else 0)
                is Ack -> buf.put(ACK).putInt(m.seq)
                is Ping -> buf.put(PING).putInt(m.id)
                is Pong -> buf.put(PONG).putInt(m.id)
                Bye -> buf.put(BYE)
            }
            return buf.array().copyOf(buf.position())
        }

        /** Decodes a payload; stops at the first unknown or truncated message. */
        fun decode(payload: ByteArray): List<Message> {
            val buf = ByteBuffer.wrap(payload)
            val out = ArrayList<Message>()
            try {
                while (buf.hasRemaining()) {
                    out += when (buf.get()) {
                        MOVE -> Move(buf.getFloat().finite(), buf.getFloat().finite())
                        SCROLL -> Scroll(buf.getFloat().finite(), buf.getFloat().finite())
                        BUTTON -> {
                            val seq = buf.getInt()
                            val button = MouseButton.of(buf.get().toInt()) ?: return out
                            Button(seq, button, buf.get() != 0.toByte())
                        }
                        ACK -> Ack(buf.getInt())
                        PING -> Ping(buf.getInt())
                        PONG -> Pong(buf.getInt())
                        BYE -> Bye
                        else -> return out
                    }
                }
            } catch (_: BufferUnderflowException) {
            }
            return out
        }

        private fun Float.finite(): Float = if (isFinite()) coerceIn(-10_000f, 10_000f) else 0f
    }
}
