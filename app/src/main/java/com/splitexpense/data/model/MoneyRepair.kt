package com.splitexpense.data.model

// One-time repair of money rows written before amounts were kept in exact cents (DB v8 and older,
// and backups made from them). Run by MIGRATION_8_9 and on every backup restore.

/** A row with an amount, owned by [ownerId] (expense id for splits / items; unused otherwise). */
data class MoneyRow(val id: String, val ownerId: String, val amount: Double)

data class ExpenseMoneyRow(val id: String, val amount: Double, val isItemised: Boolean)

/** New amounts (id → amount) for rows that change; rows not listed are already correct. */
data class MoneyFixes(
    val expenses: Map<String, Double>,
    val splits: Map<String, Double>,
    val items: Map<String, Double>,
    val settlements: Map<String, Double>
) {
    val isEmpty get() = expenses.isEmpty() && splits.isEmpty() && items.isEmpty() && settlements.isEmpty()
}

/**
 * - Every amount is rounded to whole cents.
 * - An itemised expense's amount becomes the sum of its (rounded) items.
 * - Splits that miss their expense total by rounding drift — at most one cent per split, which is
 *   the most per-share rounding can produce — are nudged a cent at a time, largest split first,
 *   until they sum exactly. Bigger gaps aren't rounding (e.g. a legacy item nobody was assigned
 *   to), so they are left alone rather than inventing who owes what.
 */
fun computeMoneyFixes(
    expenses: List<ExpenseMoneyRow>,
    splits: List<MoneyRow>,
    items: List<MoneyRow>,
    settlements: List<MoneyRow>
): MoneyFixes {
    val itemFixes = mutableMapOf<String, Double>()
    val itemCentsByExpense = mutableMapOf<String, Long>()
    items.forEach { item ->
        val cents = item.amount.toCents()
        if (cents.centsToAmount() != item.amount) itemFixes[item.id] = cents.centsToAmount()
        itemCentsByExpense[item.ownerId] = (itemCentsByExpense[item.ownerId] ?: 0L) + cents
    }

    val expenseFixes = mutableMapOf<String, Double>()
    val expenseCents = expenses.associate { e ->
        val cents = (if (e.isItemised) itemCentsByExpense[e.id] else null) ?: e.amount.toCents()
        if (cents.centsToAmount() != e.amount) expenseFixes[e.id] = cents.centsToAmount()
        e.id to cents
    }

    val splitFixes = mutableMapOf<String, Double>()
    splits.groupBy { it.ownerId }.forEach { (expenseId, rows) ->
        val rounded = rows.associate { it.id to it.amount.toCents() }.toMutableMap()
        val total = expenseCents[expenseId]
        val drift = if (total == null) 0L else total - rounded.values.sum()
        if (drift != 0L && kotlin.math.abs(drift) <= rows.size) {
            val step = if (drift > 0) 1L else -1L
            val largestFirst = rows.sortedWith(compareByDescending<MoneyRow> { kotlin.math.abs(it.amount) }.thenBy { it.id })
            repeat(kotlin.math.abs(drift).toInt()) { i ->
                val id = largestFirst[i % largestFirst.size].id
                rounded[id] = rounded.getValue(id) + step
            }
        }
        rows.forEach { row ->
            val fixed = rounded.getValue(row.id).centsToAmount()
            if (fixed != row.amount) splitFixes[row.id] = fixed
        }
    }

    val settlementFixes = settlements
        .mapNotNull { s -> roundToCents(s.amount).takeIf { it != s.amount }?.let { s.id to it } }
        .toMap()

    return MoneyFixes(expenseFixes, splitFixes, itemFixes, settlementFixes)
}
