package com.numerictext.compose

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.annotation.TargetApi
import android.graphics.RenderNode
import android.os.Build
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import com.numerictext.KeyedSlot
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal data class Slice(val source: Rect, val anchorX: Float, val centreX: Float, val text: String)
internal data class Raster(
    val bitmap: Bitmap?, val paragraph: HardwareParagraph?, val estimatedBytes: Long,
    val baseline: Float, val opticalCentre: Float,
    val lineHeight: Float, val slices: Map<String, Slice>,
)

internal data class RasterSize(val width: Int, val height: Int, val bleed: Int) {
    val bytes: Long get() = width.toLong() * height * 4
}

internal fun rasterSize(layout: TextLayoutResult): RasterSize? {
    val lineWidth = layout.getLineRight(0) - layout.getLineLeft(0)
    val lineHeight = (layout.getLineBottom(0) - layout.getLineTop(0)).coerceAtLeast(1f)
    if (!lineWidth.isFinite() || !lineHeight.isFinite() || lineWidth > 8192f || lineHeight > 2048f) return null
    val bleed = ceil(lineHeight * .8f).toInt().coerceAtLeast(1)
    val width = (ceil(layout.getLineRight(0)) - floor(layout.getLineLeft(0))).toInt().coerceAtLeast(1) + bleed * 2
    val height = ceil(lineHeight).toInt().coerceAtLeast(1) + bleed * 2
    if (width > 8192 || height > 2048 || width.toLong() * height > 4_000_000) return null
    return RasterSize(width, height, bleed)
}

/** Keep native text display lists on hardware; software canvases use a paragraph bitmap. */
internal fun rasterize(layout: TextLayoutResult, slots: List<KeyedSlot>, hardware: Boolean = false): Raster? {
    val lineLeft = layout.getLineLeft(0)
    val top = layout.getLineTop(0)
    val bottom = layout.getLineBottom(0)
    val lineHeight = (bottom - top).coerceAtLeast(1f)
    val (width, height, bleed) = rasterSize(layout) ?: return null
    // Keep the glyph's subpixel phase when recording and translating it back to the line.
    val originX = floor(lineLeft) - bleed
    val originY = top - bleed
    val paragraph = if (hardware && Build.VERSION.SDK_INT >= 31) {
        HardwareParagraph(layout, width, height, originX, originY)
    } else null
    val bitmap = if (paragraph == null) Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
        it.density = Bitmap.DENSITY_NONE
        val native = Canvas(it)
        native.translate(-originX, -originY)
        layout.multiParagraph.paint(ComposeCanvas(native), color = Color.White)
    } else null
    val visual = slots.sortedBy { it.leftFromLeft }
    val lineOffset = lineLeft - originX
    val bounds = IntArray(visual.size + 1)
    bounds[visual.size] = width
    for (i in 1 until visual.size) {
        val join = (visual[i - 1].rightFromLeft + visual[i].leftFromLeft) / 2f
        bounds[i] = (lineOffset + join).roundToInt().coerceIn(bounds[i - 1], width)
    }
    val slices = buildMap {
        visual.forEachIndexed { i, slot ->
            val left = bounds[i]; val right = bounds[i + 1]
            if (right > left) put(slot.key, Slice(
                Rect(left, 0, right, height), lineOffset + slot.centerFromLeft - left,
                lineLeft + slot.centerFromLeft, slot.char,
            ))
        }
    }
    val baseline = bleed + layout.firstBaseline - top
    return Raster(bitmap, paragraph, width.toLong() * height * 4, baseline,
        (top + bottom) / 2f - layout.firstBaseline, lineHeight, slices)
}

@TargetApi(31)
internal class HardwareParagraph(
    private val layout: TextLayoutResult, width: Int, height: Int,
    private val originX: Float, private val originY: Float,
) {
    private val node = RenderNode("numeric-paragraph").apply {
        setPosition(0, 0, width, height)
        setHasOverlappingRendering(false)
    }
    private var color: Int? = null

    fun node(tint: Int): RenderNode {
        if (color != tint || !node.hasDisplayList()) {
            val canvas = node.beginRecording()
            canvas.translate(-originX, -originY)
            // Preserve Compose's resolved fonts and shaping in Android's native glyph cache.
            layout.multiParagraph.paint(ComposeCanvas(canvas), color = Color(tint))
            node.endRecording()
            color = tint
        }
        return node
    }

    fun clear() = node.discardDisplayList()
}
