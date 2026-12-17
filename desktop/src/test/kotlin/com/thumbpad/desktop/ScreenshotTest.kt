package com.thumbpad.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import com.thumbpad.core.update.AppVersion
import com.thumbpad.core.update.Release
import com.thumbpad.desktop.store.PairedPhone
import com.thumbpad.desktop.ui.MainActions
import com.thumbpad.desktop.ui.MainScreen
import com.thumbpad.ui.components.QrMatrix
import com.thumbpad.ui.theme.ThumbpadTheme
import java.io.File
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Test

/** Renders the main window states offscreen (smoke test; PNGs land in build/screenshots). */
class ScreenshotTest {
    private val actions = object : MainActions {
        override fun pair() {}
        override fun cancelPairing() {}
        override fun remove(phone: PairedPhone) {}
        override fun grantInputAccess() {}
        override fun retryInput() {}
        override fun checkForUpdates() {}
        override fun installUpdate(update: UpdateUi.Available) {}
        override fun setAutostart(enabled: Boolean) {}
    }
    private val phones = listOf(
        PairedPhone("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", "Pixel 9", 1765900000000),
        PairedPhone("BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB", "Galaxy Tab S9", 1765000000000),
    )
    // Anonymous example data only: these images are published (docs/screenshots, og-image)
    private val base = DesktopUi("home-pc", 47474, listOf("192.168.1.20"), autostart = true)

    @Test
    fun main() = render("main", base.copy(update = UpdateUi.Available(Release(AppVersion(0, 2, 0), emptyList()))), setOf(phones[0].keyId))

    @Test
    fun empty() = render("empty", base.copy(inputProblem = "No access to /dev/uinput"), emptySet(), phones = emptyList())

    @Test
    fun pairing() {
        val rnd = java.util.Random(1)
        val qr = QrMatrix(List(33) { BooleanArray(33) { rnd.nextBoolean() } })
        render("pairing", base.copy(pairing = PairingUi(qr, System.currentTimeMillis() + 95_000, "a1b2 c3d4 e5f6 0718")), emptySet())
    }

    private fun render(name: String, ui: DesktopUi, connected: Set<String>, phones: List<PairedPhone> = this.phones) {
        ImageComposeScene(520 * 2, 760 * 2, Density(2f)) {
            ThumbpadTheme { MainScreen(ui, phones, connected, actions) }
        }.use { scene ->
            scene.render() // first frame lays out
            val image = scene.render(500_000_000)
            val out = File("build/screenshots/$name.png").apply { parentFile.mkdirs() }
            out.writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
    }
}
