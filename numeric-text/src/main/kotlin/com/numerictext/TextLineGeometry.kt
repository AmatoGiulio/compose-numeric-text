package com.numerictext

import androidx.compose.ui.text.TextLayoutResult
import kotlin.math.max
import kotlin.math.min

/** Compose-backed replacement for the original Android StaticLayout adapter. */
data class TextLineGeometry(
    val text: String,
    val totalWidth: Float,
    private val horizontals: FloatArray,
    internal val layout: TextLayoutResult?,
    internal val horizontalOrigin: Float,
) {
    fun horizontalAt(utf16Offset: Int): Float = if (layout != null) {
        layout.getHorizontalPosition(utf16Offset.coerceIn(0, text.length), true) - horizontalOrigin
    } else horizontals[utf16Offset.coerceIn(0, horizontals.lastIndex)]

    fun visualBounds(utf16Start: Int, utf16End: Int): Pair<Float, Float> {
        val start = utf16Start.coerceIn(0, text.length)
        val end = utf16End.coerceIn(start, text.length)
        if (layout != null && end > start) {
            val bounds = layout.getPathForRange(start, end).getBounds()
            val left = bounds.left - horizontalOrigin
            val right = bounds.right - horizontalOrigin
            if (left.isFinite() && right.isFinite() && right > left) return left to right
        }
        val a = horizontalAt(start)
        val b = horizontalAt(end)
        return min(a, b) to max(a, b)
    }
}

internal fun TextLayoutResult.numericGeometry(): TextLineGeometry {
    val text = layoutInput.text.text
    val left = getLineLeft(0)
    return TextLineGeometry(
        text, (getLineRight(0) - left).coerceAtLeast(0f),
        EmptyHorizontals,
        this, left,
    )
}

// Real layouts resolve fallback carets lazily; visual bounds normally come from shaped ranges.
private val EmptyHorizontals = FloatArray(0)
