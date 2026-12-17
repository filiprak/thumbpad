package com.thumbpad.desktop.store

import com.thumbpad.core.crypto.KeyPair
import com.thumbpad.core.crypto.fromBase64Url
import com.thumbpad.core.crypto.keyId
import com.thumbpad.core.crypto.toBase64Url
import com.thumbpad.core.net.TrustStore
import com.thumbpad.core.protocol.DeviceName
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class PairedPhone(
    val publicKey: String,
    val name: String,
    val pairedAt: Long,
    /** The newest handshake timestamp accepted from it (older ones are replays). */
    val lastHandshake: Long = 0,
) {
    val keyId: String get() = keyId(publicKey.fromBase64Url())
}

/**
 * Everything the PC app keeps, in the per-user config directory (owner-only permissions):
 * - `identity.key`: the PC's private X25519 key (its identity; phones pin the public half)
 * - `phones.json`: the paired phones' public keys, names and last handshake timestamps
 */
class DesktopStore(val dir: File = defaultDir()) : TrustStore {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val phonesFile = File(dir, "phones.json")

    val identity: KeyPair by lazy { loadOrCreateIdentity() }

    private val _phones = MutableStateFlow(loadPhones())
    val phones: StateFlow<List<PairedPhone>> = _phones.asStateFlow()

    init {
        dir.mkdirs()
        restrict(dir, directory = true)
    }

    override fun isTrusted(publicKey: ByteArray): Boolean {
        val encoded = publicKey.toBase64Url()
        return _phones.value.any { it.publicKey == encoded }
    }

    @Synchronized
    override fun add(publicKey: ByteArray, name: String) {
        val encoded = publicKey.toBase64Url()
        val phone = PairedPhone(encoded, name.ifBlank { "Phone" }, System.currentTimeMillis())
        save(_phones.value.filterNot { it.publicKey == encoded } + phone)
    }

    override fun lastHandshake(publicKey: ByteArray): Long {
        val encoded = publicKey.toBase64Url()
        return _phones.value.firstOrNull { it.publicKey == encoded }?.lastHandshake ?: 0
    }

    @Synchronized
    override fun setLastHandshake(publicKey: ByteArray, timestamp: Long) {
        val encoded = publicKey.toBase64Url()
        if (_phones.value.none { it.publicKey == encoded }) return
        save(_phones.value.map { if (it.publicKey == encoded) it.copy(lastHandshake = maxOf(it.lastHandshake, timestamp)) else it })
    }

    @Synchronized
    fun remove(keyId: String) = save(_phones.value.filterNot { it.keyId == keyId })

    private fun save(list: List<PairedPhone>) {
        _phones.value = list
        writePrivate(phonesFile, json.encodeToString(list))
    }

    private fun loadPhones(): List<PairedPhone> =
        runCatching { json.decodeFromString<List<PairedPhone>>(phonesFile.readText()) }.getOrDefault(emptyList())
            .map { it.copy(name = DeviceName.clean(it.name).ifBlank { "Phone" }) } // saved by older versions

    private fun loadOrCreateIdentity(): KeyPair {
        val file = File(dir, "identity.key")
        runCatching { return KeyPair(file.readText().trim().fromBase64Url()) }
        return KeyPair.generate().also { writePrivate(file, it.privateKey.toBase64Url()) }
    }

    private fun writePrivate(file: File, text: String) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text)
        restrict(tmp, directory = false)
        Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
    }

    private fun restrict(file: File, directory: Boolean) {
        runCatching {
            Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString(if (directory) "rwx------" else "rw-------"))
        } // Windows: %APPDATA% is already private to the user
    }

    companion object {
        fun defaultDir(): File {
            val os = System.getProperty("os.name").lowercase()
            return when {
                os.contains("win") -> File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "Thumbpad")
                else -> File(
                    System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: "${System.getProperty("user.home")}/.config",
                    "thumbpad",
                )
            }
        }
    }
}
