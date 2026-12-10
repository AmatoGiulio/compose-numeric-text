@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.numerictext.sample

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.numerictext.compose.Text as NumericText
import com.numerictext.compose.animateNumericText
import java.math.BigDecimal
import java.util.Locale

// The reference viewport is 166 px wide. The keypad has 7.5 px side margins and 2.5 px gutters.
private object CalculatorTokens {
    val maxPortraitWidth = 480.dp
    val minKeySize = 48.dp
    val maxKeySize = 92.dp
    val minDisplayHeight = 232.dp
    val scientificRowHeight = 60.dp
    val expandedRowHeight = 48.dp
    val keypadTop = 3.dp
    val keypadBottom = 17.dp
    val displayCorner = 23.dp
    val displayInset = 20.dp
    val maximumResultSize = 70f
    val menuIconSize = 24.dp
    val backspaceIconSize = 25.dp
    val operatorSize = 30.sp
    const val expressionScale = .54f

    fun keypadInset(width: Dp) = width * (7.5f / 166f)
    fun keyGap(width: Dp) = width * (2.5f / 166f)
}

private val calculatorColors = darkColorScheme(
    background = Color(0xFF262724),
    onBackground = Color(0xFFF3ECDD),
    surface = Color(0xFF262724),
    onSurface = Color(0xFFF3ECDD),
    surfaceContainer = Color(0xFF37312A),
    surfaceContainerHigh = Color(0xFF171C1B),
    onSurfaceVariant = Color(0xFFD8CCB4),
    primary = Color(0xFFF7E287),
    onPrimary = Color(0xFF312900),
    secondary = Color(0xFFFAD9FC),
    onSecondary = Color(0xFF382442),
    tertiary = Color(0xFFB6AB89),
    onTertiary = Color(0xFF342F22),
)

private val keypad = listOf(
    listOf("AC", "()", "%", "÷"),
    listOf("7", "8", "9", "×"),
    listOf("4", "5", "6", "−"),
    listOf("1", "2", "3", "+"),
    listOf("0", ".", "⌫", "="),
)
private val functions = listOf("√", "π", "e", "!")
private val extraFunctions = listOf("sin", "cos", "tan", "x²", "±")
private val keyNames = mapOf(
    "AC" to "Clear all", "()" to "Parentheses", "%" to "Percent", "÷" to "Divide", "×" to "Multiply",
    "−" to "Subtract", "+" to "Add", "." to "Decimal point", "⌫" to "Backspace", "=" to "Equals",
    "√" to "Square root", "π" to "Pi", "e" to "Euler's number", "!" to "Factorial",
    "x²" to "Square", "±" to "Change sign", "sin" to "Sine", "cos" to "Cosine", "tan" to "Tangent",
)

