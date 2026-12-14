@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, androidx.compose.ui.text.ExperimentalTextApi::class)

package dev.numerictext.sample

import android.app.Activity
import android.os.SystemClock
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import java.math.BigDecimal
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import com.numerictext.compose.Text as NumericText
import com.numerictext.compose.animateNumericText

private val WalletContinueMaterial: WalletLeatherMaterial? = null
private val WalletContinueGradient = Brush.horizontalGradient(listOf(Color(0xFF34452A), Color(0xFF81AB68)))
private val WalletConfirmedGradient = Brush.horizontalGradient(listOf(Color(0xFF34452A), Color(0xFF4B662C)))
private val WalletPaymentHold = WalletHoldSpec()
private const val WalletHoldLabel = "Hold to send"
private const val WalletLabelSwapLevel = .1f

/** How far the button has turned into Done: it changes while the returning wave crosses the foot of the screen. */
private fun walletActionSettled(level: Float): Float = ((level - 1.38f) / .16f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

// About how long the hold takes to carry the light to WalletLabelSwapLevel, so the return matches the way in.
private const val WalletLabelSwapMs = 330f

internal val WalletBackground = Color(0xFFF5F6ED)
internal val WalletBlack = Color(0xFF1D1B20)
internal val WalletSurface = Color(0xFFE1E7D2)
internal val WalletInk = Color(0xFF262E1B)
internal val WalletGreen = Color(0xFF34452A)
internal val WalletAccent = Color(0xFFC8F500)
internal val WalletSoftAccent = Color(0xFFCCEDA4)
internal val WalletOlive = Color(0xFF81AB68)
internal val WalletAccentInk = Color(0xFF4B662C)

private val walletColors = lightColorScheme(
    background = WalletBackground,
    surface = WalletBackground,
    onSurface = WalletBlack,
    primary = WalletGreen,
    onPrimary = WalletSurface,
    surfaceContainerHigh = WalletSurface,
    onSurfaceVariant = WalletInk,
)

internal fun walletBricolage(weight: FontWeight, opticalSize: Float) = Font(
    R.font.wallet_bricolage, weight,
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight.weight),
        FontVariation.Setting("opsz", opticalSize),
    ),
)

internal val walletTextFont = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold).map { walletBricolage(it, 18f) },
)
private val walletAmountFont = FontFamily(walletBricolage(FontWeight.Medium, 74f))
private val walletKeyRows = listOf("123", "456", "789", ".0⌫")
private const val WalletContentMargin = 16f
private const val WalletContentEndInset = 15f
private const val WalletMarkRightExtent = 17.4f
private const val ExchangeRefreshIntervalMs = 5 * 60 * 1000L

