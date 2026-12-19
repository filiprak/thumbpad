package com.thumbpad.core.net

import com.thumbpad.core.crypto.CryptoException
import com.thumbpad.core.crypto.IkHandshake
import com.thumbpad.core.crypto.KeyPair
import com.thumbpad.core.crypto.secureRandom
import com.thumbpad.core.protocol.BtAction
import com.thumbpad.core.protocol.BtDevice
import com.thumbpad.core.protocol.BtSnapshot
import com.thumbpad.core.protocol.HandshakePayload
import com.thumbpad.core.protocol.KeyCode
import com.thumbpad.core.protocol.Message
import com.thumbpad.core.protocol.MouseButton
import com.thumbpad.core.protocol.PowerAction
import com.thumbpad.core.protocol.Protocol
import com.thumbpad.core.protocol.ReliableReceiver
import com.thumbpad.core.protocol.ReliableSender
import com.thumbpad.core.protocol.WebUrl
import com.thumbpad.core.protocol.TransportSession
import com.thumbpad.core.protocol.Wire
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketAddress
import java.net.SocketTimeoutException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Clipboard text from the PC; [truncated]: it was cut at [Protocol.MAX_CLIP_BYTES]. */
data class CopiedText(val text: String, val truncated: Boolean)

sealed interface ClientState {
    /** Handshaking (first time, or again after the PC went quiet). */
    data class Connecting(val attempt: Int) : ClientState
    data class Connected(val pcName: String, val address: SocketAddress) : ClientState
    /** Gave up: [reason] says why. A paired PC keeps being retried; pairing stops here. */
    data class Failed(val reason: Reason) : ClientState
    data object Closed : ClientState

    enum class Reason { PairingFailed, Unreachable }
}

/**
 * The phone side. Handshakes with the PC at every [candidates] address at once (the first that
 * answers wins), then streams pointer events over the encrypted session, pinging when idle and
 * re-handshaking when the PC goes quiet.
 *
 * @param pcPublicKey the PC's static key, from the pairing QR code; only that PC can answer.
 * @param pairingSecret set for the first connection (pairing); afterwards the PC trusts this
 *   phone's key and plain IK is used.
 */
