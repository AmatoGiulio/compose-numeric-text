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
}