@Composable
internal fun PaymentScreen(onBack: () -> Unit) {
    var wallet by rememberSaveable { mutableStateOf(PaymentWallet.EUR) }
    var draft by rememberSaveable { mutableStateOf("0") }
    var balanceOpen by rememberSaveable { mutableStateOf(false) }
    var reviewOpen by rememberSaveable { mutableStateOf(false) }
    // Kept in euro at full precision, so paying in another currency leaves exactly the balance that was shown.
    var balance by rememberSaveable { mutableStateOf(WalletStartingBalance) }
    // The balance a confirmed payment leaves; null until then. Done makes it the new balance.
    var settledBalance by rememberSaveable { mutableStateOf<BigDecimal?>(null) }
    val hold = rememberWalletHold(WalletPaymentHold)
    // Keep the status bar icons legible while the light darkens the top of the screen.
    val view = LocalView.current
    val darkTop by remember(hold) {
        derivedStateOf {
            if (hold.darkens) walletNightAt(.02f, hold.waveLevel) else settledBalance != null
        }
    }
    // Read in composition: a read inside SideEffect alone would not rerun it when the light crosses the threshold.
    val lightStatusBar = !darkTop
    SideEffect {
        val window = (view.context as Activity).window
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = lightStatusBar
    }
    val context = LocalContext.current.applicationContext
    var rateRequest by remember { mutableIntStateOf(0) }
    var ratesLoading by remember { mutableStateOf(true) }
    var rates by remember { mutableStateOf<WalletExchangeRates?>(null) }
    var ratesCheckedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(context, rateRequest) {
        rates = loadWalletExchangeRates(context) { rates = it }
        ratesCheckedAt = SystemClock.elapsedRealtime()
        ratesLoading = false
    }
    val amount = remember(wallet, draft) { wallet.formatDraft(draft) }
    val value = remember(draft) { draft.removeSuffix(".").toBigDecimal() }
    val rate = if (wallet == PaymentWallet.EUR) BigDecimal.ONE else rates?.rate(wallet)
    val available = rate?.let { walletAvailable(balance, it) }
    val remaining = available?.subtract(value)
    val canContinue = value.signum() > 0 && remaining != null && remaining.signum() >= 0
    val commitPayment = {
        if (canContinue && settledBalance == null) {
            settledBalance = walletBalanceAfter(balance, value, rate)
            true
        } else false
    }
    val reviewPayment = { if (canContinue && settledBalance == null) reviewOpen = true }
    val rateStatus = if (ratesLoading) "Loading exchange rate…" else "Exchange rate unavailable"
    val showBalance: () -> Unit = { balanceOpen = true }
    val changeWallet: (PaymentWallet) -> Unit = {
        wallet = it
        if (it != PaymentWallet.EUR && !ratesLoading &&
            (rates == null || SystemClock.elapsedRealtime() - ratesCheckedAt >= ExchangeRefreshIntervalMs)
        ) {
            ratesLoading = true
            rateRequest++
        }
    }
    val typeKey: (Char) -> Unit = { draft = editPaymentDraft(draft, it) }
    val currencyMenu = remember { WalletCurrencyMenuState() }
    var walletBounds by remember { mutableStateOf<LayoutCoordinates?>(null) }

    MaterialExpressiveTheme(colorScheme = walletColors) { Box {
        Surface(Modifier.fillMaxSize().walletElasticSurface(hold, settledBalance != null)) {
            WalletFrame { scale, landscape ->
                if (landscape) {
                    WalletHeader(scale, onBack, showBalance, Modifier.width((272 * scale).dp))
                    WalletBalance(wallet, remaining, rateStatus, scale, Modifier.walletBalancePlace(scale, landscape))
                    WalletRecipient(wallet, currencyMenu, scale,
                        Modifier.offset(y = (309 * scale).dp).width((272 * scale).dp))
                    WalletKeypad(scale, typeKey, Modifier.offset(x = (288 * scale).dp, y = (4 * scale).dp))
                } else {
                    WalletHeader(scale, onBack, showBalance, Modifier.fillMaxWidth())
                    WalletBalance(wallet, remaining, rateStatus, scale, Modifier.walletBalancePlace(scale, landscape))
                    WalletRecipient(wallet, currencyMenu, scale,
                        Modifier.offset(y = (282 * scale).dp).fillMaxWidth())
                    WalletKeypad(scale, typeKey, Modifier.offset(y = (360 * scale).dp), rowPitch = 97.8f)
                }
            }
        }
        if (balanceOpen) {
            val message = available?.let { current ->
                val rateDate = rates?.date?.takeIf { wallet != PaymentWallet.EUR }
                val source = rateDate?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                wallet.formatBalance(current) + if (source != null) "\nECB reference rate · $source" else ""
            } ?: rateStatus
            WalletDialog(wallet.label, message, "Close") { balanceOpen = false }
        }
        if (reviewOpen) {
            AlertDialog(
                onDismissRequest = { reviewOpen = false },
                title = { Text("Confirm payment", fontFamily = walletTextFont) },
                text = { Text(amount, fontFamily = walletTextFont) },
                confirmButton = {
                    TextButton(onClick = { reviewOpen = false; commitPayment() }, enabled = canContinue) {
                        Text("Confirm", fontFamily = walletTextFont)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { reviewOpen = false }) { Text("Cancel", fontFamily = walletTextFont) }
                },
            )
        }
        val receipt = settledBalance != null
        // Lands as the returning wave passes over the top of the screen.
        val receiptFade = fadeIn(tween(450, delayMillis = 400))
        val receiptLine = receiptFade + slideInVertically(tween(700, delayMillis = 400, easing = EaseOutCubic)) { -it }
        AnimatedVisibility(
            receipt,
            enter = receiptFade,
            exit = fadeOut(tween(250)),
        ) {
            // The wave behind is the page background; without the shader a plain night fill stands in.
            Box(
                Modifier.fillMaxSize()
                    .then(if (hold.darkens) Modifier else Modifier.background(WalletInk))
                    .clickable(interactionSource = null, indication = null) {},
            )
        }
        // The money never leaves: the same amount stays put and crisp from typing to receipt,
        // and only its colour answers the light behind it. It flips as the dark reaches it instead of blending,
        // because halfway through a blend it would match the background and disappear.
        val night by animateFloatAsState(if (receipt) 1f else 0f,
            if (receipt) tween(450, delayMillis = 400) else tween(250), label = "Receipt night")
        var amountY by remember { mutableFloatStateOf(0f) }
        val amountInDark by remember(hold) { derivedStateOf { walletNightAt(amountY, hold.waveLevel) } }
        val lit = if (!hold.darkens) night else if (amountInDark) 1f else 0f
        WalletFrame { scale, landscape ->
            val top = if (landscape) 161 else 110
            val width = if (landscape) Modifier.width((272 * scale).dp) else Modifier.fillMaxWidth()
            WalletAmount(amount, wallet, lerp(WalletBlack, WalletSurface, lit), scale,
                Modifier.offset(y = (top * scale).dp).then(width).onGloballyPositioned {
                    val host = hold.surfaceCoordinates
                    if (host?.isAttached == true) amountY = host.localBoundingBoxOf(it).center.y / host.size.height
                }.walletWrapped(9.dp, WalletSurface) { if (hold.darkens) walletSoak(hold.waveLevel, amountY) else 0f }, fontSize = if (landscape) 74f else 86f)
            AnimatedVisibility(
                receipt, Modifier.offset(y = ((top - 20) * scale).dp).then(width),
                enter = receiptLine,
                exit = fadeOut(tween(250)),
            ) {
                Text(
                    buildAnnotatedString {
                        append("Sent to ")
                        withStyle(SpanStyle(WalletSurface, fontWeight = FontWeight.SemiBold)) { append("Alex") }
                    },
                    fontFamily = walletTextFont, fontSize = (18 * scale).sp, textAlign = TextAlign.Center,
                    color = WalletSurface.copy(alpha = .72f),
                )
            }
            // The balance returns exactly where it was, arriving like the line above the amount.
            AnimatedVisibility(
                receipt && remaining != null, Modifier.walletBalancePlace(scale, landscape),
                enter = receiptLine, exit = fadeOut(tween(250)),
            ) {
                Box(contentAlignment = Alignment.TopCenter) {
                    if (remaining != null) WalletBalanceIndicator(wallet, remaining, scale, "Remaining balance", WalletSurface)
                }
            }
        }
        // One button for the whole payment, above every layer: it stays crisp under the finger, outlives the flash
        // and turns into Done where it stands, as the returning wave passes over it.
        WalletFrame { scale, landscape ->
            WalletAction(
                enabled = canContinue, confirmed = receipt,
                settled = { if (hold.darkens) walletActionSettled(hold.waveLevel) else night },
                onReview = reviewPayment, onCommit = commitPayment,
                onDone = {
                    balance = settledBalance ?: balance
                    settledBalance = null
                    draft = "0"
                },
                hold, scale, Modifier.walletActionPlace(scale, landscape)
                    .walletWrapped(11.dp, WalletSoftAccent) { if (hold.darkens) walletWrap(hold.waveLevel, 1.4f) else 0f },
            )
        }
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).onGloballyPositioned { walletBounds = it }) {
            WalletCurrencyOverlay(currencyMenu, walletBounds, wallet, changeWallet, Modifier.matchParentSize())
        }
    } }
}

