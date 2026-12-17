package com.thumbpad.core.protocol

/** Protocol constants shared by the phone and the PC. See docs/PROTOCOL.md. */
object Protocol {
    /** Bumped on any incompatible wire change; part of the Noise prologue and the mDNS TXT record. */
    const val VERSION = 1

    /** mDNS / DNS-SD service type the PC advertises. */
    const val SERVICE_TYPE = "_thumbpad._udp"

    /** TXT record keys: [TXT_ID] = keyId of the PC's public key, [TXT_VERSION] = [VERSION]. */
    const val TXT_ID = "id"
    const val TXT_VERSION = "v"

    /** Preferred UDP port; the PC falls back to any free port (mDNS and the QR code carry it). */
    const val DEFAULT_PORT = 47474

    /** Longest device name sent in a handshake, in UTF-8 bytes. */
    const val MAX_NAME_BYTES = 64

    /** How long a pairing QR code stays valid. */
    const val PAIRING_TTL_MS = 120_000L

    /** The phone pings this often when idle; the PC drops a session silent for [SESSION_TIMEOUT_MS]. */
    const val PING_INTERVAL_MS = 1_000L
    const val SESSION_TIMEOUT_MS = 6_000L

    /** The phone re-handshakes when it hears nothing for this long. */
    const val PEER_SILENT_MS = 3_500L

    /** Unacknowledged reliable events are resent after this long. */
    const val RESEND_MS = 40L

    internal fun prologue(packetType: Byte, senderIndex: Int): ByteArray =
        "thumbpad/$VERSION".toByteArray(Charsets.US_ASCII) +
            byteArrayOf(packetType) + Wire.intBytes(senderIndex)
}

enum class MouseButton(val code: Int) {
    Left(0), Right(1), Middle(2);

    companion object {
        fun of(code: Int): MouseButton? = entries.firstOrNull { it.code == code }
    }
}
