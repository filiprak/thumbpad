package com.thumbpad.android.data

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.core.content.edit
import com.thumbpad.android.touchpad.PadConfig
import com.thumbpad.core.crypto.KeyPair
import com.thumbpad.core.crypto.fromBase64Url
import com.thumbpad.core.crypto.keyId
import com.thumbpad.core.crypto.toBase64Url
import com.thumbpad.core.net.increasingTimestamps
import com.thumbpad.core.protocol.DeviceName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A PC this phone paired with; [publicKey] is pinned (only that PC can answer). */
@Serializable
data class PairedPc(
    val publicKey: String,
    val name: String,
    val port: Int,
    /** Last known IPv4 addresses, most recent first (fallback when mDNS finds nothing). */
    val addresses: List<String>,
    val pairedAt: Long,
) {
    val keyId: String get() = keyId(publicKey.fromBase64Url())
}

/** A saved web address the touchpad can open on the PC ([url] passed `WebUrl.normalize`). */
@Serializable
data class Shortcut(val id: String, val name: String, val url: String)

@Serializable
data class PadSettings(
    val pointerSpeed: Float = 1.5f,
    val acceleration: Float = 1f,
    val scrollSpeed: Float = 1f,
    val naturalScroll: Boolean = true,
    val scrollStrip: Boolean = true,
) {
    // Tap to click and tap-and-drag are always on: with no Left button they are the only
    // left click and the only way to drag (settings saved by older versions are ignored)

    /** [stripWidthDp]: the scroll strip's drawn width (a design token). */
    fun toConfig(stripWidthDp: Float) = PadConfig(
        pointerSpeed = pointerSpeed,
        acceleration = acceleration,
        scrollSpeed = scrollSpeed,
        naturalScroll = naturalScroll,
        scrollStrip = scrollStrip,
        scrollStripWidth = stripWidthDp,
    )
}

/**
 * Everything the phone keeps, in app-private SharedPreferences (not backed up): its X25519
 * identity key, the paired PCs, the touchpad settings and the web shortcuts (shared by all PCs).
 */
class PhoneStore(context: Context) {
    private val prefs = context.getSharedPreferences("thumbpad", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val resolver = context.contentResolver

    val identity: KeyPair = prefs.getString(KEY_IDENTITY, null)?.let { runCatching { KeyPair(it.fromBase64Url()) }.getOrNull() }
        ?: KeyPair.generate().also { k -> prefs.edit { putString(KEY_IDENTITY, k.privateKey.toBase64Url()) } }

    private val _pcs = MutableStateFlow(
        (read(KEY_PCS) { json.decodeFromString<List<PairedPc>>(it) } ?: emptyList())
            .map { it.copy(name = DeviceName.clean(it.name).ifBlank { "Computer" }) } // saved by older versions
    )
    val pcs: StateFlow<List<PairedPc>> = _pcs.asStateFlow()

    private val _settings = MutableStateFlow(read(KEY_SETTINGS) { json.decodeFromString<PadSettings>(it) } ?: PadSettings())
    val settings: StateFlow<PadSettings> = _settings.asStateFlow()

    private val _shortcuts = MutableStateFlow(read(KEY_SHORTCUTS) { json.decodeFromString<List<Shortcut>>(it) } ?: emptyList())
    val shortcuts: StateFlow<List<Shortcut>> = _shortcuts.asStateFlow()

    /** Shown on the PC's list of paired phones. */
    val deviceName: String
        get() = Settings.Global.getString(resolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() }
            ?: Build.MODEL

    /**
     * The next handshake timestamp: wall-clock time, but always above the last one sent (kept
     * here), since PCs refuse a handshake that isn't newer than the last they accepted.
     */
    val nextHandshakeTimestamp: () -> Long =
        increasingTimestamps(after = prefs.getLong(KEY_LAST_HANDSHAKE, 0)).let { next ->
            { next().also { prefs.edit { putLong(KEY_LAST_HANDSHAKE, it) } } }
        }

    fun pc(keyId: String): PairedPc? = _pcs.value.firstOrNull { it.keyId == keyId }

    @Synchronized
    fun savePc(pc: PairedPc) = savePcs(_pcs.value.filterNot { it.keyId == pc.keyId } + pc)

    @Synchronized
    fun removePc(keyId: String) = savePcs(_pcs.value.filterNot { it.keyId == keyId })

    /** Remembers where [keyId] answered, so the next connection tries it first. */
    @Synchronized
    fun rememberAddress(keyId: String, address: String, port: Int) {
        val pc = pc(keyId) ?: return
        if (pc.addresses.firstOrNull() == address && pc.port == port) return
        savePc(pc.copy(addresses = (listOf(address) + pc.addresses).distinct().take(4), port = port))
    }

    fun updateSettings(change: (PadSettings) -> PadSettings) {
        val s = change(_settings.value)
        _settings.value = s
        prefs.edit { putString(KEY_SETTINGS, json.encodeToString(s)) }
    }

    /** Adds [shortcut], or replaces the one with its id (keeping its place in the list). */
    @Synchronized
    fun saveShortcut(shortcut: Shortcut) {
        val list = _shortcuts.value
        saveShortcuts(
            if (list.any { it.id == shortcut.id }) list.map { if (it.id == shortcut.id) shortcut else it } else list + shortcut
        )
    }

    @Synchronized
    fun removeShortcut(id: String) = saveShortcuts(_shortcuts.value.filterNot { it.id == id })

    private fun saveShortcuts(list: List<Shortcut>) {
        _shortcuts.value = list
        prefs.edit { putString(KEY_SHORTCUTS, json.encodeToString(list)) }
    }

    private fun savePcs(list: List<PairedPc>) {
        _pcs.value = list
        prefs.edit { putString(KEY_PCS, json.encodeToString(list)) }
    }

    private fun <T> read(key: String, decode: (String) -> T): T? =
        prefs.getString(key, null)?.let { runCatching { decode(it) }.getOrNull() }

    private companion object {
        const val KEY_IDENTITY = "identity"
        const val KEY_PCS = "pcs"
        const val KEY_SETTINGS = "settings"
        const val KEY_LAST_HANDSHAKE = "lastHandshake"
        const val KEY_SHORTCUTS = "shortcuts"
    }
}
