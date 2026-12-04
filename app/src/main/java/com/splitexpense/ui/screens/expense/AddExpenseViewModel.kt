package com.splitexpense.ui.screens.expense

import com.splitexpense.ui.screens.ItemFormState
import com.splitexpense.ui.screens.withProportionalAdjustments
import androidx.lifecycle.*
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.splitexpense.SplitExpenseApplication
import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.db.entity.Expense
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.db.entity.SplitType
import com.splitexpense.data.model.SplittableItem
import com.splitexpense.data.model.allocateByWeight
import com.splitexpense.data.model.findMe
import com.splitexpense.data.model.centsToAmount
import com.splitexpense.data.model.hasShareholders
import com.splitexpense.data.model.parseAmount
import com.splitexpense.data.model.splitEvenly
import com.splitexpense.data.model.toAmountInput
import com.splitexpense.data.model.toCents
import com.splitexpense.data.model.toWeightInput
import com.splitexpense.data.model.proportionalAdjustmentWeights
import com.splitexpense.data.repository.BillItemData
import com.splitexpense.data.repository.ExpenseRepository
import com.splitexpense.ui.screens.decodeAddExpenseForm
import com.splitexpense.ui.screens.encodeAddExpenseForm
import com.splitexpense.util.AppSettingsManager
import com.splitexpense.util.currencySymbolFor
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID


data class AddExpenseUiState(
    val members: List<Member> = emptyList(),
    val description: String = "",
    val amount: String = "",
    val paidById: String = "",
    val category: Category = Category.OTHER,
    /** When the expense happened (epoch ms). Defaults to now; edit mode loads the stored date. */
    val date: Long = System.currentTimeMillis(),
    val splitType: SplitType = SplitType.EQUAL,
    val selectedMemberIds: Set<String> = emptySet(),
    val customSplits: Map<String, String> = emptyMap(),
    /** Non-empty when the user is working with an itemised bill. */
    val expenseItems: List<ItemFormState> = emptyList(),
    /**
     * When true, adjustment items (tax / fees / discounts / round-off) are split in proportion to
     * each member's share of the regular items; when false they use their own split (equal by default).
     */
    val splitAdjustmentsProportionally: Boolean = true,
    /** The owning group's currency symbol (e.g. "₹", "$"). Defaults to "₹" until loaded. */
    val currencySymbol: String = "₹",
    /** True in edit mode until the expense + splits + items are loaded from the DB. */
    val isInitializing: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null,
    val saved: Boolean = false
) {
    /** Computed total when items drive the expense; ignored when items are empty. */
    val itemsTotal: Double get() = expenseItems.sumOf { it.parsedAmount }

    /** True when adjustment items will be split proportionally on save. */
    val isProportionalActive: Boolean get() =
        splitAdjustmentsProportionally && expenseItems.any { it.isAdjustment }

    /**
     * Items as they will be saved. With proportional mode on, each adjustment item becomes a
     * PERCENTAGE item weighted by every member's share of the regular items (see
     * [proportionalAdjustmentWeights]); falls back to the item's own split if there's no base.
     */
    fun effectiveItems(allMemberIds: List<String>): List<ItemFormState> =
        if (!isProportionalActive) expenseItems else expenseItems.withProportionalAdjustments(allMemberIds)
}

