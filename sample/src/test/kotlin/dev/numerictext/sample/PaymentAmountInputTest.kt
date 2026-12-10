package dev.numerictext.sample

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class PaymentAmountInputTest {
    @Test
    fun walletShowsTwoFractionDigitsUntilExplicitDecimalEntry() {
        assertEquals("0,00\u00a0€", PaymentWallet.EUR.formatDraft("0"))
        assertEquals("2,00\u00a0€", PaymentWallet.EUR.formatDraft("2"))
        assertEquals("2,\u00a0€", PaymentWallet.EUR.formatDraft("2."))
        assertEquals("2,5\u00a0€", PaymentWallet.EUR.formatDraft("2.5"))
    }

    @Test
    fun entersWholeUnitsAndPreservesTypedFraction() {
        val draft = "2500.207".fold("0", ::editPaymentDraft)
        assertEquals("2500.20", draft)
        assertEquals("$2,500.20", PaymentWallet.USD.formatDraft(draft))
        assertEquals("$2,500.", PaymentWallet.USD.formatDraft("2500."))
        assertEquals("2500.2", editPaymentDraft(draft, '⌫'))
        assertEquals("0", editPaymentDraft("1", '⌫'))
    }

    @Test
    fun convertsEuroBalanceUsingThePublishedRateAndRoundsToCents() {
        val rates = WalletExchangeRates(LocalDate.of(2026, 12, 10), BigDecimal("1.0855"), BigDecimal("0.834185"))
        assertEquals(BigDecimal("15000.00"), rates.available(PaymentWallet.EUR))
        assertEquals(BigDecimal("16282.50"), rates.available(PaymentWallet.USD))
        assertEquals(BigDecimal("12512.78"), rates.available(PaymentWallet.GBP))
        assertEquals(',', PaymentWallet.EUR.decimalSeparator)
        assertEquals("999999", editPaymentDraft("999999", '1'))
    }
}
