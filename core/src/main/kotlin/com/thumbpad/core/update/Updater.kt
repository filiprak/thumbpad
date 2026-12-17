package com.thumbpad.core.update

import com.thumbpad.core.crypto.toHex
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A downloadable file of a release. [sha256] is GitHub's asset digest when it publishes one. */
data class ReleaseAsset(val name: String, val url: String, val sizeBytes: Long, val sha256: String?)

data class Release(val version: AppVersion, val assets: List<ReleaseAsset>) {
    fun asset(name: String): ReleaseAsset? = assets.firstOrNull { it.name == name }
}

/**
 * Self-update from the rolling "latest" GitHub release that CI publishes (see
 * .github/workflows/build.yml). Its title carries the version, "Latest build (1.2.3)", and it holds
 * one asset per platform ([Assets]). Keep the title format and the asset names stable: installed
 * apps depend on them.
 */
object Updater {
    const val REPO = "filiprak/thumbpad"
    private const val RELEASE_API = "https://api.github.com/repos/$REPO/releases/tags/latest"

    object Assets {
        const val ANDROID = "thumbpad.apk"
        const val LINUX_DEB = "thumbpad-linux-amd64.deb"
        const val WINDOWS_MSI = "thumbpad-windows-x64.msi"
    }

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private class GhAsset(
        val name: String,
        @SerialName("browser_download_url") val url: String,
        val size: Long = 0,
        val digest: String? = null,
    )

    @Serializable
    private class GhRelease(val name: String? = null, val assets: List<GhAsset> = emptyList())

    private val VERSION_IN_TITLE = Regex("""\(([^()]*)\)\s*$""")

    /** Reads version and assets from the GitHub release JSON; null if it doesn't fit the format. */
    fun parseRelease(body: String): Release? {
        val release = runCatching { json.decodeFromString<GhRelease>(body) }.getOrNull() ?: return null
        val title = release.name ?: return null
        val version = VERSION_IN_TITLE.find(title)?.groupValues?.get(1)?.let(AppVersion::parse) ?: return null
        val assets = release.assets.map { a ->
            ReleaseAsset(a.name, a.url, a.size, a.digest?.removePrefix("sha256:")?.takeIf { a.digest.startsWith("sha256:") })
        }
        return Release(version, assets)
    }

    /** The newest published release. Throws [IOException] when GitHub can't be reached. */
    suspend fun latest(userAgent: String): Release = withContext(Dispatchers.IO) {
        val conn = open(RELEASE_API, userAgent).apply { setRequestProperty("Accept", "application/vnd.github+json") }
        try {
            if (conn.responseCode != 200) throw IOException("GitHub request failed (HTTP ${conn.responseCode})")
            parseRelease(conn.inputStream.bufferedReader().readText())
                ?: throw IOException("Unexpected release format")
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Downloads [asset] into [target], reporting progress in 0..1, and checks its SHA-256 when
     * GitHub published one (a mismatch deletes the file and throws).
     */
    suspend fun download(asset: ReleaseAsset, target: File, userAgent: String, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            target.parentFile?.mkdirs()
            val digest = MessageDigest.getInstance("SHA-256")
            val conn = open(asset.url, userAgent)
            try {
                if (conn.responseCode != 200) throw IOException("Download failed (HTTP ${conn.responseCode})")
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: asset.sizeBytes
                conn.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            done += read
                            if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            } catch (e: Throwable) {
                target.delete()
                throw e
            } finally {
                conn.disconnect()
            }
            val expected = asset.sha256
            if (expected != null && !digest.digest().toHex().equals(expected, ignoreCase = true)) {
                target.delete()
                throw IOException("Downloaded file is corrupted (checksum mismatch)")
            }
            target
        }

    private fun open(url: String, userAgent: String): HttpURLConnection =
        (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", userAgent)
        }
}