class AddExpenseViewModel(
    private val repository: ExpenseRepository,
    private val groupId: String,
    private val appSettingsManager: AppSettingsManager,
    private val expenseId: String? = null,  // non-null → edit mode
    /** Holds a JSON snapshot of the form so it survives the process being killed in the background. */
    private val savedStateHandle: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _state = MutableStateFlow(
        // In edit mode keep the form hidden until the expense data is loaded,
        // preventing a jarring empty-form → filled-form layout shift.
        AddExpenseUiState(isInitializing = expenseId != null)
    )
    val state: StateFlow<AddExpenseUiState> = _state.asStateFlow()

    // Holds the original expense entity in edit mode (preserves id / date / groupId)
    private var originalExpense: Expense? = null

    val isEditing: Boolean get() = expenseId != null

    /**
     * IDs of expense-item rows that existed in the DB when the form was opened in edit mode.
     * Used to distinguish "remove an item that was already persisted" from "remove a brand-new
     * item that was never written to the DB" — only the former needs a DB DELETE on save.
     */
    private var originalItemIds = emptySet<String>()

    /**
     * Accumulates DB-backed item IDs that the user removed during this editing session.
     * Populated only in [onRemoveItem] and consumed (then cleared) inside [saveExpense].
     * No DB operation is triggered by removal itself — deletes happen exclusively on save.
     */
    private val pendingItemDeletes = mutableSetOf<String>()

    /** Form snapshot right after edit-mode load; [hasUnsavedChanges] compares against it. */
    private var loadedSnapshot: String? = savedStateHandle[KEY_LOADED]

    /** True when leaving now would throw away something the user typed (drives "Discard changes?"). */
    fun hasUnsavedChanges(): Boolean {
        val s = _state.value
        if (s.saved || s.isInitializing) return false
        return if (isEditing) {
            loadedSnapshot?.let { it != encodeAddExpenseForm(s) } ?: false
        } else {
            s.description.isNotBlank() || s.amount.isNotBlank() || s.expenseItems.isNotEmpty() ||
                s.customSplits.values.any { it.isNotBlank() }
        }
    }


    init {
        // Restore a form the system killed mid-edit, before anything else touches the state.
        val restored = savedStateHandle.get<String>(KEY_FORM)?.let { decodeAddExpenseForm(it, _state.value) }
        if (restored != null) {
            _state.value = restored.state.copy(isInitializing = false)
            originalItemIds = restored.originalItemIds
            pendingItemDeletes.addAll(restored.pendingItemDeletes)
        }

        // Keep the snapshot current. Skipped while loading (an empty form must never overwrite it).
        viewModelScope.launch {
            _state
                .filter { !it.isInitializing && !it.saved }
                .map { encodeAddExpenseForm(it, originalItemIds, pendingItemDeletes) }
                .distinctUntilChanged()
                .collect { savedStateHandle[KEY_FORM] = it }
        }

        viewModelScope.launch {
            // 0. Load the app-wide currency symbol so amount fields render the right prefix.
            appSettingsManager.currencyCode.collect { code ->
                _state.update { it.copy(currencySymbol = currencySymbolFor(code)) }
            }
        }

        viewModelScope.launch {
            // 1. Load members
            repository.getMembersForGroup(groupId).collect { members ->
                _state.update { cur ->
                    cur.copy(
                        members = members,
                        // New expenses default to "you" as the payer when your name matches a member.
                        paidById = if (cur.paidById.isEmpty() && members.isNotEmpty())
                            (findMe(members, appSettingsManager.myName.value) ?: members.first()).id
                        else cur.paidById,
                        selectedMemberIds = if (!isEditing && cur.selectedMemberIds.isEmpty())
                            members.map { it.id }.toSet()
                        else
                            cur.selectedMemberIds
                    )
                }
            }
        }

        // 2. In edit mode, pre-fill from existing expense + items
        if (expenseId != null) {
            viewModelScope.launch {
                val loadStart = System.currentTimeMillis()

                val expense = repository.getExpenseById(expenseId) ?: run {
                    // Expense deleted externally while the screen was being opened.
                    // Clear the spinner and show an error rather than hanging forever.
                    _state.update { it.copy(isInitializing = false, error = "Expense not found — it may have been deleted.") }
                    return@launch
                }
                originalExpense = expense
                // Restored after process death: the form already holds the user's edits — keep them.
                if (restored != null) return@launch

                // Run splits and (conditionally) items in parallel — items query skipped
                // entirely for non-itemised expenses thanks to the isItemised flag.
                val splitsDeferred = async { repository.getSplitsForExpenseOnce(expenseId) }
                val itemsDeferred  = if (expense.isItemised) {
                    async { repository.getItemsForExpenseOnce(expenseId) }
                } else null
                val sharesDeferred = if (expense.isItemised) {
                    async { repository.getItemSharesForExpenseOnce(expenseId) }
                } else null

                val splits = splitsDeferred.await()
                val items  = itemsDeferred?.await() ?: emptyList()
                val sharesByItem = (sharesDeferred?.await() ?: emptyList()).groupBy { it.itemId }

                val splitMap: Map<String, String> = when (expense.splitType) {
                    SplitType.EQUAL      -> emptyMap()
                    SplitType.PERCENTAGE -> splits.associate { it.memberId to roundPercent(it.percentage).toWeightInput() }
                    SplitType.AMOUNT     -> splits.associate { it.memberId to it.amount.toAmountInput() }
                }

                val itemStates = items.map { item ->
                    val mode = try { ItemSplitMode.valueOf(item.splitMode) } catch (_: Exception) { ItemSplitMode.EQUAL }
                    val isDiscount = item.amount < 0
                    val absAmount = Math.abs(item.amount)
                    when (mode) {
                        ItemSplitMode.EQUAL -> {
                            val ids = sharesByItem[item.id].orEmpty().map { it.memberId }.toSet()
                            ItemFormState(id = item.id, name = item.name,
                                amount = absAmount.toAmountInput(),
                                splitMode = mode, assignedMemberIds = ids, isDiscount = isDiscount,
                                isAdjustment = item.isAdjustment)
                        }
                        ItemSplitMode.PERCENTAGE, ItemSplitMode.QUANTITY -> {
                            val weights = sharesByItem[item.id].orEmpty()
                                .associate { it.memberId to it.weight.toWeightInput() }
                            // QUANTITY mode stores the total in the DB; the form edits the unit price.
                            // Keep the exact total too, so an unedited row saves back unchanged.
                            val totalQty = weights.values.sumOf { parseAmount(it) ?: 0.0 }
                            val isQty = mode == ItemSplitMode.QUANTITY && totalQty > 0
                            val displayAmt = if (isQty) absAmount / totalQty else absAmount
                            ItemFormState(id = item.id, name = item.name,
                                amount = displayAmt.toAmountInput(), splitMode = mode, memberWeights = weights,
                                isDiscount = isDiscount, isAdjustment = item.isAdjustment,
                                loadedTotal = if (isQty) absAmount else null)
                        }
                    }
                }

                // Adjustment rows saved proportionally are stored as PERCENTAGE. Infer the toggle from
                // that (all-EQUAL adjustments ⇒ it was off) and, when on, reset those rows to the
                // default equal split so their weights are re-derived from the current items and
                // switching the toggle off really means "split equally".
                val adjustments = itemStates.filter { it.isAdjustment }
                val proportional = adjustments.isEmpty() ||
                    adjustments.any { it.splitMode == ItemSplitMode.PERCENTAGE }
                val loadedItems = if (!proportional) itemStates else itemStates.map { st ->
                    if (!st.isAdjustment) st
                    else st.copy(
                        amount            = Math.abs(st.parsedAmount).toAmountInput(),
                        splitMode         = ItemSplitMode.EQUAL,
                        assignedMemberIds = emptySet(),
                        memberWeights     = emptyMap(),
                        loadedTotal       = null
                    )
                }

                // Remember which item IDs came from the DB so onRemoveItem can
                // schedule only those for deletion (new items added in this session
                // are never written to the DB and need no DELETE).
                originalItemIds = itemStates.map { it.id }.toSet()

                // Guarantee the spinner is visible for at least MIN_INIT_MS so the
                // form doesn't flash in on fast devices causing a jarring layout jump.
                // If loading already took longer, this is a no-op.
                val elapsed = System.currentTimeMillis() - loadStart
                if (elapsed < MIN_INIT_MS) delay(MIN_INIT_MS - elapsed)

                _state.update { cur ->
                    cur.copy(
                        description       = expense.description,
                        amount            = expense.amount.toAmountInput(),
                        paidById          = expense.paidById,
                        category          = expense.category,
                        date              = expense.date,
                        splitType         = expense.splitType,
                        selectedMemberIds = splits.map { it.memberId }.toSet(),
                        customSplits      = splitMap,
                        expenseItems      = loadedItems,
                        splitAdjustmentsProportionally = proportional,
                        isInitializing    = false
                    )
                }
                loadedSnapshot = encodeAddExpenseForm(_state.value).also { savedStateHandle[KEY_LOADED] = it }
            }
        }
    }

    // ── Standard field actions ─────────────────────────────────────────────────

    fun onDescriptionChange(v: String) = _state.update { it.copy(description = v, error = null) }
    fun onAmountChange(v: String)      = _state.update { it.copy(amount = v, error = null) }
    fun onItemDiscountToggle(index: Int) = updateItem(index) { it.copy(isDiscount = !it.isDiscount) }
    fun onItemAdjustmentToggle(index: Int) = updateItem(index) { it.copy(isAdjustment = !it.isAdjustment) }
    fun onToggleProportionalAdjustments() =
        _state.update { it.copy(splitAdjustmentsProportionally = !it.splitAdjustmentsProportionally, error = null) }
    fun onPaidByChange(id: String)     = _state.update { it.copy(paidById = id) }
    fun onCategoryChange(c: Category)  = _state.update { it.copy(category = c) }
    fun onDateChange(date: Long)       = _state.update { it.copy(date = date) }
    fun onSplitTypeChange(t: SplitType) = _state.update { it.copy(splitType = t, customSplits = emptyMap()) }

    fun onMemberToggle(memberId: String) {
        _state.update {
            val set = it.selectedMemberIds.toMutableSet()
            if (memberId in set) set.remove(memberId) else set.add(memberId)
            it.copy(selectedMemberIds = set)
        }
    }

    fun onCustomSplitChange(memberId: String, value: String) {
        _state.update { it.copy(customSplits = it.customSplits + (memberId to value)) }
    }

    // ── Bill-item actions ──────────────────────────────────────────────────────

    fun onAddItem() = _state.update {
        it.copy(expenseItems = it.expenseItems + ItemFormState(), error = null)
    }

    fun onRemoveItem(index: Int) {
        // If this item was originally loaded from the DB, schedule its ID for deletion
        // on save.  Items added fresh in this session never existed in the DB, so they
        // need no DELETE — just dropping them from the in-memory list is enough.
        // No DB call is made here; the actual DELETE runs inside saveExpense().
        val item = _state.value.expenseItems.getOrNull(index)
        if (item != null && item.id in originalItemIds) {
            pendingItemDeletes.add(item.id)
        }

        _state.update { s ->
            val prevTotal = s.itemsTotal
            val newItems  = s.expenseItems.toMutableList().also { it.removeAt(index) }
            s.copy(
                expenseItems = newItems,
                // When the last item is removed, switch back to standard mode and
                // pre-fill the amount so the user doesn't land on an empty field.
                amount = if (newItems.isEmpty()) prevTotal.toAmountInput() else s.amount
            )
        }
    }

    /**
     * Leaves item mode from the split selector: drops every item (DB-backed ones are deleted on
     * save, like [onRemoveItem]), keeps the items total as the amount, and switches to [type].
     */
    fun onClearItems(type: SplitType) {
        _state.value.expenseItems.forEach { if (it.id in originalItemIds) pendingItemDeletes.add(it.id) }
        _state.update { s ->
            s.copy(
                expenseItems = emptyList(),
                amount = if (s.expenseItems.isEmpty()) s.amount else s.itemsTotal.toAmountInput(),
                splitType = type,
                customSplits = emptyMap(),
                error = null
            )
        }
    }

    /** Edit mode only: deletes the expense being edited, then closes the screen (via `saved`). */
    fun deleteExpense() {
        val expense = originalExpense ?: return
        if (_state.value.isLoading) return
        _state.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            try {
                repository.deleteExpense(expense)
                _state.update { it.copy(isLoading = false, saved = true) }
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, error = e.message ?: "Couldn't delete the expense") }
            }
        }
    }

    fun onItemNameChange(index: Int, name: String)   = updateItem(index) { it.copy(name = name) }
    fun onItemAmountChange(index: Int, amt: String)  = updateItem(index) { it.copy(amount = amt, loadedTotal = null) }

    fun onItemToggleMember(itemIndex: Int, memberId: String) = updateItem(itemIndex) { item ->
        val set = item.assignedMemberIds.toMutableSet()
        if (memberId in set) set.remove(memberId) else set.add(memberId)
        item.copy(assignedMemberIds = set)
    }

    fun onItemSplitModeChange(itemIndex: Int, mode: ItemSplitMode) = updateItem(itemIndex) {
        it.copy(splitMode = mode, assignedMemberIds = emptySet(), memberWeights = emptyMap(), loadedTotal = null)
    }

    fun onItemWeightChange(itemIndex: Int, memberId: String, value: String) = updateItem(itemIndex) { item ->
        item.copy(memberWeights = item.memberWeights + (memberId to value), loadedTotal = null)
    }

    private fun updateItem(index: Int, transform: (ItemFormState) -> ItemFormState) {
        _state.update { s ->
            val list = s.expenseItems.toMutableList()
            if (index in list.indices) list[index] = transform(list[index])
            s.copy(expenseItems = list, error = null)
        }
    }

    // ── Save ───────────────────────────────────────────────────────────────────

    fun saveExpense() {
        val s = _state.value

        // Common validations
        if (s.description.isBlank()) {
            _state.update { it.copy(error = "Enter a description") }; return
        }
        if (s.paidById.isEmpty()) {
            _state.update { it.copy(error = "Select who paid") }; return
        }
        if (isEditing && originalExpense == null) {
            _state.update { it.copy(error = "Original expense not found — it may have been deleted.") }
            return
        }

        if (s.expenseItems.isNotEmpty()) {
            // ── Item-driven save ───────────────────────────────────────────────
            if (s.expenseItems.any { it.name.isBlank() }) {
                _state.update { it.copy(error = "All items must have a name") }; return
            }
            if (s.expenseItems.any { Math.abs(it.parsedAmount) < 0.01 }) {
                _state.update { it.copy(error = "All item amounts must be non-zero") }; return
            }
            val memberIds = s.members.map { it.id }
            s.expenseItems.firstOrNull { !it.hasShareholders(memberIds) }?.let { item ->
                _state.update { it.copy(error = "Assign at least one person to \"${item.name.trim()}\"") }; return
            }
            val total = s.itemsTotal
            if (Math.abs(total) < 0.01) {
                _state.update { it.copy(error = "Total must be non-zero") }; return
            }

            _state.update { it.copy(isLoading = true, error = null) }
            viewModelScope.launch {
                val allMemberIds = s.members.map { it.id }
                // Carry each item's stable ID so the repository can upsert by ID
                // instead of wiping the entire set and re-inserting.
                val billItems = s.effectiveItems(allMemberIds).map { item ->
                    BillItemData(
                        id                = item.id,
                        name              = item.name.trim().ifBlank { "Item" },
                        amount            = item.parsedAmount,
                        assignedMemberIds = item.assignedMemberIds.toList(),
                        splitMode         = item.splitMode,
                        memberWeights     = item.memberWeights.mapValues { (_, v) -> parseAmount(v) ?: 0.0 },
                        isAdjustment      = item.isAdjustment
                    )
                }
                // Snapshot and clear the pending deletes before the suspend call so a
                // second tap after a transient error doesn't re-delete the same IDs.
                val toDelete = pendingItemDeletes.toList()
                pendingItemDeletes.clear()
                runCatching {
                    if (originalExpense != null) {
                        repository.updateExpenseWithItems(
                            expense        = originalExpense!!.copy(
                                description = s.description.trim(),
                                paidById    = s.paidById,
                                category    = s.category,
                                date        = s.date
                            ),
                            items          = billItems,
                            deletedItemIds = toDelete,
                            allMemberIds   = allMemberIds
                        )
                    } else {
                        repository.addExpenseWithItems(
                            groupId      = groupId,
                            description  = s.description.trim(),
                            paidById     = s.paidById,
                            category     = s.category,
                            items        = billItems,
                            allMemberIds = allMemberIds,
                            date         = s.date
                        )
                    }
                }.fold(
                    onSuccess = { _state.update { it.copy(isLoading = false, saved = true) } },
                    onFailure = { err ->
                        // Restore pending deletes so a retry will still remove them.
                        pendingItemDeletes.addAll(toDelete)
                        _state.update { it.copy(isLoading = false, error = err.message ?: "Save failed") }
                    }
                )
            }
        } else {
            // ── Standard save ──────────────────────────────────────────────────
            val totalAmount = parseAmount(s.amount) ?: run {
                _state.update { it.copy(error = "Enter a valid amount") }; return
            }
            val totalCents = totalAmount.toCents()
            if (totalCents <= 0L) {
                _state.update { it.copy(error = "Amount must be greater than zero") }; return
            }
            val finalAmount = totalCents.centsToAmount()
            // Member order (not selection order) decides who gets a spare cent — deterministic.
            val selected = splitIncludedIds(s.splitType, s.members.map { it.id }, s.selectedMemberIds, s.customSplits)
            if (selected.isEmpty()) {
                val msg = when (s.splitType) {
                    SplitType.EQUAL -> "Add a member first"
                    SplitType.PERCENTAGE -> "Enter a percentage for at least one member"
                    SplitType.AMOUNT -> "Enter an amount for at least one member"
                }
                _state.update { it.copy(error = msg) }; return
            }
            fun fmt(cents: Long) = "${s.currencySymbol}${cents.centsToAmount().toAmountInput()}"

            // Every path produces whole cents that sum exactly to totalCents.
            val splitCents: Map<String, Long> = when (s.splitType) {
                SplitType.EQUAL -> splitEvenly(totalCents, selected)
                SplitType.PERCENTAGE -> {
                    val pcts = selected.associateWith { parseAmount(s.customSplits[it] ?: "") ?: 0.0 }
                    val sumPct = pcts.values.sum()
                    if (Math.abs(sumPct - 100.0) > 0.01) {
                        _state.update { it.copy(error = "Percentages must sum to 100 (currently ${roundPercent(sumPct).toWeightInput()})") }
                        return
                    }
                    if (pcts.values.any { it <= 0.0 }) {
                        _state.update { it.copy(error = "Enter a percentage for every selected member") }; return
                    }
                    val cents = allocateByWeight(totalCents, pcts)
                    if (cents.values.any { it < 1 }) {
                        _state.update { it.copy(error = "Each member's computed share must be at least ${fmt(1)}") }
                        return
                    }
                    cents
                }
                SplitType.AMOUNT -> {
                    val cents = selected.associateWith { id ->
                        parseAmount(s.customSplits[id] ?: "")?.takeIf { it > 0 }?.toCents() ?: 0L
                    }
                    if (cents.values.any { it < 1 }) {
                        _state.update { it.copy(error = "Each member's share must be at least ${fmt(1)}") }
                        return
                    }
                    val sumCents = cents.values.sum()
                    if (sumCents != totalCents) {
                        _state.update { it.copy(error = "Amounts must sum to ${fmt(totalCents)} (currently ${fmt(sumCents)})") }
                        return
                    }
                    cents
                }
            }
            val splits = splitCents.map { (id, c) -> id to c.centsToAmount() }

            _state.update { it.copy(isLoading = true, error = null) }
            viewModelScope.launch {
                runCatching {
                    if (originalExpense != null) {
                        repository.updateExpense(
                            expense = originalExpense!!.copy(
                                description = s.description.trim(),
                                amount      = finalAmount,
                                paidById    = s.paidById,
                                category    = s.category,
                                splitType   = s.splitType,
                                date        = s.date
                            ),
                            splits = splits
                        )
                    } else {
                        repository.addExpense(
                            groupId, s.description.trim(), finalAmount,
                            s.paidById, s.category, s.splitType, splits, s.date
                        )
                    }
                }.fold(
                    onSuccess = { _state.update { it.copy(isLoading = false, saved = true) } },
                    onFailure = { err -> _state.update { it.copy(isLoading = false, error = err.message ?: "Save failed") } }
                )
            }
        }
    }

    companion object {
        fun factory(groupId: String, expenseId: String? = null): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY]) as SplitExpenseApplication
                    AddExpenseViewModel(app.repository, groupId, app.appSettingsManager, expenseId, createSavedStateHandle())
                }
            }

        /**
         * Minimum milliseconds the edit-mode initialisation spinner must stay visible.
         * Prevents a sub-frame flash on fast devices where DB reads finish almost instantly.
         */
        private const val MIN_INIT_MS = 300L
        private const val KEY_FORM = "add_expense_form"
        private const val KEY_LOADED = "add_expense_loaded"

        private fun roundPercent(p: Double) = Math.round(p * 100) / 100.0
    }
}

/**
 * Who a standard split covers, in member order (the same rule as bill items): Equal → the picked
 * members, none picked = everyone; Percentage / Amount → members with a value above zero (blank =
 * not involved).
 */
internal fun splitIncludedIds(
    type: SplitType,
    memberIds: List<String>,
    selected: Set<String>,
    customSplits: Map<String, String>,
): List<String> = when (type) {
    SplitType.EQUAL -> memberIds.filter { it in selected }.ifEmpty { memberIds }
    SplitType.PERCENTAGE, SplitType.AMOUNT ->
        memberIds.filter { (parseAmount(customSplits[it] ?: "") ?: 0.0) > 0.0 }
}
