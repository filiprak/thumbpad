package com.thumbpad.core.protocol

import java.net.URI

/**
 * Web addresses the phone may ask the PC to open: http or https with a host, no spaces or
 * control characters, at most [Protocol.MAX_URL_BYTES]. Anything else (file:, javascript:,
 * custom app schemes) could do more than show a page, so the PC refuses it too.
 */
object WebUrl {
    /** [input] as typed ("example.com/news" gets https://), or null if it isn't an allowed address. */
    fun normalize(input: String): String? {
        val trimmed = input.trim()
        val url = if (SCHEME.containsMatchIn(trimmed)) trimmed else "https://$trimmed"
        return url.takeIf(::isAllowed)
    }

    fun isAllowed(url: String): Boolean {
        if (url.isEmpty() || url.toByteArray(Charsets.UTF_8).size > Protocol.MAX_URL_BYTES) return false
        if (url.any { it.isWhitespace() || it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        return uri.scheme?.lowercase() in ALLOWED_SCHEMES && !uri.host.isNullOrBlank()
    }

    /** The host to show for [url] ("example.com"), without a leading "www.". */
    fun host(url: String): String =
        runCatching { URI(url).host }.getOrNull()?.removePrefix("www.") ?: url

    /** A scheme ("https:", "mailto:"), but not a host and port ("localhost:8080"). */
    private val SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:(?![0-9])")
    private val ALLOWED_SCHEMES = setOf("http", "https")
}
