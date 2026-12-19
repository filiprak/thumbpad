package com.thumbpad.core.protocol

/** What a paired Bluetooth device is, for its icon. Unknown codes read as [Other]. */
enum class BtKind(val code: Int) {
    Other(0), Headphones(1), Speaker(2), Keyboard(3), Mouse(4), Gamepad(5), Phone(6), Computer(7);

    companion object {
        fun of(code: Int): BtKind = entries.firstOrNull { it.code == code } ?: Other
    }
}

/** The PC's Bluetooth: [Ready] (on), [Off], or [Unavailable] (no adapter, or no way to use it). */
enum class BtStatus(val code: Int) {
    Ready(0), Off(1), Unavailable(2);

    companion object {
        fun of(code: Int): BtStatus = entries.firstOrNull { it.code == code } ?: Unavailable
    }
}

/** What the phone can ask the PC to do with a paired device. */
enum class BtAction(val code: Int) {
    Connect(1), Disconnect(2);

    companion object {
        fun of(code: Int): BtAction? = entries.firstOrNull { it.code == code }
    }
}

/**
 * A Bluetooth device paired with the PC.
 *
 * @param address the 48-bit device address (`AA:BB:CC:DD:EE:FF` is `0xAABBCCDDEEFF`)
 * @param busy the PC is connecting or disconnecting it right now
 * @param controllable the PC can connect and disconnect it (on Windows: audio devices only)
 * @param failed the PC's last attempt to connect or disconnect it just failed
 * @param battery charge in percent, null if unknown
 */
data class BtDevice(
    val address: Long,
    val name: String,
    val kind: BtKind,
    val connected: Boolean,
    val busy: Boolean = false,
    val controllable: Boolean = true,
    val failed: Boolean = false,
    val battery: Int? = null,
) {
    companion object {
        fun formatAddress(address: Long): String =
            (5 downTo 0).joinToString(":") { "%02X".format((address shr (it * 8)) and 0xFF) }

        /** `AA:BB:CC:DD:EE:FF` (any case) as an address, null if it isn't one. */
        fun parseAddress(text: String): Long? {
            val parts = text.trim().split(':')
            if (parts.size != 6 || parts.any { it.length != 2 }) return null
            var out = 0L
            for (p in parts) out = (out shl 8) or (p.toIntOrNull(16) ?: return null).toLong()
            return out
        }
    }
}

/** The PC's Bluetooth state and paired devices, as the phone shows them. */
data class BtSnapshot(val status: BtStatus, val devices: List<BtDevice>)
