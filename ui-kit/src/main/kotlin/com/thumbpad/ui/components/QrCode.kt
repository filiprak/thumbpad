package com.thumbpad.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.thumbpad.ui.theme.ThumbpadTheme

/** A square module matrix (from any QR encoder): `modules[y][x]` is true for a dark module. */
class QrMatrix(val modules: List<BooleanArray>) {
    val size: Int get() = modules.size
}

/** Renders [matrix] on a white card with a quiet zone, at the `qrCode` token size. */
@Composable
fun QrCode(matrix: QrMatrix, modifier: Modifier = Modifier) {
    val fg = ThumbpadTheme.colors.qrForeground
    Box(
        modifier
            .clip(ThumbpadTheme.shapes.card)
            .background(ThumbpadTheme.colors.qrBackground)
            .padding(ThumbpadTheme.spacing.lg)
    ) {
        Canvas(Modifier.size(ThumbpadTheme.sizes.qrCode)) {
            val cell = size.minDimension / matrix.size
            for (y in 0 until matrix.size) {
                val row = matrix.modules[y]
                for (x in row.indices) {
                    if (row[x]) drawRect(fg, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
                }
            }
        }
    }
}
