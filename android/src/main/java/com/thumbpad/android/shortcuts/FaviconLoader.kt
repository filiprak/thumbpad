package com.thumbpad.android.shortcuts

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads a shortcut's icon straight from its site (see [Favicons]) and keeps it as a small
 * PNG in app-private storage, one file per shortcut. Downloads are size- and time-limited, and
 * anything that doesn't decode as an image is skipped (the tile shows a letter instead).
 */
class FaviconLoader(private val dir: File) {
    fun cached(id: String): Bitmap? = file(id).takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) }

    fun forget(id: String) {
        file(id).delete()
    }

    /** Fetches and caches the icon for [pageUrl]; null if the site has none we can show. */
    fun fetch(id: String, pageUrl: String): Bitmap? {
        // Icon links are relative to where the page ended up (after redirects)
        val page = runCatching { download(pageUrl, MAX_PAGE_BYTES) }.getOrNull()
        val html = page?.second?.toString(Charsets.UTF_8).orEmpty()
        for (url in Favicons.candidates(page?.first ?: pageUrl, html).take(MAX_TRIES)) {
            val bitmap = runCatching { download(url, MAX_ICON_BYTES)?.second?.let(::decode) }.getOrNull() ?: continue
            dir.mkdirs()
            file(id).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return bitmap
        }
        return null
    }

    private fun file(id: String) = File(dir, id.filter { it.isLetterOrDigit() || it == '-' } + ".png")

    /**
     * The final address and body of a successful GET, cut off at [limit] bytes (a page's head is
     * enough).
     */
    private fun download(url: String, limit: Int): Pair<String, ByteArray>? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = TIMEOUT_MS
            c.readTimeout = TIMEOUT_MS
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) Thumbpad")
            if (c.responseCode !in 200..299) return null
            val body = c.inputStream.use { it.readAtMost(limit) }
            return c.url.toString() to body
        } finally {
            c.disconnect()
        }
    }

    private fun InputStream.readAtMost(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** Decodes PNG, ICO, JPEG, WebP or GIF, scaled down to at most [MAX_SIDE] px. */
    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth < MIN_SIDE || bounds.outHeight < MIN_SIDE) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_SIDE) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        return if (bitmap.width > MAX_SIDE) Bitmap.createScaledBitmap(bitmap, MAX_SIDE, MAX_SIDE * bitmap.height / bitmap.width, true) else bitmap
    }

    private companion object {
        const val TIMEOUT_MS = 5_000
        const val MAX_PAGE_BYTES = 256 * 1024
        const val MAX_ICON_BYTES = 512 * 1024
        const val MAX_TRIES = 4
        const val MIN_SIDE = 16
        const val MAX_SIDE = 192
    }
}
