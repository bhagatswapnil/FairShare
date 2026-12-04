package com.splitexpense.ui.screens

import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.db.entity.SplitType
import com.splitexpense.ui.screens.expense.AddExpenseUiState
import com.splitexpense.ui.screens.scan.ScanBillUiState
import com.splitexpense.ui.screens.scan.ScanPhase
import org.json.JSONArray
import org.json.JSONObject

// Form snapshots for SavedStateHandle, so in-progress forms survive the process being killed in
// the background (e.g. while the user checks a payment app). A Bundle can't hold these nested data
// classes, so each form is stored as one JSON string. Only user-entered fields are saved; members,
// currency and loading flags are reloaded. Decoding never throws: a bad snapshot returns null and
// the form simply starts fresh.

private fun JSONObject.putStrings(key: String, values: Collection<String>) = put(key, JSONArray(values))

private fun JSONObject.strings(key: String): List<String> {
    val arr = optJSONArray(key) ?: return emptyList()
    return (0 until arr.length()).map { arr.getString(it) }
}

private fun JSONObject.putStringMap(key: String, map: Map<String, String>) =
    put(key, JSONObject().also { o -> map.forEach { (k, v) -> o.put(k, v) } })

private fun JSONObject.stringMap(key: String): Map<String, String> {
    val o = optJSONObject(key) ?: return emptyMap()
    return o.keys().asSequence().associateWith { o.getString(it) }
}

private inline fun <reified E : Enum<E>> JSONObject.enumOr(key: String, default: E): E =
    runCatching { enumValueOf<E>(getString(key)) }.getOrDefault(default)

// ── Bill items (same shape in both forms) ─────────────────────────────────────

private fun ItemFormState.toJson(): JSONObject = JSONObject().apply {
    put("id", id); put("name", name); put("amount", amount)
    put("mode", splitMode.name)
    putStrings("assigned", assignedMemberIds)
    putStringMap("weights", memberWeights)
    put("discount", isDiscount); put("adjustment", isAdjustment)
    loadedTotal?.let { put("loadedTotal", it) }
}

private fun itemFromJson(o: JSONObject) = ItemFormState(
    id                = o.getString("id"),
    name              = o.optString("name"),
    amount            = o.optString("amount"),
    splitMode         = o.enumOr("mode", ItemSplitMode.EQUAL),
    assignedMemberIds = o.strings("assigned").toSet(),
    memberWeights     = o.stringMap("weights"),
    isDiscount        = o.optBoolean("discount"),
    isAdjustment      = o.optBoolean("adjustment"),
    loadedTotal       = if (o.has("loadedTotal")) o.getDouble("loadedTotal") else null
)

private fun List<ItemFormState>.toJsonArray() = JSONArray().also { arr -> forEach { arr.put(it.toJson()) } }

private fun JSONObject.items(key: String): List<ItemFormState> {
    val arr = optJSONArray(key) ?: return emptyList()
    return (0 until arr.length()).map { itemFromJson(arr.getJSONObject(it)) }
}

// ── Add / Edit Expense ────────────────────────────────────────────────────────

/** Form fields of [AddExpenseUiState] plus the view model's item bookkeeping. */
data class AddExpenseSnapshot(
    val state: AddExpenseUiState,
    val originalItemIds: Set<String>,
    val pendingItemDeletes: Set<String>
)

fun encodeAddExpenseForm(
    s: AddExpenseUiState,
    originalItemIds: Set<String> = emptySet(),
    pendingItemDeletes: Set<String> = emptySet()
): String = JSONObject().apply {
    put("description", s.description)
    put("amount", s.amount)
    put("paidById", s.paidById)
    put("category", s.category.name)
    put("date", s.date)
    put("splitType", s.splitType.name)
    putStrings("selected", s.selectedMemberIds)
    putStringMap("customSplits", s.customSplits)
    put("proportional", s.splitAdjustmentsProportionally)
    put("items", s.expenseItems.toJsonArray())
    putStrings("originalItemIds", originalItemIds)
    putStrings("pendingDeletes", pendingItemDeletes)
}.toString()

/** Applies a snapshot's form fields onto [base] (which keeps members, currency, etc.). */
fun decodeAddExpenseForm(json: String, base: AddExpenseUiState): AddExpenseSnapshot? = runCatching {
    val o = JSONObject(json)
    AddExpenseSnapshot(
        state = base.copy(
            description       = o.optString("description"),
            amount            = o.optString("amount"),
            paidById          = o.optString("paidById"),
            category          = o.enumOr("category", Category.OTHER),
            date              = o.optLong("date", base.date),
            splitType         = o.enumOr("splitType", SplitType.EQUAL),
            selectedMemberIds = o.strings("selected").toSet(),
            customSplits      = o.stringMap("customSplits"),
            splitAdjustmentsProportionally = o.optBoolean("proportional", true),
            expenseItems      = o.items("items")
        ),
        originalItemIds    = o.strings("originalItemIds").toSet(),
        pendingItemDeletes = o.strings("pendingDeletes").toSet()
    )
}.getOrNull()

// ── Scan Bill review ──────────────────────────────────────────────────────────

/** The REVIEW phase of [ScanBillUiState] — a parsed bill the user may have spent minutes assigning. */
fun encodeScanReview(s: ScanBillUiState): String = JSONObject().apply {
    put("description", s.description)
    put("category", s.category.name)
    put("date", s.date)
    put("paidById", s.paidById)
    s.receiptTotal?.let { put("receiptTotal", it) }
    put("proportional", s.splitAdjustmentsProportionally)
    put("items", s.items.toJsonArray())
}.toString()

/** Restores a saved review onto [base], landing in the REVIEW phase. */
fun decodeScanReview(json: String, base: ScanBillUiState): ScanBillUiState? = runCatching {
    val o = JSONObject(json)
    base.copy(
        phase        = ScanPhase.REVIEW,
        description  = o.optString("description"),
        category     = o.enumOr("category", Category.FOOD),
        date         = o.optLong("date", base.date),
        paidById     = o.optString("paidById"),
        receiptTotal = if (o.has("receiptTotal")) o.getDouble("receiptTotal") else null,
        splitAdjustmentsProportionally = o.optBoolean("proportional", true),
        items = o.items("items")
    )
}.getOrNull()
