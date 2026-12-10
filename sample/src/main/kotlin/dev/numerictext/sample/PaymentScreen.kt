@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, androidx.compose.ui.text.ExperimentalTextApi::class)

package dev.numerictext.sample

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import java.math.BigDecimal
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import com.numerictext.compose.Text as NumericText
import com.numerictext.compose.animateNumericText

private val WalletContinueMaterial: WalletLeatherMaterial? = null
private val WalletContinueGradient = Brush.horizontalGradient(listOf(Color(0xFF34452A), Color(0xFF81AB68)))

private val WalletBackground = Color(0xFFF5F6ED)
internal val WalletBlack = Color(0xFF1D1B20)
internal val WalletSurface = Color(0xFFE1E7D2)
internal val WalletInk = Color(0xFF262E1B)
internal val WalletGreen = Color(0xFF34452A)
internal val WalletAccent = Color(0xFFC8F500)
internal val WalletSoftAccent = Color(0xFFCCEDA4)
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
private const val WalletContentEndInset = 15f
private const val WalletMarkRightExtent = 17.4f
private const val ExchangeRefreshIntervalMs = 5 * 60 * 1000L

@Composable
internal fun PaymentScreen(onBack: () -> Unit) {
    var wallet by rememberSaveable { mutableStateOf(PaymentWallet.EUR) }
    var draft by rememberSaveable { mutableStateOf("0") }
    var balanceOpen by rememberSaveable { mutableStateOf(false) }
    var receiptOpen by rememberSaveable { mutableStateOf(false) }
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
    val available = if (wallet == PaymentWallet.EUR) WalletStartingBalance else rates?.available(wallet)
    val remaining = available?.subtract(value)
    val canContinue = value.signum() > 0 && remaining != null && remaining.signum() >= 0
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

    MaterialExpressiveTheme(colorScheme = walletColors) {
        Surface(Modifier.fillMaxSize()) {
            BoxWithConstraints(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
                    .onGloballyPositioned { walletBounds = it },
            ) {
                if (maxWidth > maxHeight) {
                    val scale = minOf(maxWidth.value / 700f, maxHeight.value / 470f, 1f)
                    Box(Modifier.align(Alignment.Center).size((700 * scale).dp, (470 * scale).dp)) {
                        WalletHeader(scale, onBack, showBalance, Modifier.width((272 * scale).dp))
                        WalletAmount(amount, wallet, remaining, rateStatus, scale,
                            Modifier.offset(y = (161 * scale).dp).width((272 * scale).dp))
                        WalletRecipient(wallet, currencyMenu, scale,
                            Modifier.offset(y = (309 * scale).dp).width((272 * scale).dp))
                        WalletKeypad(scale, typeKey, Modifier.offset(x = (288 * scale).dp, y = (4 * scale).dp))
                        WalletContinue(canContinue, { receiptOpen = true }, scale,
                            Modifier.offset(x = (305 * scale).dp, y = (404 * scale).dp))
                    }
                } else {
                    val scale = minOf(maxWidth.value / 412f, maxHeight.value / 840f)
                    Box(Modifier.align(Alignment.Center).size((412 * scale).dp, (840 * scale).dp)) {
                        WalletHeader(scale, onBack, showBalance, Modifier.fillMaxWidth())
                        WalletAmount(amount, wallet, remaining, rateStatus, scale,
                            Modifier.offset(y = (110 * scale).dp).fillMaxWidth(), fontSize = 86f)
                        WalletRecipient(wallet, currencyMenu, scale,
                            Modifier.offset(y = (282 * scale).dp).fillMaxWidth())
                        WalletKeypad(scale, typeKey, Modifier.offset(y = (360 * scale).dp), rowPitch = 103.5f)
                        WalletContinue(canContinue, { receiptOpen = true }, scale,
                            Modifier.align(Alignment.TopEnd).padding(end = (12 * scale).dp)
                                .offset(y = (784 * scale).dp))
                    }
                }
                WalletCurrencyOverlay(currencyMenu, walletBounds, wallet, changeWallet, Modifier.matchParentSize())
            }
        }
        if (balanceOpen) {
            val message = available?.let { balance ->
                val rateDate = rates?.date?.takeIf { wallet != PaymentWallet.EUR }
                val source = rateDate?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                wallet.formatBalance(balance) + if (source != null) "\nECB reference rate · $source" else ""
            } ?: rateStatus
            WalletDialog(wallet.label, message, "Close") { balanceOpen = false }
        }
        if (receiptOpen) {
            WalletDialog("Demo payment complete", amount, "Done") {
                receiptOpen = false
                draft = "0"
            }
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
        Image(
            painterResource(R.drawable.wallet_dolly_logo), "Dolly",
            Modifier.align(Alignment.Center).size((72 * scale).dp, (48 * scale).dp),
        )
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
    amount: String, wallet: PaymentWallet, remaining: BigDecimal?, rateStatus: String, scale: Float,
    modifier: Modifier, fontSize: Float = 74f,
) {
    Column(modifier.padding(horizontal = (17 * scale).dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxWidth().height((106 * scale).dp), contentAlignment = Alignment.Center) {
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
                }.animateNumericText(wallet.locale, responsive = true, animateInitial = true),
                style = style, color = WalletBlack, maxLines = 1, softWrap = false,
            )
        }
        Column(Modifier.offset(y = (-5 * scale).dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
}

@Composable
private fun WalletRecipient(wallet: PaymentWallet, menu: WalletCurrencyMenuState, scale: Float, modifier: Modifier) {
    Row(
        modifier.padding(start = (20 * scale).dp, end = (12 * scale).dp),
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
                    x = ((22.0392f + column * 131.667f) * scale).dp,
                    y = (row * rowPitch * scale).dp,
                )) {
                    WalletKey(symbol, scale, index = row * symbols.length + column) { onKey(symbol) }
                }
            }
        }
    }
}

@Composable
private fun WalletContinue(enabled: Boolean, onClick: () -> Unit, scale: Float, modifier: Modifier) {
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
        // The Material 3 button clips this brush to its animated shape.
        Modifier.background(WalletContinueGradient)
    }
    Button(
        onClick = onClick,
        modifier = modifier.size((380 * scale).dp, (56 * scale).dp),
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
        contentPadding = PaddingValues(0.dp),
        interactionSource = leatherPress?.source,
    ) {
        Box(
            Modifier.fillMaxSize().then(surface),
            contentAlignment = Alignment.Center,
        ) {
            Text("Continue", fontSize = (20 * scale).sp, fontFamily = walletTextFont,
                fontWeight = FontWeight.SemiBold, color = WalletSurface)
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
