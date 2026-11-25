package com.numerictext.compose

import com.numerictext.KeyedSlot
import com.numerictext.TokenKind

/** A new column/affix topology must not pile up over an unfinished structural roll. */
internal fun sameNumericStructure(a: List<KeyedSlot>, b: List<KeyedSlot>): Boolean =
    a.size == b.size && a.indices.all { i ->
        val old = a[i]; val next = b[i]
        old.key == next.key && old.semanticKind == next.semanticKind &&
            (old.semanticKind == TokenKind.DIGIT || old.char == next.char)
    }

/** Prevent a perpetually retargeted text from retaining an unbounded queue of old bitmaps. */
internal object RenderBudget {
    const val MAX_RASTERS = 24
    const val MAX_BYTES = 32L * 1024 * 1024
    const val MAX_CODE_POINTS = 96

    fun shouldDefer(retainedCount: Int, retainedBytes: Long, incomingBytes: Long): Boolean =
        retainedCount >= MAX_RASTERS || incomingBytes > MAX_BYTES ||
            retainedBytes > MAX_BYTES - incomingBytes
}

/** Access-order cache: blur radii are quantized, but not every historical bucket stays alive. */
internal class BoundedCache<K, V>(private val limit: Int) :
    LinkedHashMap<K, V>(limit, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > limit
}
