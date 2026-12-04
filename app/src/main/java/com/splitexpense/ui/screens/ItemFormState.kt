package com.splitexpense.ui.screens

import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.model.SplittableItem
import com.splitexpense.data.model.parseAmount
import com.splitexpense.data.model.proportionalAdjustmentWeights
import com.splitexpense.data.model.toAmountInput
import java.util.UUID

/**
 * One editable bill line item — shared by Add / Edit Expense and Scan Bill review (both used to
 * keep identical copies of this class).
 */
data class ItemFormState(
    /** Stable row id: the DB id in edit mode, a fresh UUID for new rows (the repository upserts by it). */
    val id: String = UUID.randomUUID().toString(),
    override val name: String = "",
    /** EQUAL/PERCENTAGE: total amount. QUANTITY: unit price (total = unitPrice × totalQty). */
    val amount: String = "",
    override val splitMode: ItemSplitMode = ItemSplitMode.EQUAL,
    /** EQUAL only; empty = everyone. */
    override val assignedMemberIds: Set<String> = emptySet(),
    /** PERCENTAGE → pct strings; QUANTITY → qty strings. */
    override val memberWeights: Map<String, String> = emptyMap(),
    /** When true the item amount is treated as negative (discount / offer reduction). */
    val isDiscount: Boolean = false,
    /** Tax, fee, discount or round-off (vs. a purchased item). Split proportionally when enabled. */
    override val isAdjustment: Boolean = false,
    /**
     * QUANTITY rows loaded in edit mode: the exact stored total (unsigned). The unit price shown in
     * [amount] is total ÷ Σqty rounded to cents, so recomputing unit × qty could drift (100 / 3 →
     * 33.33 × 3 = 99.99). Used until the user edits the price, quantities or split mode.
     */
    val loadedTotal: Double? = null
) : SplittableItem {
    override val parsedAmount: Double get() {
        val raw = when (splitMode) {
            ItemSplitMode.EQUAL, ItemSplitMode.PERCENTAGE -> parseAmount(amount) ?: 0.0
            ItemSplitMode.QUANTITY -> loadedTotal ?: run {
                val unit = parseAmount(amount) ?: 0.0
                val totalQty = memberWeights.values.sumOf { parseAmount(it) ?: 0.0 }
                unit * totalQty
            }
        }
        return if (isDiscount) -raw else raw
    }
}

/**
 * The items as they'll be saved with proportional adjustments on: each adjustment item becomes a
 * PERCENTAGE item weighted by every member's share of the regular items
 * ([proportionalAdjustmentWeights]); the amount is |parsedAmount| so QUANTITY rows convert, and the
 * discount sign is kept. Unchanged when no member has a positive regular-item share.
 */
fun List<ItemFormState>.withProportionalAdjustments(allMemberIds: List<String>): List<ItemFormState> {
    val pctWeights = proportionalAdjustmentWeights(this, allMemberIds) ?: return this
    return map { item ->
        if (!item.isAdjustment) item
        else item.copy(
            amount            = Math.abs(item.parsedAmount).toAmountInput(),
            splitMode         = ItemSplitMode.PERCENTAGE,
            assignedMemberIds = emptySet(),
            memberWeights     = pctWeights,
            loadedTotal       = null
        )
    }
}
