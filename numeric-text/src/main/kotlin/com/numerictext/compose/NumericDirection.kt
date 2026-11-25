package com.numerictext.compose

import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.util.Locale

/** The API accepts already formatted strings, so numeric direction is inferred when possible. */
internal fun numericValue(text: String, locale: Locale): BigDecimal? {
    val symbols = DecimalFormatSymbols.getInstance(locale)
    val first = text.indexOfFirst { it.isDigit() }
    val last = text.indexOfLast { it.isDigit() }
    if (first < 0) return null
    val negative = text.contains(symbols.minusSign) || text.contains('\u2212') ||
        (text.startsWith('(') && text.endsWith(')'))
    val out = StringBuilder()
    if (negative) out.append('-')
    var decimal = false
    for (ch in text.substring(first, last + 1)) {
        when {
            ch.isDigit() -> out.append(Character.digit(ch, 10))
            ch == symbols.decimalSeparator && !decimal -> { out.append('.'); decimal = true }
            ch == symbols.groupingSeparator || ch.isWhitespace() || ch == '\u00a0' || ch == '\u202f' -> Unit
            else -> return null
        }
    }
    return out.toString().toBigDecimalOrNull()
}

internal fun numericDirection(old: String, next: String, locale: Locale): Int {
    val a = numericValue(old, locale)
    val b = numericValue(next, locale)
    return if (a != null && b != null && b < a) -1 else 1
}
