package com.thumbpad.core.protocol

import com.thumbpad.core.crypto.CipherState
import com.thumbpad.core.crypto.CryptoException
import com.thumbpad.core.crypto.SessionKeys
import java.nio.ByteBuffer

/**
 * An established, mutually authenticated session: seals outgoing payloads into DATA packets and
 * opens incoming ones, rejecting forged, modified and replayed packets.
 */
class TransportSession(
    val localIndex: Int,
    val remoteIndex: Int,
    private val keys: SessionKeys,
) {
    private var sendCounter = 0L
    private val replay = ReplayWindow()

    @Synchronized
    fun seal(payload: ByteArray): ByteArray {
        val counter = sendCounter++
        check(counter < MAX_COUNTER) { "Session exhausted" }
        val header = ByteBuffer.allocate(Wire.DATA_HEADER_LEN).put(Wire.DATA).putInt(remoteIndex).putLong(counter).array()
        return header + CipherState.aead(true, keys.sendKey, counter, header, payload)
    }

    /** The payload, or null if the packet is not authentic, not for this session, or a replay. */
    @Synchronized
    fun open(packet: ByteArray): ByteArray? {
        if (packet.size < Wire.DATA_HEADER_LEN + 16 || packet[0] != Wire.DATA) return null
        val buf = ByteBuffer.wrap(packet)
        buf.get()
        if (buf.getInt() != localIndex) return null
        val counter = buf.getLong()
        if (!replay.isFresh(counter)) return null
        val header = packet.copyOfRange(0, Wire.DATA_HEADER_LEN)
        val payload = try {
            CipherState.aead(false, keys.receiveKey, counter, header, packet.copyOfRange(Wire.DATA_HEADER_LEN, packet.size))
        } catch (_: CryptoException) {
            return null
        }
        replay.mark(counter)
        return payload
    }

    private companion object {
        const val MAX_COUNTER = Long.MAX_VALUE - 1
    }
}
