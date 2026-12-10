package dev.numerictext.sample

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.numerictext.compose.Text as NumericText
import com.numerictext.compose.animateNumericText
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

@Composable
internal fun WalletBalanceIndicator(wallet: PaymentWallet, remaining: BigDecimal, scale: Float) {
    val formatter = remember { NumberFormat.getNumberInstance(Locale.US).apply { maximumFractionDigits = 2 } }
    val symbol = remember(wallet) { Currency.getInstance(wallet.locale).getSymbol(wallet.locale) }
    val balance = remember(remaining, symbol) {
        formatter.minimumFractionDigits = if (remaining.stripTrailingZeros().scale() > 0) 2 else 0
        "${formatter.format(remaining)}\u00a0$symbol"
    }
    val color = animateColorAsState(
        if (remaining.signum() < 0) MaterialTheme.colorScheme.error else Color.Black,
        label = "Balance label color",
    )
    Row(horizontalArrangement = Arrangement.spacedBy((5 * scale).dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Available balance", fontFamily = walletTextFont, fontSize = (16 * scale).sp, color = Color.Black)
        NumericText(
            balance, Modifier.animateNumericText(Locale.US, responsive = true),
            style = TextStyle(
                fontFamily = walletTextFont,
                fontSize = (16 * scale).sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = color.value, maxLines = 1, softWrap = false,
        )
    }
}
