package com.splitexpense.ui.screens.scan

import com.splitexpense.ui.screens.ItemFormState
import com.splitexpense.data.db.entity.ItemSplitMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ProportionalAdjustmentsTest {

    private val all = listOf("a", "b")

    // Spice Garden receipt: A ordered 800 of food, B ordered 200; then discount, service, taxes, round-off.
    private fun receipt(proportional: Boolean) = ScanBillUiState(
        splitAdjustmentsProportionally = proportional,
        receiptTotal = 993.0,
        items = listOf(
            ItemFormState(name = "Paneer Tikka", amount = "320.00", assignedMemberIds = setOf("a")),
            ItemFormState(name = "Butter Naan x4", amount = "240.00", assignedMemberIds = setOf("a")),
            ItemFormState(name = "Dal Makhani", amount = "240.00", assignedMemberIds = setOf("a")),
            ItemFormState(name = "Lime Soda x2", amount = "200.00", assignedMemberIds = setOf("b")),
            ItemFormState(name = "Disc 10%", amount = "100.00", isDiscount = true, isAdjustment = true),
            ItemFormState(name = "Service 5%", amount = "45.00", isAdjustment = true),
            ItemFormState(name = "CGST", amount = "23.63", isAdjustment = true),
            ItemFormState(name = "SGST", amount = "23.63", isAdjustment = true),
            ItemFormState(name = "Round Off", amount = "0.74", isAdjustment = true),
        )
    )

    @Test
    fun proportional_splitsAdjustmentsByItemShare() {
        val totals = receipt(proportional = true).memberTotals(all)
        // Adjustments net to -7.00 → A pays 80 %, B 20 %
        assertEquals(800.0 - 7.0 * 0.8, totals.getValue("a"), 0.001)
        assertEquals(200.0 - 7.0 * 0.2, totals.getValue("b"), 0.001)
        assertEquals(993.0, totals.values.sum(), 0.001)
    }

    @Test
    fun disabled_splitsAdjustmentsEqually() {
        val totals = receipt(proportional = false).memberTotals(all)
        assertEquals(800.0 - 3.5, totals.getValue("a"), 0.001)
        assertEquals(200.0 - 3.5, totals.getValue("b"), 0.001)
    }

    @Test
    fun effectiveItems_convertsAdjustmentsToPercentage_andKeepsSign() {
        val items = receipt(proportional = true).effectiveItems(all)
        val disc = items.first { it.name == "Disc 10%" }
        assertEquals(ItemSplitMode.PERCENTAGE, disc.splitMode)
        assertEquals(-100.0, disc.parsedAmount, 0.001)
        assertEquals("80.0", disc.memberWeights["a"])
        assertEquals("20.0", disc.memberWeights["b"])
        // regular items untouched
        assertEquals(ItemSplitMode.EQUAL, items.first { it.name == "Paneer Tikka" }.splitMode)
    }

    @Test
    fun quantityModeAdjustment_convertsUnitPriceToTotal() {
        val s = ScanBillUiState(items = listOf(
            ItemFormState(name = "Food", amount = "100"),
            ItemFormState(name = "Tip", amount = "5", splitMode = ItemSplitMode.QUANTITY,
                memberWeights = mapOf("a" to "2"), isAdjustment = true)   // 5 × 2 = 10
        ))
        val tip = s.effectiveItems(all).first { it.name == "Tip" }
        assertEquals(10.0, tip.parsedAmount, 0.001)
    }

    @Test
    fun noRegularItemShares_fallsBackToOwnSplit() {
        val s = ScanBillUiState(items = listOf(ItemFormState(name = "GST", amount = "10", isAdjustment = true)))
        assertSame(s.items, s.effectiveItems(all))
    }

    @Test
    fun totalMismatch() {
        assertNull(receipt(true).totalMismatch)
        val missingTax = receipt(true).let { it.copy(items = it.items.filterNot { i -> i.name == "CGST" }) }
        assertEquals(-23.63, missingTax.totalMismatch!!, 0.001)
    }
}
