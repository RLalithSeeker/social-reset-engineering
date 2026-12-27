package com.socialreset.app.ui.people

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.ByteMatrix
import com.google.zxing.qrcode.encoder.Encoder
import com.socialreset.app.ui.theme.Dye
import kotlin.math.floor

internal fun qrMatrix(text: String): ByteMatrix = Encoder.encode(text, ErrorCorrectionLevel.M).matrix

/** Ink on the light surface it lies on. The caller leaves the empty margin a camera needs. */
@Composable
internal fun QrCode(text: String, description: String, modifier: Modifier = Modifier) {
    val matrix = remember(text) { qrMatrix(text) }
    Canvas(
        modifier.fillMaxWidth().aspectRatio(1f).semantics {
            contentDescription = description
            role = Role.Image
        }
    ) {
        // Whole pixels, or thin light lines appear between the squares.
        val cell = floor(size.minDimension / matrix.width).coerceAtLeast(1f)
        val start = floor((size.minDimension - cell * matrix.width) / 2)
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            if (matrix.get(x, y).toInt() == 1) drawRect(Dye.ink, Offset(start + x * cell, start + y * cell), Size(cell, cell))
        }
    }
}
