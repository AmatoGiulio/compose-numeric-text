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

@Composable
internal fun WalletBalanceIndicator(wallet: PaymentWallet, remaining: BigDecimal, scale: Float, label: String = "Available balance", ink: Color = Color.Black) {
    val balance = remember(remaining, wallet) { wallet.formatBalance(remaining) }
    val color = animateColorAsState(
        if (remaining.signum() < 0) MaterialTheme.colorScheme.error else ink,
        label = "Balance label color",
    )
    Row(horizontalArrangement = Arrangement.spacedBy((5 * scale).dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontFamily = walletTextFont, fontSize = (16 * scale).sp, color = ink)
        NumericText(
            balance, Modifier.animateNumericText(wallet.locale, responsive = true),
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
