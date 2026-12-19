package com.thumbpad.core

import com.thumbpad.core.crypto.KeyPair
import com.thumbpad.core.net.ClientState
import com.thumbpad.core.net.CopiedText
import com.thumbpad.core.net.InputSink
import com.thumbpad.core.net.ThumbpadClient
import com.thumbpad.core.net.ThumbpadServer
import com.thumbpad.core.net.TrustStore
import com.thumbpad.core.net.increasingTimestamps
import com.thumbpad.core.protocol.BtAction
import com.thumbpad.core.protocol.BtDevice
import com.thumbpad.core.protocol.BtKind
import com.thumbpad.core.protocol.BtSnapshot
import com.thumbpad.core.protocol.BtStatus
import com.thumbpad.core.protocol.KeyCode
import com.thumbpad.core.protocol.MouseButton
import com.thumbpad.core.protocol.PowerAction
import com.thumbpad.core.crypto.IkHandshake
import com.thumbpad.core.crypto.secureRandom
import com.thumbpad.core.protocol.HandshakePayload
import com.thumbpad.core.protocol.Protocol
import com.thumbpad.core.protocol.Wire
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phone and PC talking over real UDP sockets on localhost. */
class LoopbackTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var clipboard: String? = null
    @Volatile private var btDevices = (1..20).map { BtDevice(it.toLong(), "Device $it", BtKind.Headphones, connected = false) }
    private val events = CopyOnWriteArrayList<String>() // read while the server thread appends
    private val trusted = Collections.synchronizedSet(mutableSetOf<String>())

    private val sink = object : InputSink {
        override fun move(dx: Float, dy: Float) { events += "move" }
        override fun scroll(dx: Float, dy: Float) { events += "scroll" }
        override fun button(button: MouseButton, down: Boolean) { events += "$button ${if (down) "down" else "up"}" }
        override fun key(key: KeyCode) { events += "key $key" }
        override fun text(text: String) { events += "text $text" }
        override fun power(action: PowerAction) { events += "power $action" }
        override fun openUrl(url: String) { events += "url $url" }
        override fun copySelection(reply: (String?) -> Unit) { events += "copy"; reply(clipboard) }
        override fun bluetoothDevices(reply: (BtSnapshot) -> Unit) = reply(BtSnapshot(BtStatus.Ready, btDevices))
        override fun bluetooth(action: BtAction, address: Long, reply: (BtSnapshot) -> Unit) {
            events += "bt $action ${BtDevice.formatAddress(address)}"
            btDevices = btDevices.map { if (it.address == address) it.copy(connected = action == BtAction.Connect) else it }
            reply(BtSnapshot(BtStatus.Ready, btDevices))
        }
    }
    private val handshakes = Collections.synchronizedMap(mutableMapOf<String, Long>())
    private val trust = object : TrustStore {
        override fun isTrusted(publicKey: ByteArray) = publicKey.toList().toString() in trusted
        override fun add(publicKey: ByteArray, name: String) { trusted += publicKey.toList().toString() }
        override fun lastHandshake(publicKey: ByteArray) = handshakes[publicKey.toList().toString()] ?: 0
        override fun setLastHandshake(publicKey: ByteArray, timestamp: Long) { handshakes[publicKey.toList().toString()] = timestamp }
    }
    private val pcKey = KeyPair.generate()
    private val server = ThumbpadServer(pcKey, { "Test PC" }, trust, sink, preferredPort = 0)

    @After
    fun tearDown() = scope.cancel()

    private fun address() = listOf(InetSocketAddress("127.0.0.1", server.port))

    @Test
    fun `pair, send events, reconnect without secret`() = runBlocking {
        server.start(scope)
        val phoneKey = KeyPair.generate()
        val secret = server.startPairing()

        var pairedWith: String? = null
        val pairing = ThumbpadClient(phoneKey, "Phone", pcKey.publicKey, address(), secret, onPaired = { pairedWith = it })
        pairing.start(scope)
        withTimeout(5_000) { pairing.state.first { it is ClientState.Connected } }
        assertEquals("Test PC", pairedWith)

        pairing.move(3f, 4f)
        pairing.click(MouseButton.Left)
        withTimeout(5_000) { while (events.count { it.startsWith("Left") } < 2) delay(20) }
        assertTrue("move" in events)
        assertEquals(listOf("Left down", "Left up"), events.filter { it.startsWith("Left") })

        // Keys, text (split into pieces), power actions and links arrive once, in order
        val long = "ż".repeat(50)
        pairing.text("Hi")
        pairing.key(KeyCode.Enter)
        pairing.text(long)
        pairing.power(PowerAction.Sleep)
        pairing.openUrl("https://example.com/")
        withTimeout(5_000) { while (events.none { it.startsWith("url") }) delay(20) }
        assertEquals("url https://example.com/", events.last { it.startsWith("url") })

        // Copying: the PC's clipboard comes back in pieces, reassembled once
        clipboard = "Zażółć 👍 ".repeat(500)
        val copied = async(start = CoroutineStart.UNDISPATCHED) { pairing.copied.first() }
        pairing.copyFromPc()
        assertEquals(CopiedText(clipboard!!, truncated = false), withTimeout(5_000) { copied.await() })
        clipboard = null
        val nothing = async(start = CoroutineStart.UNDISPATCHED) { pairing.copied.first() }
        pairing.copyFromPc()
        assertEquals(CopiedText("", truncated = false), withTimeout(5_000) { nothing.await() })
        assertEquals(2, events.count { it == "copy" })

        // Bluetooth: the device list comes back in pieces, reassembled once
        val listed = async(start = CoroutineStart.UNDISPATCHED) { pairing.bluetooth.first() }
        pairing.bluetoothDevices()
        assertEquals(BtSnapshot(BtStatus.Ready, btDevices), withTimeout(5_000) { listed.await() })
        val changed = async(start = CoroutineStart.UNDISPATCHED) { pairing.bluetooth.first() }
        pairing.bluetooth(BtAction.Connect, 3)
        assertTrue(withTimeout(5_000) { changed.await() }.devices.single { it.address == 3L }.connected)
        assertTrue("bt Connect 00:00:00:00:00:03" in events)
        val typed = events.filter { it.startsWith("text") || it.startsWith("key") || it.startsWith("power") }
        assertEquals("text Hi", typed.first())
        assertEquals("key Enter", typed[1])
        assertEquals(long, typed.drop(2).dropLast(1).joinToString("") { it.removePrefix("text ") })
        assertEquals("power Sleep", typed.last())
        pairing.close()

        // Paired: plain IK works now, and the secret was single-use
        val again = ThumbpadClient(phoneKey, "Phone", pcKey.publicKey, address())
        again.start(scope)
        withTimeout(5_000) { again.state.first { it is ClientState.Connected } }
        again.close()
    }

    /** Sends one raw message 1 from [phone]; true if the PC answered. */
    private fun handshake(phone: KeyPair, psk: ByteArray?, timestamp: Long, port: Int = server.port): Boolean = DatagramSocket().use { socket ->
        val type = if (psk != null) Wire.PAIR_INIT else Wire.HANDSHAKE_INIT
        val index = secureRandom.nextInt(Int.MAX_VALUE - 1) + 1
        val noise = IkHandshake.initiator(phone, pcKey.publicKey, Protocol.prologue(type, index), psk)
        val packet = Wire.handshake(type, index, noise.writeMessage1(HandshakePayload.init(timestamp, "Phone")))
        socket.soTimeout = 1_000
        socket.send(DatagramPacket(packet, packet.size, InetSocketAddress("127.0.0.1", port)))
        val reply = DatagramPacket(ByteArray(2048), 2048)
        try {
            socket.receive(reply)
            reply.data[0] == Wire.HANDSHAKE_RESP
        } catch (_: SocketTimeoutException) {
            false
        }
    }

    @Test
    fun `a phone whose pairing answer was lost can retry, no one else can`() {
        server.start(scope)
        val phone = KeyPair.generate()
        val secret = server.startPairing()
        assertTrue(handshake(phone, secret, timestamp = 1)) // the answer is "lost"
        server.cancelPairing() // the PC app closes its pairing dialog once paired
        assertTrue(handshake(phone, secret, timestamp = 2)) // the retry is answered
        assertFalse(handshake(KeyPair.generate(), secret, timestamp = 3)) // still single use
        trusted.clear() // the user removes the phone
        assertFalse(handshake(phone, secret, timestamp = 4))
    }

    @Test
    fun `replayed handshakes are refused, also after the PC restarts`() {
        server.start(scope)
        val phone = KeyPair.generate()
        assertTrue(handshake(phone, server.startPairing(), timestamp = 100))
        assertTrue(handshake(phone, null, timestamp = 200))
        assertFalse(handshake(phone, null, timestamp = 200)) // replay
        assertTrue(handshake(phone, null, timestamp = 300))
        assertTrue(server.connected.value.isNotEmpty())

        // The phone leaves; its older handshakes still don't open a session
        val restarted = ThumbpadServer(pcKey, { "Test PC" }, trust, sink, preferredPort = 0)
        restarted.start(scope) // a restarted PC: the watermark comes from the trust store
        assertFalse(handshake(phone, null, timestamp = 250, port = restarted.port))
        assertFalse(handshake(phone, null, timestamp = 300, port = restarted.port))
        assertTrue(restarted.connected.value.isEmpty())
        assertTrue(handshake(phone, null, timestamp = 301, port = restarted.port))
    }

    @Test
    fun `timestamps keep growing when the clock goes back`() {
        var now = 1_000L
        val next = increasingTimestamps(after = 5_000) { now }
        assertEquals(5_001, next())
        now = 9_000
        assertEquals(9_000, next())
        now = 2_000 // stepped back
        assertEquals(9_001, next())
    }

    @Test
    fun `unpaired phone and wrong secret get no session`() = runBlocking {
        server.start(scope)
        server.startPairing()
        val stranger = ThumbpadClient(KeyPair.generate(), "Evil", pcKey.publicKey, address(), ByteArray(32))
        stranger.start(scope)
        val unpaired = ThumbpadClient(KeyPair.generate(), "Evil2", pcKey.publicKey, address())
        unpaired.start(scope)
        delay(1_500)
        assertTrue(stranger.state.value !is ClientState.Connected)
        assertTrue(unpaired.state.value !is ClientState.Connected)
        assertTrue(server.connected.value.isEmpty())
        stranger.close()
        unpaired.close()
    }

    @Test
    fun `held button is released when the phone leaves`() = runBlocking {
        server.start(scope)
        val phoneKey = KeyPair.generate()
        val client = ThumbpadClient(phoneKey, "Phone", pcKey.publicKey, address(), server.startPairing())
        client.start(scope)
        withTimeout(5_000) { client.state.first { it is ClientState.Connected } }
        client.button(MouseButton.Left, true)
        withTimeout(5_000) { while ("Left down" !in events) delay(20) }
        delay(100) // let the ack arrive
        client.close()
        withTimeout(5_000) { while ("Left up" !in events) delay(20) }
    }

    @Test
    fun `server keeps serving after transient receive errors`() = runBlocking {
        // Windows passes ICMP errors from earlier sends on to receive(): they must not end the server
        var failures = 3
        val flaky = ThumbpadServer(pcKey, { "Test PC" }, trust, sink, preferredPort = 0, openSocket = { port ->
            object : DatagramSocket(InetSocketAddress(port)) {
                override fun receive(p: DatagramPacket) {
                    if (failures > 0) { failures--; throw SocketException("WSAENETRESET") }
                    super.receive(p)
                }
            }
        })
        flaky.start(scope)
        val phoneKey = KeyPair.generate()
        val client = ThumbpadClient(phoneKey, "Phone", pcKey.publicKey, listOf(InetSocketAddress("127.0.0.1", flaky.port)), flaky.startPairing())
        client.start(scope)
        withTimeout(5_000) { client.state.first { it is ClientState.Connected } }
        assertEquals(0, failures)
        client.move(1f, 1f)
        withTimeout(5_000) { while ("move" !in events) delay(20) }
        client.close()
    }
}
