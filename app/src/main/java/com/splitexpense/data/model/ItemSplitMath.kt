package com.splitexpense.data.model

import com.splitexpense.data.db.entity.ItemSplitMode

/**
 * Form-level view of one bill line item, implemented by both `ItemFormState` (Add/Edit Expense)
 * and `ItemFormState` (Scan Bill) so the split math lives in one place.
 */
interface SplittableItem {
    val name: String
    /** Signed item total (negative for discounts; unit × Σqty for QUANTITY). */
    val parsedAmount: Double
    val splitMode: ItemSplitMode
    /** EQUAL only; empty = everyone. */
    val assignedMemberIds: Set<String>
    /** PERCENTAGE → pct strings; QUANTITY → qty strings. */
    val memberWeights: Map<String, String>
    /** Tax / fee / discount / round-off rather than a purchased item. */
    val isAdjustment: Boolean
}

/**
 * The split rule for one item — the single implementation used by the repository (on save) and by
 * the forms (previews). [amount] may be in any unit (currency or cents) and is returned unrounded:
 * EQUAL divides among [assignees] (empty = [allMemberIds]); PERCENTAGE / QUANTITY are normalised by
 * the actual weight sum, so weights needn't total 100. Empty when there is nobody to split among.
 */
fun rawItemShares(
    amount: Double,
    mode: ItemSplitMode,
    assignees: Collection<String>,
    weights: Map<String, Double>,
    allMemberIds: Collection<String>
): Map<String, Double> = when (mode) {
    ItemSplitMode.PERCENTAGE, ItemSplitMode.QUANTITY -> {
        val positive = weights.filterValues { it > 0 }
        val sum = positive.values.sum()
        if (sum <= 0) emptyMap() else positive.mapValues { (_, w) -> amount * w / sum }
    }
    ItemSplitMode.EQUAL -> {
        val people = assignees.ifEmpty { allMemberIds }
        if (people.isEmpty()) emptyMap() else people.associateWith { amount / people.size }
    }
}

private fun SplittableItem.parsedWeights(): Map<String, Double> =
    memberWeights.mapValues { parseAmount(it.value) ?: 0.0 }

/** False when the item's split has nobody to charge (e.g. % mode with no percentages entered). */
fun SplittableItem.hasShareholders(allMemberIds: List<String>): Boolean =
    rawItemShares(1.0, splitMode, assignedMemberIds, parsedWeights(), allMemberIds).isNotEmpty()

/** Unrounded per-member shares of [items]. Negative (discount) items reduce their assignees' shares. */
fun itemShares(items: List<SplittableItem>, allMemberIds: List<String>): Map<String, Double> {
    val result = mutableMapOf<String, Double>()
    items.forEach { item ->
        val amt = item.parsedAmount
        if (amt == 0.0) return@forEach
        rawItemShares(amt, item.splitMode, item.assignedMemberIds, item.parsedWeights(), allMemberIds)
            .forEach { (id, share) -> result[id] = (result[id] ?: 0.0) + share }
    }
    return result
}

/** One line item reduced to what [splitItemsIntoCents] needs. */
data class ItemSplitSpec(
    val name: String,
    val amountCents: Long,
    val mode: ItemSplitMode,
    val assignees: Set<String>,
    val weights: Map<String, Double>
)

fun SplittableItem.toSplitSpec() =
    ItemSplitSpec(name, parsedAmount.toCents(), splitMode, assignedMemberIds, parsedWeights())

/** The result of splitting an itemised bill: whole cents that add up exactly. */
data class ItemisedSplit(val totalCents: Long, val memberCents: Map<String, Long>)

/**
 * Splits items into whole cents per member that sum **exactly** to the items' total: shares are
 * accumulated unrounded across all items, then rounded once per member by largest remainder.
 * Throws [IllegalArgumentException] naming the first item that has nobody to split among —
 * saving it would credit the payer with money nobody owes.
 */
fun splitItemsIntoCents(items: List<ItemSplitSpec>, allMemberIds: List<String>): ItemisedSplit {
    val raw = mutableMapOf<String, Double>()
    items.forEach { item ->
        if (item.amountCents == 0L) return@forEach
        val shares = rawItemShares(item.amountCents.toDouble(), item.mode, item.assignees, item.weights, allMemberIds)
        require(shares.isNotEmpty()) { "Assign at least one person to \"${item.name.ifBlank { "Item" }}\"" }
        shares.forEach { (id, share) -> raw[id] = (raw[id] ?: 0.0) + share }
    }
    val total = items.sumOf { it.amountCents }
    return ItemisedSplit(total, allocateCents(total, raw))
}

/**
 * Per-member amounts exactly as [splitItemsIntoCents] will save them — for on-screen summaries.
 * Falls back to the unrounded [itemShares] while some item still has nobody assigned.
 */
fun previewItemShares(items: List<SplittableItem>, allMemberIds: List<String>): Map<String, Double> =
    runCatching {
        splitItemsIntoCents(items.map { it.toSplitSpec() }, allMemberIds)
            .memberCents.mapValues { it.value.centsToAmount() }
    }.getOrElse { itemShares(items, allMemberIds) }

/**
 * Percentage weights (memberId → "pct", 2 dp) for splitting adjustment items in proportion to each
 * member's share of the regular (non-adjustment) items. Null when no member has a positive share,
 * in which case callers fall back to the adjustment item's own split.
 */
fun proportionalAdjustmentWeights(
    items: List<SplittableItem>,
    allMemberIds: List<String>
): Map<String, String>? {
    val base = itemShares(items.filterNot { it.isAdjustment }, allMemberIds).filterValues { it > 0 }
    val sum = base.values.sum()
    if (sum <= 0) return null
    return base.mapValues { (_, v) -> (Math.round(v / sum * 100 * 100) / 100.0).toString() }
}
