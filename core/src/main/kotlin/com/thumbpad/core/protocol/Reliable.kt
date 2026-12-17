package com.thumbpad.core.protocol

/** Phone side: numbers button events and keeps them until the PC acknowledges them. */
class ReliableSender {
    private class Pending(val message: Message.Button, var lastSentAt: Long)

    private var nextSeq = 0
    private val pending = ArrayDeque<Pending>()

    @Synchronized
    fun enqueue(button: MouseButton, down: Boolean): Message.Button =
        Message.Button(nextSeq++, button, down).also { pending += Pending(it, Long.MIN_VALUE) }

    @Synchronized
    fun onAck(seq: Int) {
        while (pending.isNotEmpty() && pending.first().message.seq - seq <= 0) pending.removeFirst()
    }

    /** All unacknowledged events (in order) if any is due for (re)sending; marks them sent. */
    @Synchronized
    fun due(now: Long, resendMs: Long = Protocol.RESEND_MS): List<Message.Button> {
        if (pending.none { now - it.lastSentAt >= resendMs || it.lastSentAt == Long.MIN_VALUE }) return emptyList()
        pending.forEach { it.lastSentAt = now }
        return pending.map { it.message }
    }

    @Synchronized
    fun hasPending(): Boolean = pending.isNotEmpty()

    /** A new session starts numbering from zero; the PC released every button of the old one. */
    @Synchronized
    fun reset() {
        nextSeq = 0
        pending.clear()
    }
}

/** PC side: applies each button event exactly once, in order. */
class ReliableReceiver {
    private var nextExpected = 0

    /** True if [seq] is the next event and should be applied now. */
    @Synchronized
    fun accept(seq: Int): Boolean {
        if (seq != nextExpected) return false
        nextExpected++
        return true
    }

    /** The cumulative ack to send back, or null before anything arrived. */
    @Synchronized
    fun ack(): Int? = if (nextExpected == 0) null else nextExpected - 1
}
