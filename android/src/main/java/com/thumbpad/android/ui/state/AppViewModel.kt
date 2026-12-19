package com.thumbpad.android.ui.state

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thumbpad.android.data.PairedPc
import com.thumbpad.android.data.PadSettings
import com.thumbpad.android.data.PhoneStore
import com.thumbpad.android.data.Shortcut
import com.thumbpad.android.shortcuts.FaviconLoader
import com.thumbpad.android.discovery.FoundPc
import com.thumbpad.android.discovery.NsdDiscovery
import com.thumbpad.core.crypto.fromBase64Url
import com.thumbpad.core.crypto.keyId
import com.thumbpad.core.crypto.toBase64Url
import com.thumbpad.core.net.ClientState
import com.thumbpad.core.net.CopiedText
import com.thumbpad.core.net.ThumbpadClient
import com.thumbpad.core.pairing.PairingOffer
import com.thumbpad.core.protocol.BtAction
import com.thumbpad.core.protocol.BtDevice
import com.thumbpad.core.protocol.BtSnapshot
import com.thumbpad.core.protocol.WebUrl
import java.io.File
import java.net.InetSocketAddress
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Home : Screen
    data object Scan : Screen
    data object Settings : Screen

    /** The touchpad for PC [keyId]; [pairing] is set while pairing with a scanned code. */
    data class Touchpad(val keyId: String, val pairing: PairingOffer? = null) : Screen
}

/** A PC on the home screen: paired (with [found] if it is on the network now) or only found. */
data class PcItem(val keyId: String, val name: String, val paired: PairedPc?, val found: FoundPc?)

