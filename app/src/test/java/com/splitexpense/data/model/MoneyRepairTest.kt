package com.splitexpense.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyRepairTest {

    @Test
    fun legacyEqualSplit_driftIsRemoved() {
        // Pre-fix data: 100 split three ways stored as 3 × 33.33.
        val fixes = computeMoneyFixes(
            expenses = listOf(ExpenseMoneyRow("e1", 100.0, isItemised = false)),
            splits = listOf(MoneyRow("s1", "e1", 33.33), MoneyRow("s2", "e1", 33.33), MoneyRow("s3", "e1", 33.33)),
            items = emptyList(),
            settlements = emptyList()
        )
        assertEquals(1, fixes.splits.size)
        assertEquals(33.34, fixes.splits.values.single(), 0.0)
    }

    @Test
    fun consistentData_isLeftAlone() {
        val fixes = computeMoneyFixes(
            expenses = listOf(ExpenseMoneyRow("e1", 100.0, isItemised = false)),
            splits = listOf(MoneyRow("s1", "e1", 50.0), MoneyRow("s2", "e1", 50.0)),
            items = emptyList(),
            settlements = listOf(MoneyRow("t1", "g", 25.5))
        )
        assertTrue(fixes.isEmpty)
    }

    @Test
    fun gapLargerThanRounding_isNotPapered_over() {
        // A legacy item nobody was assigned to left 5.00 unsplit — not rounding, so don't guess.
        val fixes = computeMoneyFixes(
            expenses = listOf(ExpenseMoneyRow("e1", 105.0, isItemised = false)),
            splits = listOf(MoneyRow("s1", "e1", 50.0), MoneyRow("s2", "e1", 50.0)),
            items = emptyList(),
            settlements = emptyList()
        )
        assertTrue(fixes.splits.isEmpty())
    }

    @Test
    fun itemisedExpense_amountBecomesSumOfRoundedItems_andSplitsFollow() {
        val fixes = computeMoneyFixes(
            expenses = listOf(ExpenseMoneyRow("e1", 99.995, isItemised = true)),     // 33.33 × 1.5 + 50
            splits = listOf(MoneyRow("s1", "e1", 50.0), MoneyRow("s2", "e1", 49.99)),
            items = listOf(MoneyRow("i1", "e1", 49.995), MoneyRow("i2", "e1", 50.0)),
            settlements = listOf(MoneyRow("t1", "g", 33.333333))
        )
        assertEquals(50.0, fixes.items.getValue("i1"), 0.0)
        assertEquals(100.0, fixes.expenses.getValue("e1"), 0.0)
        // The missing cent goes to the largest split, so the splits now sum to exactly 100.00.
        assertEquals(50.01, fixes.splits.getValue("s1"), 0.0)
        assertFalse("s2" in fixes.splits)
        assertEquals(33.33, fixes.settlements.getValue("t1"), 0.0)
    }
}
