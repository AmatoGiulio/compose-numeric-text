package com.numerictext.compose

import java.math.BigDecimal
import java.util.Locale

fun main() {
    check(numericValue("$1,249.99", Locale.US) == BigDecimal("1249.99"))
    check(numericDirection("$1,250.00", "$1,249.99", Locale.US) == -1)
    check(numericValue("1.234,50 €", Locale.ITALY) == BigDecimal("1234.50"))
    check(numericDirection("1.234,50 €", "1.235,00 €", Locale.ITALY) == 1)
    check(numericValue("($10.00)", Locale.US) == BigDecimal("-10.00"))
    check(numericValue("not a number", Locale.US) == null)
    check(numericDirection("2", "-1", Locale.US) == -1)
    println("7 direction smoke checks passed")
}
