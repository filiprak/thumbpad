package com.thumbpad.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import com.thumbpad.design.Glyphs

/** App-specific icons built from the path data in [Glyphs]; tint them like any icon. */
object ThumbpadIcons {
    val Computer: ImageVector by lazy { glyph("Computer", Glyphs.computer) }
    val QrCode: ImageVector by lazy { glyph("QrCode", Glyphs.qrCode) }
    val Phone: ImageVector by lazy { glyph("Phone", Glyphs.phone) }
    val Touchpad: ImageVector by lazy { glyph("Touchpad", Glyphs.touchpad) }
    val Lock: ImageVector by lazy { glyph("Lock", Glyphs.lock) }
    val Download: ImageVector by lazy { glyph("Download", Glyphs.download) }

    private fun glyph(name: String, path: String) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(addPathNodes(path), fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd)
            .build()
}