/** Every layer of the screen places its content in this same scaled frame, so the layers line up. */
@Composable
private fun WalletFrame(modifier: Modifier = Modifier, content: @Composable BoxScope.(scale: Float, landscape: Boolean) -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val landscape = maxWidth > maxHeight
        val (width, height) = if (landscape) 700f to 470f else 412f to 840f
        val fit = minOf(maxWidth.value / width, maxHeight.value / height)
        val scale = if (landscape) minOf(fit, 1f) else fit
        Box(Modifier.align(Alignment.Center).size((width * scale).dp, (height * scale).dp)) { content(scale, landscape) }
    }
}

/**
 * How deep in the light something is: it closes in as the hold completes, and lets go from the level [until],
 * where the returning wave uncovers that part of the screen.
 */
private fun walletWrap(level: Float, until: Float): Float {
    fun ease(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    return ease((level - .94f) / .16f) * (1f - ease((level - until) / .16f))
}

/**
 * The amount gives way in the order of everything else: from the moment the light reaches [y], barely at first
 * so it stays readable through the hold, and fully in the flash.
 */
private fun walletSoak(level: Float, y: Float): Float {
    val arrival = walletArrival(y)
    val soaked = ((level - arrival) / (1.1f - arrival)).coerceIn(0f, 1f)
    return minOf(soaked * soaked, walletWrap(maxOf(level, 1.1f), 1.28f))
}

/** Softens content and steeps it in [light] while the flash holds it, without moving it or taking it away. */
private fun Modifier.walletWrapped(softness: Dp, light: Color, amount: () -> Float): Modifier = graphicsLayer {
    val radius = softness.toPx() * amount()
    renderEffect = if (radius > .5f) BlurEffect(radius, radius, TileMode.Decal) else null
    compositingStrategy = if (radius > .5f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
}.drawWithContent {
    drawContent()
    val steep = .7f * amount()
    if (steep > 0f) drawRect(light, alpha = steep, blendMode = BlendMode.SrcAtop)
}

private fun Modifier.walletBalancePlace(scale: Float, landscape: Boolean): Modifier =
    if (landscape) offset(y = (262 * scale).dp).width((272 * scale).dp) else offset(y = (211 * scale).dp).fillMaxWidth()

/** The one spot for the screen's main action, so Continue and Done share the same bounds. */
private fun Modifier.walletActionPlace(scale: Float, landscape: Boolean): Modifier {
    val (x, y) = if (landscape) 304f to 404f else WalletContentMargin to 764f
    return offset((x * scale).dp, (y * scale).dp).size((380 * scale).dp, (56 * scale).dp)
}

/** Rolls a word letter by letter, as the library rolls digits; the library itself only animates text with digits. */
@Composable
private fun WalletRollingWord(word: String, style: TextStyle, rollsIn: Boolean, shift: Float, progress: () -> Float) {
    Row {
        word.forEachIndexed { index, letter ->
            Text(letter.toString(), Modifier.graphicsLayer {
                // Each letter starts a little after the previous one, so the word rolls as a wave.
                val stagger = .07f
                val t = (progress() * (1f + stagger * (word.length - 1)) - stagger * index).coerceIn(0f, 1f)
                    .let { it * it * (3f - 2f * it) }
                val shown = if (rollsIn) t else 1f - t
                alpha = shown
                translationY = if (rollsIn) shift * (1f - t) else -shift * t
                // Vertical motion blur peaking mid-roll, as the library's digits blur while they travel.
                val blur = sin(PI.toFloat() * t) * shift * .35f
                renderEffect = if (blur > .5f) BlurEffect(0f, blur, TileMode.Decal) else null
            }, style = style)
        }
    }
}

@Composable
private fun WalletHeader(scale: Float, onBack: () -> Unit, onBalance: () -> Unit, modifier: Modifier) {
    // The PNG has transparent padding, so align its painted edge instead of the image bounds.
    val markEndPadding = ((WalletContentEndInset + WalletMarkRightExtent) * scale - 24f).coerceAtLeast(0f)
    Box(modifier.height((64 * scale).dp)) {
        IconButton(onBack, Modifier.align(Alignment.CenterStart).padding(start = (4 * scale).dp)) {
            Icon(painterResource(R.drawable.ic_wallet_back), "Back to calculator", Modifier.size((24 * scale).dp))
        }
        Text("dolly", Modifier.align(Alignment.Center), color = WalletBlack, fontFamily = walletTextFont,
            fontSize = (26 * scale).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.02f).em)
        IconButton(
            onClick = onBalance,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = markEndPadding.dp),
            shape = RectangleShape,
        ) {
            Image(
                painterResource(R.drawable.wallet_mark), "Wallet balance",
                Modifier.requiredSize((64 * scale).dp),
            )
        }
    }
}

