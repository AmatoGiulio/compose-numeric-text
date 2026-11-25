package dev.numerictext.sample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.numerictext.compose.Text
import com.numerictext.compose.animateNumericText
import com.numerictext.compose.rememberNumericTextTransition
import java.text.NumberFormat
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { Demo() } } }
    }
}

@Composable
private fun Demo() {
    var cents by remember { mutableLongStateOf(99_999L) }
    var running by remember { mutableStateOf(false) }
    val formatter = remember { NumberFormat.getCurrencyInstance(Locale.getDefault(Locale.Category.FORMAT)) }
    val value = formatter.format(cents / 100.0)
    LaunchedEffect(running) {
        while (running) { delay(80); cents += Random.nextLong(-2500L, 3000L) }
    }
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        MaterialText("NUMERIC TEXT / COMPOSE", style = MaterialTheme.typography.labelMedium)
        Text(
            text = value,
            modifier = Modifier.fillMaxWidth().animateNumericText(),
            style = MaterialTheme.typography.displayMedium,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { cents -= 100 }) { MaterialText("−1") }
            OutlinedButton(onClick = { cents += 100 }) { MaterialText("+1") }
            Button(onClick = { cents = Random.nextLong(-100_000, 1_000_000) }) { MaterialText("Random") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { cents = 99_999 }) { MaterialText("999.99") }
            OutlinedButton(onClick = { cents = 100_000 }) { MaterialText("1000.00") }
        }
        Button(onClick = { running = !running }) { MaterialText(if (running) "Stop" else "Stress test / 80ms") }
        // The alternative explicit bridge works with unmodified Material3 Text.
        val transition = rememberNumericTextTransition()
        MaterialText(
            text = value,
            modifier = Modifier.animateNumericText(transition, MaterialTheme.colorScheme.onSurface),
            onTextLayout = transition::onTextLayout,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
        )
    }
}
