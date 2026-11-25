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
}
