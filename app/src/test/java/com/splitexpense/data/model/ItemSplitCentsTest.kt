package com.splitexpense.data.model

import com.splitexpense.ui.screens.ItemFormState
import com.splitexpense.data.db.entity.ItemSplitMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemSplitCentsTest {

    private val all = listOf("a", "b", "c")

    private fun spec(
        cents: Long,
        mode: ItemSplitMode = ItemSplitMode.EQUAL,
        assignees: Set<String> = emptySet(),
        weights: Map<String, Double> = emptyMap(),
        name: String = "Item"
    ) = ItemSplitSpec(name, cents, mode, assignees, weights)

    @Test
    fun itemisedSplit_sumsExactlyToTotal_acrossModesAndDiscounts() {
        val split = splitItemsIntoCents(
            listOf(
                spec(10_000),                                                              // 100 among 3
                spec(1_000, assignees = setOf("a", "b")),
                spec(999, ItemSplitMode.PERCENTAGE, weights = mapOf("a" to 33.33, "c" to 66.67)),
                spec(700, ItemSplitMode.QUANTITY, weights = mapOf("b" to 1.0, "c" to 2.0)),
                spec(-1_001)                                                               // discount
            ),
            all
        )
        assertEquals(10_000L + 1_000 + 999 + 700 - 1_001, split.totalCents)
        assertEquals(split.totalCents, split.memberCents.values.sum())
    }

    @Test
    fun itemisedSplit_roundsOncePerMember_notPerItem() {
        // Three 1.00 items each split three ways: per-item rounding would give 3 × 0.33 = 0.99 each.
        val split = splitItemsIntoCents(List(3) { spec(100) }, all)
        assertEquals(mapOf("a" to 100L, "b" to 100L, "c" to 100L), split.memberCents)
    }

    @Test
    fun itemWithNobodyToSplitAmong_isRejected() {
        val error = runCatching {
            splitItemsIntoCents(listOf(spec(10_000), spec(500, ItemSplitMode.PERCENTAGE, name = "Wine")), all)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error!!.message!!.contains("Wine"))
    }

    @Test
    fun hasShareholders_flagsPercentageItemsWithoutWeights() {
        assertTrue(ItemFormState(name = "Pizza", amount = "10").hasShareholders(all))
        assertFalse(ItemFormState(name = "Wine", amount = "10", splitMode = ItemSplitMode.PERCENTAGE).hasShareholders(all))
        assertTrue(
            ItemFormState(name = "Wine", amount = "10", splitMode = ItemSplitMode.PERCENTAGE,
                memberWeights = mapOf("a" to "100")).hasShareholders(all)
        )
    }

    @Test
    fun previewItemShares_matchesWhatIsSaved() {
        val items = listOf(ItemFormState(name = "Pizza", amount = "100"))
        val preview = previewItemShares(items, all)
        assertEquals(10_000L, preview.values.sumOf { it.toCents() })
        assertEquals(33.34, preview.getValue("a"), 0.0)
    }

    // ── QUANTITY edit round trip ──────────────────────────────────────────────

    @Test
    fun quantityItemLoadedForEdit_savesBackItsExactTotal() {
        // Stored: total 100.00 over 3 units. The form shows the unit price 33.33; 33.33 × 3 = 99.99.
        val loaded = ItemFormState(
            name = "Beer", amount = (100.0 / 3).toAmountInput(), splitMode = ItemSplitMode.QUANTITY,
            memberWeights = mapOf("a" to "1", "b" to "2"), loadedTotal = 100.0
        )
        assertEquals("33.33", loaded.amount)
        assertEquals(100.0, loaded.parsedAmount, 0.0)
        assertEquals(-100.0, loaded.copy(isDiscount = true).parsedAmount, 0.0)

        // Once the user edits the price, the unit × qty rule applies again.
        assertEquals(120.0, loaded.copy(amount = "40", loadedTotal = null).parsedAmount, 1e-9)
    }
}