@Composable
internal fun CalculatorScreen(onOpenPayment: () -> Unit, onOpenLab: () -> Unit) {
    var expression by rememberSaveable { mutableStateOf("5×5") }
    var answer by rememberSaveable { mutableStateOf("25") }
    var completed by rememberSaveable { mutableStateOf(true) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var countsDown by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var history by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var degrees by rememberSaveable { mutableStateOf(true) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val result = answer.toBigDecimal().calculatorNumber()

    fun updateAnswer(value: BigDecimal) {
        countsDown = value < answer.toBigDecimal()
        answer = value.toString()
    }

    fun changeAngleUnit() {
        degrees = !degrees
        error = null
        runCatching { calculate(expression, degrees) }.getOrNull()?.let(::updateAnswer)
    }

    fun applyKey(key: String) {
        error = null
        if (key == "=") {
            if (expression.isEmpty()) return
            val calculation = runCatching { calculate(expression, degrees) }
            val value = calculation.getOrNull()
            if (value == null) {
                error = if (calculation.exceptionOrNull() is ArithmeticException) "Math error" else "Incomplete expression"
                return
            }
            val entry = "$expression = ${value.calculatorNumber()}"
            history = ArrayList((listOf(entry) + history.filterNot { it == entry }).take(24))
            updateAnswer(value)
            completed = true
            return
        }

        val startingExpression = if (completed && key in listOf("+", "−", "×", "÷", "%", "!", "√", "sin", "cos", "tan", "x²", "±")) {
            answer.replace('-', '−')
        } else expression
        val next = editCalculation(startingExpression, key, completed)
        completed = false
        expression = next
        val updated = if (next.isEmpty()) "0".toBigDecimal() else runCatching { calculate(next, degrees) }.getOrNull()
        updated?.let(::updateAnswer)
    }

    MaterialExpressiveTheme(colorScheme = calculatorColors) {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)) { insets ->
            Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
                BoxWithConstraints(Modifier.widthIn(max = 920.dp).fillMaxSize()) {
                    if (maxWidth > 560.dp && maxHeight < 560.dp) {
                        val height = ((maxHeight - 110.dp) / 5).coerceIn(48.dp, 72.dp)
                        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CalculatorDisplay(
                                expression, error ?: result, error != null, countsDown, degrees,
                                ::changeAngleUnit, { showHistory = true }, onOpenPayment, onOpenLab,
                                Modifier.weight(1f).fillMaxHeight(),
                            )
                            Column(Modifier.weight(1f).statusBarsPadding().verticalScroll(rememberScrollState()).padding(10.dp)) {
                                CalculatorKeypad(height, 6.dp, expanded, { expanded = !expanded }, ::applyKey)
                            }
                        }
                    } else {
                        val keypadWidth = minOf(maxWidth, CalculatorTokens.maxPortraitWidth)
                        val inset = CalculatorTokens.keypadInset(keypadWidth)
                        val gap = CalculatorTokens.keyGap(keypadWidth)
                        val expandedHeight = if (expanded) CalculatorTokens.expandedRowHeight + gap else 0.dp
                        val keyWidth = (keypadWidth - inset * 2 - gap * 3) / 4
                        val fixedHeight = CalculatorTokens.minDisplayHeight + CalculatorTokens.scientificRowHeight +
                            CalculatorTokens.keypadTop + CalculatorTokens.keypadBottom + gap * keypad.size + expandedHeight
                        val height = minOf(
                            (maxHeight - fixedHeight) / keypad.size,
                            keyWidth, CalculatorTokens.maxKeySize,
                        ).coerceAtLeast(CalculatorTokens.minKeySize)
                        Column(Modifier.widthIn(max = keypadWidth).fillMaxSize().align(Alignment.TopCenter)) {
                            CalculatorDisplay(
                                expression, error ?: result, error != null, countsDown, degrees,
                                ::changeAngleUnit, { showHistory = true }, onOpenPayment, onOpenLab,
                                Modifier.weight(1f).fillMaxWidth(),
                            )
                            Box(Modifier.padding(start = inset, end = inset, top = CalculatorTokens.keypadTop, bottom = CalculatorTokens.keypadBottom)) {
                                CalculatorKeypad(height, gap, expanded, { expanded = !expanded }, ::applyKey)
                            }
                        }
                    }
                }
            }
        }

        if (showHistory) {
            ModalBottomSheet(
                onDismissRequest = { showHistory = false },
                dragHandle = { BottomSheetDefaults.DragHandle() },
            ) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text("History", style = MaterialTheme.typography.headlineSmall)
                    if (history.isEmpty()) Text("Completed calculations will appear here.")
                    else history.forEach { Text(it, style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }
}

@Composable
private fun CalculatorDisplay(
    expression: String,
    result: String,
    error: Boolean,
    countsDown: Boolean?,
    degrees: Boolean,
    onAngleUnit: () -> Unit,
    onHistory: () -> Unit,
    onOpenPayment: () -> Unit,
    onOpenLab: () -> Unit,
    modifier: Modifier,
) {
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    val ink = MaterialTheme.colorScheme
    val displayCorner = CalculatorTokens.displayCorner
    Surface(modifier, shape = RoundedCornerShape(bottomStart = displayCorner, bottomEnd = displayCorner), color = ink.surfaceContainer) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onAngleUnit) {
                    Text(if (degrees) "DEG" else "RAD", color = ink.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.semantics { contentDescription = "More options" }) {
                        Icon(
                            painterResource(R.drawable.ic_calculator_menu), contentDescription = null,
                            modifier = Modifier.size(CalculatorTokens.menuIconSize),
                        )
                    }
                    DropdownMenuPopup(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuGroup(shapes = MenuDefaults.groupShapes(), containerColor = ink.surfaceContainerHigh) {
                            DropdownMenuItem(
                                text = { Text("History") }, shape = MenuDefaults.itemShape(0, 3).shape,
                                onClick = { menuOpen = false; onHistory() },
                            )
                            DropdownMenuItem(
                                text = { Text("Payment") }, shape = MenuDefaults.itemShape(1, 3).shape,
                                onClick = { menuOpen = false; onOpenPayment() },
                            )
                            DropdownMenuItem(
                                text = { Text("Lab") }, shape = MenuDefaults.itemShape(2, 3).shape,
                                onClick = { menuOpen = false; onOpenLab() },
                            )
                        }
                    }
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = CalculatorTokens.displayInset), contentAlignment = Alignment.Center) {
                val expressionInset = 2.dp
                val resultInset = if (maxHeight < 100.dp) 5.dp else 8.dp
                val available = maxHeight - (expressionInset + resultInset) * 2
                val resultSize = with(LocalDensity.current) {
                    // Budget for both lines' font metrics so the numeric layout stays eligible for rolling.
                    (available.toSp().value / 2f).coerceIn(18f, CalculatorTokens.maximumResultSize)
                }
                val resultStyle = MaterialTheme.typography.displayLarge.copy(
                    fontSize = if (error) 20.sp else resultSize.sp,
                    letterSpacing = (-.026f).em, lineHeight = TextUnit.Unspecified,
                    fontFeatureSettings = "tnum", textAlign = TextAlign.End, textDirection = TextDirection.Ltr,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                )
                FitNumber(result, resultStyle, reservedWidth = 6.dp) { fittedResult ->
                    val formula = expression.ifEmpty { "0" }
                    val expressionSize = if (error) resultSize else fittedResult.fontSize.value
                    val expressionStyle = resultStyle.copy(fontSize = (expressionSize * CalculatorTokens.expressionScale).sp)
                    Column(Modifier.fillMaxWidth()) {
                        FitNumber(formula, expressionStyle, reservedWidth = 6.dp) { fittedExpression ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    formula, Modifier.weight(1f).padding(vertical = expressionInset),
                                    style = fittedExpression, color = ink.onSurfaceVariant, maxLines = 1, softWrap = false,
                                )
                                val caretHeight = with(LocalDensity.current) { (fittedExpression.fontSize.value * .82f).sp.toDp() }
                                VerticalDivider(
                                    Modifier.padding(start = 4.dp).height(caretHeight),
                                    thickness = 2.dp, color = ink.primary,
                                )
                            }
                        }
                        NumericText(
                            result,
                            Modifier.fillMaxWidth().padding(end = 6.dp).padding(vertical = resultInset)
                                .animateNumericText(Locale.US, countsDown, responsive = true),
                            style = fittedResult, color = if (error) ink.error else ink.onSurface, maxLines = 1, softWrap = false,
                        )
                    }
                }
            }
            Surface(
                onClick = onHistory,
                modifier = Modifier.align(Alignment.CenterHorizontally).width(64.dp)
                    .semantics { contentDescription = "Open history" },
                shape = CircleShape,
                color = Color.Transparent,
            ) {
                Box(contentAlignment = Alignment.Center) { BottomSheetDefaults.DragHandle() }
            }
        }
    }
}

