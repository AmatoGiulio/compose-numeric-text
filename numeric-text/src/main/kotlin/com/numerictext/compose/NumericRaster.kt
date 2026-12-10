package com.numerictext.compose

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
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

internal data class HorizontalInk(val left: Float, val right: Float)

internal class RasterGlyphs(private val text: String, private val paint: Paint, private val baseline: Float) {
    class Run(val start: Int, val end: Int, val origin: Float)

    fun draw(canvas: Canvas, run: Run, tint: Int, opacity: Float = 1f, mask: android.graphics.MaskFilter? = null) {
        paint.color = tint
        paint.alpha = (paint.alpha * opacity).roundToInt().coerceIn(0, 255)
        paint.maskFilter = mask
        canvas.drawTextRun(text, run.start, run.end, 0, text.length, run.origin, baseline, false, paint)
    }
}

internal data class Slice(
    val source: Rect, val anchorX: Float, val centreX: Float, val text: String,
    val run: RasterGlyphs.Run? = null,
)
internal data class Raster(
    val bitmap: Bitmap?, val paragraph: HardwareParagraph?, val estimatedBytes: Long,
    val baseline: Float, val opticalCentre: Float,
    val lineHeight: Float, val slices: Map<String, Slice>, val glyphs: RasterGlyphs?,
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
internal fun rasterize(
    layout: TextLayoutResult,
    slots: List<KeyedSlot>,
    hardware: Boolean = false,
    glyphInk: ((KeyedSlot) -> HorizontalInk?)? = null,
    textPaint: Paint? = null,
): Raster? {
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
    val ink = glyphInk?.let { measure -> visual.map(measure) }
    val isolated = BooleanArray(visual.size)
    bounds[visual.size] = width
    for (i in 1 until visual.size) {
        val join = (visual[i - 1].rightFromLeft + visual[i].leftFromLeft) / 2f
        val cut = (lineOffset + join).roundToInt()
        val afterPreviousInk = ink?.get(i - 1)?.let { ceil(lineOffset + it.right).toInt() } ?: bounds[i - 1]
        val beforeNextInk = ink?.get(i)?.let { floor(lineOffset + it.left).toInt() } ?: width
        // A kerned advance can end inside its glyph. Keep the whole glyph on its own side of the cut.
        val adjusted = if (afterPreviousInk <= beforeNextInk) {
            cut.coerceIn(afterPreviousInk, beforeNextInk)
        } else {
            // A vertical clip cannot separate overlapping ink. Record both glyphs with their shaping context.
            isolated[i - 1] = true
            isolated[i] = true
            cut
        }
        bounds[i] = adjusted.coerceIn(bounds[i - 1], width)
    }
    val slices = buildMap {
        visual.forEachIndexed { i, slot ->
            val ownInk = ink?.get(i).takeIf { isolated[i] }
            val left = ownInk?.let { (floor(lineOffset + it.left).toInt() - 2).coerceAtLeast(0) } ?: bounds[i]
            val right = ownInk?.let { (ceil(lineOffset + it.right).toInt() + 2).coerceAtMost(width) } ?: bounds[i + 1]
            val run = ownInk?.let {
                RasterGlyphs.Run(slot.utf16Start, slot.utf16End,
                    layout.getHorizontalPosition(slot.utf16Start, usePrimaryDirection = true) - originX)
            }
            if (right > left) put(slot.key, Slice(
                Rect(left, 0, right, height), lineOffset + slot.centerFromLeft - left,
                lineLeft + slot.centerFromLeft, slot.char, run,
            ))
        }
    }
    val baseline = bleed + layout.firstBaseline - top
    val glyphs = if (textPaint != null && isolated.any { it }) {
        RasterGlyphs(layout.layoutInput.text.text, Paint(textPaint), baseline)
    } else null
    return Raster(bitmap, paragraph, width.toLong() * height * 4, baseline,
        (top + bottom) / 2f - layout.firstBaseline, lineHeight, slices, glyphs)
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