class ThumbpadClient(
    private val identity: KeyPair,
    private val deviceName: String,
    private val pcPublicKey: ByteArray,
    candidates: List<InetSocketAddress>,
    private var pairingSecret: ByteArray? = null,
    private val onPaired: (pcName: String) -> Unit = {},
    /** Milliseconds for timeouts (monotonic). */
    private val clock: () -> Long = ::monotonicMillis,
    /**
     * Handshake timestamps: each larger than the last one this phone ever sent (the PC refuses
     * one that isn't newer than the last it accepted). Persist the last one to survive restarts.
     */
    private val nextTimestamp: () -> Long = increasingTimestamps(),
) {
    private class PendingHandshake(val index: Int, val noise: IkHandshake)

    @Volatile private var candidates: List<InetSocketAddress> = candidates.distinct()
    @Volatile private var session: TransportSession? = null
    @Volatile private var endpoint: SocketAddress? = null
    @Volatile private var pending: PendingHandshake? = null
    @Volatile private var lastHeard = 0L
    @Volatile private var lastSent = Long.MIN_VALUE / 2 // long ago: the monotonic clock's origin is arbitrary
    private var pingId = 0

    private val socket = DatagramSocket().apply { soTimeout = 200 }
    private val reliable = ReliableSender()
    /** The PC's reliable messages (clipboard text, Bluetooth devices); a new one per session. */
    @Volatile private var incoming = ReliableReceiver()
    private val clip = StringBuilder()
    private val _copied = MutableSharedFlow<CopiedText>(extraBufferCapacity = 4)
    /** Text the PC sent after [copyFromPc] (empty: it had none). */
    val copied: SharedFlow<CopiedText> = _copied
    private val btPieces = ArrayList<BtDevice>()
    private val _bluetooth = MutableSharedFlow<BtSnapshot>(extraBufferCapacity = 4)
    /** The PC's Bluetooth devices, after [bluetoothDevices] or [bluetooth]. */
    val bluetooth: SharedFlow<BtSnapshot> = _bluetooth
    private val outbox = Channel<Message>(Channel.UNLIMITED)
    private val connectedSignal = Channel<Unit>(Channel.CONFLATED)

    private val _state = MutableStateFlow<ClientState>(ClientState.Connecting(0))
    val state: StateFlow<ClientState> = _state.asStateFlow()

    private var job: Job? = null

    /** Adds addresses learnt later (e.g. mDNS resolved after the screen opened). */
    fun addCandidates(more: List<InetSocketAddress>) {
        candidates = (more + candidates).distinct()
    }

    fun start(scope: CoroutineScope): Job = scope.launch(Dispatchers.IO) {
        launch { receiveLoop() }
        launch { sendLoop() }
        connectLoop()
    }.also { job = it }

    // --- Events from the touchpad (any thread) -------------------------------------------------

    fun move(dx: Float, dy: Float) {
        if (dx != 0f || dy != 0f) outbox.trySend(Message.Move(dx, dy))
    }

    fun scroll(dx: Float, dy: Float) {
        if (dx != 0f || dy != 0f) outbox.trySend(Message.Scroll(dx, dy))
    }

    fun button(button: MouseButton, down: Boolean) {
        if (session == null) return // a press can't be delivered; don't replay it later
        outbox.trySend(reliable.enqueue(button, down))
    }

    fun click(button: MouseButton) {
        button(button, true)
        button(button, false)
    }

    /** Taps [key] on the PC (dropped while disconnected, like buttons). */
    fun key(key: KeyCode) = sendReliable { Message.Key(it, key.code) }

    /** Types [text] on the PC, split into protocol-sized pieces. */
    fun text(text: String) {
        for (piece in Message.splitText(text)) sendReliable { Message.Text(it, piece) }
    }

    /** Asks the PC to shut down or sleep; the user must have confirmed it. */
    fun power(action: PowerAction) = sendReliable { Message.Power(it, action.code) }

    /** Asks the PC to copy its selection and send the clipboard's text back (see [copied]). */
    fun copyFromPc() = sendReliable { Message.CopyRequest(it) }

    /** Asks the PC for its paired Bluetooth devices (see [bluetooth]). */
    fun bluetoothDevices() = sendReliable { Message.BtListRequest(it) }

    /** Asks the PC to connect or disconnect a paired Bluetooth device (updates come on [bluetooth]). */
    fun bluetooth(action: BtAction, address: Long) = sendReliable { Message.BtCommand(it, action.code, address) }

    /** Opens [url] in the PC's browser; it must pass [WebUrl.isAllowed] (see [WebUrl.normalize]). */
    fun openUrl(url: String) {
        require(WebUrl.isAllowed(url)) { "not an allowed web address" }
        sendReliable { Message.OpenUrl(it, url) }
    }

    private fun sendReliable(make: (Int) -> Message.Reliable) {
        if (session == null) return
        outbox.trySend(reliable.enqueue(make))
    }

    /** Tells the PC we are leaving (it releases any held button) and stops. */
    fun close() {
        session?.let { s -> runCatching { send(s.seal(Message.encode(listOf(Message.Bye)))) } }
        _state.value = ClientState.Closed
        job?.cancel()
        socket.close()
    }

    // --- Loops ---------------------------------------------------------------------------------

    private suspend fun connectLoop() {
        var attempt = 0
        val pairingDeadline = clock() + PAIRING_TIMEOUT_MS
        while (true) {
            if (session == null) {
                attempt++
                if (pairingSecret != null && clock() > pairingDeadline) {
                    _state.value = ClientState.Failed(ClientState.Reason.PairingFailed)
                    return
                }
                if (pairingSecret == null && attempt > UNREACHABLE_AFTER) {
                    _state.value = ClientState.Failed(ClientState.Reason.Unreachable)
                }
                if (_state.value !is ClientState.Failed) _state.value = ClientState.Connecting(attempt)
                sendHandshake()
                withTimeoutOrNull(minOf(400L * attempt, 2_000L)) { connectedSignal.receive() }
            } else {
                delay(250)
                if (clock() - lastHeard > Protocol.PEER_SILENT_MS) {
                    session = null // re-handshake; the PC will replace its session
                    reliable.reset()
                    attempt = 0
                }
            }
        }
    }

    private fun sendHandshake() {
        val index = newIndex()
        val psk = pairingSecret
        val type = if (psk != null) Wire.PAIR_INIT else Wire.HANDSHAKE_INIT
        val noise = IkHandshake.initiator(identity, pcPublicKey, Protocol.prologue(type, index), psk)
        val msg = noise.writeMessage1(HandshakePayload.init(nextTimestamp(), deviceName))
        pending = PendingHandshake(index, noise)
        val packet = Wire.handshake(type, index, msg)
        // Try the last good address first, then every candidate
        (listOfNotNull(endpoint) + candidates).distinct().forEach { send(packet, it) }
    }

    private fun receiveLoop() {
        val buf = ByteArray(2048)
        while (!socket.isClosed) {
            val packet = DatagramPacket(buf, buf.size)
            try {
                socket.receive(packet)
            } catch (_: SocketTimeoutException) {
                continue
            } catch (_: IOException) {
                // Closed by close(): done. Anything else is transient (e.g. an ICMP error from
                // an earlier send, a network change): keep receiving
                if (socket.isClosed) return
                Thread.sleep(RECEIVE_RETRY_MS)
                continue
            }
            val data = packet.data.copyOf(packet.length)
            runCatching {
                when (data.firstOrNull()) {
                    Wire.HANDSHAKE_RESP -> onResponse(data, packet.socketAddress)
                    Wire.DATA -> onData(data)
                }
            }
        }
    }

    private fun onResponse(data: ByteArray, from: SocketAddress) {
        val hs = Wire.parseHandshake(data) ?: return
        val p = pending ?: return
        if (hs.index != p.index) return
        val (payload, keys) = try {
            p.noise.readMessage2(hs.noise)
        } catch (_: CryptoException) {
            return // not our PC
        }
        val (remoteIndex, pcName) = HandshakePayload.parseResponse(payload)
        pending = null
        reliable.reset()
        incoming = ReliableReceiver()
        synchronized(clip) { clip.clear() }
        synchronized(btPieces) { btPieces.clear() }
        session = TransportSession(p.index, remoteIndex, keys)
        endpoint = from
        lastHeard = clock()
        if (pairingSecret != null) {
            pairingSecret = null
            onPaired(pcName)
        }
        _state.value = ClientState.Connected(pcName, from)
        connectedSignal.trySend(Unit)
    }

    private fun onData(data: ByteArray) {
        val s = session ?: return
        val payload = s.open(data) ?: return
        lastHeard = clock()
        var reliableSeen = false
        for (m in Message.decode(payload)) when (m) {
            is Message.Ack -> reliable.onAck(m.seq)
            is Message.Reliable -> {
                reliableSeen = true
                if (incoming.accept(m.seq)) when (m) {
                    is Message.Clip -> onClip(m)
                    is Message.BtList -> onBtList(m)
                    else -> Unit
                }
            }
            else -> Unit
        }
        // Acknowledged at once (not with the next batch), so the PC stops resending
        if (reliableSeen) incoming.ack()?.let { send(s.seal(Message.encode(listOf(Message.Ack(it))))) }
    }

    private fun onClip(m: Message.Clip) {
        val text = synchronized(clip) {
            clip.append(m.text)
            if (!m.last) return
            clip.toString().also { clip.clear() }
        }
        _copied.tryEmit(CopiedText(text, m.truncated))
    }

    private fun onBtList(m: Message.BtList) {
        val devices = synchronized(btPieces) {
            btPieces += m.devices
            if (!m.last) return
            btPieces.toList().also { btPieces.clear() }
        }
        _bluetooth.tryEmit(BtSnapshot(m.status, devices))
    }

    private suspend fun sendLoop() {
        while (true) {
            val first = withTimeoutOrNull(Protocol.RESEND_MS) { outbox.receive() }
            val s = session
            if (s == null) {
                // Not connected: moves are stale by the time we are; drop them
                if (first != null) while (outbox.tryReceive().isSuccess) continue
                continue
            }
            var dx = 0f
            var dy = 0f
            var sx = 0f
            var sy = 0f
            fun take(m: Message) {
                when (m) {
                    is Message.Move -> { dx += m.dx; dy += m.dy }
                    is Message.Scroll -> { sx += m.dx; sy += m.dy }
                    else -> Unit // reliable events are sent from the reliable queue
                }
            }
            first?.let(::take)
            while (true) take(outbox.tryReceive().getOrNull() ?: break)

            val now = clock()
            val messages = ArrayList<Message>(4)
            if (dx != 0f || dy != 0f) messages += Message.Move(dx, dy)
            if (sx != 0f || sy != 0f) messages += Message.Scroll(sx, sy)
            messages += reliable.due(now)
            if (messages.isEmpty() && now - lastSent >= Protocol.PING_INTERVAL_MS) messages += Message.Ping(pingId++)
            if (messages.isNotEmpty()) {
                send(s.seal(Message.encode(messages)))
                lastSent = now
            }
        }
    }

    private fun send(data: ByteArray, to: SocketAddress? = endpoint) {
        to ?: return
        runCatching { socket.send(DatagramPacket(data, data.size, to)) }
    }

    private fun newIndex(): Int {
        while (true) secureRandom.nextInt().let { if (it != 0) return it }
    }

    private companion object {
        const val PAIRING_TIMEOUT_MS = 10_000L
        const val UNREACHABLE_AFTER = 8
    }
}

/** Wall-clock milliseconds, or one more than the previous value if the clock didn't move ahead. */
fun increasingTimestamps(after: Long = 0, wallClock: () -> Long = System::currentTimeMillis): () -> Long {
    var last = after
    val lock = Any()
    return { synchronized(lock) { maxOf(wallClock(), last + 1).also { last = it } } }
}
