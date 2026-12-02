package com.numerictext

import org.junit.Assert.*
import org.junit.Test

/** Integration contract: the unmodified original engine must accept Compose-produced geometry. */
class ComposeEngineSmokeTest {
    private fun slots(text: String): List<KeyedSlot> = TransitionLogic.layoutKeyedSlots(
        text, ',', '.', '-', TextLineGeometry(text, text.length * 10f,
            FloatArray(text.length + 1) { it * 10f }, null, 0f)
    )

    @Test fun retargetAndSettle() {
        var clock = 0L
        val engine = NumericRollEngine().apply { clockNanos = { clock } }
        engine.setAlignMode(NumericRollEngine.ALIGN_LEFT)
        engine.reset(slots("99"), "99", 32f, 1, 16f)
        engine.setTarget(slots("100"), "100", 1, 32f, 320L, 2, 16f)
        repeat(8) { clock += 16_666_667L; engine.step(1f / 60f) }
        assertTrue(engine.samples().isNotEmpty())
        engine.setTarget(slots("98"), "98", -1, 32f, 320L, 3, 16f)
        repeat(240) { clock += 16_666_667L; engine.step(1f / 60f) }
        engine.snapToTarget()
        assertEquals("98", engine.targetText)
        assertFalse(engine.isRunning)
        assertTrue(engine.samples().all { it.x.isFinite() && it.alpha.isFinite() })
        assertTrue(engine.referencedRasterIds().contains(3))
    }
    @Test fun aggressiveRetargetsRemainFiniteAndSettleToLatest() {
        var clock = 0L
        val engine = NumericRollEngine().apply { clockNanos = { clock } }
        engine.reset(slots("0"), "0", 32f, 1, 16f)
        val values = listOf("999", "1,000", "-9,999.99", "0.01", "123456789", "0")
        var target = "0"
        repeat(600) { i ->
            target = values[i % values.size]
            if (engine.referencedRasterIds().size >= 24) engine.snapToTarget()
            engine.setTarget(slots(target), target, if (i % 2 == 0) 1 else -1, 32f, 320L, i + 2, 16f)
            clock += 8_333_333L
            engine.step(1f / 120f)
            assertTrue(engine.samples().all { it.x.isFinite() && it.offsetY.isFinite() &&
                it.alpha.isFinite() && it.scaleX.isFinite() && it.blurLengthPx.isFinite() })
            assertTrue(engine.referencedRasterIds().size <= 24)
        }
        repeat(600) { clock += 8_333_333L; engine.step(1f / 120f) }
        assertFalse("Engine should settle after input stops", engine.isRunning)
        assertEquals(target, engine.targetText)
    }
}
