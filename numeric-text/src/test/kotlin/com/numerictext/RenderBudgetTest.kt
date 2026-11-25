package com.numerictext

import com.numerictext.compose.BoundedCache
import com.numerictext.compose.RenderBudget
import org.junit.Assert.*
import org.junit.Test

class RenderBudgetTest {
    @Test fun countAndByteBoundaries() {
        assertFalse(RenderBudget.shouldRebase(23, 1024, 1024))
        assertTrue(RenderBudget.shouldRebase(24, 1024, 1024))
        assertFalse(RenderBudget.shouldRebase(1, RenderBudget.MAX_BYTES - 1, 1))
        assertTrue(RenderBudget.shouldRebase(1, RenderBudget.MAX_BYTES - 1, 2))
        assertTrue(RenderBudget.shouldRebase(0, 0, RenderBudget.MAX_BYTES + 1))
    }
    @Test fun leastRecentlyUsedBucketIsEvicted() {
        val cache = BoundedCache<Int, String>(2)
        cache[1] = "one"; cache[2] = "two"
        assertEquals("one", cache[1])
        cache[3] = "three"
        assertEquals(setOf(1, 3), cache.keys)
    }
}
