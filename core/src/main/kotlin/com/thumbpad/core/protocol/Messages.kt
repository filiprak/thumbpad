package com.thumbpad.core.protocol

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/**
 * Messages inside a transport payload; one payload carries any number of them, back to back.
 * Moves and scrolls are best-effort (a lost one is a few pixels); buttons, keys, text, power
 * actions, links, copy and Bluetooth requests (and the PC's answers) are [Reliable]: numbered in one sequence, resent until acknowledged, applied once in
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

    /** Phone → PC: copy the selection (Ctrl+C) and send the clipboard's text back as [Clip]s. */
    data class CopyRequest(override val seq: Int) : Reliable

    /**
     * PC → phone: a piece of the PC's clipboard text (at most [Protocol.MAX_CLIP_PIECE_BYTES]);
     * [last] ends it. An empty last piece alone means there was no text. [truncated]: the text
     * was longer than [Protocol.MAX_CLIP_BYTES] and was cut.
     */
    data class Clip(override val seq: Int, val text: String, val last: Boolean, val truncated: Boolean = false) : Reliable

    /** Phone → PC: send the PC's paired Bluetooth devices back as [BtList]s. */
    data class BtListRequest(override val seq: Int) : Reliable

    /** Phone → PC: connect or disconnect ([action], a [BtAction] code) the paired device at [address]. */
    data class BtCommand(override val seq: Int, val action: Int, val address: Long) : Reliable

    /**
     * PC → phone: the PC's Bluetooth [status] and a piece of its paired devices (at most
     * [Protocol.MAX_BT_PIECE_DEVICES]); [last] ends the list.
     */
    data class BtList(override val seq: Int, val status: BtStatus, val devices: List<BtDevice>, val last: Boolean) : Reliable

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
        private const val COPY_REQUEST: Byte = 12
        private const val CLIP: Byte = 13
        private const val BT_LIST_REQUEST: Byte = 14
        private const val BT_COMMAND: Byte = 15
        private const val BT_LIST: Byte = 16
        private const val BT_LIST_LAST = 1
        private const val BT_CONNECTED = 1
        private const val BT_BUSY = 2
        private const val BT_CONTROLLABLE = 4
        private const val BT_FAILED = 8
        private const val BT_NO_BATTERY = 255
        private const val CLIP_LAST = 1
        private const val CLIP_TRUNCATED = 2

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
                is CopyRequest -> { out.writeByte(COPY_REQUEST.toInt()); out.writeInt(m.seq) }
                is Clip -> {
                    val utf8 = m.text.toByteArray(Charsets.UTF_8)
                    require(utf8.size <= Protocol.MAX_CLIP_PIECE_BYTES) { "clip piece too long" }
                    out.writeByte(CLIP.toInt()); out.writeInt(m.seq)
                    out.writeByte((if (m.last) CLIP_LAST else 0) or (if (m.truncated) CLIP_TRUNCATED else 0))
                    out.writeShort(utf8.size); out.write(utf8)
                }
                is BtListRequest -> { out.writeByte(BT_LIST_REQUEST.toInt()); out.writeInt(m.seq) }
                is BtCommand -> {
                    out.writeByte(BT_COMMAND.toInt()); out.writeInt(m.seq); out.writeByte(m.action)
                    writeAddress(out, m.address)
                }
                is BtList -> {
                    require(m.devices.size <= Protocol.MAX_BT_PIECE_DEVICES) { "too many devices" }
                    out.writeByte(BT_LIST.toInt()); out.writeInt(m.seq)
                    out.writeByte(if (m.last) BT_LIST_LAST else 0); out.writeByte(m.status.code); out.writeByte(m.devices.size)
                    for (d in m.devices) {
                        val name = d.name.toByteArray(Charsets.UTF_8)
                        require(name.size <= Protocol.MAX_NAME_BYTES) { "device name too long" }
                        writeAddress(out, d.address)
                        out.writeByte(d.kind.code)
                        out.writeByte(
                            (if (d.connected) BT_CONNECTED else 0) or (if (d.busy) BT_BUSY else 0) or
                                (if (d.controllable) BT_CONTROLLABLE else 0) or (if (d.failed) BT_FAILED else 0),
                        )
                        out.writeByte(d.battery?.coerceIn(0, 100) ?: BT_NO_BATTERY)
                        out.writeByte(name.size); out.write(name)
                    }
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
            is CopyRequest -> 5
            is Clip -> 8 + m.text.toByteArray(Charsets.UTF_8).size
            is BtListRequest -> 5
            is BtCommand -> 12
            is BtList -> 8 + m.devices.sumOf { 10 + it.name.toByteArray(Charsets.UTF_8).size }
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
                        COPY_REQUEST -> CopyRequest(buf.getInt())
                        CLIP -> {
                            val seq = buf.getInt()
                            val flags = buf.get().toInt()
                            val len = buf.getShort().toInt() and 0xFFFF
                            if (len > Protocol.MAX_CLIP_PIECE_BYTES) return out
                            val text = String(ByteArray(len).also { buf.get(it) }, Charsets.UTF_8)
                            Clip(seq, text, flags and CLIP_LAST != 0, flags and CLIP_TRUNCATED != 0)
                        }
                        BT_LIST_REQUEST -> BtListRequest(buf.getInt())
                        BT_COMMAND -> BtCommand(buf.getInt(), buf.get().toInt() and 0xFF, readAddress(buf))
                        BT_LIST -> {
                            val seq = buf.getInt()
                            val last = buf.get().toInt() and BT_LIST_LAST != 0
                            val status = BtStatus.of(buf.get().toInt() and 0xFF)
                            val count = buf.get().toInt() and 0xFF
                            if (count > Protocol.MAX_BT_PIECE_DEVICES) return out
                            val devices = List(count) {
                                val address = readAddress(buf)
                                val kind = BtKind.of(buf.get().toInt() and 0xFF)
                                val state = buf.get().toInt()
                                val battery = (buf.get().toInt() and 0xFF).takeIf { it <= 100 }
                                val len = buf.get().toInt() and 0xFF
                                if (len > Protocol.MAX_NAME_BYTES) return out
                                val name = DeviceName.clean(String(ByteArray(len).also { buf.get(it) }, Charsets.UTF_8))
                                BtDevice(
                                    address, name, kind,
                                    connected = state and BT_CONNECTED != 0, busy = state and BT_BUSY != 0,
                                    controllable = state and BT_CONTROLLABLE != 0, failed = state and BT_FAILED != 0,
                                    battery = battery,
                                )
                            }
                            BtList(seq, status, devices, last)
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
         * Splits [text] into pieces of at most [maxBytes] UTF-8 bytes, never inside a character
         * (surrogate pairs stay together).
         */
        fun splitText(text: String, maxBytes: Int = Protocol.MAX_TEXT_BYTES): List<String> {
            val pieces = ArrayList<String>()
            val current = StringBuilder()
            var bytes = 0
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                val chars = Character.charCount(cp)
                val size = String(Character.toChars(cp)).toByteArray(Charsets.UTF_8).size
                if (bytes + size > maxBytes) {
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

        /**
         * The pieces to send [text] in as [Clip]s (one empty piece for no text), and whether it
         * was cut at [Protocol.MAX_CLIP_BYTES] (between pieces, never inside a character).
         */
        fun clipPieces(text: String?): Pair<List<String>, Boolean> {
            val pieces = ArrayList<String>()
            var bytes = 0
            for (piece in splitText(text.orEmpty(), Protocol.MAX_CLIP_PIECE_BYTES)) {
                val size = piece.toByteArray(Charsets.UTF_8).size
                if (bytes + size > Protocol.MAX_CLIP_BYTES) return pieces to true
                pieces += piece
                bytes += size
            }
            return pieces.ifEmpty { listOf("") } to false
        }

        /**
         * The pieces to send [snapshot] in as [BtList]s (without sequence numbers): at most
         * [Protocol.MAX_BT_DEVICES] devices, names cleaned and cut to [Protocol.MAX_NAME_BYTES].
         */
        fun btListPieces(snapshot: BtSnapshot): List<Pair<List<BtDevice>, Boolean>> {
            val devices = snapshot.devices.take(Protocol.MAX_BT_DEVICES).map {
                val name = DeviceName.clean(it.name).ifEmpty { BtDevice.formatAddress(it.address) }
                it.copy(name = splitText(name, Protocol.MAX_NAME_BYTES).first())
            }
            val chunks = devices.chunked(Protocol.MAX_BT_PIECE_DEVICES).ifEmpty { listOf(emptyList()) }
            return chunks.mapIndexed { i, chunk -> chunk to (i == chunks.lastIndex) }
        }

        private fun writeAddress(out: DataOutputStream, address: Long) {
            for (i in 5 downTo 0) out.writeByte(((address shr (i * 8)) and 0xFF).toInt())
        }

        private fun readAddress(buf: ByteBuffer): Long {
            var a = 0L
            repeat(6) { a = (a shl 8) or (buf.get().toLong() and 0xFF) }
            return a
        }

        private fun Float.finite(): Float = if (isFinite()) coerceIn(-10_000f, 10_000f) else 0f
    }
}
