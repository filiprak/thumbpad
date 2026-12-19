package com.thumbpad.core.net

import com.thumbpad.core.crypto.CryptoException
import com.thumbpad.core.crypto.IkHandshake
import com.thumbpad.core.crypto.KeyPair
import com.thumbpad.core.crypto.keyId
import com.thumbpad.core.crypto.randomBytes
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
import java.net.BindException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Where the PC turns received events into OS input. Called from the network thread. */
interface InputSink {
    fun move(dx: Float, dy: Float)
    fun scroll(dx: Float, dy: Float)
    fun button(button: MouseButton, down: Boolean)
    /** Taps [key] (down, up). */
    fun key(key: KeyCode)
    /** Types [text] ("\n" is Enter). */
    fun text(text: String)
    /** Runs a power action the user confirmed on the phone. */
    fun power(action: PowerAction)
    /** Opens [url] (an http(s) address, checked by [WebUrl.isAllowed]) in the default browser. */
    fun openUrl(url: String)
    /**
     * Copies the selection (Ctrl+C) and calls [reply], from any thread, with the clipboard's
     * text (null if it holds none). Asked for by the phone, which gets the text.
     */
    fun copySelection(reply: (String?) -> Unit)
    /** Calls [reply], from any thread, with the PC's Bluetooth state and paired devices. */
    fun bluetoothDevices(reply: (BtSnapshot) -> Unit)
    /**
     * Connects or disconnects the paired device at [address]. Calls [reply], from any thread,
     * with the devices as soon as it starts (that one [BtDevice.busy]) and again when done.
     */
    fun bluetooth(action: BtAction, address: Long, reply: (BtSnapshot) -> Unit)
}

/** The PC's list of paired phones, by static public key. */
interface TrustStore {
    fun isTrusted(publicKey: ByteArray): Boolean
    /** A phone completed pairing; remember it (persisting it). */
    fun add(publicKey: ByteArray, name: String)

    /** The newest handshake timestamp accepted from a trusted phone (0 if none yet). */
    fun lastHandshake(publicKey: ByteArray): Long = 0

    /** Remembers [timestamp] for [lastHandshake], ideally across restarts (else replays of
     *  handshakes older than the phone's first one since the restart are accepted). */
    fun setLastHandshake(publicKey: ByteArray, timestamp: Long) {}
}

sealed interface ServerEvent {
    data class Paired(val keyId: String, val name: String) : ServerEvent
}

/**
 * The PC side: a UDP server that only accepts phones in its [TrustStore] (plain Noise IK) or one
 * holding the current pairing secret (IKpsk1), then applies their events to an [InputSink].
 *
 * Handshake replays are refused by a per-phone timestamp that only moves forward (kept in the
 * [TrustStore]); transport replays by [TransportSession].
 * Buttons a phone holds are released when its session ends, so a vanished phone never leaves a
 * button stuck down.
 */
