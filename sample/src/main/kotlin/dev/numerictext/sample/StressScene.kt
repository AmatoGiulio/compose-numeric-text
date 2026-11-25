package dev.numerictext.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.numerictext.compose.Text
import com.numerictext.compose.animateNumericText
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Repeatable, preformatted workload; interval 0 is the resting baseline. */
@Composable
internal fun StressScene(intervalMs: Long, count: Int, native: Boolean, structural: Boolean, updates: AtomicLong) {
    var tick by remember { mutableIntStateOf(0) }
    val values = remember(structural) {
        if (structural) listOf("999", "1,000", "1", "-9,999.99", "$0.01", "$123,456.78", "(USD 12.00)", "0")
        else List(10_000) { offset ->
            val cents = 123_400 + offset
            val whole = cents / 100
            "${whole / 1000},${(whole % 1000).toString().padStart(3, '0')}.${(cents % 100).toString().padStart(2, '0')}"
        }.also {
            check(it.first() == "1,234.00" && it[99] == "1,234.99" && it[100] == "1,235.00" && it.last() == "1,333.99")
        }
    }
    LaunchedEffect(intervalMs) {
        // Keep the input producer independent from main-thread draw cost, like a real data feed.
        if (intervalMs > 0) withContext(Dispatchers.Default) {
            while (true) {
                delay(intervalMs.coerceAtLeast(8))
                Snapshot.withMutableSnapshot { tick++ }
                updates.incrementAndGet()
            }
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MaterialText("${if (native) "Native" else "Numeric"} / ${intervalMs}ms / $count texts")
        repeat(count) { i ->
            val value = values[(tick + i) % values.size]
            if (native) MaterialText(value, Modifier.fillMaxWidth(), fontSize = 24.sp,
                textAlign = TextAlign.Center, maxLines = 1)
            else Text(value, Modifier.fillMaxWidth().animateNumericText(locale = Locale.US),
                fontSize = 24.sp, textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}
