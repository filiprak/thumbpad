package com.thumbpad.desktop.update

import com.thumbpad.core.update.AppVersion
import com.thumbpad.core.update.Release
import com.thumbpad.core.update.ReleaseAsset
import com.thumbpad.core.update.Updater
import java.io.File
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
        val dir = File(System.getProperty("java.io.tmpdir"), "thumbpad-updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        return Updater.download(asset, File(dir, asset.name), userAgent, onProgress)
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
