package dev.numerictext.sample

import android.content.Context
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.net.URL
import java.time.LocalDate
import javax.net.ssl.HttpsURLConnection

internal val WalletStartingBalance = BigDecimal("15000.00")

internal data class WalletExchangeRates(val date: LocalDate, val usd: BigDecimal, val gbp: BigDecimal) {
    init {
        require(usd.signum() > 0 && gbp.signum() > 0)
    }

    fun rate(wallet: PaymentWallet): BigDecimal = when (wallet) {
        PaymentWallet.EUR -> BigDecimal.ONE
        PaymentWallet.USD -> usd
        PaymentWallet.GBP -> gbp
    }
}

/** The euro [balance] in the currency that [rate] converts to, rounded to cents. */
internal fun walletAvailable(balance: BigDecimal, rate: BigDecimal): BigDecimal =
    (balance * rate).setScale(2, RoundingMode.HALF_UP)

/**
 * The euro balance left after paying [amount] in the currency that [rate] converts to. It starts from the rounded
 * balance on screen, so converting back always lands on the cents that were shown.
 */
internal fun walletBalanceAfter(balance: BigDecimal, amount: BigDecimal, rate: BigDecimal): BigDecimal =
    (walletAvailable(balance, rate) - amount).divide(rate, MathContext.DECIMAL64)

internal suspend fun loadWalletExchangeRates(context: Context, onCached: (WalletExchangeRates) -> Unit): WalletExchangeRates? {
    val cache = context.getSharedPreferences("wallet_exchange_rates", Context.MODE_PRIVATE)
    val cached = withContext(Dispatchers.IO) {
        cache.getString("rates", null)?.split('|')?.takeIf { it.size == 3 }?.let { parts ->
            runCatching { WalletExchangeRates(LocalDate.parse(parts[0]), BigDecimal(parts[1]), BigDecimal(parts[2])) }.getOrNull()
        }
    }
    if (cached != null) onCached(cached)

    return withContext(Dispatchers.IO) {
        val latest = try {
            fetchWalletExchangeRates()
        } catch (_: IOException) {
            null
        } catch (_: XmlPullParserException) {
            null
        }
        if (latest != null && (cached == null || latest.date >= cached.date)) {
            cache.edit().putString("rates", "${latest.date}|${latest.usd}|${latest.gbp}").apply()
            latest
        } else {
            cached
        }
    }
}

private fun fetchWalletExchangeRates(): WalletExchangeRates? {
    val connection = URL("https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml").openConnection() as HttpsURLConnection
    connection.connectTimeout = 4000
    connection.readTimeout = 4000
    connection.useCaches = false
    try {
        if (connection.responseCode != HttpsURLConnection.HTTP_OK) return null
        return connection.inputStream.use { stream ->
            val parser = Xml.newPullParser().apply { setInput(stream, null) }
            var date: LocalDate? = null
            var usd: BigDecimal? = null
            var gbp: BigDecimal? = null
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG || parser.name != "Cube") continue
                parser.getAttributeValue(null, "time")?.let { date = runCatching { LocalDate.parse(it) }.getOrNull() }
                when (parser.getAttributeValue(null, "currency")) {
                    "USD" -> usd = parser.getAttributeValue(null, "rate")?.toBigDecimalOrNull()
                    "GBP" -> gbp = parser.getAttributeValue(null, "rate")?.toBigDecimalOrNull()
                }
            }
            val fixingDate = date ?: return@use null
            val dollar = usd?.takeIf { it.signum() > 0 } ?: return@use null
            val pound = gbp?.takeIf { it.signum() > 0 } ?: return@use null
            WalletExchangeRates(fixingDate, dollar, pound)
        }
    } finally {
        connection.disconnect()
    }
}
