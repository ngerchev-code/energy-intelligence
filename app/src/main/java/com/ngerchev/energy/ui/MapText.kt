package com.ngerchev.energy.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText

/**
 * Text on a map canvas that never crashes: Compose's drawText derives its width limit from (canvas size − topLeft),
 * which becomes negative for labels that pan or zoom off-screen and throws. Off-screen labels are skipped and the
 * width limit is always positive.
 */
fun DrawScope.mapText(measurer: TextMeasurer, text: String, topLeft: Offset, style: TextStyle, maxWidth: Float = 420f) {
    if (topLeft.x.isNaN() || topLeft.y.isNaN()) return
    if (topLeft.x > size.width - 4f || topLeft.y > size.height - 4f) return
    if (topLeft.x < -maxWidth || topLeft.y < -80f) return
    val w = maxWidth.coerceAtLeast(1f)
    runCatching { drawText(measurer, text, topLeft, style, size = Size(w, 200f)) }
}
