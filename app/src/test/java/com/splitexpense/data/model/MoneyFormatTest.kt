package com.splitexpense.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class MoneyFormatTest {

    @Test fun groupsThousandsForWesternCurrencies() {
        assertEquals("$0.00", formatMoney(0.0, "$"))
        assertEquals("$999.50", formatMoney(999.5, "$"))
        assertEquals("$1,000.00", formatMoney(1000.0, "$"))
        assertEquals("€123,456.78", formatMoney(123456.78, "€"))
        assertEquals("£1,234,567.00", formatMoney(1234567.0, "£"))
    }

    @Test fun groupsIndianStyleForRupees() {
        assertEquals("₹83,663.50", formatMoney(83663.5, "₹"))
        assertEquals("₹1,23,456.78", formatMoney(123456.78, "₹"))
        assertEquals("₹12,34,56,789.00", formatMoney(123456789.0, "₹"))
        assertEquals("₨1,00,000.00", formatMoney(100000.0, "₨"))
    }

    @Test fun minusGoesBeforeTheSymbol() {
        assertEquals("−₹6,248.98", formatMoney(-6248.98, "₹"))
        assertEquals("+₹12.00", formatMoney(12.0, "₹", signed = true))
        assertEquals("−₹12.00", formatMoney(-12.0, "₹", signed = true))
    }

    @Test fun amountsThatRoundToZeroAreUnsigned() {
        assertEquals("₹0.00", formatMoney(-0.001, "₹"))
        assertEquals("₹0.00", formatMoney(0.004, "₹", signed = true))
    }

    @Test fun roundsHalfUpToCents() {
        assertEquals("$1.01", formatMoney(1.005, "$"))
        assertEquals("$0.10", formatMoney(0.1 + 0.2 - 0.2, "$"))
    }

    @Test fun ignoresDeviceLocale() {
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("€83,663.50", formatMoney(83663.5, "€"))
            assertEquals("33.33%", formatPercent(33.333))
        } finally {
            Locale.setDefault(saved)
        }
    }

    @Test fun formatsPercentages() {
        assertEquals("60%", formatPercent(60.0))
        assertEquals("33.33%", formatPercent(100.0 / 3))
        assertEquals("12.5%", formatPercent(12.5))
    }

    @Test fun nonFiniteFormatsAsZero() {
        assertEquals("₹0.00", formatMoney(Double.NaN, "₹"))
    }
}
