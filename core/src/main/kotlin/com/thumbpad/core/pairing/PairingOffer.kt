package com.thumbpad.core.pairing

import com.thumbpad.core.crypto.fromBase64Url
import com.thumbpad.core.crypto.toBase64Url
import com.thumbpad.core.protocol.DeviceName
import com.thumbpad.core.protocol.Protocol
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * What the PC's pairing QR code carries:
 *
 *   thumbpad://pair?v=1&k=<PC public key>&s=<one-time secret>&p=<port>&a=<ip>,<ip>&n=<PC name>
 *
 * [publicKey] lets the phone authenticate the PC (no one can impersonate it later), [secret]
 * proves to the PC that the phone saw this screen (it is the Noise psk, never sent over the
 * network), and the addresses let the phone reach the PC even where mDNS is blocked.
 */
data class PairingOffer(
    val publicKey: ByteArray,
    val secret: ByteArray,
    val port: Int,
    val addresses: List<String>,
    val name: String,
) {
    fun toUri(): String = buildString {
        append("$SCHEME://$HOST?v=${Protocol.VERSION}")
        append("&k=").append(publicKey.toBase64Url())
        append("&s=").append(secret.toBase64Url())
        append("&p=").append(port)
        append("&a=").append(addresses.joinToString(","))
        append("&n=").append(URLEncoder.encode(name, Charsets.UTF_8))
    }

    override fun equals(other: Any?): Boolean =
        other is PairingOffer && publicKey.contentEquals(other.publicKey) && secret.contentEquals(other.secret) &&
            port == other.port && addresses == other.addresses && name == other.name

    override fun hashCode(): Int = publicKey.contentHashCode() * 31 + secret.contentHashCode()

    companion object {
        const val SCHEME = "thumbpad"
        const val HOST = "pair"
        private val IPV4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

        /** Parses a scanned QR code; null if it isn't a valid Thumbpad pairing code. */
        fun parse(text: String): PairingOffer? = runCatching {
            val uri = URI(text.trim())
            if (uri.scheme != SCHEME || uri.host != HOST) return null
            val params = uri.rawQuery.split("&").associate {
                val (k, v) = it.split("=", limit = 2).let { p -> p[0] to p.getOrElse(1) { "" } }
                k to URLDecoder.decode(v, Charsets.UTF_8)
            }
            if (params["v"]?.toIntOrNull() != Protocol.VERSION) return null
            val key = params.getValue("k").fromBase64Url()
            val secret = params.getValue("s").fromBase64Url()
            val port = params.getValue("p").toInt()
            val addresses = params["a"].orEmpty().split(",").filter { a ->
                IPV4.matchEntire(a)?.groupValues?.drop(1)?.all { it.toInt() in 0..255 } == true
            }
            if (key.size != 32 || secret.size != 32 || port !in 1..65535) return null
            PairingOffer(key, secret, port, addresses, DeviceName.clean(params["n"].orEmpty()).take(64))
        }.getOrNull()
    }
}
