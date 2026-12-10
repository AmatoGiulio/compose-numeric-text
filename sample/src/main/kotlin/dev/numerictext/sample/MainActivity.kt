package dev.numerictext.sample

import android.graphics.Typeface
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.numerictext.compose.Text
import com.numerictext.compose.animateNumericText
import com.numerictext.compose.rememberNumericTextTransition
import java.io.File
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.NumberFormat
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var benchmark: BenchmarkMetrics? = null
    private val benchmarkUpdates = AtomicLong()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val benchmarkInterval = intent.getLongExtra("benchmark_interval_ms", -1L).coerceIn(-1L, 60_000L)
        val benchmarkCount = intent.getIntExtra("benchmark_count", 1).coerceIn(1, 32)
        val native = intent.getBooleanExtra("benchmark_native", false)
        if (benchmarkInterval < 0) enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            if (benchmarkInterval >= 0) {
                MaterialTheme { Surface(Modifier.fillMaxSize()) {
                    StressScene(benchmarkInterval, benchmarkCount, native,
                        intent.getBooleanExtra("benchmark_structural", false), benchmarkUpdates)
                } }
            } else {
                var page by rememberSaveable { mutableStateOf(SamplePage.Calculator) }
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = page == SamplePage.Payment
                        isAppearanceLightNavigationBars = page == SamplePage.Payment
                    }
                }
                val backToCalculator = { page = SamplePage.Calculator }
                BackHandler(page != SamplePage.Calculator, onBack = backToCalculator)
                val calculatorState = rememberSaveableStateHolder()
                when (page) {
                    SamplePage.Lab -> MaterialTheme(colorScheme = darkColorScheme()) {
                        Surface(Modifier.fillMaxSize()) { Demo(onBack = backToCalculator) }
                    }
                    SamplePage.Payment -> PaymentScreen(onBack = backToCalculator)
                    SamplePage.Calculator -> calculatorState.SaveableStateProvider("calculator") {
                        CalculatorScreen(
                            onOpenPayment = { page = SamplePage.Payment },
                            onOpenLab = { page = SamplePage.Lab },
                        )
                    }
                }
            }
        }
        if (benchmarkInterval >= 0) {
            benchmark = BenchmarkMetrics(this, intent.getLongExtra("benchmark_duration_ms", 60_000L)
                .coerceIn(1000L, 600_000L), benchmarkUpdates)
        }
    }

    override fun onDestroy() {
        benchmark?.close()
        super.onDestroy()
    }
}

private enum class SamplePage { Calculator, Payment, Lab }
private enum class FormatMode { Currency, Code, Accounting, Decimal, Percent }
private enum class StressMode { Counter, Reversals, Structure, Torture }

private val locales = listOf(
    Locale.US, Locale.ITALY, Locale.FRANCE, Locale.GERMANY,
    Locale.forLanguageTag("ar-EG"), Locale.JAPAN, Locale.forLanguageTag("hi-IN"),
)
private val intervals = listOf(80L, 33L, 16L, 8L)
private val stressValues = longArrayOf(
    99_999, 100_000, -100_000, -99_999, 0, 1, -1, 999_999_999, 100_000_000,
    900_719_925_474_099L, -900_719_925_474_099L,
)
private val reversalValues = longArrayOf(123_456, 123_457, 123_456, 123_455)
private val structuralValues = longArrayOf(99_900, 100_000, 100, -100, 0, 1)

private fun formatter(locale: Locale, mode: FormatMode): NumberFormat {
    val number = when (mode) {
        FormatMode.Decimal -> NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 2; maximumFractionDigits = 2
        }
        FormatMode.Percent -> NumberFormat.getPercentInstance(locale).apply {
            minimumFractionDigits = 2; maximumFractionDigits = 2
        }
        else -> NumberFormat.getCurrencyInstance(locale)
    }
    if (number is DecimalFormat) {
        if (mode == FormatMode.Code) number.applyPattern(number.toPattern().replace("¤", "¤¤"))
        if (mode == FormatMode.Accounting) {
            number.negativePrefix = "(" + number.positivePrefix
            number.negativeSuffix = number.positiveSuffix + ")"
        }
    }
    return number
}