/** The live connection shown by the touchpad screen. */
data class Session(val keyId: String, val pcName: String, val state: ClientState)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val store = PhoneStore(app)
    private val discovery = NsdDiscovery(app)

    // --- Navigation ----------------------------------------------------------------------------

    private val _stack = MutableStateFlow<List<Screen>>(listOf(Screen.Home))
    val stack: StateFlow<List<Screen>> = _stack.asStateFlow()

    fun open(screen: Screen) {
        _stack.value += screen
    }

    fun back() {
        if (_stack.value.size > 1) _stack.value = _stack.value.dropLast(1)
    }

    private fun replaceTop(screen: Screen) {
        _stack.value = _stack.value.dropLast(1) + screen
    }

    // --- Computers -----------------------------------------------------------------------------

    val computers: StateFlow<List<PcItem>> = combine(store.pcs, discovery.found) { pcs, found ->
        val byId = found.values.associateBy { it.keyId }
        val paired = pcs.sortedByDescending { it.pairedAt }.map { PcItem(it.keyId, it.name, it, byId[it.keyId]) }
        val unpaired = found.values.filter { f -> pcs.none { it.keyId == f.keyId } }
            .map { PcItem(it.keyId, it.serviceName, null, it) }
        paired + unpaired
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun startDiscovery() = discovery.start()
    fun stopDiscovery() = discovery.stop()

    fun forget(keyId: String) = store.removePc(keyId)

    /** A scanned QR code: pair (or re-pair) with that PC. */
    fun onScanned(offer: PairingOffer) {
        replaceTop(Screen.Touchpad(keyId(offer.publicKey), offer))
    }

    private val _pendingLink = MutableStateFlow<PairingOffer?>(null)
    /** A pairing link waiting for the user to confirm it (any app or web page can open one). */
    val pendingLink: StateFlow<PairingOffer?> = _pendingLink.asStateFlow()

    /** A pairing code opened as a link: ask first, since it may not come from the user's PC. */
    fun onPairingLink(offer: PairingOffer) {
        _pendingLink.value = offer
    }

    /** The user confirmed [pendingLink]: pair from the home screen. */
    fun confirmPairingLink() {
        val offer = _pendingLink.value ?: return
        _pendingLink.value = null
        _stack.value = listOf(Screen.Home, Screen.Touchpad(keyId(offer.publicKey), offer))
    }

    fun dismissPairingLink() {
        _pendingLink.value = null
    }

    // --- Connection ----------------------------------------------------------------------------

    private var client: ThumbpadClient? = null
    private var clientJobs: List<Job> = emptyList()

    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    private val _copied = MutableSharedFlow<CopiedText>(extraBufferCapacity = 4)
    /** Text the connected PC sent after [copyFromPc]. */
    val copied: SharedFlow<CopiedText> = _copied

    /** Asks the connected PC for its selected text (arrives on [copied]). */
    fun copyFromPc() {
        client?.copyFromPc()
    }

    private val _bluetooth = MutableStateFlow<BtSnapshot?>(null)
    /** The connected PC's Bluetooth devices (null until it sent them). */
    val bluetooth: StateFlow<BtSnapshot?> = _bluetooth.asStateFlow()

    private val _bluetoothFailed = MutableSharedFlow<BtDevice>(extraBufferCapacity = 4)
    /** A device the PC just failed to connect or disconnect (as it is now). */
    val bluetoothFailed: SharedFlow<BtDevice> = _bluetoothFailed

    /** Asks the connected PC for its Bluetooth devices (they arrive on [bluetooth]). */
    fun refreshBluetooth() {
        client?.bluetoothDevices()
    }

    /** Connects or disconnects [device] on the PC; it shows as busy until the PC answers. */
    fun toggleBluetooth(device: BtDevice) {
        val c = client ?: return
        c.bluetooth(if (device.connected) BtAction.Disconnect else BtAction.Connect, device.address)
        _bluetooth.update { s -> s?.copy(devices = s.devices.map { if (it.address == device.address) it.copy(busy = true, failed = false) else it }) }
    }

    /** The client the touchpad sends to (null while there is none). */
    val activeClient: ThumbpadClient? get() = client

    /** Connects to the PC of the touchpad screen on top (pairing first if it carries a code). */
    fun connect() {
        val target = _stack.value.lastOrNull() as? Screen.Touchpad ?: return
        disconnect()
        val offer = target.pairing
        val pc = store.pc(target.keyId)
        val publicKey = offer?.publicKey ?: pc?.publicKey?.fromBase64Url() ?: return
        val name = offer?.name?.ifBlank { null } ?: pc?.name ?: "Computer"
        val port = offer?.port ?: pc?.port ?: 0

        fun found() = discovery.found.value.values.filter { it.keyId == target.keyId }
        val candidates = found().flatMap { f -> f.addresses.map { InetSocketAddress(it, f.port) } } +
            (offer?.addresses ?: pc?.addresses.orEmpty()).map { InetSocketAddress(it, port) }

        val c = ThumbpadClient(
            identity = store.identity,
            deviceName = store.deviceName,
            pcPublicKey = publicKey,
            candidates = candidates,
            pairingSecret = offer?.secret,
            nextTimestamp = store.nextHandshakeTimestamp,
            onPaired = { pcName ->
                store.savePc(
                    PairedPc(publicKey.toBase64Url(), pcName.ifBlank { name }, port, offer?.addresses.orEmpty(), System.currentTimeMillis())
                )
                viewModelScope.launch { replaceTop(Screen.Touchpad(target.keyId)) }
            },
        )
        client = c
        _session.value = Session(target.keyId, name, c.state.value)
        clientJobs = listOf(
            c.start(viewModelScope),
            viewModelScope.launch {
                c.state.collect { state ->
                    if (state is ClientState.Connected) {
                        val addr = state.address as? InetSocketAddress
                        addr?.address?.hostAddress?.let { store.rememberAddress(target.keyId, it, addr.port) }
                    }
                    _session.value = Session(target.keyId, (state as? ClientState.Connected)?.pcName ?: name, state)
                }
            },
            viewModelScope.launch { c.copied.collect { _copied.emit(it) } },
            viewModelScope.launch {
                c.bluetooth.collect { snapshot ->
                    _bluetooth.value = snapshot
                    snapshot.devices.filter { it.failed }.forEach { _bluetoothFailed.emit(it) }
                }
            },
            // PCs found (or re-found on a new address) after the screen opened
            viewModelScope.launch {
                discovery.found.collect {
                    c.addCandidates(found().flatMap { f -> f.addresses.map { a -> InetSocketAddress(a, f.port) } })
                }
            },
        )
    }

    fun disconnect() {
        clientJobs.drop(1).forEach { it.cancel() }
        client?.let { c -> viewModelScope.launch(Dispatchers.IO) { c.close() } }
        client = null
        clientJobs = emptyList()
        _session.value = null
        _bluetooth.value = null
    }

    // --- Settings ------------------------------------------------------------------------------

    val settings: StateFlow<PadSettings> = store.settings

    fun updateSettings(change: (PadSettings) -> PadSettings) = store.updateSettings(change)

    // --- Web shortcuts ------------------------------------------------------------------------

    val shortcuts: StateFlow<List<Shortcut>> = store.shortcuts

    private val favicons = FaviconLoader(File(app.filesDir, "favicons"))
    private val _icons = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    /** Site icons by shortcut id; a shortcut without one shows its first letter. */
    val icons: StateFlow<Map<String, Bitmap>> = _icons.asStateFlow()
    private val iconsTried = mutableSetOf<String>()

    /** Loads cached icons and fetches missing ones (once per app start: a site may have none). */
    fun loadIcons() {
        for (shortcut in store.shortcuts.value) {
            if (shortcut.id in _icons.value || !iconsTried.add(shortcut.id)) continue
            loadIcon(shortcut, fresh = false)
        }
    }

    /** With [fresh], drops the cached icon first (the address changed). */
    private fun loadIcon(shortcut: Shortcut, fresh: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            if (fresh) favicons.forget(shortcut.id)
            val bitmap = (if (fresh) null else favicons.cached(shortcut.id)) ?: favicons.fetch(shortcut.id, shortcut.url)
            // Dropped if the shortcut was removed or its address changed meanwhile
            if (bitmap != null && store.shortcuts.value.any { it.id == shortcut.id && it.url == shortcut.url }) {
                _icons.update { it + (shortcut.id to bitmap) }
            }
        }
    }

    /** Saves a new ([id] null) or edited shortcut; [url] must have passed [WebUrl.normalize]. */
    fun saveShortcut(id: String?, name: String, url: String) {
        val old = id?.let { i -> store.shortcuts.value.firstOrNull { it.id == i } }
        val shortcut = Shortcut(id ?: UUID.randomUUID().toString(), name.trim().ifBlank { WebUrl.host(url) }, url)
        store.saveShortcut(shortcut)
        if (old?.url != url) {
            _icons.update { it - shortcut.id }
            iconsTried += shortcut.id
            loadIcon(shortcut, fresh = true)
        }
    }

    fun removeShortcut(id: String) {
        store.removeShortcut(id)
        _icons.update { it - id }
        viewModelScope.launch(Dispatchers.IO) { favicons.forget(id) }
    }

    /** Opens [shortcut] in the connected PC's browser (dropped while disconnected). */
    fun openShortcut(shortcut: Shortcut) {
        if (WebUrl.isAllowed(shortcut.url)) client?.openUrl(shortcut.url)
    }

    override fun onCleared() {
        disconnect()
        discovery.stop()
    }
}
