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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.numerictext.compose.Text
import com.numerictext.compose.animateNumericText
import java.util.Locale
import kotlinx.coroutines.delay

/** Repeatable, preformatted workload; interval 0 is the resting baseline. */
@Composable
internal fun StressScene(intervalMs: Long, count: Int, native: Boolean, structural: Boolean = false) {
    var tick by remember { mutableIntStateOf(0) }
    val values = remember(structural) {
        if (structural) listOf("999", "1,000", "1", "-9,999.99", "$0.01", "$123,456.78", "(USD 12.00)", "0")
        else listOf("1,234.56", "1,235.56", "1,234.56", "1,233.56")
    }
    LaunchedEffect(intervalMs) {
        if (intervalMs > 0) while (true) {
            delay(intervalMs.coerceAtLeast(8))
            tick++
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
