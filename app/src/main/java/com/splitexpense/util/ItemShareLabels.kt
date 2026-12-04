package com.splitexpense.util

import com.splitexpense.data.db.entity.ExpenseItemShare
import com.splitexpense.data.model.toWeightInput

/**
 * Who shares one bill item, as shown on the expense card and in the PDF:
 *  - EQUAL:      [everyone] when it's the whole group, otherwise "Asha, Bilal"
 *  - PERCENTAGE: "Asha 60% · Bilal 40%" — scaled by the actual total, like the split math, so
 *                weights entered as 50 / 30 show their real 63% / 38%
 *  - QUANTITY:   "Asha ×2 · Bilal ×1.5"
 * [nameOf] resolves member ids (null → "?"); [groupSize] is the number of members in the group.
 */
fun itemShareLabel(
    splitMode: String,
    shares: List<ExpenseItemShare>,
    groupSize: Int,
    everyone: String = "Everyone",
    separator: String = " · ",
    nameOf: (String) -> String?
): String {
    if (shares.isEmpty()) return "—"
    fun name(id: String) = nameOf(id) ?: "?"
    return when (splitMode) {
        "PERCENTAGE" -> {
            val total = shares.sumOf { it.weight }
            shares.joinToString(separator) { "${name(it.memberId)} ${Math.round(if (total > 0) it.weight / total * 100 else 0.0)}%" }
        }
        "QUANTITY"   -> shares.joinToString(separator) { "${name(it.memberId)} ×${it.weight.toWeightInput()}" }
        else         -> if (shares.size >= groupSize) everyone else shares.joinToString(", ") { name(it.memberId) }
    }
}
