package com.thumbpad.desktop

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.thumbpad.core.crypto.keyId
import com.thumbpad.core.net.ServerEvent
import com.thumbpad.core.net.ThumbpadServer
import com.thumbpad.core.pairing.PairingOffer
import com.thumbpad.core.protocol.BtAction
import com.thumbpad.core.protocol.BtSnapshot
import com.thumbpad.core.protocol.KeyCode
import com.thumbpad.core.protocol.MouseButton
import com.thumbpad.core.protocol.PowerAction
import com.thumbpad.core.protocol.Protocol
import com.thumbpad.core.protocol.WebUrl
import com.thumbpad.core.net.InputSink
import com.thumbpad.core.update.Release
import com.thumbpad.desktop.input.InputInjector
import com.thumbpad.desktop.input.UinputAccess
import com.thumbpad.desktop.input.Unavailable
import com.thumbpad.desktop.net.LocalNetwork
import com.thumbpad.desktop.net.MdnsAdvertiser
import com.thumbpad.desktop.store.DesktopStore
import com.thumbpad.desktop.system.Autostart
import com.thumbpad.desktop.system.Bluetooth
import com.thumbpad.desktop.system.Browser
import com.thumbpad.desktop.system.Clipboard
import com.thumbpad.desktop.system.PowerControl
import com.thumbpad.desktop.update.DesktopUpdater
import com.thumbpad.ui.components.QrMatrix
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The pairing screen's QR code and when it expires. */
data class PairingUi(val matrix: QrMatrix, val expiresAt: Long, val fingerprint: String)

sealed interface UpdateUi {
    data object Idle : UpdateUi
    data object Checking : UpdateUi
    data object UpToDate : UpdateUi
    data class Available(val release: Release) : UpdateUi
    data class Downloading(val progress: Float) : UpdateUi
    data object Installing : UpdateUi
    data class Failed(val message: String) : UpdateUi
}

data class DesktopUi(
    val pcName: String,
    val port: Int,
    val addresses: List<String>,
    /** Null when the mouse can be controlled; otherwise why not. */
    val inputProblem: String? = null,
    val grantingAccess: Boolean = false,
    val pairing: PairingUi? = null,
    val notice: String? = null,
    val update: UpdateUi = UpdateUi.Idle,
    /** Whether the app starts when the user logs in; null when it can't (not installed). */
    val autostart: Boolean? = null,
)