@Composable
private fun WalletAmount(
    amount: String, wallet: PaymentWallet, color: Color, scale: Float, modifier: Modifier, fontSize: Float,
) {
    BoxWithConstraints(
        modifier.padding(horizontal = (17 * scale).dp).height((106 * scale).dp), contentAlignment = Alignment.Center,
    ) {
        val style = TextStyle(
            fontFamily = walletAmountFont,
            fontSize = (fontSize * scale).sp,
            fontWeight = FontWeight.Medium,
            fontFeatureSettings = "tnum",
            textAlign = TextAlign.Center,
            textDirection = TextDirection.Ltr,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        fun measure(text: String) = measurer.measure(text, style, maxLines = 1, softWrap = false).size
        val widest = remember(style, measurer) {
            PaymentWallet.entries.map { measure(it.formatDraft(LargestPaymentDraft)) }
        }
        val textSize = remember(amount, style, measurer) { measure(amount) }
        val available = constraints.maxWidth
        val textScale = minOf(1f, available.toFloat() / textSize.width.coerceAtLeast(1))
        val lineWidth = with(density) { maxOf(available, widest.maxOf { it.width }, textSize.width).toDp() }
        val lineHeight = with(density) { maxOf(widest.maxOf { it.height }, textSize.height).toDp() }
        // Use one rolling line for all currencies and fit its visible width after drawing.
        NumericText(
            amount,
            Modifier.requiredSize(lineWidth, lineHeight).graphicsLayer {
                scaleX = textScale
                scaleY = textScale
            }.animateNumericText(wallet.locale, responsive = true),
            style = style, color = color, maxLines = 1, softWrap = false,
        )
    }
}

@Composable
private fun WalletBalance(wallet: PaymentWallet, remaining: BigDecimal?, rateStatus: String, scale: Float, modifier: Modifier) {
    Column(modifier.padding(horizontal = (17 * scale).dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (remaining != null) {
            WalletBalanceIndicator(wallet, remaining, scale)
        } else {
            Text(rateStatus, fontFamily = walletTextFont, fontSize = (16 * scale).sp, color = WalletInk)
        }
        if (remaining != null && remaining.signum() < 0) {
            Text("Amount exceeds your balance", fontFamily = walletTextFont, fontSize = 14.sp,
                color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun WalletRecipient(wallet: PaymentWallet, menu: WalletCurrencyMenuState, scale: Float, modifier: Modifier) {
    Row(
        modifier.padding(horizontal = (WalletContentMargin * scale).dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy((11 * scale).dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(Modifier.size((40 * scale).dp), shape = CircleShape, color = WalletSoftAccent, contentColor = WalletAccentInk) {
                Box(contentAlignment = Alignment.Center) {
                    Text("A", fontFamily = walletTextFont, fontSize = (16 * scale).sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Column {
                Text("Sending to", fontFamily = walletTextFont, fontSize = (11 * scale).sp,
                    lineHeight = (12 * scale).sp, color = Color.Black)
                Text("Alex", fontFamily = walletTextFont, fontSize = (15 * scale).sp,
                    lineHeight = (16 * scale).sp, fontWeight = FontWeight.SemiBold, color = Color.Black)
            }
        }
        WalletCurrencySplitButton(wallet, menu)
    }
}

@Composable
private fun WalletKeypad(scale: Float, onKey: (Char) -> Unit, modifier: Modifier, rowPitch: Float = WalletKeyRowPitch) {
    val height = (walletKeyRows.lastIndex * rowPitch + WalletKeyRowPitch) * scale
    Box(modifier.size((412 * scale).dp, height.dp)) {
        walletKeyRows.forEachIndexed { row, symbols ->
            symbols.forEachIndexed { column, symbol ->
                Box(Modifier.offset(
                    x = ((WalletContentMargin + column * WalletKeyColumnPitch) * scale).dp,
                    y = (row * rowPitch * scale).dp,
                )) {
                    WalletKey(symbol, scale, index = row * symbols.length + column) { onKey(symbol) }
                }
            }
        }
    }
}

@Composable
private fun WalletAction(
    enabled: Boolean, confirmed: Boolean, settled: () -> Float,
    onReview: () -> Unit, onCommit: () -> Boolean, onDone: () -> Unit,
    hold: WalletHoldState, scale: Float, modifier: Modifier,
) {
    val done by remember(settled) { derivedStateOf { settled() > .5f } }
    val leatherPress = WalletContinueMaterial?.let { rememberWalletPress() }
    val surface = if (WalletContinueMaterial != null && leatherPress != null) {
        val grain = ImageBitmap.imageResource(R.drawable.wallet_olive_grain)
        val pocket = ImageBitmap.imageResource(R.drawable.wallet_pocket_reference)
        Modifier.graphicsLayer {
            val compression = leatherPress.shape.value.coerceIn(0f, 1f)
            scaleX = 1f - .015f * compression
            scaleY = 1f - .05f * compression
        }.walletLeatherSurface(grain, pocket, leatherPress, scale, WalletContinueMaterial)
    } else {
        Modifier.walletHoldGradient(hold, WalletContinueGradient, WalletConfirmedGradient, confirmed)
    }
    Button(
        // Ignore taps while the label is still turning into Done.
        onClick = { if (!confirmed) onReview() else if (done) onDone() },
        modifier = modifier.walletHoldGesture(hold, enabled && !confirmed, onCommit)
            .semantics {
                if (enabled && !confirmed) stateDescription = "Hold to send, or activate to review payment"
            },
        enabled = enabled || confirmed,
        // The pill never changes shape, so a press on Done cannot break it from the button it was.
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
        contentPadding = PaddingValues(0.dp),
        interactionSource = leatherPress?.source,
    ) {
        // With nothing to pay the button rests as a quiet tonal pill, then warms into the green gradient.
        // Done is that same pill at rest, so leaving the receipt skips the gradient.
        val active by animateFloatAsState(if (enabled || confirmed) 1f else 0f, if (done) snap() else tween(320), label = "Pay button")
        // The rolling letters are separate texts, so the button is read by its whole label instead.
        val spoken = if (confirmed) "Done" else "Continue"
        Box(
            Modifier.fillMaxSize().background(WalletSurface).clearAndSetSemantics { contentDescription = spoken },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = active * if (confirmed) 1f else 1f - settled() }.then(surface))
            // Green reaches Done's pale surface through olive, because a straight blend between the two turns grey.
            if (confirmed) Box(Modifier.matchParentSize().drawBehind {
                val turn = settled() * 2f
                drawRect(WalletOlive, alpha = turn.coerceIn(0f, 1f))
                drawRect(WalletSurface, alpha = (turn - 1f).coerceIn(0f, 1f))
            })
            // "Continue" turns into "Hold to send" on the same progress as the light, so the words move with it.
            val color = lerp(WalletInk.copy(alpha = .4f), WalletSurface, active)
            val shift = with(LocalDensity.current) { (14 * scale).dp.toPx() }
            // Letting go answers at once, then plays the same letter cascade backwards at the pace it came in.
            val pressing = hold.attempt != null || hold.release?.completed == true || confirmed
            val labelProgress = remember { Animatable(0f) }
            LaunchedEffect(pressing) {
                if (pressing) {
                    snapshotFlow { (hold.waveLevel / WalletLabelSwapLevel).coerceIn(0f, 1f) }.collect { labelProgress.snapTo(it) }
                } else if (settled() > 0f) {
                    labelProgress.snapTo(0f)
                } else {
                    labelProgress.animateTo(0f, tween((WalletLabelSwapMs * labelProgress.value).toInt(), easing = LinearEasing))
                }
            }
            fun swap() = labelProgress.value.let { it * it * (3f - 2f * it) }
            val style = TextStyle(fontSize = (20 * scale).sp, fontFamily = walletTextFont, fontWeight = FontWeight.SemiBold, color = color)
            val settling by remember(settled) { derivedStateOf { settled() > 0f } }
            if (settling) {
                WalletRollingWord(if (confirmed) WalletHoldLabel else "Continue", style, rollsIn = false, shift, settled)
                WalletRollingWord("Done", style.copy(color = WalletGreen), rollsIn = true, shift, settled)
            } else {
                WalletRollingWord("Continue", style, rollsIn = false, shift) { swap() }
                WalletRollingWord(WalletHoldLabel, style, rollsIn = true, shift) { swap() }
            }
        }
    }
}

internal fun Modifier.walletLitGrain(
    grain: ImageBitmap, press: WalletPress, scale: Float,
): Modifier = drawWithCache {
    val layerPaint = Paint()
    val layerBounds = Rect(Offset.Zero, size)
    val radius = CornerRadius(size.height / 2f)
    val silhouette = Path().apply { addRoundRect(RoundRect(layerBounds, radius)) }
    val textureSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
    // Use a single off-center crop away from the mirrored center of the supplied tile.
    val grainWidth = 676
    val grainSize = IntSize(grainWidth, (grainWidth * size.height / size.width).roundToInt())
    // Light rolls over the crown and falls off into the lower edge of the leather.
    val crownLight = Brush.verticalGradient(
        0f to Color(0xA89AAF80),
        .14f to Color(0x41889963),
        .43f to Color.Transparent,
        .66f to Color.Transparent,
        .9f to Color(0x45212A16),
        1f to Color(0x9C131C0F),
        endY = size.height,
    )
    val softReflection = Brush.radialGradient(
        0f to Color(0x46EDF0C9),
        .42f to Color(0x26D9E5B5),
        1f to Color.Transparent,
        center = Offset(size.width * .095f, size.height * .27f),
        radius = size.height * 2.15f,
    )
    val reflectedRim = Brush.verticalGradient(
        0f to Color(0xA6DDE7AA),
        .27f to Color(0x31B6C78D),
        .58f to Color.Transparent,
        1f to Color(0x5E10180D),
        endY = size.height,
    )
    val inset = (1.3f * scale).dp.toPx()
    val rimSize = Size(size.width - 2 * inset, size.height - 2 * inset)
    val rimRadius = CornerRadius(radius.x - inset)
    onDrawWithContent {
        val brightness = 1f - .08f * press.color.value.coerceIn(0f, 1f)
        val canvas = drawContext.canvas
        if (brightness < 1f) {
            layerPaint.colorFilter = ColorFilter.colorMatrix(
                ColorMatrix().apply { setToScale(brightness, brightness, brightness, 1f) },
            )
            canvas.saveLayer(layerBounds, layerPaint)
        }
        drawRoundRect(WalletGreen, cornerRadius = radius)
        clipPath(silhouette) {
            drawImage(grain, srcOffset = IntOffset(64, 140), srcSize = grainSize,
                dstSize = textureSize, alpha = .38f, filterQuality = FilterQuality.High)
            drawRect(crownLight)
            drawRect(softReflection)
        }
        drawRoundRect(reflectedRim, topLeft = Offset(inset, inset), size = rimSize,
            cornerRadius = rimRadius, style = Stroke(width = inset))
        drawContent()
        if (brightness < 1f) canvas.restore()
    }
}

@Composable
private fun WalletDialog(title: String, message: String, button: String, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title, fontFamily = walletTextFont) },
        text = { Text(message, fontFamily = walletTextFont) },
        confirmButton = { TextButton(onClick = onClose) { Text(button, fontFamily = walletTextFont) } },
    )
}
