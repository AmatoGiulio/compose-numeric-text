package com.numerictext.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.toPixelMap
import java.util.Locale
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class NumericTextNodeTest {
    private val motion = object : MotionDurationScale { override var scaleFactor = 1f }
    @get:Rule val rule = createComposeRule(effectContext = motion)

    private class Probe(
        val transition: NumericTextTransition,
        val tint: Color = Color.Black,
        val responsive: Boolean = false,
        val animateInitial: Boolean = false,
    ) : ModifierNodeElement<NumericTextNode>() {
        lateinit var node: NumericTextNode
        override fun create() = NumericTextNode(transition, tint, Locale.US, null, responsive, animateInitial).also { node = it }
        override fun update(node: NumericTextNode) = node.update(transition, tint, Locale.US, null, responsive, animateInitial)
        override fun InspectorInfo.inspectableProperties() { name = "probe" }
        override fun equals(other: Any?) = this === other
        override fun hashCode() = System.identityHashCode(this)
    }

    private fun frame() {
        rule.mainClock.advanceTimeByFrame()
        // Compose's test clock runs composition/measure; Android draw must finish as well.
        rule.waitForIdle()
    }

    @Test fun restingTextAllocatesNoRasterAndFramesDoNotRecompose() {
        val value = mutableStateOf("999")
        val probe = Probe(NumericTextTransition())
        var compositions = 0
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SideEffect { compositions++ }
            MaterialText(value.value, Modifier.width(280.dp).then(probe).testTag("value"),
                onTextLayout = probe.transition::onTextLayout, fontSize = 36.sp)
        }
        frame()
        // Cold Android windows can finish measurement before their first draw. The source
        // must actually be drawn before this test requests a transition away from it.
        rule.waitUntil(timeoutMillis = 5000) {
            var drawn = false
            rule.runOnUiThread { drawn = probe.node.hasDrawnLayout }
            drawn
        }
        rule.runOnIdle {
            assertEquals(0, probe.node.rasterCount)
            assertFalse(probe.node.hasFrameJob)
            value.value = "1000"
        }
        frame()
        rule.runOnIdle {
            assertTrue(probe.node.isAnimating)
            assertTrue(probe.node.rasterCount >= 2)
            if (android.os.Build.VERSION.SDK_INT >= 31) assertEquals(0, probe.node.bitmapCount)
            else assertTrue(probe.node.bitmapCount >= 2)
        }
        val afterTarget = compositions
        repeat(12) { frame() }
        assertEquals(afterTarget, compositions)
        rule.onNodeWithTag("value").assertTextEquals("1000")
        rule.mainClock.advanceTimeBy(6000)
        rule.waitForIdle()
        rule.runOnIdle {
            assertFalse(probe.node.isAnimating)
            assertFalse(probe.node.hasFrameJob)
            assertEquals(0, probe.node.rasterCount)
            assertEquals(0, probe.node.renderNodeCount)
        }
    }

    @Test fun detachAndReuseReleaseHistoryAndRestartFromNativeText() {
        val value = mutableStateOf("123")
        val visible = mutableStateOf(true)
        val probe = Probe(NumericTextTransition())
        rule.mainClock.autoAdvance = false
        rule.setContent {
            if (visible.value) MaterialText(value.value, Modifier.then(probe),
                onTextLayout = probe.transition::onTextLayout, fontSize = 36.sp)
        }
        frame()
        rule.runOnIdle { value.value = "456" }
        frame()
        rule.runOnIdle {
            assertTrue(probe.node.isAnimating)
            probe.node.onReset()
            assertEquals("", probe.node.targetText)
            assertEquals(0, probe.node.rasterCount)
            assertEquals(0, probe.node.renderNodeCount)
            assertFalse(probe.node.hasFrameJob)
            probe.node.invalidateDraw()
        }
        frame()
        rule.runOnIdle {
            assertFalse(probe.node.isAnimating)
            value.value = "789"
        }
        frame()
        val detached = probe.node
        rule.runOnIdle { visible.value = false }
        frame()
        rule.runOnIdle {
            assertFalse(detached.isAttached)
            assertFalse(detached.isAnimating)
            assertFalse(detached.hasFrameJob)
            assertEquals(0, detached.rasterCount)
            assertNull(probe.transition.listener)
            visible.value = true
        }
        frame()
        rule.runOnIdle { assertEquals(0, probe.node.rasterCount) }
    }

    @Test fun realShapingAndStructuralRetargetsRemainBoundedAndSettle() {
        val value = mutableStateOf("999")
        val values = listOf("1000", "1", "-0.01", "($1,234.50)", "USD 0.00", "12.00%",
            "\u061c-١٬٢٣٤٫٥٠ ج.م.", "𝟙𝟚𝟛", "1\u202f234,50 €", "99999999999999999999")
        val probes = List(8) { Probe(NumericTextTransition()) }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            Column {
                probes.forEachIndexed { i, probe ->
                    val font = remember(i) { listOf(FontFamily.Default, FontFamily.Serif, FontFamily.Monospace)[i % 3] }
                    MaterialText(value.value, Modifier.width(320.dp).then(probe),
                        onTextLayout = probe.transition::onTextLayout,
                        style = TextStyle(fontSize = 18.sp, fontFamily = font,
                            fontFeatureSettings = if (i % 2 == 0) "tnum" else "kern, liga",
                            textAlign = listOf(TextAlign.Start, TextAlign.Center, TextAlign.End)[i % 3]), maxLines = 1)
                }
            }
        }
        frame()
        repeat(120) { i ->
            rule.runOnIdle { value.value = values[i % values.size] }
            frame()
            rule.runOnIdle {
                probes.forEach {
                    assertTrue(it.node.rasterCount <= RenderBudget.MAX_RASTERS)
                    assertTrue(it.node.rasterBytes <= RenderBudget.MAX_BYTES)
                }
            }
        }
        // Deferred input is delivered by draw. Advance both clocks, including Android draws,
        // rather than advancing 12 seconds of physics before allowing one platform draw.
        repeat(300) { frame() }
        rule.runOnIdle {
            probes.forEach {
                assertFalse(it.node.isAnimating)
                assertEquals(0, it.node.rasterCount)
                assertEquals(0, it.node.renderNodeCount)
            }
        }
        // Unsupported shaped layouts intentionally reset the engine and draw native content.
        rule.onAllNodesWithText(values.last()).assertCountEquals(probes.size)
    }

    @Test fun disabledMotionNeverRasterizesAndChangingScaleStopsAnActiveRoll() {
        val value = mutableStateOf("999")
        val probe = Probe(NumericTextTransition())
        motion.scaleFactor = 0f
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MaterialText(value.value, Modifier.then(probe).testTag("value"),
                onTextLayout = probe.transition::onTextLayout, fontSize = 36.sp)
        }
        frame()
        repeat(8) { i ->
            rule.runOnIdle { value.value = (1000 + i).toString() }
            frame()
            rule.runOnIdle {
                assertFalse(probe.node.hasFrameJob)
                assertEquals(0, probe.node.rasterCount)
            }
        }
        rule.runOnIdle { motion.scaleFactor = 1f; probe.node.invalidateDraw() }
        frame()
        rule.runOnIdle { value.value = "0" }
        frame()
        rule.runOnIdle { assertTrue(probe.node.isAnimating); motion.scaleFactor = 0f }
        frame()
        rule.runOnIdle {
            assertFalse(probe.node.isAnimating)
            assertEquals(0, probe.node.rasterCount)
            assertEquals(0, probe.node.renderNodeCount)
        }
        rule.onNodeWithTag("value").assertTextEquals("0")
    }

    @Test fun unsupportedLayoutsStayNativeAndRecoverOnValidInput() {
        val value = mutableStateOf("1\n2")
        val probe = Probe(NumericTextTransition())
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MaterialText(value.value, Modifier.width(120.dp).then(probe),
                onTextLayout = probe.transition::onTextLayout, fontSize = 36.sp)
        }
        frame()
        listOf("no digits", "9".repeat(97), "123456789012345678901234567890", "").forEach { text ->
            rule.runOnIdle { value.value = text }
            frame()
            rule.runOnIdle { assertFalse(probe.node.isAnimating); assertEquals(0, probe.node.rasterCount) }
        }
        rule.runOnIdle { value.value = "99" }
        frame()
        rule.runOnIdle { value.value = "1" }
        frame()
        rule.runOnIdle { assertTrue(probe.node.isAnimating) }
    }

    @Test fun adapterAtRestMatchesNativePixelsWithPaddingAndWrapContent() {
        val native = mutableStateOf(false)
        val value = mutableStateOf("999")
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val modifier = Modifier.padding(13.dp).testTag("compare")
            val style = TextStyle(fontSize = 31.sp, fontFamily = FontFamily.Serif,
                fontFeatureSettings = "kern, liga", color = Color(0x80552299))
            if (native.value) MaterialText(value.value, modifier, style = style)
            else Text(value.value, modifier.animateNumericText(), style = style)
        }
        frame()
        rule.runOnIdle { value.value = "1" }
        frame()
        rule.mainClock.advanceTimeBy(6000)
        rule.waitForIdle()
        val actual = rule.onNodeWithTag("compare").captureToImage()
        rule.runOnIdle { native.value = true }
        frame()
        val expected = rule.onNodeWithTag("compare").captureToImage()
        assertEquals(expected.width, actual.width)
        assertEquals(expected.height, actual.height)
        val a = actual.toPixelMap(); val b = expected.toPixelMap()
        for (y in 0 until actual.height) for (x in 0 until actual.width) {
            assertEquals("pixel $x,$y", b[x, y], a[x, y])
        }
    }

    @Test fun lazyColumnRecyclingDoesNotAnimateOldItems() {
        val value = mutableStateOf("99")
        val probes = mutableListOf<Probe>()
        rule.setContent {
            LazyColumn(Modifier.testTag("list")) {
                items((0 until 200).toList(), key = { it }) { index ->
                    val probe = remember(index) { Probe(NumericTextTransition()).also { probes.add(it) } }
                    MaterialText("$index ${value.value}", Modifier.padding(12.dp).then(probe),
                        onTextLayout = probe.transition::onTextLayout)
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { value.value = "1000" }
        frame()
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag("list").performScrollToIndex(150)
        rule.waitForIdle()
        rule.runOnIdle {
            assertTrue(probes.size < 200)
            probes.filter { !it.node.isAttached }.forEach {
                assertEquals(0, it.node.rasterCount)
                assertFalse(it.node.hasFrameJob)
                assertFalse(it.node.isAnimating)
            }
        }
    }

    @Test fun repeatedStructuralChangesCoalesceUntilTheCurrentRollFinishes() {
        val value = mutableStateOf("999")
        val probe = Probe(NumericTextTransition())
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MaterialText(value.value, Modifier.width(300.dp).then(probe).testTag("value"),
                onTextLayout = probe.transition::onTextLayout, fontSize = 36.sp)
        }
        frame()
        rule.runOnIdle { value.value = "1000" }
        frame()
        rule.runOnIdle { assertEquals("1000", probe.node.targetText); value.value = "-1" }
        frame()
        rule.runOnIdle {
            assertEquals("1000", probe.node.targetText)
            assertEquals(2, probe.node.rasterCount)
            value.value = "1000"
        }
        frame()
        rule.runOnIdle {
            assertEquals("Returning to the current target must preserve the trajectory", "1000", probe.node.targetText)
            assertTrue(probe.node.isAnimating)
            assertEquals(2, probe.node.rasterCount)
            value.value = "0.01"
        }
        frame()
        rule.runOnIdle { assertEquals("1000", probe.node.targetText) }
        rule.onNodeWithTag("value").assertTextEquals("0.01")
        // Draw the deferred layout after the first trajectory has finished.
        rule.mainClock.advanceTimeBy(6000)
        rule.waitForIdle()
        frame()
        rule.runOnIdle { assertEquals("0.01", probe.node.targetText) }
        rule.mainClock.advanceTimeBy(6000)
        rule.waitForIdle()
        rule.runOnIdle {
            assertFalse(probe.node.isAnimating)
            assertEquals(0, probe.node.rasterCount)
        }
    }

    @Test fun responsiveInputRetargetsOnTheNextDrawAcrossColumnAndSeparatorChanges() {
        val value = mutableStateOf("$0")
        val probe = Probe(NumericTextTransition(), responsive = true)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MaterialText(value.value, Modifier.width(300.dp).then(probe).testTag("value"),
                onTextLayout = probe.transition::onTextLayout, fontSize = 36.sp,
                fontFamily = FontFamily.Monospace, textAlign = TextAlign.End)
        }
        frame()
        rule.waitUntil(timeoutMillis = 5000) { rule.runOnUiThread { probe.node.hasDrawnLayout } }

        val inputs = listOf("$1", "$12", "$123", "$1,234", "$1,234.", "$1,234.5", "$1,234.", "$1,234", "$123")
        for (next in inputs) {
            rule.runOnIdle { value.value = next }
            frame()
            rule.runOnIdle {
                assertEquals(next, probe.node.targetText)
                assertTrue(probe.node.isAnimating)
                assertTrue(probe.node.rasterCount <= RenderBudget.MAX_RASTERS)
            }
        }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.runOnIdle {
            assertFalse(probe.node.isAnimating)
            assertEquals(0, probe.node.rasterCount)
        }
        rule.onNodeWithTag("value").assertTextEquals(inputs.last())
    }

    @Test fun optedInEntranceRollsTheFirstValueOnce() {
        val probe = Probe(NumericTextTransition(), responsive = true, animateInitial = true)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MaterialText("0.00", Modifier.then(probe).testTag("entrance"),
                fontSize = 36.sp, onTextLayout = probe.transition::onTextLayout)
        }
        frame()
        rule.waitUntil(timeoutMillis = 5000) { rule.runOnUiThread { probe.node.hasDrawnLayout } }
        rule.runOnIdle {
            assertTrue(probe.node.isAnimating)
            assertEquals("0.00", probe.node.targetText)
        }
        rule.onNodeWithTag("entrance").assertTextEquals("0.00")
        rule.mainClock.advanceTimeBy(48)
        rule.waitForIdle()
        rule.runOnIdle { assertTrue(probe.node.isWaitingForEntrance) }
        rule.mainClock.advanceTimeBy(128)
        rule.waitForIdle()
        rule.runOnIdle {
            assertFalse(probe.node.isWaitingForEntrance)
            assertTrue(probe.node.isAnimating)
        }
        rule.mainClock.advanceTimeBy(1500)
        rule.waitForIdle()
        rule.runOnIdle {
            assertFalse(probe.node.isAnimating)
            assertEquals(0, probe.node.rasterCount)
            probe.node.invalidateDraw()
        }
        frame()
        rule.runOnIdle { assertFalse(probe.node.isAnimating) }
    }

    @Test fun responsiveInputRetargetsDuringTheEntranceDelay() {
        val value = mutableStateOf("0.00")
        val probe = Probe(NumericTextTransition(), responsive = true, animateInitial = true)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MaterialText(value.value, Modifier.width(220.dp).then(probe),
                fontSize = 36.sp, onTextLayout = probe.transition::onTextLayout)
        }
        frame()
        rule.waitUntil(timeoutMillis = 5000) { rule.runOnUiThread { probe.node.hasDrawnLayout } }
        rule.runOnIdle { value.value = "2.00" }
        frame()
        rule.runOnIdle {
            assertTrue(probe.node.isAnimating)
            assertFalse(probe.node.isWaitingForEntrance)
            assertEquals("2.00", probe.node.targetText)
        }
    }

    @Test fun responsiveCurrencyChangeKeepsRollingAcrossLocales() {
        val value = mutableStateOf("$12.34")
        val probe = Probe(NumericTextTransition(), responsive = true)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MaterialText(value.value, Modifier.width(300.dp).then(probe).testTag("currency"),
                fontSize = 36.sp, onTextLayout = probe.transition::onTextLayout)
        }
        frame()
        rule.waitUntil(timeoutMillis = 5000) { rule.runOnUiThread { probe.node.hasDrawnLayout } }
        rule.runOnIdle {
            probe.node.update(probe.transition, Color.Black, Locale.ITALY, null, nextResponsive = true)
            value.value = "12,34\u00a0€"
        }
        frame()
        rule.runOnIdle {
            assertTrue(probe.node.isAnimating)
            assertEquals(value.value, probe.node.targetText)
        }
        rule.onNodeWithTag("currency").assertTextEquals(value.value)
    }

    @Test fun typographyAndFontScaleChangesResetEvenWithDeferredInput() {
        val value = mutableStateOf("999")
        val large = mutableStateOf(false)
        val fontScale = mutableStateOf(1f)
        val probe = Probe(NumericTextTransition())
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale.value)) {
                MaterialText(value.value, Modifier.width(300.dp).then(probe).testTag("value"),
                    onTextLayout = probe.transition::onTextLayout,
                    fontSize = if (large.value) 36.sp else 24.sp,
                    fontFamily = if (large.value) FontFamily.Serif else FontFamily.Default,
                    fontWeight = if (large.value) FontWeight.Bold else FontWeight.Normal)
            }
        }
        frame()
        rule.runOnIdle { value.value = "1000" }
        frame()
        rule.runOnIdle { value.value = "-1" }
        frame()
        rule.runOnIdle { assertEquals("1000", probe.node.targetText); large.value = true }
        frame()
        rule.runOnIdle { assertFalse(probe.node.isAnimating); assertEquals(0, probe.node.rasterCount) }
        rule.onNodeWithTag("value").assertTextEquals("-1")
        rule.runOnIdle { value.value = "2" }
        frame()
        rule.runOnIdle { assertTrue(probe.node.isAnimating); fontScale.value = 2f }
        frame()
        rule.runOnIdle {
            assertFalse(probe.node.isAnimating)
            assertEquals(0, probe.node.rasterCount)
            assertEquals(0, probe.node.renderNodeCount)
        }
    }

    @Test fun unchangedGlyphsReuseNodesAndRepeatedValuesReuseGeometry() {
        val value = mutableStateOf("111.11")
        val probe = Probe(NumericTextTransition())
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MaterialText(value.value, Modifier.width(300.dp).then(probe),
                onTextLayout = probe.transition::onTextLayout, fontSize = 36.sp)
        }
        frame()
        rule.runOnIdle { value.value = "111.12" }
        frame()
        repeat(12) { frame() }
        var created = 0
        rule.runOnIdle {
            assertTrue(probe.node.isAnimating)
            created = probe.node.renderNodeCreationCount
            if (android.os.Build.VERSION.SDK_INT >= 31) assertTrue(created >= 6)
            value.value = "111.13"
        }
        frame()
        repeat(8) { frame() }
        rule.runOnIdle {
            assertTrue(probe.node.isAnimating)
            assertTrue("Unchanged columns must not allocate new RenderNodes",
                probe.node.renderNodeCreationCount - created <= 2)
        }
        repeat(6) { i ->
            rule.runOnIdle { value.value = if (i % 2 == 0) "111.11" else "111.12" }
            frame()
        }
        rule.runOnIdle { assertTrue("Repeated layouts reuse shaped geometry", probe.node.geometryPreparations <= 3) }
    }

    @Test fun nativeDisplayListsPreserveStationaryGlyphPixelsAndTintDuringMotion() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 31)
        val value = mutableStateOf("111111111111.16")
        val native = mutableStateOf(false)
        val tint = Color(0x80552299)
        val probe = Probe(NumericTextTransition(), tint)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            Box(Modifier.width(320.dp).height(64.dp).background(Color.White).testTag("root")) {
                val style = TextStyle(fontSize = 24.sp, fontFamily = FontFamily.Serif, color = tint)
                if (native.value) MaterialText(value.value, style = style, maxLines = 1)
                else MaterialText(value.value, Modifier.then(probe), style = style, maxLines = 1,
                    onTextLayout = probe.transition::onTextLayout)
            }
        }
        frame()
        val root = rule.onNodeWithTag("root")
        val source = root.captureToImage().toPixelMap()
        rule.runOnIdle { value.value = "111111111111.17" }
        frame()
        val onset = root.captureToImage().toPixelMap()
        for (y in 0 until source.height) for (x in 0 until source.width) {
            assertEquals("6 to 7 must start from the complete source line at $x,$y", source[x, y], onset[x, y])
        }
        repeat(8) { frame() }
        rule.runOnIdle {
            assertTrue(probe.node.isAnimating)
            assertEquals(0, probe.node.bitmapCount)
            assertTrue(probe.node.renderNodeCount > 0)
        }
        val actual = root.captureToImage().toPixelMap()
        rule.runOnIdle { native.value = true }
        frame()
        val expected = root.captureToImage().toPixelMap()
        // Far from the changing final column and its blur, the stationary prefix stays native.
        for (y in 0 until actual.height) for (x in 0 until actual.width / 3) {
            assertEquals("stationary pixel $x,$y", expected[x, y], actual[x, y])
        }
    }

    @Test fun endAlignedAmountsKeepUnchangedDigitsStillDuringUpdatesAndCarry() {
        val value = mutableStateOf("129.90")
        val probe = Probe(NumericTextTransition())
        rule.mainClock.autoAdvance = false
        rule.setContent {
            Box(Modifier.width(280.dp).height(72.dp).background(Color.White).testTag("amount")) {
                MaterialText(value.value, Modifier.width(280.dp).then(probe), color = Color.Black,
                    fontSize = 32.sp, fontFamily = FontFamily.Monospace, maxLines = 1,
                    textAlign = TextAlign.End, onTextLayout = probe.transition::onTextLayout)
            }
        }

        fun verifyUpdate(destination: String, unchangedIndex: Int) {
            val root = rule.onNodeWithTag("amount")
            val before = root.captureToImage().toPixelMap()
            val glyph = rule.runOnIdle { probe.transition.latest!!.getBoundingBox(unchangedIndex) }
            val firstPixel = (glyph.left + glyph.width / 8).toInt()
            val lastPixel = (glyph.right - glyph.width / 8).toInt()
            fun inkCentre(image: PixelMap): Pair<Double, Double> {
                var sumX = 0L
                var sumY = 0L
                var count = 0
                for (y in 0 until image.height) for (x in firstPixel until lastPixel) {
                    // Track the glyph's solid ink independently of soft blur from adjacent columns.
                    if (image[x, y].red < .5f) {
                        sumX += x
                        sumY += y
                        count++
                    }
                }
                assertTrue("Expected visible ink in $destination", count > 0)
                return (sumX.toDouble() / count) to (sumY.toDouble() / count)
            }
            val (expectedX, expectedY) = inkCentre(before)
            fun assertStationaryDigit() {
                val (actualX, actualY) = inkCentre(root.captureToImage().toPixelMap())
                assertEquals("Horizontal position of stationary digit in $destination", expectedX, actualX, .5)
                assertEquals("Vertical position of stationary digit in $destination", expectedY, actualY, .5)
            }
            rule.runOnIdle { value.value = destination }
            frame()
            repeat(3) { sample ->
                repeat(2) { frame() }
                rule.runOnIdle { assertTrue("Animation to $destination at sample $sample", probe.node.isAnimating) }
                assertStationaryDigit()
            }
            rule.mainClock.advanceTimeBy(3000)
            rule.waitForIdle()
            rule.runOnIdle {
                assertFalse(probe.node.isAnimating)
                assertEquals(0, probe.node.rasterCount)
                assertEquals(0, probe.node.renderNodeCount)
            }
            assertStationaryDigit()
        }

        frame()
        verifyUpdate("128.90", unchangedIndex = 0)
        rule.runOnIdle { value.value = "999.90" }
        frame()
        rule.mainClock.advanceTimeBy(3000)
        rule.waitForIdle()
        verifyUpdate("1,000.90", unchangedIndex = 5)
    }

    @Test fun aKernedDigitsOverhangRollsWithTheDigitInsteadOfTheSeparator() {
        val value = mutableStateOf("0,00\u00a0€")
        val probe = Probe(NumericTextTransition(), responsive = true)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val assets = LocalContext.current.assets
            val font = remember(assets) { FontFamily(Font("kerned-wallet-digits.ttf", assets)) }
            Box(Modifier.width(320.dp).height(150.dp).background(Color.White).testTag("kerned")) {
                MaterialText(value.value, Modifier.width(320.dp).then(probe), color = Color.Black,
                    fontSize = 96.sp, fontFamily = font, maxLines = 1,
                    onTextLayout = probe.transition::onTextLayout)
            }
        }
        frame()
        val root = rule.onNodeWithTag("kerned")
        val before = root.captureToImage().toPixelMap()
        val (x, y) = rule.runOnIdle {
            val text = probe.transition.latest!!
            val size = with(text.layoutInput.density) { text.layoutInput.style.fontSize.toPx() }
            val dotX = text.getLineLeft(0) + size * .45f
            assertTrue("The dot must extend into the next advance cell", dotX > text.getBoundingBox(0).right)
            dotX.toInt() to (text.firstBaseline - size * .45f).toInt()
        }
        assertTrue("Expected solid ink from zero's right edge", before[x, y].red < .2f)
        rule.runOnIdle { value.value = "2,00\u00a0€" }
        repeat(5) { frame() }
        rule.runOnIdle { assertTrue(probe.node.isAnimating) }
        val rolling = root.captureToImage().toPixelMap()
        assertTrue("The old dot should move with the outgoing digit at $x,$y, got ${rolling[x, y].red}", rolling[x, y].red > .6f)
    }
}
