package com.thumbpad.core.protocol

/** Protocol constants shared by the phone and the PC. See docs/PROTOCOL.md. */
object Protocol {
    /** Bumped on any incompatible wire change; part of the Noise prologue and the mDNS TXT record. */
    const val VERSION = 5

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

    /** Longest text in one [Message.Text], in UTF-8 bytes; longer text is split. */
    const val MAX_TEXT_BYTES = 64

    /** Longest web address in one [Message.OpenUrl], in UTF-8 bytes (fits one packet). */
    const val MAX_URL_BYTES = 800

    /** Largest piece of clipboard text in one [Message.Clip], and the most text sent per copy. */
    const val MAX_CLIP_PIECE_BYTES = 800
    const val MAX_CLIP_BYTES = 64 * 1024

    /** Most paired Bluetooth devices in one [Message.BtList], and the most the PC lists. */
    const val MAX_BT_PIECE_DEVICES = 8
    const val MAX_BT_DEVICES = 64

    /** Most bytes of reliable messages in one packet (the rest waits for the next one). */
    const val MAX_RELIABLE_BYTES = 900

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

/** Keys the phone can press on the PC (tapped: down then up). Unknown codes are ignored. */
enum class KeyCode(val code: Int) {
    Backspace(1), Enter(2), Tab(3), Escape(4), Delete(5),
    Left(6), Right(7), Up(8), Down(9), Home(10), End(11), PageUp(12), PageDown(13),
    VolumeUp(20), VolumeDown(21), Mute(22);

    companion object {
        fun of(code: Int): KeyCode? = entries.firstOrNull { it.code == code }
    }
}

/** What the phone can ask the PC's power management to do (after the user confirmed it). */
enum class PowerAction(val code: Int) {
    Shutdown(1), Sleep(2);

    companion object {
        fun of(code: Int): PowerAction? = entries.firstOrNull { it.code == code }
    }
}
