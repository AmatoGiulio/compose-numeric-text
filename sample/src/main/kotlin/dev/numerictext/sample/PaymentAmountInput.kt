package dev.numerictext.sample

import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Locale

internal enum class PaymentWallet(
    val label: String,
    val locale: Locale,
    val flag: Int,
) {
    USD("US Dollar", Locale.US, R.drawable.payment_flag_us),
    EUR("Euro", Locale.ITALY, R.drawable.payment_flag_it),
    GBP("British Pound", Locale.UK, R.drawable.payment_flag_gb);

    val decimalSeparator = DecimalFormatSymbols.getInstance(locale).decimalSeparator

    fun formatBalance(available: BigDecimal): String = NumberFormat.getCurrencyInstance(locale).format(available)

    fun formatDraft(draft: String): String {
        val fractionLength = draft.substringAfter('.', "").length
        val formatter = NumberFormat.getCurrencyInstance(locale) as DecimalFormat
        formatter.minimumFractionDigits = if ('.' in draft) fractionLength else 2
        formatter.isDecimalSeparatorAlwaysShown = draft.endsWith('.')
        return formatter.format(draft.removeSuffix(".").toBigDecimal())
    }
}

internal const val LargestPaymentDraft = "999999.99"

internal fun editPaymentDraft(draft: String, key: Char): String = when {
    key == '⌫' -> draft.dropLast(1).ifEmpty { "0" }
    key == '.' -> if ('.' in draft) draft else "$draft."
    key !in '0'..'9' -> draft
    '.' in draft -> if (draft.substringAfter('.').length < 2) draft + key else draft
    draft == "0" -> key.toString()
    draft.length < LargestPaymentDraft.substringBefore('.').length -> draft + key
    else -> draft
}
