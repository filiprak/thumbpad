package com.thumbpad.core.protocol

import java.nio.ByteBuffer

/**
 * Outer UDP packets. Only the type and session index are in the clear; everything else is a Noise
 * handshake message or an AEAD-sealed transport payload.
 *
 *   HANDSHAKE_INIT  0x01 | initiatorIndex:u32 | Noise IK message 1
 *   PAIR_INIT       0x02 | initiatorIndex:u32 | Noise IKpsk1 message 1
 *   HANDSHAKE_RESP  0x03 | initiatorIndex:u32 | Noise message 2
 *   DATA            0x04 | receiverIndex:u32 | counter:u64 | ChaCha20-Poly1305(payload), AD = header
 */
object Wire {
    const val HANDSHAKE_INIT: Byte = 0x01
    const val PAIR_INIT: Byte = 0x02
    const val HANDSHAKE_RESP: Byte = 0x03
    const val DATA: Byte = 0x04

    const val DATA_HEADER_LEN = 1 + 4 + 8
    const val MAX_PACKET = 1200

    fun intBytes(v: Int): ByteArray = ByteBuffer.allocate(4).putInt(v).array()

    fun handshake(type: Byte, index: Int, noise: ByteArray): ByteArray =
        ByteBuffer.allocate(5 + noise.size).put(type).putInt(index).put(noise).array()

    class Handshake(val type: Byte, val index: Int, val noise: ByteArray)

    fun parseHandshake(packet: ByteArray): Handshake? {
        if (packet.size < 5) return null
        val buf = ByteBuffer.wrap(packet)
        val type = buf.get()
        val index = buf.getInt()
        return Handshake(type, index, packet.copyOfRange(5, packet.size))
    }

    fun receiverIndex(packet: ByteArray): Int? =
        if (packet.size >= DATA_HEADER_LEN && packet[0] == DATA) ByteBuffer.wrap(packet, 1, 4).getInt() else null
}

/** Handshake payloads (encrypted inside the Noise messages). */
internal object HandshakePayload {
    /** Message 1: monotonic timestamp (replay protection) and the phone's name. */
    fun init(timestamp: Long, name: String): ByteArray {
        val n = truncateUtf8(name)
        return ByteBuffer.allocate(8 + 1 + n.size).putLong(timestamp).put(n.size.toByte()).put(n).array()
    }

    fun parseInit(payload: ByteArray): Pair<Long, String> {
        val buf = ByteBuffer.wrap(payload)
        val ts = buf.getLong()
        val name = readName(buf)
        return ts to name
    }

    /** Message 2: the PC's session index and its name. */
    fun response(responderIndex: Int, name: String): ByteArray {
        val n = truncateUtf8(name)
        return ByteBuffer.allocate(4 + 1 + n.size).putInt(responderIndex).put(n.size.toByte()).put(n).array()
    }

    fun parseResponse(payload: ByteArray): Pair<Int, String> {
        val buf = ByteBuffer.wrap(payload)
        val idx = buf.getInt()
        return idx to readName(buf)
    }

    private fun readName(buf: ByteBuffer): String {
        val len = buf.get().toInt() and 0xFF
        val bytes = ByteArray(len).also { buf.get(it) }
        return DeviceName.clean(String(bytes, Charsets.UTF_8)) // invalid UTF-8 becomes U+FFFD
    }

    fun truncateUtf8(name: String): ByteArray {
        var s = name.trim()
        while (s.toByteArray(Charsets.UTF_8).size > Protocol.MAX_NAME_BYTES) s = s.dropLast(1)
        return s.toByteArray(Charsets.UTF_8)
    }
}

/** Device names come from the other side: only ever show or store them [clean]ed. */
object DeviceName {
    private const val ZWNJ = 0x200C
    private const val ZWJ = 0x200D // both needed by some scripts and emoji
    private val DROPPED = setOf(
        Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.UNASSIGNED,
        Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
    ).map { it.toInt() }

    /**
     * Drops control and invisible format characters (including bidi overrides such as U+202E,
     * which could make a name read as another) and line breaks, and collapses whitespace.
     */
    fun clean(name: String): String = buildString {
        name.codePoints().forEach { c ->
            when {
                Character.isWhitespace(c) || Character.isSpaceChar(c) -> append(' ')
                c == ZWNJ || c == ZWJ -> appendCodePoint(c)
                Character.getType(c) in DROPPED -> Unit
                else -> appendCodePoint(c)
            }
        }
    }.replace(Regex(" {2,}"), " ").trim()
}