class ThumbpadServer(
    private val identity: KeyPair,
    private val name: () -> String,
    private val trust: TrustStore,
    private val sink: InputSink,
    private val preferredPort: Int = Protocol.DEFAULT_PORT,
    /** Milliseconds for timeouts: monotonic, so a wall-clock change can't stretch the pairing window. */
    private val clock: () -> Long = ::monotonicMillis,
    /** Opens the UDP socket on a port (0 = any); tests substitute a failing one. */
    private val openSocket: (Int) -> DatagramSocket = { DatagramSocket(InetSocketAddress(it)) },
) {
    private class Peer(
        val session: TransportSession,
        val publicKey: ByteArray,
        @Volatile var endpoint: SocketAddress,
        @Volatile var lastSeen: Long,
    ) {
        val keyId = keyId(publicKey)
        val receiver = ReliableReceiver()
        /** The PC's own reliable messages to this phone (clipboard text, Bluetooth devices). */
        val sender = ReliableSender()
        val pressed = HashSet<MouseButton>()
    }

    /** An open pairing window; [pairedKey] is the phone that used it (then only it may again). */
    private class Pairing(val secret: ByteArray, val expiresAt: Long, val pairedKey: ByteArray? = null)

    private val sessions = ConcurrentHashMap<Int, Peer>()
    private val lastTimestamp = ConcurrentHashMap<String, Long>()
    @Volatile private var pairing: Pairing? = null
    private var socket: DatagramSocket? = null
    private val limiter = SourceRateLimiter()

    private val _connected = MutableStateFlow<Set<String>>(emptySet())
    /** keyIds of phones with a live session. */
    val connected: StateFlow<Set<String>> = _connected.asStateFlow()

    private val _events = MutableSharedFlow<ServerEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ServerEvent> = _events

    /** The bound UDP port (after [start]). */
    var port: Int = 0
        private set

    /** Binds the socket (preferred port, else any) and serves until [scope] is cancelled. */
    fun start(scope: CoroutineScope): Job {
        val s = try {
            openSocket(preferredPort)
        } catch (_: BindException) {
            openSocket(0)
        }
        s.soTimeout = 500
        socket = s
        port = s.localPort
        val job = scope.launch(Dispatchers.IO) {
            launch { expireLoop() }
            launch { resendLoop() }
            val buf = ByteArray(2048)
            while (isActive) {
                val packet = DatagramPacket(buf, buf.size)
                try {
                    s.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: IOException) {
                    // Closed by stop(): done. Anything else is transient (Windows reports ICMP
                    // errors from earlier sends on receive): keep serving, never die silently
                    if (s.isClosed) break
                    delay(RECEIVE_RETRY_MS)
                    continue
                }
                runCatching { handle(packet.data.copyOf(packet.length), packet.socketAddress) }
            }
        }
        job.invokeOnCompletion { stop() }
        return job
    }

    private fun stop() {
        socket?.close()
        sessions.values.toList().forEach { end(it) }
    }

    /** Opens a pairing window; the returned secret goes into the QR code. Replaces any open one. */
    fun startPairing(): ByteArray {
        val secret = randomBytes(32)
        pairing = Pairing(secret, clock() + Protocol.PAIRING_TTL_MS)
        return secret
    }

    /**
     * Closes the pairing window. A window a phone already used stays open for that phone alone
     * until it expires: if the PC's answer was lost, the phone's retry must still be answered.
     */
    fun cancelPairing() {
        pairing = pairing?.takeIf { it.pairedKey != null }
    }

    /** Ends the sessions of a phone that was removed from the trust store. */
    fun disconnect(keyId: String) {
        sessions.values.filter { it.keyId == keyId }.forEach { end(it) }
    }

    private fun handle(packet: ByteArray, from: SocketAddress) {
        if (packet.isEmpty() || packet.size > Wire.MAX_PACKET) return
        when (packet[0]) {
            Wire.DATA -> handleData(packet, from)
            Wire.HANDSHAKE_INIT, Wire.PAIR_INIT -> if (limiter.tryAcquire(from, clock())) handleHandshake(packet, from)
        }
    }

    private fun handleHandshake(packet: ByteArray, from: SocketAddress) {
        val hs = Wire.parseHandshake(packet) ?: return
        val isPairing = hs.type == Wire.PAIR_INIT
        val pairingNow = pairing
        val psk = if (isPairing) {
            if (pairingNow == null || clock() > pairingNow.expiresAt) return
            pairingNow.secret
        } else null
        val noise = IkHandshake.responder(identity, Protocol.prologue(hs.type, hs.index), psk)
        val payload = try {
            noise.readMessage1(hs.noise)
        } catch (_: CryptoException) {
            return // wrong key, wrong/expired pairing secret, or garbage
        }
        val phoneKey = noise.remoteStatic ?: return
        val (timestamp, phoneName) = runCatching { HandshakePayload.parseInit(payload) }.getOrNull() ?: return
        val id = keyId(phoneKey)

        if (!isPairing && !trust.isTrusted(phoneKey)) return
        // A handshake not newer than the last accepted one is a replay (the phone's timestamps
        // only grow: it keeps its last one, so even a clock going back doesn't lower them)
        val last = lastTimestamp[id] ?: trust.lastHandshake(phoneKey)
        if (timestamp <= last) return

        if (isPairing) {
            val pairedKey = pairingNow!!.pairedKey
            if (pairing !== pairingNow) return // changed by a concurrent call
            if (pairedKey == null) {
                // Single use: from now on only this phone may use the window (to retry if our
                // answer is lost), and only while it stays trusted
                pairing = Pairing(pairingNow.secret, pairingNow.expiresAt, phoneKey)
                trust.add(phoneKey, phoneName)
                _events.tryEmit(ServerEvent.Paired(id, phoneName))
            } else if (!pairedKey.contentEquals(phoneKey) || !trust.isTrusted(phoneKey)) {
                return
            }
        }
        lastTimestamp[id] = timestamp
        trust.setLastHandshake(phoneKey, timestamp)

        val localIndex = newIndex()
        val (reply, keys) = noise.writeMessage2(HandshakePayload.response(localIndex, name()))
        // One session per phone: the new handshake replaces the old session
        sessions.values.filter { it.keyId == id }.forEach { end(it) }
        sessions[localIndex] = Peer(TransportSession(localIndex, hs.index, keys), phoneKey, from, clock())
        publishConnected()
        send(Wire.handshake(Wire.HANDSHAKE_RESP, hs.index, reply), from)
    }

    private fun handleData(packet: ByteArray, from: SocketAddress) {
        val peer = sessions[Wire.receiverIndex(packet) ?: return] ?: return
        val payload = peer.session.open(packet) ?: return
        if (!trust.isTrusted(peer.publicKey)) {
            end(peer)
            return
        }
        peer.endpoint = from // roaming: answer where the phone is now
        peer.lastSeen = clock()
        val replies = ArrayList<Message>()
        var reliableSeen = false
        for (m in Message.decode(payload)) when (m) {
            is Message.Move -> sink.move(m.dx, m.dy)
            is Message.Scroll -> sink.scroll(m.dx, m.dy)
            is Message.Reliable -> {
                reliableSeen = true
                if (peer.receiver.accept(m.seq)) runCatching { apply(peer, m) }
            }
            is Message.Ping -> replies += Message.Pong(m.id)
            Message.Bye -> {
                end(peer)
                return
            }
            is Message.Ack -> peer.sender.onAck(m.seq)
            is Message.Pong -> Unit
        }
        if (reliableSeen) peer.receiver.ack()?.let { replies += Message.Ack(it) }
        replies += peer.sender.due(clock())
        if (replies.isNotEmpty()) send(peer.session.seal(Message.encode(replies)), from)
    }

    private fun apply(peer: Peer, m: Message.Reliable) {
        when (m) {
            is Message.Button -> {
                synchronized(peer.pressed) { if (m.down) peer.pressed += m.button else peer.pressed -= m.button }
                sink.button(m.button, m.down)
            }
            is Message.Key -> KeyCode.of(m.code)?.let(sink::key)
            is Message.Text -> sink.text(m.text)
            is Message.Power -> PowerAction.of(m.code)?.let(sink::power)
            is Message.OpenUrl -> if (WebUrl.isAllowed(m.url)) sink.openUrl(m.url)
            is Message.CopyRequest -> sink.copySelection { text -> sendClip(peer, text) }
            is Message.BtListRequest -> sink.bluetoothDevices { sendBluetooth(peer, it) }
            is Message.BtCommand -> BtAction.of(m.action)?.let { sink.bluetooth(it, m.address) { s -> sendBluetooth(peer, s) } }
            is Message.Clip, is Message.BtList -> Unit // only the PC sends these
        }
    }

    /** Queues [text] for [peer] as [Message.Clip]s (dropped if its session has ended). */
    private fun sendClip(peer: Peer, text: String?) {
        if (sessions[peer.session.localIndex] !== peer) return
        val (pieces, truncated) = Message.clipPieces(text)
        pieces.forEachIndexed { i, piece -> peer.sender.enqueue { Message.Clip(it, piece, i == pieces.lastIndex, truncated) } }
        flush(peer)
    }

    /** Queues [snapshot] for [peer] as [Message.BtList]s (dropped if its session has ended). */
    private fun sendBluetooth(peer: Peer, snapshot: BtSnapshot) {
        if (sessions[peer.session.localIndex] !== peer) return
        for ((devices, last) in Message.btListPieces(snapshot)) {
            peer.sender.enqueue { Message.BtList(it, snapshot.status, devices, last) }
        }
        flush(peer)
    }

    /** Sends [peer]'s reliable messages that are due (first send or resend). */
    private fun flush(peer: Peer) {
        val due = peer.sender.due(clock())
        if (due.isNotEmpty()) send(peer.session.seal(Message.encode(due)), peer.endpoint)
    }

    private suspend fun resendLoop() {
        while (true) {
            delay(Protocol.RESEND_MS)
            sessions.values.forEach { if (it.sender.hasPending()) runCatching { flush(it) } }
        }
    }

    private suspend fun expireLoop() {
        while (true) {
            delay(1_000)
            val now = clock()
            sessions.values.filter { now - it.lastSeen > Protocol.SESSION_TIMEOUT_MS }.forEach { end(it) }
            pairing?.let { if (now > it.expiresAt) pairing = null }
            limiter.prune(now)
        }
    }

    private fun end(peer: Peer) {
        if (sessions.remove(peer.session.localIndex) == null) return
        val held = synchronized(peer.pressed) { peer.pressed.toList().also { peer.pressed.clear() } }
        held.forEach { runCatching { sink.button(it, false) } }
        publishConnected()
    }

    private fun publishConnected() {
        _connected.value = sessions.values.map { it.keyId }.toSet()
    }

    private fun newIndex(): Int {
        while (true) {
            val i = secureRandom.nextInt()
            if (i != 0 && !sessions.containsKey(i)) return i
        }
    }

    private fun send(data: ByteArray, to: SocketAddress) {
        runCatching { socket?.send(DatagramPacket(data, data.size, to)) }
    }
}

