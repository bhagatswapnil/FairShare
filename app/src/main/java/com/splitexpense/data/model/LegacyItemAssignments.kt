package com.splitexpense.data.model

import org.json.JSONArray

/**
 * Converts one item's pre-v10 assignment JSON (the old `expense_items.assignedMemberIds` column,
 * also found in version-1 backups) into share rows: memberId → weight.
 *
 *  - EQUAL `["a","b"]` → weight 1.0 each. The legacy `[]` meant "everyone", so it becomes every
 *    member of the group — shares are always explicit now.
 *  - PERCENTAGE / QUANTITY `[{"id":"a","w":60.0}, …]` → their weights; weights ≤ 0 are dropped.
 *
 * Ids that aren't members of the group (members deleted since) are dropped, as is malformed JSON
 * (EQUAL then falls back to everyone, matching how the old readers treated it). Order and
 * duplicates follow the JSON; a duplicated id keeps its first weight.
 */
fun legacyItemShares(splitMode: String, json: String, groupMemberIds: List<String>): List<Pair<String, Double>> {
    val members = groupMemberIds.toSet()
    val weighted = splitMode == "PERCENTAGE" || splitMode == "QUANTITY"
    val parsed: List<Pair<String, Double>>? = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).map { i ->
            if (weighted) {
                val o = arr.getJSONObject(i)
                o.getString("id") to o.getDouble("w")
            } else {
                arr.getString(i) to 1.0
            }
        }
    }.getOrNull()

    val shares = when {
        parsed == null && weighted -> emptyList()
        parsed == null || (!weighted && parsed.isEmpty()) -> groupMemberIds.map { it to 1.0 }
        else -> parsed
    }
    return shares
        .filter { (id, w) -> id in members && w > 0 && w.isFinite() }
        .distinctBy { it.first }
}
