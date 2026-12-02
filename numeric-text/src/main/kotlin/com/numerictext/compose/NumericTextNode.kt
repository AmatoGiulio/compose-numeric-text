package com.numerictext.compose

import android.annotation.TargetApi
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.util.SparseArray
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLayoutInput
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import com.numerictext.NumericRollEngine
import com.numerictext.KeyedSlot
import com.numerictext.TransitionLogic
import com.numerictext.numericGeometry
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class NumericTextElement(
    val transition: NumericTextTransition, val color: Color, val locale: Locale,
    val countsDown: Boolean?,
) : ModifierNodeElement<NumericTextNode>() {
    override fun create() = NumericTextNode(transition, color, locale, countsDown)
    override fun update(node: NumericTextNode) = node.update(transition, color, locale, countsDown)
    override fun InspectorInfo.inspectableProperties() { name = "animateNumericText" }
}

internal class NumericTextNode(
    private var transition: NumericTextTransition,
    private var color: Color,
    private var locale: Locale,
    private var countsDown: Boolean?,
) : Modifier.Node(), DrawModifierNode {
    private var time = 0L
    private var symbols = DecimalFormatSymbols.getInstance(locale)
    private val engine = NumericRollEngine().apply { clockNanos = { time } }
    private val rasters = mutableMapOf<Int, Raster>()
    private data class PreparedSlots(val layout: TextLayoutResult, val slots: List<KeyedSlot>)
    private val preparedSlots = BoundedCache<TextLayoutInput, PreparedSlots>(8)
    internal var geometryPreparations = 0
        private set
    private var nextId = 1
    private var initialRasterId = 0
    private var last: TextLayoutResult? = null
    private var rejected: TextLayoutResult? = null
    private var deferred: TextLayoutResult? = null
    private var targetSlots = emptyList<KeyedSlot>()
    private var structuralInFlight = false
    private var anchor = 0f
    private var alignMode = NumericRollEngine.ALIGN_LEFT
    private var baseline = 0f
    private var job: Job? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val masks = BoundedCache<Int, BlurMaskFilter>(64)
    private val destination = RectF()
    private var softwareTint: Int? = null
    private var softwareFilter: PorterDuffColorFilter? = null
    private var framesSincePrune = 0
    private var hardware: HardwareRenderer? = null

    internal val rasterCount: Int get() = rasters.size
    internal val hasDrawnLayout: Boolean get() = last != null
    internal val rasterBytes: Long get() = rasters.values.sumOf { it.bitmap?.allocationByteCount?.toLong() ?: it.estimatedBytes }
    internal val bitmapCount: Int get() = rasters.values.count { it.bitmap != null }
    internal val isAnimating: Boolean get() = engine.isRunning
    internal val hasFrameJob: Boolean get() = job?.isActive == true
    internal val targetText: String get() = engine.targetText
    internal val renderNodeCount: Int get() = hardware?.size ?: 0
    internal val renderNodeCreationCount: Int get() = hardware?.created ?: 0

    override fun onAttach() { transition.listener = { if (isAttached) invalidateDraw() } }
    override fun onDetach() {
        transition.listener = null
        reset()
    }
    override fun onReset() { reset() }

    fun update(next: NumericTextTransition, nextColor: Color, nextLocale: Locale, nextCountsDown: Boolean?) {
        if (next !== transition || nextLocale != locale) {
            transition.listener = null
            reset()
            transition = next
            locale = nextLocale
            symbols = DecimalFormatSymbols.getInstance(nextLocale)
            if (isAttached) transition.listener = { if (isAttached) invalidateDraw() }
        }
        if (nextColor != color) hardware?.clear()
        color = nextColor
        countsDown = nextCountsDown
        invalidateDraw()
    }

    private fun reset() {
        job?.cancel(); job = null
        last = null
        rejected = null
        deferred = null
        targetSlots = emptyList()
        structuralInFlight = false
        engine.reset(emptyList(), "", 1f, 0, 0f)
        nextId = 1
        time = 0L
        framesSincePrune = 0
        geometryPreparations = 0
        releaseGraphics()
        softwareTint = null
        softwareFilter = null
    }

    private fun mode(layout: TextLayoutResult): Int {
        val align = layout.layoutInput.style.textAlign
        val rtl = layout.getParagraphDirection(0) == ResolvedTextDirection.Rtl
        return when (align) {
            TextAlign.Center -> NumericRollEngine.ALIGN_CENTER
            TextAlign.Right -> NumericRollEngine.ALIGN_RIGHT
            TextAlign.Left -> NumericRollEngine.ALIGN_LEFT
            TextAlign.End -> if (rtl) NumericRollEngine.ALIGN_LEFT else NumericRollEngine.ALIGN_RIGHT
            else -> if (rtl) NumericRollEngine.ALIGN_RIGHT else NumericRollEngine.ALIGN_LEFT
        }
    }

    private fun sync(layout: TextLayoutResult, hardwareCanvas: Boolean): Boolean {
        if (layout === last) return true
        if (layout === rejected) return false
        if (layout === deferred && engine.isRunning && structuralInFlight) return true
        val text = layout.layoutInput.text.text
        if (text.isEmpty() || text.codePointCount(0, text.length) > RenderBudget.MAX_CODE_POINTS ||
            !text.codePoints().anyMatch { Character.isDigit(it) } ||
            layout.layoutInput.text.spanStyles.isNotEmpty() ||
            layout.layoutInput.text.paragraphStyles.isNotEmpty() ||
            layout.layoutInput.placeholders.isNotEmpty() || layout.lineCount != 1 ||
            layout.hasVisualOverflow || layout.isLineEllipsized(0) ||
            layout.layoutInput.style.brush != null ||
            (layout.layoutInput.style.drawStyle != null &&
                layout.layoutInput.style.drawStyle != androidx.compose.ui.graphics.drawscope.Fill) ||
            (layout.layoutInput.style.shadow != null && layout.layoutInput.style.shadow != androidx.compose.ui.graphics.Shadow.None) ||
            (layout.layoutInput.style.background.isSpecified && layout.layoutInput.style.background.alpha > 0f) ||
            (layout.layoutInput.style.textDecoration != null &&
                layout.layoutInput.style.textDecoration != androidx.compose.ui.text.style.TextDecoration.None)) {
            reset()
            rejected = layout
            return false
        }
        val old = last
        val oldText = old?.layoutInput?.text?.text
        val newMode = mode(layout)
        val shouldReset = old == null || newMode != alignMode ||
            old.layoutInput.style != layout.layoutInput.style ||
            old.layoutInput.density != layout.layoutInput.density ||
            old.layoutInput.layoutDirection != layout.layoutInput.layoutDirection ||
            old.multiParagraph.intrinsics.hasStaleResolvedFonts ||
            (oldText == text && (old.size != layout.size || old.firstBaseline != layout.firstBaseline ||
                old.getLineLeft(0) != layout.getLineLeft(0) || old.getLineRight(0) != layout.getLineRight(0)))
        if (shouldReset) {
            reset()
            last = layout
            alignMode = newMode
            return true
        }
        if (oldText == text) {
            // A coalesced stream can return to the current target without changing typography.
            // Keep its velocity and wave instead of snapping to a fresh resting engine.
            last = layout
            deferred = null
            return true
        }
        if (deferred != null && engine.isRunning && structuralInFlight) {
            deferred = layout
            return true
        }
        val size = rasterSize(layout) ?: run { reset(); rejected = layout; return false }
        if (engine.isRunning && RenderBudget.shouldDefer(rasters.size, rasterBytes, size.bytes)) {
            prune()
            // Keep drawing the existing trajectory until room is available. The bridge keeps
            // only the latest layout, so intermediate requests coalesce without a visual snap.
            if (RenderBudget.shouldDefer(rasters.size, rasterBytes, size.bytes)) return true
        }
        // At rest retain only Compose's layout. Rasterize the source lazily on the first change.
        if (rasters.isEmpty()) {
            val sourceSlots = slotsFor(old!!)
            val source = rasterize(old, sourceSlots, hardwareCanvas) ?: run { reset(); rejected = layout; return false }
            val sourceId = nextId++
            rasters[sourceId] = source
            initialRasterId = sourceId
            engine.setAlignMode(newMode)
            engine.reset(sourceSlots, oldText!!, source.lineHeight, sourceId, source.lineHeight * .5f)
            targetSlots = sourceSlots
        }
        val slots = slotsFor(layout)
        val structuralChange = !sameNumericStructure(targetSlots, slots)
        if (engine.isRunning && structuralInFlight && structuralChange) {
            deferred = layout
            return true
        }
        val raster = rasterize(layout, slots, hardwareCanvas) ?: run { reset(); rejected = layout; return false }
        val id = nextId++
        rasters[id] = raster
        alignMode = newMode
        engine.setAlignMode(alignMode)
        val left = layout.getLineLeft(0); val right = layout.getLineRight(0)
        anchor = when (alignMode) {
            NumericRollEngine.ALIGN_CENTER -> (left + right) / 2f
            NumericRollEngine.ALIGN_RIGHT -> right
            else -> left
        }
        baseline = layout.firstBaseline
        last = layout
        deferred = null
        targetSlots = slots
        structuralInFlight = structuralInFlight || structuralChange
        // Same timing and blur length as upstream. The engine itself is vendored unchanged.
        val blurLength = raster.lineHeight * .5f
        engine.setTarget(slots, text, numericDirection(oldText!!, text, symbols, countsDown), raster.lineHeight, 320L, id, blurLength)
        prune()
        return true
    }

    private fun prune() {
        if (!engine.isRunning) {
            structuralInFlight = false
            deferred = null
            releaseGraphics()
            return
        }
        val ids = engine.referencedRasterIds() + initialRasterId
        hardware?.retain(ids)
        val iterator = rasters.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key !in ids) {
                entry.value.paragraph?.clear()
                iterator.remove()
            }
        }
    }

    private fun releaseGraphics() {
        hardware?.clear()
        rasters.values.forEach { it.paragraph?.clear() }
        rasters.clear()
        initialRasterId = 0
        masks.clear()
        preparedSlots.clear()
    }

    private fun slotsFor(layout: TextLayoutResult): List<KeyedSlot> {
        val cached = preparedSlots[layout.layoutInput]
        if (cached != null && !cached.layout.multiParagraph.intrinsics.hasStaleResolvedFonts &&
            cached.layout.size == layout.size && cached.layout.firstBaseline == layout.firstBaseline &&
            cached.layout.getLineLeft(0) == layout.getLineLeft(0) &&
            cached.layout.getLineRight(0) == layout.getLineRight(0)) return cached.slots
        val slots = TransitionLogic.layoutKeyedSlots(
            layout.layoutInput.text.text, symbols.groupingSeparator, symbols.decimalSeparator,
            symbols.minusSign, layout.numericGeometry(),
        )
        geometryPreparations++
        preparedSlots[layout.layoutInput] = PreparedSlots(layout, slots)
        return slots
    }

    private fun startFrames() {
        if (job?.isActive == true || !engine.isRunning) return
        job = coroutineScope.launch {
            var previous: Long? = null
            while (engine.isRunning) {
                withFrameNanos { frame ->
                    val scale = coroutineScope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
                    if (scale <= 0f || !scale.isFinite()) engine.snapToTarget()
                    else {
                        val delta = previous?.let { (frame - it).coerceIn(0L, 64_000_000L) } ?: 0L
                        var remaining = (delta / scale.toDouble()).toLong().coerceIn(0L, 240_000_000L)
                        // Upstream clamps physics steps to 40 ms. Substep after stalls or with
                        // reduced duration scale so pending-wave time and physics stay aligned.
                        while (remaining > 0 && engine.isRunning) {
                            val step = remaining.coerceAtMost(40_000_000L)
                            time += step
                            engine.step(step / 1_000_000_000f)
                            remaining -= step
                        }
                    }
                    previous = frame
                    if (++framesSincePrune >= 8) {
                        framesSincePrune = 0
                        prune()
                    }
                    invalidateDraw()
                }
            }
            prune()
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        val layout = transition.latest
        val scale = coroutineScope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        if (scale <= 0f || !scale.isFinite()) {
            if (last != null || engine.isRunning) reset()
            drawContent()
            return
        }
        val hardwareCanvas = Build.VERSION.SDK_INT >= 31 && drawContext.canvas.nativeCanvas.isHardwareAccelerated
        val previous = last.takeUnless { engine.isRunning }
        if (layout == null || !sync(layout, hardwareCanvas) || !engine.isRunning) { drawContent(); return }
        if (!hardwareCanvas && rasters.values.any { it.bitmap == null }) {
            engine.snapToTarget(); prune(); drawContent(); return
        }
        val resolved = if (color.isSpecified) color else layout.layoutInput.style.color
        if (!resolved.isSpecified) { engine.snapToTarget(); prune(); drawContent(); return }
        startFrames()
        if (previous != null) {
            // The first frame still belongs to the source line. Do not mix in destination slices.
            drawIntoCanvas { previous.multiParagraph.paint(it, color = resolved) }
            return
        }
        val samples = engine.samples()
        val tint = resolved.toArgb()
        drawIntoCanvas { compose ->
            val canvas = compose.nativeCanvas
            val renderer = if (Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated) {
                hardware ?: HardwareRenderer().also { hardware = it }
            } else null
            renderer?.beginFrame()
            val initialRaster = rasters[initialRasterId]
            for (role in NumericRollEngine.GlyphRole.entries) {
                for (sample in samples) {
                    if (sample.role != role || sample.alpha <= .004f) continue
                    val x = anchor + sample.x
                    val initialSlice = if (sample.stable) initialRaster?.slices?.get(sample.key) else null
                    // A fixed column should keep its original glyph pixels across retargets.
                    val staysInPlace = initialSlice != null && initialSlice.text == sample.ch &&
                        abs(x - initialSlice.centreX) < .5f
                    val rasterId = if (staysInPlace) initialRasterId else sample.rasterId
                    val raster = rasters[rasterId] ?: continue
                    val slice = raster.slices[sample.key] ?: continue
                    val stableX = if (staysInPlace) slice.centreX else x
                    if (renderer != null) renderer.draw(canvas, sample, rasterId, raster, slice, stableX, baseline, tint)
                    else drawBitmap(canvas, sample, raster, slice, stableX, tint)
                }
            }
            renderer?.endFrame()
        }
    }

    private fun drawBitmap(canvas: Canvas, sample: NumericRollEngine.GlyphSample, raster: Raster, slice: Slice, x: Float, tint: Int) {
        val y = baseline + sample.offsetY
        val left = x - slice.anchorX; val top = y - raster.baseline
        destination.set(left, top, left + slice.source.width(), top + slice.source.height())
        paint.alpha = (sample.alpha * 255).roundToInt().coerceIn(0, 255)
        if (softwareTint != tint) {
            softwareTint = tint
            softwareFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
        }
        paint.colorFilter = softwareFilter
        // Hardware Canvas below API 31 does not reliably support BlurMaskFilter on bitmaps.
        val bucket = blurBucket(sample.blurLengthPx)
        paint.maskFilter = if (!canvas.isHardwareAccelerated && bucket > 0) masks.getOrPut(bucket) {
            BlurMaskFilter(bucket / 8f, BlurMaskFilter.Blur.NORMAL)
        } else null
        canvas.save()
        canvas.scale(sample.scaleX, sample.scaleY, x, y + raster.opticalCentre)
        canvas.drawBitmap(raster.bitmap!!, slice.source, destination, paint)
        canvas.restore()
        paint.maskFilter = null
    }
}