/** Pause after a failed receive, so a persistent error can't spin the CPU. */
internal const val RECEIVE_RETRY_MS = 100L

/** Milliseconds from a monotonic clock (arbitrary origin; only differences mean anything). */
internal fun monotonicMillis(): Long = System.nanoTime() / 1_000_000

/**
 * Limits handshake work (each costs a few X25519 operations) per source address, so one noisy
 * sender can't use up the budget of real phones, and overall, so many senders can't use up the
 * CPU. A sender forging many source addresses can still exhaust the overall budget; nothing short
 * of a cookie round trip (proof of the address) prevents that.
 */
internal class SourceRateLimiter(
    private val perSource: Int = 10,
    total: Int = 300,
    private val maxSources: Int = 1024,
) {
    private val overall = RateLimiter(total)
    private val sources = HashMap<InetAddress, RateLimiter>()

    @Synchronized
    fun tryAcquire(from: SocketAddress, now: Long): Boolean {
        val address = (from as? InetSocketAddress)?.address
        // Past maxSources (a flood from forged addresses) only the overall limit applies
        val bucket = address?.let {
            sources[it] ?: if (sources.size < maxSources) RateLimiter(perSource).also { b -> sources[it] = b } else null
        }
        if (bucket != null && !bucket.tryAcquire(now)) return false
        return overall.tryAcquire(now)
    }

    /** Forgets sources quiet long enough for their bucket to be full again. */
    @Synchronized
    fun prune(now: Long) {
        sources.values.removeAll { it.isFullAt(now) }
    }
}

/** Token bucket: [perSecond] tokens a second, holding at most [perSecond]. */
internal class RateLimiter(private val perSecond: Int) {
    private var tokens = perSecond.toDouble()
    private var last: Long? = null

    @Synchronized
    fun isFullAt(now: Long): Boolean = tokens + (now - (last ?: now)).coerceAtLeast(0) * perSecond / 1000.0 >= perSecond

    @Synchronized
    fun tryAcquire(now: Long): Boolean {
        val elapsed = (now - (last ?: now)).coerceAtLeast(0) // a clock going back adds nothing
        tokens = minOf(perSecond.toDouble(), tokens + elapsed * perSecond / 1000.0)
        last = now
        if (tokens < 1) return false
        tokens -= 1
        return true
    }
}
