package com.splitexpense.ui.screens

import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.db.entity.SplitType
import com.splitexpense.ui.screens.expense.AddExpenseUiState
import com.splitexpense.ui.screens.scan.ScanBillUiState
import com.splitexpense.ui.screens.scan.ScanPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormStateJsonTest {

    @Test
    fun addExpenseForm_roundTripsEveryUserField() {
        val form = AddExpenseUiState(
            description = "Dinner \"at\" Joe's",
            amount = "1234.5",
            paidById = "a",
            category = Category.FOOD,
            splitType = SplitType.PERCENTAGE,
            selectedMemberIds = setOf("a", "b"),
            customSplits = mapOf("a" to "60", "b" to "40"),
            splitAdjustmentsProportionally = false,
            expenseItems = listOf(
                ItemFormState(id = "i1", name = "Beer", amount = "33.33", splitMode = ItemSplitMode.QUANTITY,
                    memberWeights = mapOf("a" to "1", "b" to "2"), loadedTotal = 100.0),
                ItemFormState(id = "i2", name = "Coupon", amount = "50", assignedMemberIds = setOf("b"),
                    isDiscount = true, isAdjustment = true)
            )
        )
        val json = encodeAddExpenseForm(form, originalItemIds = setOf("i1", "old"), pendingItemDeletes = setOf("old"))
        val restored = decodeAddExpenseForm(json, AddExpenseUiState(currencySymbol = "€"))!!

        assertEquals(form.copy(currencySymbol = "€"), restored.state)
        assertEquals(setOf("i1", "old"), restored.originalItemIds)
        assertEquals(setOf("old"), restored.pendingItemDeletes)
    }

    @Test
    fun scanReview_roundTripsAndLandsInReview() {
        val review = ScanBillUiState(
            phase = ScanPhase.REVIEW,
            description = "Spice Garden",
            category = Category.DRINKS,
            paidById = "b",
            receiptTotal = 993.0,
            splitAdjustmentsProportionally = false,
            items = listOf(
                ItemFormState(id = "x", name = "Paneer", amount = "320.00", assignedMemberIds = setOf("a")),
                ItemFormState(id = "y", name = "Disc", amount = "100.00", splitMode = ItemSplitMode.PERCENTAGE,
                    memberWeights = mapOf("a" to "50", "b" to "50"), isDiscount = true, isAdjustment = true)
            )
        )
        val restored = decodeScanReview(encodeScanReview(review), ScanBillUiState(currencySymbol = "$"))!!
        assertEquals(review.copy(currencySymbol = "$"), restored)
    }

    @Test
    fun corruptSnapshots_areIgnored() {
        assertNull(decodeAddExpenseForm("not json", AddExpenseUiState()))
        assertNull(decodeScanReview("{\"items\": [{}]}", ScanBillUiState()))
    }
}
