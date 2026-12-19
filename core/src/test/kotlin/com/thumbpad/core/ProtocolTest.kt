package com.thumbpad.core

import com.thumbpad.core.crypto.IkHandshake
import com.thumbpad.core.crypto.KeyPair
import com.thumbpad.core.net.RateLimiter
import com.thumbpad.core.net.SourceRateLimiter
import com.thumbpad.core.pairing.PairingOffer
import com.thumbpad.core.protocol.BtAction
import com.thumbpad.core.protocol.BtDevice
import com.thumbpad.core.protocol.BtKind
import com.thumbpad.core.protocol.BtSnapshot
import com.thumbpad.core.protocol.BtStatus
import com.thumbpad.core.protocol.DeviceName
import com.thumbpad.core.protocol.HandshakePayload
import com.thumbpad.core.protocol.KeyCode
import com.thumbpad.core.protocol.Message
import com.thumbpad.core.protocol.MouseButton
import com.thumbpad.core.protocol.PowerAction
import com.thumbpad.core.protocol.Protocol
import com.thumbpad.core.protocol.ReliableReceiver
import com.thumbpad.core.protocol.ReliableSender
import com.thumbpad.core.protocol.ReplayWindow
import com.thumbpad.core.protocol.TransportSession
import com.thumbpad.core.protocol.WebUrl
import com.thumbpad.core.update.AppVersion
import com.thumbpad.core.update.ReleaseAsset
import com.thumbpad.core.update.Updater
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    @Test
    fun `replay window accepts each counter once and tolerates reordering`() {
        val w = ReplayWindow()
        fun take(n: Long) = w.isFresh(n).also { if (it) w.mark(n) }
        assertTrue(take(0))
        assertFalse(take(0))
        assertTrue(take(5))
        assertTrue(take(3))
        assertFalse(take(3))
        assertTrue(take(100))
        assertFalse(take(5)) // fell out of the window
        assertTrue(take(99))
        assertFalse(take(-1))
    }

    @Test
    fun `messages round trip`() {
        val msgs = listOf(
            Message.Move(1.5f, -2f), Message.Scroll(0f, 0.25f), Message.Button(7, MouseButton.Right, true),
            Message.Ack(7), Message.Ping(3), Message.Pong(3), Message.Bye,
            Message.Key(8, KeyCode.Backspace.code), Message.Text(9, "Zażółć 👍\n"), Message.Power(10, PowerAction.Sleep.code),
            Message.OpenUrl(11, "https://example.com/zażółć?q=1#top"),
            Message.CopyRequest(12), Message.Clip(13, "Zażółć 👍", last = false), Message.Clip(14, "", last = true, truncated = true),
            Message.BtListRequest(15), Message.BtCommand(16, BtAction.Disconnect.code, 0xA1B2C3D4E5F6),
            Message.BtList(
                17, BtStatus.Ready,
                listOf(
                    BtDevice(0x0123456789AB, "Słuchawki 🎧", BtKind.Headphones, connected = true, battery = 80),
                    BtDevice(0xFFFFFFFFFFFF, "Mouse", BtKind.Mouse, connected = false, busy = true, controllable = false, failed = true),
                ),
                last = false,
            ),
            Message.BtList(18, BtStatus.Off, emptyList(), last = true),
        )
        val bytes = Message.encode(msgs)
        assertEquals(msgs, Message.decode(bytes))
        assertEquals(bytes.size, msgs.sumOf(Message::encodedSize))
    }

    @Test
    fun `text is split within the size limit without breaking characters`() {
        val text = "ab👍ż".repeat(20)
        val pieces = Message.splitText(text)
        assertEquals(text, pieces.joinToString(""))
        assertTrue(pieces.size > 1)
        assertTrue(pieces.all { it.toByteArray(Charsets.UTF_8).size <= Protocol.MAX_TEXT_BYTES })
        assertTrue(pieces.none { it.first().isLowSurrogate() })
        assertEquals(emptyList<String>(), Message.splitText(""))
    }

    @Test
    fun `reliable batches fit in a packet and keep order`() {
        val sender = ReliableSender()
        val receiver = ReliableReceiver()
        repeat(40) { i -> sender.enqueue { Message.Text(it, "x".repeat(Protocol.MAX_TEXT_BYTES)) }.also { assertEquals(i, it.seq) } }
        val received = ArrayList<Message.Reliable>()
        var now = 0L
        while (sender.hasPending()) {
            val batch = sender.due(now)
            assertTrue(batch.sumOf(Message::encodedSize) <= Protocol.MAX_RELIABLE_BYTES)
            received += batch.filter { receiver.accept(it.seq) }
            receiver.ack()?.let(sender::onAck)
            now += Protocol.RESEND_MS
        }
        assertEquals((0 until 40).toList(), received.map { it.seq })
    }

    @Test
    fun `decode drops non-finite values and stops at garbage`() {
        val bytes = Message.encode(listOf(Message.Move(Float.NaN, Float.POSITIVE_INFINITY))) + byteArrayOf(99, 1, 2)
        assertEquals(listOf(Message.Move(0f, 0f)), Message.decode(bytes))
    }

    @Test
    fun `transport session rejects tampering, replays and other sessions`() {
        val (phone, pc) = sessions()
        val packet = phone.seal(byteArrayOf(1, 2, 3))
        assertEquals(listOf<Byte>(1, 2, 3), pc.open(packet)?.toList())
        assertNull("replay", pc.open(packet))
        val tampered = phone.seal(byteArrayOf(4)).also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        assertNull("tampered", pc.open(tampered))
        val (otherPhone, _) = sessions()
        assertNull("other session", pc.open(otherPhone.seal(byteArrayOf(5))))
        assertNotNull(phone.open(pc.seal(byteArrayOf(6))))
    }

    @Test
    fun `reliable buttons are resent until acked and applied once in order`() {
        val sender = ReliableSender()
        val receiver = ReliableReceiver()
        sender.enqueue(MouseButton.Left, true)
        sender.enqueue(MouseButton.Left, false)
        val first = sender.due(now = 0)
        assertEquals(2, first.size)
        assertTrue(sender.due(now = 10).isEmpty()) // not due yet
        val applied = first.filter { receiver.accept(it.seq) }
        assertEquals(2, applied.size)
        assertEquals(2, sender.due(now = 100).size) // ack lost: resent
        assertTrue(sender.due(now = 200).none { receiver.accept(it.seq) }) // duplicates ignored
        sender.onAck(receiver.ack()!!)
        assertFalse(sender.hasPending())
    }

    @Test
    fun `pairing offer round trips and rejects junk`() {
        val offer = PairingOffer(KeyPair.generate().publicKey, ByteArray(32) { 9 }, 47474, listOf("192.168.1.20", "10.0.0.5"), "Filip's PC & co")
        assertEquals(offer, PairingOffer.parse(offer.toUri()))
        assertNull(PairingOffer.parse("https://example.com"))
        assertNull(PairingOffer.parse(offer.toUri().replace("v=${Protocol.VERSION}", "v=999")))
        assertNull(PairingOffer.parse(offer.toUri().replace("p=47474", "p=0")))
        assertEquals(listOf("10.0.0.5"), PairingOffer.parse(offer.toUri().replace("192.168.1.20", "300.1.1.1"))?.addresses)
    }

    @Test
    fun `version parsing and codes`() {
        assertEquals(1_002_003, AppVersion.parse("1.2.3")?.code)
        assertEquals(AppVersion(0, 10, 0), AppVersion.parse("v0.10.0"))
        assertNull(AppVersion.parse("1.2"))
        assertNull(AppVersion.parse("1.2.3-beta"))
        assertTrue(AppVersion.parse("0.10.0")!! > AppVersion.parse("0.9.9")!!)
    }

    @Test
    fun `release parsing reads version from title and asset digests`() {
        val json = """{"name":"Latest build (1.4.2)","assets":[
            {"name":"thumbpad.apk","browser_download_url":"https://x/a.apk","size":10,"digest":"sha256:abcd"},
            {"name":"thumbpad-windows-x64.msi","browser_download_url":"https://x/b.msi","size":20}]}"""
        val r = Updater.parseRelease(json)!!
        assertEquals(AppVersion(1, 4, 2), r.version)
        assertEquals("abcd", r.asset(Updater.Assets.ANDROID)?.sha256)
        assertNull(r.asset(Updater.Assets.WINDOWS_MSI)?.sha256)
        assertNull(Updater.parseRelease("""{"name":"Nightly","assets":[]}"""))
        assertNull(Updater.parseRelease("Not Found"))
    }

    @Test
    fun `handshake rate limiter refills over time and ignores a clock going back`() {
        val limiter = RateLimiter(perSecond = 2)
        assertTrue(limiter.tryAcquire(1_000))
        assertTrue(limiter.tryAcquire(1_000))
        assertFalse(limiter.tryAcquire(1_000))
        assertTrue(limiter.tryAcquire(1_500)) // one token back after half a second
        assertFalse(limiter.tryAcquire(-3_600_000)) // stepped back an hour: no refill, no debt
        assertTrue(limiter.tryAcquire(-3_599_500))
    }

    @Test
    fun `a flooding sender doesn't use up other senders' handshakes`() {
        val limiter = SourceRateLimiter(perSource = 3, total = 10, maxSources = 4)
        fun from(host: String) = java.net.InetSocketAddress(host, 1234)
        repeat(100) { limiter.tryAcquire(from("10.0.0.66"), 0) }
        assertFalse(limiter.tryAcquire(from("10.0.0.66"), 0))
        assertTrue(limiter.tryAcquire(from("10.0.0.2"), 0)) // the phone still gets through
        // Many sources together are capped overall
        val granted = (1..20).count { limiter.tryAcquire(from("10.1.0.$it"), 0) }
        assertEquals(10 - 3 - 1, granted)
        limiter.prune(60_000) // quiet sources are forgotten
        assertTrue(limiter.tryAcquire(from("10.0.0.66"), 60_000))
    }

    @Test
    fun `device names lose control and bidi characters`() {
        assertEquals("phone's boss", DeviceName.clean("\u202Ephone's boss\u202C"))
        assertEquals("Office PC", DeviceName.clean("  Office\n\t\u0000PC\u2028 "))
        assertEquals("Zażółć 👨\u200D👩\u200D👧 PC", DeviceName.clean("Zażółć 👨\u200D👩\u200D👧\u200B PC"))
        assertEquals("\uFFFD", HandshakePayload.parseInit(HandshakePayload.init(1, "x").also { it[it.size - 1] = 0xFF.toByte() }).second)
    }

    @Test
    fun `clipboard text is split into pieces and cut at the limit`() {
        assertEquals(listOf("") to false, Message.clipPieces(null))
        assertEquals(listOf("") to false, Message.clipPieces(""))
        val text = "ż".repeat(1000) // 2000 bytes
        val (pieces, truncated) = Message.clipPieces(text)
        assertFalse(truncated)
        assertEquals(text, pieces.joinToString(""))
        assertTrue(pieces.all { it.toByteArray().size <= Protocol.MAX_CLIP_PIECE_BYTES })
        val (cut, wasCut) = Message.clipPieces("a".repeat(Protocol.MAX_CLIP_BYTES + 1))
        assertTrue(wasCut)
        assertTrue(cut.sumOf { it.length } <= Protocol.MAX_CLIP_BYTES)
        // Every piece fits one packet's reliable budget
        assertTrue(Message.encodedSize(Message.Clip(1, cut.first(), false)) <= Protocol.MAX_RELIABLE_BYTES)
    }

    @Test
    fun `bluetooth devices are split into pieces with clean names`() {
        assertEquals(listOf(emptyList<BtDevice>() to true), Message.btListPieces(BtSnapshot(BtStatus.Off, emptyList())))
        val devices = (1..20).map { BtDevice(it.toLong(), "Ż".repeat(100) + "\u202E", BtKind.Speaker, connected = it % 2 == 0) }
        val pieces = Message.btListPieces(BtSnapshot(BtStatus.Ready, devices))
        assertEquals(listOf(false, false, true), pieces.map { it.second })
        assertEquals(devices.map { it.address }, pieces.flatMap { it.first }.map { it.address })
        val name = pieces.first().first.first().name
        assertEquals("Ż".repeat(Protocol.MAX_NAME_BYTES / 2), name)
        // A full piece fits one packet's reliable budget
        assertTrue(Message.encodedSize(Message.BtList(1, BtStatus.Ready, pieces.first().first, false)) <= Protocol.MAX_RELIABLE_BYTES)
        // A device without a usable name shows its address
        val unnamed = Message.btListPieces(BtSnapshot(BtStatus.Ready, listOf(BtDevice(0xAABBCCDDEEFF, "\u200E ", BtKind.Other, false))))
        assertEquals("AA:BB:CC:DD:EE:FF", unnamed.single().first.single().name)
        assertEquals(0xAABBCCDDEEFF, BtDevice.parseAddress("aa:bb:cc:dd:ee:ff"))
        assertNull(BtDevice.parseAddress("aa:bb:cc:dd:ee"))
        assertNull(BtDevice.parseAddress("aa:bb:cc:dd:ee:gg"))
    }

    @Test
    fun `only http and https addresses with a host can be opened`() {
        assertEquals("https://example.com/news", WebUrl.normalize("  example.com/news "))
        assertEquals("http://192.168.1.20:8080/", WebUrl.normalize("http://192.168.1.20:8080/"))
        assertEquals("https://localhost:8080", WebUrl.normalize("localhost:8080"))
        assertEquals("HTTPS://Example.com", WebUrl.normalize("HTTPS://Example.com"))
        for (bad in listOf(
            "", "   ", "file:///etc/passwd", "javascript:alert(1)", "mailto:a@example.com", "ms-settings:display",
            "https://", "https:///path", "https://exa mple.com", "https://example.com/\u0000", "https://example.com/\u202E",
            "https://example.com/" + "a".repeat(Protocol.MAX_URL_BYTES),
        )) {
            assertNull(bad, WebUrl.normalize(bad))
            assertFalse(bad, WebUrl.isAllowed(bad))
        }
        assertFalse(WebUrl.isAllowed("example.com")) // the PC accepts only complete addresses
        assertEquals("example.com", WebUrl.host("https://www.example.com/a"))
        // Too long for the wire: refused when encoding, skipped when decoding
        val long = Message.OpenUrl(1, "https://example.com/" + "a".repeat(Protocol.MAX_URL_BYTES))
        assertTrue(runCatching { Message.encode(listOf(long)) }.isFailure)
    }

    @Test
    fun `an asset without a checksum is never downloaded`() {
        val target = java.io.File.createTempFile("thumbpad-test", ".apk").also { it.delete() }
        for (digest in listOf(null, "abcd")) {
            // Refused before connecting: the URL is never opened
            val asset = ReleaseAsset("thumbpad.apk", "http://127.0.0.1:9/a.apk", 10, digest)
            val error = runCatching { runBlocking { Updater.download(asset, target, "test") {} } }.exceptionOrNull()
            assertTrue(error is IOException && error.message!!.contains("checksum"))
            assertFalse(target.exists())
        }
    }

    private fun sessions(): Pair<TransportSession, TransportSession> {
        val pc = KeyPair.generate()
        val phone = KeyPair.generate()
        val i = IkHandshake.initiator(phone, pc.publicKey, byteArrayOf())
        val r = IkHandshake.responder(pc, byteArrayOf())
        r.readMessage1(i.writeMessage1(byteArrayOf()))
        val (m2, rk) = r.writeMessage2(byteArrayOf())
        val (_, ik) = i.readMessage2(m2)
        return TransportSession(1, 2, ik) to TransportSession(2, 1, rk)
    }
}
