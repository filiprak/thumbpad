package com.thumbpad.android.update

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.thumbpad.android.BuildConfig
import com.thumbpad.core.update.Release
import com.thumbpad.core.update.ReleaseAsset
import com.thumbpad.core.update.Updater
import java.io.File

/**
 * Self-update from the GitHub "latest" release (shared logic in core's [Updater]): downloads
 * `thumbpad.apk` into the cache and hands it to the system installer. Android verifies the APK
 * is signed with the same key as the installed app. Off in debug builds (their `.debug`
 * package can't be updated by the release APK).
 */
object AndroidUpdater {
    private const val APK_MIME = "application/vnd.android.package-archive"
    private val userAgent = "Thumbpad-Android/${BuildConfig.VERSION_NAME}"

    val isEnabled: Boolean get() = !BuildConfig.DEBUG

    suspend fun latest(): Release = Updater.latest(userAgent)

    fun apk(release: Release): ReleaseAsset? = release.asset(Updater.Assets.ANDROID)

    fun isNewer(release: Release): Boolean = release.version.code > BuildConfig.VERSION_CODE

    suspend fun download(context: Context, asset: ReleaseAsset, onProgress: (Float) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        return Updater.download(asset, File(dir, "thumbpad.apk"), userAgent, onProgress)
    }

    /** Whether the user allowed Thumbpad to install apps ("Install unknown apps"). */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun allowInstallsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun installIntent(context: Context, apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