private fun blurBucket(length: Float): Int = if (length < .75f) 0 else (length * .5f * 8f).roundToInt().coerceIn(1, 480)

@TargetApi(31)
private class HardwareRenderer {
    private class CachedNode(val node: RenderNode, var used: Long, var rasterId: Int = -1, var blur: Int = -1)
    private val nodes = SparseArray<CachedNode>()
    private val effects = BoundedCache<Int, RenderEffect>(64)
    private var frame = 0L
    val size: Int get() = nodes.size()
    var created = 0
        private set
    fun beginFrame() { frame++ }
    fun endFrame() {
        if (frame % 8L != 0L) return
        for (i in nodes.size() - 1 downTo 0) {
            val cached = nodes.valueAt(i)
            if (cached.used != frame) {
                cached.node.discardDisplayList()
                nodes.removeAt(i)
            }
        }
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val destination = RectF()
    private var tint: Int? = null
    fun clear() {
        for (i in 0 until nodes.size()) nodes.valueAt(i).node.discardDisplayList()
        nodes.clear(); effects.clear()
    }
    fun retain(ids: Set<Int>) {
        for (i in nodes.size() - 1 downTo 0) {
            val cached = nodes.valueAt(i)
            if (cached.rasterId !in ids) {
                cached.node.discardDisplayList()
                nodes.removeAt(i)
            }
        }
    }
    fun draw(canvas: Canvas, s: NumericRollEngine.GlyphSample, rasterId: Int, r: Raster, slice: Slice, x: Float, baseline: Float, tint: Int) {
        val margin = ceil(r.lineHeight * .8f).toInt()
        // The paragraph bitmap already contains vertical blur bleed; do not add it twice.
        val w = slice.source.width() + 2 * margin; val h = slice.source.height()
        val left = x - slice.anchorX - margin; val top = baseline - r.baseline
        val bx = floor(left).toInt(); val by = floor(top).toInt()
        // Entries keep their identity when an unchanged glyph binds to a newer paragraph raster.
        // Re-record that node instead of allocating another RenderNode for every target update.
        val cached = nodes[s.renderId] ?: run {
            created++
            val renderNode = RenderNode("numeric-glyph").apply {
                setHasOverlappingRendering(false)
            }
            CachedNode(renderNode, frame).also { nodes.put(s.renderId, it) }
        }
        cached.used = frame
        val node = cached.node
        node.setPosition(bx, by, bx + w, by + h)
        if (cached.rasterId != rasterId || !node.hasDisplayList()) {
            cached.rasterId = rasterId
            if (this.tint != tint) {
                this.tint = tint
                paint.colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
            }
            val recording = node.beginRecording()
            destination.set(margin.toFloat(), 0f, (w-margin).toFloat(), h.toFloat())
            val paragraph = r.paragraph
            if (paragraph != null) {
                recording.save()
                recording.clipRect(destination)
                recording.translate(margin - slice.source.left.toFloat(), -slice.source.top.toFloat())
                recording.drawRenderNode(paragraph.node(tint))
                recording.restore()
            } else recording.drawBitmap(r.bitmap!!, slice.source, destination, paint)
            node.endRecording()
        }
        node.pivotX = margin + slice.anchorX
        node.pivotY = r.baseline + r.opticalCentre
        node.translationX = left - bx
        node.translationY = top - by + s.offsetY
        node.scaleX = s.scaleX; node.scaleY = s.scaleY
        node.alpha = s.alpha.coerceIn(0f, 1f)
        val bucket = blurBucket(s.blurLengthPx)
        if (cached.blur != bucket) {
            cached.blur = bucket
            node.setRenderEffect(if (bucket == 0) null else effects.getOrPut(bucket) {
                RenderEffect.createBlurEffect(bucket / 8f, bucket / 8f, Shader.TileMode.DECAL)
            })
        }
        canvas.drawRenderNode(node)
    }
}
