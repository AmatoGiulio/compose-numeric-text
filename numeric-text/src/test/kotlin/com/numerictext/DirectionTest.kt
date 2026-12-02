package com.numerictext

import com.numerictext.compose.numericDirection
import com.numerictext.compose.numericValue
import java.math.BigDecimal
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class DirectionTest {
    @Test fun usCurrency() {
        assertEquals(BigDecimal("1249.99"), numericValue("$1,249.99", Locale.US))
        assertEquals(-1, numericDirection("$1,250.00", "$1,249.99", Locale.US))
    }
    @Test fun italianCurrency() {
        assertEquals(BigDecimal("1234.50"), numericValue("1.234,50 €", Locale.ITALY))
        assertEquals(1, numericDirection("1.234,50 €", "1.235,00 €", Locale.ITALY))
    }
    @Test fun accountingAndInvalid() {
        assertEquals(BigDecimal("-10.00"), numericValue("($10.00)", Locale.US))
        assertNull(numericValue("not a number", Locale.US))
        assertEquals(-1, numericDirection("2", "-1", Locale.US))
    }
    @Test fun localizedAffixesAreNotSigns() {
        assertEquals(BigDecimal("1234.50"), numericValue("1.234,50 US-Dollar", Locale.GERMANY))
        assertEquals(BigDecimal("-1234.50"), numericValue("−1.234,50 US-Dollar", Locale.GERMANY))
        assertEquals(BigDecimal("-10.00"), numericValue(" \u200f($10.00) ", Locale.US))
    }
    @Test fun unicodeAndPrecision() {
        assertEquals(BigDecimal("1234.50"), numericValue("1\u202f234,50 €", Locale.FRANCE))
        assertEquals(BigDecimal("-1234.50"), numericValue("\u061c-١٬٢٣٤٫٥٠", Locale.forLanguageTag("ar-EG")))
        assertEquals(-1, numericDirection("9007199254740993", "9007199254740992", Locale.US))
        assertEquals(BigDecimal("12"), numericValue("𝟙𝟚", Locale.US))
    }
    @Test fun ambiguousInputAndExplicitDirection() {
        assertNull(numericValue("1.2.3", Locale.US))
        assertNull(numericValue("1.2,3", Locale.US))
        assertEquals(-1, numericDirection("0", "1", Locale.US, countsDown = true))
        assertEquals(1, numericDirection("2", "1", Locale.US, countsDown = false))
    }
}
