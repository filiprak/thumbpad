package com.thumbpad.desktop.update

import com.thumbpad.core.update.AppVersion
import com.thumbpad.core.update.Release
import com.thumbpad.core.update.ReleaseAsset
import com.thumbpad.core.update.Updater
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Self-update of the installed desktop app from the GitHub "latest" release: downloads this
 * platform's installer and runs it (MSI per-user install on Windows, the .deb through polkit on
 * Linux), then restarts the app.
 */
object DesktopUpdater {
    val currentVersion: AppVersion =
        DesktopUpdater::class.java.getResource("/thumbpad-version.txt")?.readText()?.let(AppVersion::parse)
            ?: AppVersion(0, 0, 0)

    private val os = System.getProperty("os.name").lowercase()
    private val isWindows = os.contains("win")
    private val isLinux = os.contains("linux")

    /** The installed launcher; jpackage sets it. Null when run from Gradle (no updates then). */
    private val launcher: String? = System.getProperty("jpackage.app-path")

    val isSupported: Boolean get() = launcher != null && (isWindows || isLinux)

    private val userAgent = "Thumbpad-Desktop/$currentVersion"

    private val assetName = if (isWindows) Updater.Assets.WINDOWS_MSI else Updater.Assets.LINUX_DEB

    suspend fun latest(): Release = Updater.latest(userAgent)

    fun assetFor(release: Release): ReleaseAsset? = release.asset(assetName)

    suspend fun download(asset: ReleaseAsset, onProgress: (Float) -> Unit): File {
        val dir = withContext(Dispatchers.IO) { privateDir() }
        return Updater.download(asset, File(dir, asset.name), userAgent, onProgress)
    }

    /**
     * An empty folder only this user can write to. On Linux that is the per-user cache, not the
     * shared /tmp, where another account could create the folder first and swap the .deb between
     * the checksum check and its installation as root. Windows' temp folder is already per-user
     * (and the per-user MSI installs without elevation).
     */
    private fun privateDir(): File {
        val dir = if (isWindows) {
            File(System.getProperty("java.io.tmpdir"), "thumbpad-updates")
        } else {
            val cache = System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() } ?: "${System.getProperty("user.home")}/.cache"
            File(cache, "thumbpad/updates")
        }
        val path = dir.toPath()
        Files.createDirectories(path)
        if (!isWindows) {
            val owner = Files.getOwner(path, LinkOption.NOFOLLOW_LINKS).name
            if (Files.isSymbolicLink(path) || owner != System.getProperty("user.name")) {
                throw IOException("The update folder $dir isn't private to this user")
            }
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwx------"))
        }
        dir.listFiles()?.forEach { it.deleteRecursively() }
        return dir
    }

    /**
     * Installs [installer]. On success the caller must exit the app right away (the installer, or
     * the relaunch, takes over). Returns false if installing failed or was cancelled.
     */
    suspend fun install(installer: File): Boolean = withContext(Dispatchers.IO) {
        val app = launcher ?: return@withContext false
        if (isWindows) {
            // Runs after we exit: waits a moment, upgrades in place (per-user MSI), relaunches
            val script = File(installer.parentFile, "update.cmd")
            script.writeText(
                "@echo off\r\n" +
                    "timeout /t 2 /nobreak >nul\r\n" +
                    "msiexec /i \"%~1\" /passive /norestart\r\n" +
                    "start \"\" \"%~2\"\r\n"
            )
            ProcessBuilder("cmd", "/c", script.absolutePath, installer.absolutePath, app).start()
            true
        } else {
            // pkexec shows the system password prompt; apt resolves the package's dependencies
            val p = ProcessBuilder("pkexec", "apt-get", "install", "-y", "--allow-downgrades", installer.absolutePath)
                .inheritIO().start()
            val ok = p.waitFor(10, TimeUnit.MINUTES) && p.exitValue() == 0
            if (ok) ProcessBuilder("sh", "-c", "sleep 1; exec \"\$0\"", app).start()
            ok
        }
    }
}