@Composable
private fun CalculatorKeypad(keyHeight: Dp, gap: Dp, expanded: Boolean, onExpand: () -> Unit, onKey: (String) -> Unit) {
    val motion = MaterialTheme.motionScheme
    val animatedHeight by animateDpAsState(keyHeight, animationSpec = motion.fastEffectsSpec(), label = "Key height")
    val gridWidth = animatedHeight * 4 + gap * 3
    val scientificHeight = CalculatorTokens.expandedRowHeight
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap), horizontalAlignment = Alignment.CenterHorizontally) {
        Column {
            Row(Modifier.fillMaxWidth().height(CalculatorTokens.scientificRowHeight), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                functions.forEach { key -> CalculatorKey(key, Modifier.weight(1f).height(scientificHeight), onKey, function = true) }
                val label = if (expanded) "Hide scientific keys" else "Show scientific keys"
                IconButton(onClick = onExpand, modifier = Modifier.weight(1f).height(scientificHeight).semantics { contentDescription = label }) {
                    Surface(Modifier.size(28.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painterResource(R.drawable.ic_calculator_chevron), contentDescription = null,
                                modifier = Modifier.size(17.dp).rotate(if (expanded) 180f else 0f),
                            )
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = motion.fastEffectsSpec()),
                exit = shrinkVertically(animationSpec = motion.fastEffectsSpec()),
            ) {
                Row(Modifier.fillMaxWidth().padding(top = gap), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    extraFunctions.forEach { key -> CalculatorKey(key, Modifier.weight(1f).height(scientificHeight), onKey, function = true) }
                }
            }
        }
        keypad.forEachIndexed { index, keys ->
            Row(Modifier.width(gridWidth), horizontalArrangement = Arrangement.spacedBy(gap)) {
                keys.forEachIndexed { column, key ->
                    CalculatorKey(key, Modifier.weight(1f).height(animatedHeight), onKey, accent = index == 0 || column == 3)
                }
            }
        }
    }
}

@Composable
private fun CalculatorKey(key: String, modifier: Modifier, onKey: (String) -> Unit, accent: Boolean = false, function: Boolean = false) {
    val ink = MaterialTheme.colorScheme
    val (container, content) = when {
        key == "=" -> ink.primary to ink.onPrimary
        key == "AC" -> ink.secondary to ink.onSecondary
        accent -> ink.tertiary to ink.onTertiary
        function -> Color.Transparent to ink.onSurfaceVariant
        else -> ink.surfaceContainerHigh to ink.onSurface
    }
    val description = keyNames[key]
    Button(
        onClick = { onKey(key) },
        modifier = modifier.then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        shapes = ButtonDefaults.shapes(
            shape = CircleShape,
            pressedShape = MaterialTheme.shapes.small,
        ),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
        contentPadding = PaddingValues(0.dp),
    ) {
        if (key == "⌫") {
            Icon(
                painterResource(R.drawable.ic_calculator_backspace), contentDescription = null,
                modifier = Modifier.size(CalculatorTokens.backspaceIconSize),
            )
        } else {
            Text(
                key.replace("()", "( )"),
                style = when {
                    function -> MaterialTheme.typography.titleMedium
                    key in "÷×+−=" -> MaterialTheme.typography.headlineMedium.copy(fontSize = CalculatorTokens.operatorSize)
                    accent -> MaterialTheme.typography.titleLarge
                    else -> MaterialTheme.typography.headlineMedium
                },
            )
        }
    }
}
