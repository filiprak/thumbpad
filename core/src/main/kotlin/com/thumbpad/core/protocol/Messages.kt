package com.thumbpad.core.protocol

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/**
 * Messages inside a transport payload; one payload carries any number of them, back to back.
 * Moves and scrolls are best-effort (a lost one is a few pixels); buttons, keys, text, power
 * actions and links are [Reliable]: numbered in one sequence, resent until acknowledged, applied once in
 * order, so a press, release or typed letter is never lost or repeated.
 */
sealed interface Message {
    /** Delivered exactly once, in [seq] order. */
    sealed interface Reliable : Message {
        val seq: Int
    }

    /** Relative pointer motion in PC pixels. */
    data class Move(val dx: Float, val dy: Float) : Message

    /** Wheel motion in notches (1 = one wheel click); +dy scrolls up, +dx scrolls right. */
    data class Scroll(val dx: Float, val dy: Float) : Message

    data class Button(override val seq: Int, val button: MouseButton, val down: Boolean) : Reliable

    /** A key tap; [code] is a [KeyCode] (a code the PC doesn't know is skipped). */
    data class Key(override val seq: Int, val code: Int) : Reliable

    /** Typed text, at most [Protocol.MAX_TEXT_BYTES] of UTF-8. */
    data class Text(override val seq: Int, val text: String) : Reliable

    /** A confirmed [PowerAction] (by [code]). */
    data class Power(override val seq: Int, val code: Int) : Reliable

    /** A web address to open in the PC's default browser (an [WebUrl] the phone checked). */
    data class OpenUrl(override val seq: Int, val url: String) : Reliable

    /** Every [Reliable] up to and including [seq] arrived. */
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
        private const val KEY: Byte = 8
        private const val TEXT: Byte = 9
        private const val POWER: Byte = 10
        private const val OPEN_URL: Byte = 11

        fun encode(messages: List<Message>): ByteArray {
            val bytes = ByteArrayOutputStream()
            val out = DataOutputStream(bytes)
            for (m in messages) when (m) {
                is Move -> { out.writeByte(MOVE.toInt()); out.writeFloat(m.dx); out.writeFloat(m.dy) }
                is Scroll -> { out.writeByte(SCROLL.toInt()); out.writeFloat(m.dx); out.writeFloat(m.dy) }
                is Button -> {
                    out.writeByte(BUTTON.toInt()); out.writeInt(m.seq)
                    out.writeByte(m.button.code); out.writeByte(if (m.down) 1 else 0)
                }
                is Key -> { out.writeByte(KEY.toInt()); out.writeInt(m.seq); out.writeByte(m.code) }
                is Text -> {
                    val utf8 = m.text.toByteArray(Charsets.UTF_8)
                    require(utf8.size <= Protocol.MAX_TEXT_BYTES) { "text too long" }
                    out.writeByte(TEXT.toInt()); out.writeInt(m.seq); out.writeByte(utf8.size); out.write(utf8)
                }
                is Power -> { out.writeByte(POWER.toInt()); out.writeInt(m.seq); out.writeByte(m.code) }
                is OpenUrl -> {
                    val utf8 = m.url.toByteArray(Charsets.UTF_8)
                    require(utf8.size <= Protocol.MAX_URL_BYTES) { "url too long" }
                    out.writeByte(OPEN_URL.toInt()); out.writeInt(m.seq); out.writeShort(utf8.size); out.write(utf8)
                }
                is Ack -> { out.writeByte(ACK.toInt()); out.writeInt(m.seq) }
                is Ping -> { out.writeByte(PING.toInt()); out.writeInt(m.id) }
                is Pong -> { out.writeByte(PONG.toInt()); out.writeInt(m.id) }
                Bye -> out.writeByte(BYE.toInt())
            }
            return bytes.toByteArray()
        }

        /** Bytes [m] takes in a payload. */
        fun encodedSize(m: Message): Int = when (m) {
            is Move, is Scroll -> 9
            is Button -> 7
            is Key, is Power -> 6
            is Text -> 6 + m.text.toByteArray(Charsets.UTF_8).size
            is OpenUrl -> 7 + m.url.toByteArray(Charsets.UTF_8).size
            is Ack, is Ping, is Pong -> 5
            Bye -> 1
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
                        KEY -> Key(buf.getInt(), buf.get().toInt() and 0xFF)
                        TEXT -> {
                            val seq = buf.getInt()
                            val len = buf.get().toInt() and 0xFF
                            if (len > Protocol.MAX_TEXT_BYTES) return out
                            Text(seq, String(ByteArray(len).also { buf.get(it) }, Charsets.UTF_8))
                        }
                        POWER -> Power(buf.getInt(), buf.get().toInt() and 0xFF)
                        OPEN_URL -> {
                            val seq = buf.getInt()
                            val len = buf.getShort().toInt() and 0xFFFF
                            if (len > Protocol.MAX_URL_BYTES) return out
                            OpenUrl(seq, String(ByteArray(len).also { buf.get(it) }, Charsets.UTF_8))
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

        /**
         * Splits [text] into pieces of at most [Protocol.MAX_TEXT_BYTES] UTF-8 bytes, never inside
         * a character (surrogate pairs stay together).
         */
        fun splitText(text: String): List<String> {
            val pieces = ArrayList<String>()
            val current = StringBuilder()
            var bytes = 0
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                val chars = Character.charCount(cp)
                val size = String(Character.toChars(cp)).toByteArray(Charsets.UTF_8).size
                if (bytes + size > Protocol.MAX_TEXT_BYTES) {
                    pieces += current.toString()
                    current.clear()
                    bytes = 0
                }
                current.appendCodePoint(cp)
                bytes += size
                i += chars
            }
            if (current.isNotEmpty()) pieces += current.toString()
            return pieces
        }

        private fun Float.finite(): Float = if (isFinite()) coerceIn(-10_000f, 10_000f) else 0f
    }
}
