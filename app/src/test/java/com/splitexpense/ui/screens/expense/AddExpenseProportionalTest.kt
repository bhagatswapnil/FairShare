package com.splitexpense.ui.screens.expense

import com.splitexpense.ui.screens.ItemFormState
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.model.itemShares
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class AddExpenseProportionalTest {

    private val all = listOf("a", "b", "c")

    private fun state(proportional: Boolean) = AddExpenseUiState(
        splitAdjustmentsProportionally = proportional,
        expenseItems = listOf(
            ItemFormState(name = "Pizza", amount = "600", assignedMemberIds = setOf("a", "b")),   // 300 each
            ItemFormState(name = "Beer", amount = "5", splitMode = ItemSplitMode.QUANTITY,
                memberWeights = mapOf("c" to "20")),                                                    // c: 100
            ItemFormState(name = "GST 18%", amount = "126", isAdjustment = true),
            ItemFormState(name = "Coupon", amount = "70", isDiscount = true, isAdjustment = true),
        )
    )

    @Test
    fun proportional_adjustmentsFollowItemShares() {
        val s = state(true)
        val shares = itemShares(s.effectiveItems(all), all)
        // base 300/300/100 of 700; adjustments net +56 → 24/24/8
        assertEquals(324.0, shares.getValue("a"), 0.01)
        assertEquals(324.0, shares.getValue("b"), 0.01)
        assertEquals(108.0, shares.getValue("c"), 0.01)
        assertEquals(s.itemsTotal, shares.values.sum(), 0.01)
    }

    @Test
    fun off_adjustmentsSplitEqually() {
        val s = state(false)
        assertSame(s.expenseItems, s.effectiveItems(all))
        val shares = itemShares(s.effectiveItems(all), all)
        assertEquals(300.0 + 56.0 / 3, shares.getValue("a"), 0.01)
        assertEquals(100.0 + 56.0 / 3, shares.getValue("c"), 0.01)
    }

    @Test
    fun savedAdjustmentIsPercentageWithSignKept() {
        val coupon = state(true).effectiveItems(all).first { it.name == "Coupon" }
        assertEquals(ItemSplitMode.PERCENTAGE, coupon.splitMode)
        assertEquals(-70.0, coupon.parsedAmount, 0.001)
        assertEquals(100.0, coupon.memberWeights.values.sumOf { it.toDouble() }, 0.02)
    }
}
