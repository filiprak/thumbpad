package com.thumbpad.core

import com.thumbpad.core.crypto.KeyPair
import com.thumbpad.core.net.ClientState
import com.thumbpad.core.net.InputSink
import com.thumbpad.core.net.ThumbpadClient
import com.thumbpad.core.net.ThumbpadServer
import com.thumbpad.core.net.TrustStore
import com.thumbpad.core.protocol.MouseButton
import java.net.InetSocketAddress
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phone and PC talking over real UDP sockets on localhost. */
class LoopbackTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val events = Collections.synchronizedList(mutableListOf<String>())
    private val trusted = Collections.synchronizedSet(mutableSetOf<String>())

    private val sink = object : InputSink {
        override fun move(dx: Float, dy: Float) { events += "move" }
        override fun scroll(dx: Float, dy: Float) { events += "scroll" }
        override fun button(button: MouseButton, down: Boolean) { events += "$button ${if (down) "down" else "up"}" }
    }
    private val trust = object : TrustStore {
        override fun isTrusted(publicKey: ByteArray) = publicKey.toList().toString() in trusted
        override fun add(publicKey: ByteArray, name: String) { trusted += publicKey.toList().toString() }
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
        pairing.close()

        // Paired: plain IK works now, and the secret was single-use
        val again = ThumbpadClient(phoneKey, "Phone", pcKey.publicKey, address())
        again.start(scope)
        withTimeout(5_000) { again.state.first { it is ClientState.Connected } }
        again.close()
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
}
