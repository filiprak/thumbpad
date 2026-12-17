package com.thumbpad.core.protocol

/**
 * Sliding-window anti-replay (RFC 6479 style) for transport counters: accepts each counter once,
 * tolerating reordering within [SIZE] packets.
 */
class ReplayWindow {
    private var highest = -1L
    private var bitmap = 0L // bit i = counter (highest - i) seen

    /** Whether [n] is new and inside the window. Call [mark] only after the packet authenticated. */
    fun isFresh(n: Long): Boolean {
        if (n < 0) return false
        if (n > highest) return true
        val diff = highest - n
        if (diff >= SIZE) return false
        return bitmap and (1L shl diff.toInt()) == 0L
    }

    fun mark(n: Long) {
        if (n > highest) {
            val shift = n - highest
            bitmap = if (shift >= SIZE) 1L else (bitmap shl shift.toInt()) or 1L
            highest = n
        } else {
            bitmap = bitmap or (1L shl (highest - n).toInt())
        }
    }

    companion object {
        const val SIZE = 64
    }
}