/** Owns the server, mDNS, input and update state; the UI only renders [ui] and calls actions. */
class DesktopController(private val store: DesktopStore = DesktopStore()) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pcName = LocalNetwork.hostName()

    @Volatile private var injector: InputInjector = InputInjector.forThisOs()
    private val sink = object : InputSink {
        override fun move(dx: Float, dy: Float) = injector.move(dx, dy)
        override fun scroll(dx: Float, dy: Float) = injector.scroll(dx, dy)
        override fun button(button: MouseButton, down: Boolean) = injector.button(button, down)
        override fun key(key: KeyCode) = injector.key(key)
        override fun text(text: String) = injector.text(text)
        override fun power(action: PowerAction) = runPower(action)
        override fun openUrl(url: String) = openInBrowser(url)
        override fun copySelection(reply: (String?) -> Unit) = copyToPhone(reply)
        override fun bluetoothDevices(reply: (BtSnapshot) -> Unit) {
            scope.launch(Dispatchers.IO) { reply(bluetoothSnapshot()) }
        }
        override fun bluetooth(action: BtAction, address: Long, reply: (BtSnapshot) -> Unit) = runBluetooth(action, address, reply)
    }

    /** Bluetooth devices being connected or disconnected (at most one action each at a time). */
    private val bluetoothBusy: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    private val server = ThumbpadServer(store.identity, { pcName }, store, sink)
    private var mdns: MdnsAdvertiser? = null
    private var pairingJob: Job? = null

    private val _ui = MutableStateFlow(DesktopUi(pcName, 0, emptyList(), inputProblem()))
    val ui: StateFlow<DesktopUi> = _ui.asStateFlow()

    val phones = store.phones
    val connected = server.connected

    val fingerprint: String = keyId(store.identity.publicKey).chunked(4).joinToString(" ")

    fun start() {
        server.start(scope)
        mdns = MdnsAdvertiser(pcName, server.port, keyId(store.identity.publicKey))
        _ui.update { it.copy(port = server.port) }
        // Keep the address list and mDNS registrations in step with the network
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                val addresses = LocalNetwork.addresses()
                mdns?.refresh(addresses)
                _ui.update { it.copy(addresses = addresses.map { a -> a.hostAddress }) }
                delay(10_000)
            }
        }
        scope.launch {
            server.events.collect { e ->
                if (e is ServerEvent.Paired) {
                    stopPairing()
                    showNotice("Paired with ${e.name}")
                }
            }
        }
        if (DesktopUpdater.isSupported) checkForUpdates(quiet = true)
        if (Autostart.isSupported) {
            scope.launch(Dispatchers.IO) {
                Autostart.refresh()
                _ui.update { it.copy(autostart = Autostart.isEnabled()) }
            }
        }
    }

    // --- Pairing -------------------------------------------------------------------------------

    fun startPairing() {
        pairingJob?.cancel()
        pairingJob = scope.launch {
            // A fresh one-time secret each time the code expires, while the dialog is open
            while (isActive) {
                val secret = server.startPairing()
                val offer = PairingOffer(
                    publicKey = store.identity.publicKey,
                    secret = secret,
                    port = server.port,
                    addresses = LocalNetwork.addresses().map { it.hostAddress },
                    name = pcName,
                )
                val expiresAt = System.currentTimeMillis() + Protocol.PAIRING_TTL_MS
                _ui.update { it.copy(pairing = PairingUi(qr(offer.toUri()), expiresAt, fingerprint)) }
                delay(Protocol.PAIRING_TTL_MS)
            }
        }
    }

    fun stopPairing() {
        pairingJob?.cancel()
        pairingJob = null
        server.cancelPairing()
        _ui.update { it.copy(pairing = null) }
    }

    fun removePhone(keyId: String) {
        store.remove(keyId)
        server.disconnect(keyId)
    }

    // --- Input access (Linux) ------------------------------------------------------------------

    fun grantInputAccess() {
        if (_ui.value.grantingAccess) return
        _ui.update { it.copy(grantingAccess = true) }
        scope.launch(Dispatchers.IO) {
            val ok = UinputAccess.grant()
            if (ok) delay(500) // let udev apply the ACL
            retryInput()
            _ui.update { it.copy(grantingAccess = false) }
            if (!ok) showNotice("Couldn't change permissions")
        }
    }

    fun retryInput() {
        val old = injector
        injector = InputInjector.forThisOs()
        if (old !is Unavailable) runCatching { old.close() }
        _ui.update { it.copy(inputProblem = inputProblem()) }
    }

    private fun inputProblem(): String? = (injector as? Unavailable)?.reason

    // --- Autostart -----------------------------------------------------------------------------

    fun setAutostart(enabled: Boolean) {
        if (!Autostart.isSupported) return
        _ui.update { it.copy(autostart = enabled) }
        scope.launch(Dispatchers.IO) {
            val ok = Autostart.setEnabled(enabled)
            _ui.update { it.copy(autostart = Autostart.isEnabled()) }
            if (!ok) showNotice("Couldn't change the startup setting")
        }
    }

    // --- Power (asked for by a phone, confirmed there) ---------------------------------------

    private fun runPower(action: PowerAction) {
        scope.launch(Dispatchers.IO) {
            showNotice(if (action == PowerAction.Shutdown) "Shutting down…" else "Going to sleep…")
            delay(500) // let the acknowledgement reach the phone first
            if (!PowerControl.run(action)) {
                showNotice(if (action == PowerAction.Shutdown) "Couldn't shut down" else "Couldn't go to sleep")
            }
        }
    }

    // --- Links (a shortcut tapped on a phone) -------------------------------------------------

    private fun openInBrowser(url: String) {
        scope.launch(Dispatchers.IO) {
            if (!Browser.open(url)) showNotice("Couldn't open ${WebUrl.host(url)} in the browser")
        }
    }

    // --- Copy (a phone asked for the selected text) -------------------------------------------

    private fun copyToPhone(reply: (String?) -> Unit) {
        scope.launch(Dispatchers.IO) {
            runCatching { injector.copy() }
            delay(COPY_SETTLE_MS) // the focused app puts the selection on the clipboard
            val text = Clipboard.readText()
            reply(text)
            showNotice(if (text != null) "Sent the copied text to the phone" else "Nothing to copy: select some text first")
        }
    }

    private fun bluetoothSnapshot(failed: Long? = null): BtSnapshot {
        val snapshot = Bluetooth.snapshot()
        return snapshot.copy(devices = snapshot.devices.map { it.copy(busy = it.address in bluetoothBusy, failed = it.address == failed) })
    }

    /** Sends the devices at once (this one busy) and again when done (marked if it failed). */
    private fun runBluetooth(action: BtAction, address: Long, reply: (BtSnapshot) -> Unit) {
        scope.launch(Dispatchers.IO) {
            if (!bluetoothBusy.add(address)) {
                reply(bluetoothSnapshot())
                return@launch
            }
            try {
                reply(bluetoothSnapshot())
                val ok = Bluetooth.run(action, address)
                bluetoothBusy.remove(address)
                reply(bluetoothSnapshot(failed = address.takeIf { !ok }))
            } finally {
                bluetoothBusy.remove(address)
            }
        }
    }

    // --- Updates -------------------------------------------------------------------------------

    fun checkForUpdates(quiet: Boolean = false) {
        scope.launch {
            if (!quiet) _ui.update { it.copy(update = UpdateUi.Checking) }
            val state = runCatching {
                val release = DesktopUpdater.latest()
                if (release.version > DesktopUpdater.currentVersion && DesktopUpdater.assetFor(release) != null) {
                    UpdateUi.Available(release)
                } else UpdateUi.UpToDate
            }.getOrElse { UpdateUi.Failed(it.message ?: "Update check failed") }
            if (!quiet || state is UpdateUi.Available) _ui.update { it.copy(update = state) }
        }
    }

    /** Downloads and installs; calls [exit] when the installer takes over. */
    fun installUpdate(release: Release, exit: () -> Unit) {
        val asset = DesktopUpdater.assetFor(release) ?: return
        scope.launch {
            try {
                _ui.update { it.copy(update = UpdateUi.Downloading(0f)) }
                val file = DesktopUpdater.download(asset) { p -> _ui.update { it.copy(update = UpdateUi.Downloading(p)) } }
                _ui.update { it.copy(update = UpdateUi.Installing) }
                if (DesktopUpdater.install(file)) {
                    withContext(Dispatchers.Main) { exit() }
                } else {
                    _ui.update { it.copy(update = UpdateUi.Failed("Installation was cancelled or failed")) }
                }
            } catch (e: Exception) {
                _ui.update { it.copy(update = UpdateUi.Failed(e.message ?: "Update failed")) }
            }
        }
    }

    // --- Misc ----------------------------------------------------------------------------------

    private fun showNotice(text: String) {
        _ui.update { it.copy(notice = text) }
        scope.launch {
            delay(3_000)
            _ui.update { if (it.notice == text) it.copy(notice = null) else it }
        }
    }

    override fun close() {
        scope.cancel()
        mdns?.close()
        runCatching { injector.close() }
    }

    private fun qr(text: String): QrMatrix {
        val bits = QRCodeWriter().encode(
            text, BarcodeFormat.QR_CODE, 0, 0,
            mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M),
        )
        return QrMatrix(List(bits.height) { y -> BooleanArray(bits.width) { x -> bits.get(x, y) } })
    }
}

/** How long the focused app gets to put the selection on the clipboard after Ctrl+C. */
private const val COPY_SETTLE_MS = 300L