@Composable
internal fun FitNumber(
    text: String,
    style: TextStyle,
    reservedWidth: Dp = 0.dp,
    content: @Composable (TextStyle) -> Unit,
) {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val reservedPixels = with(LocalDensity.current) { reservedWidth.roundToPx() }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = (constraints.maxWidth - reservedPixels).coerceAtLeast(0)
        val fittedSize = remember(text, style, width, measurer) {
            fun fits(size: TextUnit): Boolean = measurer.measure(
                text, style.copy(fontSize = size), softWrap = false, maxLines = 1,
            ).size.width <= width

            if (fits(style.fontSize)) style.fontSize else {
                var low = 1
                var high = style.fontSize.value.toInt()
                while (low < high) {
                    val next = (low + high + 1) / 2
                    if (fits(next.sp)) low = next else high = next - 1
                }
                low.sp
            }
        }
        content(style.copy(fontSize = fittedSize))
    }
}

@Composable
private fun Demo(onBack: () -> Unit) {
    var cents by remember { mutableLongStateOf(99_999L) }
    var running by remember { mutableStateOf(false) }
    var stressMode by remember { mutableStateOf(StressMode.Counter) }
    var intervalIndex by remember { mutableIntStateOf(0) }
    var localeIndex by remember { mutableIntStateOf(0) }
    var mode by remember { mutableStateOf(FormatMode.Currency) }
    var fontIndex by remember { mutableIntStateOf(0) }
    var customFont by remember { mutableStateOf<FontFamily?>(null) }
    var fontStatus by remember { mutableStateOf("") }
    var sizeIndex by remember { mutableIntStateOf(1) }
    var bold by remember { mutableStateOf(false) }
    var alignIndex by remember { mutableIntStateOf(1) }
    var directionIndex by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val condensed = remember { FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL)) }
    val fonts = listOf(
        "Default" to FontFamily.Default, "Serif" to FontFamily.Serif,
        "Mono" to FontFamily.Monospace, "Condensed" to condensed,
        "Custom" to (customFont ?: FontFamily.Default),
    )
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val file = File.createTempFile("numeric-font-", ".font", context.cacheDir)
                    try {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            file.outputStream().use { output ->
                                val buffer = ByteArray(8192)
                                var total = 0L
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    total += read
                                    require(total <= 16L * 1024 * 1024) { "Font exceeds 16 MiB" }
                                    output.write(buffer, 0, read)
                                }
                            }
                        } ?: error("Cannot open font")
                        Typeface.createFromFile(file)
                    } finally { file.delete() }
                }
                customFont = FontFamily(loaded)
                fontIndex = 4
                fontStatus = "Custom font loaded"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { fontStatus = "Font could not be loaded: " + (e.message ?: "invalid file") }
        }
    }
    val locale = locales[localeIndex]
    val numberFormat = remember(locale, mode) { formatter(locale, mode) }
    val value = numberFormat.format(BigDecimal.valueOf(cents, if (mode == FormatMode.Percent) 4 else 2))
    val interval = intervals[intervalIndex]
    val size = listOf(24, 36, 56)[sizeIndex]
    val align = listOf(TextAlign.Start, TextAlign.Center, TextAlign.End)[alignIndex]
    val countsDown = listOf<Boolean?>(null, true, false)[directionIndex]
    LaunchedEffect(running, interval, stressMode) {
        var i = 0
        val random = Random(0)
        while (running) {
            delay(interval)
            cents = when (stressMode) {
                StressMode.Counter -> 123_400L + i % 10_000
                StressMode.Reversals -> reversalValues[i % reversalValues.size]
                StressMode.Structure -> structuralValues[i % structuralValues.size]
                StressMode.Torture -> if (i % 2 == 0) stressValues[(i / 2) % stressValues.size]
                    else random.nextLong(-999_999_999, 999_999_999)
            }
            i++
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onBack) { MaterialText("Back to calculator") }
        MaterialText("NUMERIC TEXT / VALIDATION LAB", style = MaterialTheme.typography.labelMedium)
        val numberStyle = LocalTextStyle.current.copy(
            fontSize = size.sp, lineHeight = TextUnit.Unspecified, textAlign = align, fontFeatureSettings = "tnum",
            fontFamily = fonts[fontIndex].second,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        )
        FitNumber(value, numberStyle) { fitted ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = value,
                    modifier = Modifier.fillMaxWidth().padding(vertical = with(LocalDensity.current) { fitted.fontSize.toDp() })
                        .animateNumericText(locale = locale, countsDown = countsDown),
                    style = fitted, softWrap = false, maxLines = 1,
                )
                MaterialText(
                    text = value, modifier = Modifier.fillMaxWidth(), style = fitted, softWrap = false, maxLines = 1,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        MaterialText("Animated / static native reference", style = MaterialTheme.typography.labelSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { cents -= 100 }) { MaterialText("−1") }
            OutlinedButton(onClick = { cents += 100 }) { MaterialText("+1") }
            Button(onClick = { cents = Random.nextLong(-999_999_999, 999_999_999) }) { MaterialText("Random") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { cents = 99_999 }) { MaterialText("999.99") }
            OutlinedButton(onClick = { cents = 100_000 }) { MaterialText("1000.00") }
            OutlinedButton(onClick = { cents = -cents }) { MaterialText("±") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { cents = 0 }) { MaterialText("Zero") }
            OutlinedButton(onClick = { cents = 1 }) { MaterialText("0.01") }
            OutlinedButton(onClick = { cents = 900_719_925_474_099L }) { MaterialText("Huge") }
        }
        HorizontalDivider()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { running = !running }) { MaterialText(if (running) "Stop" else "Stress") }
            OutlinedButton(onClick = { intervalIndex = (intervalIndex + 1) % intervals.size }) {
                MaterialText("${interval}ms")
            }
        }
        OutlinedButton(onClick = { stressMode = StressMode.entries[(stressMode.ordinal + 1) % StressMode.entries.size] }) {
            MaterialText("Scenario: ${stressMode.name}")
        }
        MaterialText(when (stressMode) {
            StressMode.Counter -> "Fixed format / increasing value"
            StressMode.Reversals -> "Fixed format / alternating direction"
            StressMode.Structure -> "Carry, shrink, sign and decimal changes"
            StressMode.Torture -> "Extreme formats and overflow / deterministic seed"
        }, style = MaterialTheme.typography.labelSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { localeIndex = (localeIndex + 1) % locales.size }) {
                MaterialText(locale.toLanguageTag())
            }
            OutlinedButton(onClick = { mode = FormatMode.entries[(mode.ordinal + 1) % FormatMode.entries.size] }) {
                MaterialText(mode.name)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { fontIndex = (fontIndex + 1) % fonts.size }) {
                MaterialText(fonts[fontIndex].first)
            }
            OutlinedButton(onClick = { fontPicker.launch(arrayOf("*/*")) }) { MaterialText("Import font") }
        }
        if (fontStatus.isNotEmpty()) MaterialText(fontStatus, style = MaterialTheme.typography.labelSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { sizeIndex = (sizeIndex + 1) % 3 }) { MaterialText("${size}sp") }
            OutlinedButton(onClick = { bold = !bold }) { MaterialText(if (bold) "Bold" else "Regular") }
            OutlinedButton(onClick = { alignIndex = (alignIndex + 1) % 3 }) {
                MaterialText(listOf("Start", "Center", "End")[alignIndex])
            }
        }
        OutlinedButton(onClick = { directionIndex = (directionIndex + 1) % 3 }) {
            MaterialText(listOf("Direction: auto", "Direction: down", "Direction: up")[directionIndex])
        }
        HorizontalDivider()
        MaterialText("Official Material3 Text / explicit bridge", style = MaterialTheme.typography.labelSmall)
        val transition = rememberNumericTextTransition()
        val bridgeStyle = MaterialTheme.typography.headlineSmall.copy(
            fontFamily = FontFamily.Monospace,
            lineHeight = TextUnit.Unspecified,
            textAlign = TextAlign.Center,
        )
        FitNumber(value, bridgeStyle) { fitted ->
            MaterialText(
                text = value,
                modifier = Modifier.fillMaxWidth().padding(vertical = with(LocalDensity.current) { fitted.fontSize.toDp() })
                    .animateNumericText(transition, MaterialTheme.colorScheme.onSurface, locale, countsDown),
                onTextLayout = transition::onTextLayout,
                style = fitted, softWrap = false, maxLines = 1,
            )
        }
    }
}
