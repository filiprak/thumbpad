package com.thumbpad.core

import com.thumbpad.core.crypto.KeyPair
import com.thumbpad.core.crypto.keyId
import com.thumbpad.core.net.InputSink
import com.thumbpad.core.net.ServerEvent
import com.thumbpad.core.net.ThumbpadServer
import com.thumbpad.core.net.TrustStore
import com.thumbpad.core.pairing.PairingOffer
import com.thumbpad.core.protocol.BtAction
import com.thumbpad.core.protocol.BtDevice
import com.thumbpad.core.protocol.BtKind
import com.thumbpad.core.protocol.BtSnapshot
import com.thumbpad.core.protocol.BtStatus
import com.thumbpad.core.protocol.KeyCode
import com.thumbpad.core.protocol.MouseButton
import com.thumbpad.core.protocol.PowerAction
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * Headless stand-in for the PC app, for testing the phone app: logs received events instead of
 * moving the mouse, and prints a pairing link (open it on the phone, e.g. `adb shell am start -d`).
 *
 *   ./gradlew :core:devServer --args="10.0.2.2"     # address the phone/emulator reaches this PC at
 *   ./gradlew :core:devServer --args="10.0.2.2 Home PC"   # with the name it shows (screenshots)
 */
fun main(args: Array<String>) = runBlocking {
    val address = args.firstOrNull() ?: "10.0.2.2"
    val pcName = args.drop(1).joinToString(" ").ifBlank { "Dev server" }
    val trusted = mutableSetOf<String>()
    val identity = KeyPair.generate()
    val sink = object : InputSink {
        var moves = 0
        override fun move(dx: Float, dy: Float) { if (moves++ % 10 == 0) println("move #$moves ($dx, $dy)") }
        override fun scroll(dx: Float, dy: Float) = println("scroll ($dx, $dy)")
        override fun button(button: MouseButton, down: Boolean) = println("button $button ${if (down) "down" else "up"}")
        override fun key(key: KeyCode) = println("key $key")
        override fun text(text: String) = println("text \"$text\"")
        override fun power(action: PowerAction) = println("power $action")
        override fun openUrl(url: String) = println("open $url")
        override fun copySelection(reply: (String?) -> Unit) {
            println("copy")
            reply("Text copied on the dev server")
        }

        // Pretend devices: connecting or disconnecting takes a second
        @Volatile var devices = listOf(
            BtDevice(0x0A0000000001, "Headphones", BtKind.Headphones, connected = true, battery = 70),
            BtDevice(0x0A0000000002, "Speaker", BtKind.Speaker, connected = false),
            BtDevice(0x0A0000000003, "Keyboard", BtKind.Keyboard, connected = true, battery = 45),
            BtDevice(0x0A0000000004, "Game controller", BtKind.Gamepad, connected = false),
        )
        override fun bluetoothDevices(reply: (BtSnapshot) -> Unit) {
            println("bluetooth list")
            reply(BtSnapshot(BtStatus.Ready, devices))
        }
        override fun bluetooth(action: BtAction, address: Long, reply: (BtSnapshot) -> Unit) {
            println("bluetooth $action ${BtDevice.formatAddress(address)}")
            fun update(change: (BtDevice) -> BtDevice) {
                devices = devices.map { if (it.address == address) change(it) else it }
                reply(BtSnapshot(BtStatus.Ready, devices))
            }
            update { it.copy(busy = true, failed = false) }
            Thread {
                Thread.sleep(1_000)
                update { it.copy(busy = false, connected = action == BtAction.Connect) }
            }.start()
        }
    }
    val trust = object : TrustStore {
        override fun isTrusted(publicKey: ByteArray) = keyId(publicKey) in trusted
        override fun add(publicKey: ByteArray, name: String) { trusted += keyId(publicKey); println("paired: $name") }
    }
    val server = ThumbpadServer(identity, { pcName }, trust, sink)
    server.start(this)
    launch { server.events.collect { if (it is ServerEvent.Paired) println("event: $it") } }
    launch { server.connected.collect { println("connected: $it") } }
    val offer = PairingOffer(identity.publicKey, server.startPairing(), server.port, listOf(address), pcName)
    println("PAIRING_URI ${offer.toUri()}")
    System.out.flush()
}
