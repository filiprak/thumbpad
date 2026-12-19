package com.thumbpad.core.protocol

/**
 * Numbers reliable events and keeps them until acked: the phone's (buttons, keys, text, power,
 * links, copy and Bluetooth requests) and the PC's (clipboard text, Bluetooth devices).
 */
class ReliableSender {
    private class Pending(val message: Message.Reliable, var lastSentAt: Long)

    private var nextSeq = 0
    private val pending = ArrayDeque<Pending>()

    /** Queues the message [make] builds with the next sequence number. */
    @Synchronized
    fun <M : Message.Reliable> enqueue(make: (seq: Int) -> M): M =
        make(nextSeq++).also { pending += Pending(it, Long.MIN_VALUE) }

    fun enqueue(button: MouseButton, down: Boolean): Message.Button = enqueue { Message.Button(it, button, down) }

    @Synchronized
    fun onAck(seq: Int) {
        while (pending.isNotEmpty() && pending.first().message.seq - seq <= 0) pending.removeFirst()
    }

    /**
     * Unacknowledged events (in order) if any is due for (re)sending, marking them sent: the
     * oldest ones that fit in [maxBytes] (always at least one). The PC applies them in order, so
     * the rest can wait until these are acknowledged.
     */
    @Synchronized
    fun due(now: Long, resendMs: Long = Protocol.RESEND_MS, maxBytes: Int = Protocol.MAX_RELIABLE_BYTES): List<Message.Reliable> {
        var bytes = 0
        val batch = pending.takeWhile { p ->
            bytes += Message.encodedSize(p.message)
            bytes <= maxBytes || p === pending.first()
        }
        if (batch.none { now - it.lastSentAt >= resendMs || it.lastSentAt == Long.MIN_VALUE }) return emptyList()
        batch.forEach { it.lastSentAt = now }
        return batch.map { it.message }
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

/** Applies each reliable event exactly once, in order (the PC's from the phone, and back). */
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
