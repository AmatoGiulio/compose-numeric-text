package com.numerictext

import com.numerictext.compose.BoundedCache
import com.numerictext.compose.RenderBudget
import com.numerictext.compose.sameNumericStructure
import org.junit.Assert.*
import org.junit.Test

class RenderBudgetTest {
    private fun slots(text: String) = TransitionLogic.layoutKeyedSlots(text, ',', '.', '-',
        TextLineGeometry(text, text.length.toFloat(), FloatArray(text.length + 1) { it.toFloat() }, null, 0f))

    @Test fun structuralPressureIncludesColumnsSignsAndAffixReplacement() {
        assertTrue(sameNumericStructure(slots("123.45"), slots("987.65")))
        assertFalse(sameNumericStructure(slots("999"), slots("1000")))
        assertFalse(sameNumericStructure(slots("1000"), slots("1")))
        assertFalse(sameNumericStructure(slots("$1.00"), slots("-\$1.00")))
        assertFalse(sameNumericStructure(slots("USD 1.00"), slots("EUR 1.00")))
    }
    @Test fun countAndByteBoundaries() {
        assertFalse(RenderBudget.shouldDefer(23, 1024, 1024))
        assertTrue(RenderBudget.shouldDefer(24, 1024, 1024))
        assertFalse(RenderBudget.shouldDefer(1, RenderBudget.MAX_BYTES - 1, 1))
        assertTrue(RenderBudget.shouldDefer(1, RenderBudget.MAX_BYTES - 1, 2))
        assertTrue(RenderBudget.shouldDefer(0, 0, RenderBudget.MAX_BYTES + 1))
    }
    @Test fun leastRecentlyUsedBucketIsEvicted() {
        val cache = BoundedCache<Int, String>(2)
        cache[1] = "one"; cache[2] = "two"
        assertEquals("one", cache[1])
        cache[3] = "three"
        assertEquals(setOf(1, 3), cache.keys)
    }
}
