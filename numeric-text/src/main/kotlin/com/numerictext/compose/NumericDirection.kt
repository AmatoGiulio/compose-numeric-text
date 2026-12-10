package com.numerictext.compose

import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.util.Locale

private fun isSpace(cp: Int): Boolean =
    Character.isWhitespace(cp) || Character.isSpaceChar(cp)
private fun isDirectionMark(cp: Int): Boolean = cp == 0x061C || cp == 0x200E ||
    cp == 0x200F || cp in 0x202A..0x202E || cp in 0x2066..0x2069

/** Best effort for already formatted numbers; no implicit conversion between currencies. */
internal fun numericValue(text: String, locale: Locale): BigDecimal? =
    numericValue(text, DecimalFormatSymbols.getInstance(locale))

internal fun numericValue(text: String, symbols: DecimalFormatSymbols): BigDecimal? {
    val cps = text.codePoints().toArray().filterNot(::isDirectionMark)
    val first = cps.indexOfFirst { Character.isDigit(it) }
    val last = cps.indexOfLast { Character.isDigit(it) }
    if (first < 0) return null

    val meaningful = cps.filterNot(::isSpace)
    val accounting = meaningful.firstOrNull() == '('.code && meaningful.lastOrNull() == ')'.code
    val hasMinus = cps.indices.any { i ->
        if (i in first..last) false else {
            val cp = cps[i]
            val minus = cp == symbols.minusSign.code || cp == '-'.code || cp == 0x2212
            val before = cps.getOrNull(i - 1)
            val after = cps.getOrNull(i + 1)
            // "US-Dollar" and similar localized affixes are not negative signs.
            minus && !(before != null && after != null &&
                Character.isLetter(before) && Character.isLetter(after))
        }
    }
    val out = StringBuilder()
    if (accounting || hasMinus) out.append('-')
    var decimal = false
    for (i in first..last) {
        val cp = cps[i]
        when {
            Character.isDigit(cp) -> out.append(Character.digit(cp, 10))
            cp == symbols.decimalSeparator.code -> {
                if (decimal) return null
                out.append('.')
                decimal = true
            }
            cp == symbols.groupingSeparator.code || isSpace(cp) -> {
                if (decimal || i == first || i == last ||
                    !Character.isDigit(cps[i - 1]) || !Character.isDigit(cps[i + 1])) return null
            }
            else -> return null
        }
    }
    return out.toString().toBigDecimalOrNull()
}

internal fun numericDirection(old: String, next: String, locale: Locale, countsDown: Boolean? = null): Int {
    if (countsDown != null) return if (countsDown) -1 else 1
    return numericDirection(old, next, DecimalFormatSymbols.getInstance(locale), null)
}

internal fun numericDirection(
    old: String, next: String, symbols: DecimalFormatSymbols, countsDown: Boolean?,
    oldSymbols: DecimalFormatSymbols = symbols,
): Int {
    if (countsDown != null) return if (countsDown) -1 else 1
    val a = numericValue(old, oldSymbols)
    val b = numericValue(next, symbols)
    return if (a != null && b != null && b < a) -1 else 1
}
