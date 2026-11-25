package com.numerictext

import com.numerictext.compose.RenderBudget
import com.numerictext.compose.sameNumericStructure
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Simulated frame clocks; these are correctness tests, not device performance measurements. */
@RunWith(Parameterized::class)
class RefreshRateStressTest(private val hz: Int, private val intervalMs: Int) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}Hz/{1}ms")
        fun cases() = listOf(60, 90, 120).flatMap { hz ->
            listOf(8, 16, 33, 80).map { arrayOf(hz, it) }
        }
    }

    private fun slots(text: String) = TransitionLogic.layoutKeyedSlots(text, ',', '.', '-',
        TextLineGeometry(text, text.length * 10f, FloatArray(text.length + 1) { it * 10f }, null, 0f))

    @Test fun sustainedReversalsCoalesceWithoutSnappingAndEventuallyReachLatest() {
        var clock = 0L
        val engine = NumericRollEngine().apply { clockNanos = { clock } }
        val rasters = mutableSetOf(1)
        engine.reset(slots("999"), "999", 32f, 1, 16f)
        val dt = 1_000_000_000L / hz
        val values = listOf("999", "1000", "1", "-9,999.99", "0", "12345678901234567890", "$1.00", "(USD 2.00)")
        var latest = "999"
        var nextUpdate = 0L
        var updates = 0
        var nextId = 2
        var currentSlots = slots("999")
        var structuralInFlight = false
        var deferred = false
        repeat(hz * 60) {
            while (clock >= nextUpdate) {
                latest = values[updates++ % values.size]
                nextUpdate += intervalMs * 1_000_000L
            }
            rasters.retainAll(engine.referencedRasterIds())
            if (!engine.isRunning) { structuralInFlight = false; deferred = false }
            if (latest != engine.targetText && !RenderBudget.shouldDefer(rasters.size, 0, 0)) {
                val incoming = slots(latest)
                val changed = !sameNumericStructure(currentSlots, incoming)
                if (engine.isRunning && structuralInFlight && (changed || deferred)) deferred = true
                else {
                    engine.setTarget(incoming, latest, if (updates % 2 == 0) 1 else -1, 32f, 320, nextId, 16f)
                    currentSlots = incoming
                    structuralInFlight = structuralInFlight || changed
                    rasters.add(nextId++)
                }
            }
            clock += dt
            engine.step(dt / 1_000_000_000f)
            assertTrue(rasters.size <= RenderBudget.MAX_RASTERS)
            assertTrue(engine.samples().all { s ->
                s.rasterId in rasters && s.x.isFinite() && s.offsetY.isFinite() &&
                    s.alpha.isFinite() && s.scaleX.isFinite() && s.scaleY.isFinite() && s.blurLengthPx.isFinite()
            })
        }
        // Drain pressure, then deliver the latest coalesced request.
        repeat(hz * 15) {
            rasters.retainAll(engine.referencedRasterIds())
            if (engine.targetText != latest && !RenderBudget.shouldDefer(rasters.size, 0, 0)) {
                engine.setTarget(slots(latest), latest, 1, 32f, 320, nextId, 16f)
                rasters.add(nextId++)
            }
            clock += dt
            engine.step(dt / 1_000_000_000f)
        }
        assertEquals(latest, engine.targetText)
        assertFalse(engine.isRunning)
        assertEquals(1, engine.referencedRasterIds().size)
    }
}
