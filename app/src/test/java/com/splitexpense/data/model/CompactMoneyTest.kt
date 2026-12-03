package com.splitexpense.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class CompactMoneyTest {

    @Test fun designExamples() {
        assertEquals("₹83.7K", formatMoneyCompact(83663.50, "₹"))
        assertEquals("₹1.54L", formatMoneyCompact(154_321.0, "₹"))
        assertEquals("₹31.4K", formatMoneyCompact(31445.68, "₹"))
        assertEquals("₹51.3K", formatMoneyCompact(51_300.0, "₹"))
    }

    @Test fun unitsAndRollover() {
        assertEquals("₹1L", formatMoneyCompact(99_999.0, "₹"))
        assertEquals("₹2.5Cr", formatMoneyCompact(25_000_000.0, "₹"))
        assertEquals("$1M", formatMoneyCompact(999_999.0, "$"))
        assertEquals("$154K", formatMoneyCompact(154_321.0, "$"))
        assertEquals("$2.1B", formatMoneyCompact(2_100_000_000.0, "$"))
        assertEquals("$1K", formatMoneyCompact(1000.0, "$"))
    }

    @Test fun smallAmountsAndSigns() {
        assertEquals("₹950", formatMoneyCompact(950.0, "₹"))
        assertEquals("₹0", formatMoneyCompact(0.0, "₹"))
        assertEquals("₹0.40", formatMoneyCompact(0.4, "₹"))
        assertEquals("−₹6.25K", formatMoneyCompact(-6248.98, "₹"))
        assertEquals("+₹19K", formatMoneyCompact(19006.87, "₹", signed = true))
    }

    @Test fun shareUsesOneRoundingRule() {
        // Goa Trip categories from the design: 74 / 18 / 4 / 2 / 2 %.
        val total = 83663.50
        assertEquals("18%", formatShare(15000.0, total))
        assertEquals("74%", formatShare(61900.0, total))
        assertEquals("<1%", formatShare(100.0, total))
        assertEquals("0%", formatShare(0.0, total))
        assertEquals("0%", formatShare(5.0, 0.0))
        assertEquals("50%", formatShare(0.5, 1.0)) // half-up
    }

    @Test fun wholeUnitsForChartLabels() {
        assertEquals("+₹19,007", formatMoneyWhole(19006.87, "₹", signed = true))
        assertEquals("−₹15,483", formatMoneyWhole(-15482.50, "₹", signed = true))
        assertEquals("₹0", formatMoneyWhole(0.4, "₹", signed = true))
        assertEquals("$1,235", formatMoneyWhole(1234.5, "$"))
    }
}
