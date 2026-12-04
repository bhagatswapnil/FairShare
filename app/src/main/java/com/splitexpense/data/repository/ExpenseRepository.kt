package com.splitexpense.data.repository

import androidx.room.withTransaction
import com.splitexpense.data.db.AppDatabase
import com.splitexpense.data.db.entity.*
import com.splitexpense.data.model.DebtTransaction
import com.splitexpense.data.model.MemberBalance
import com.splitexpense.data.model.ItemSplitSpec
import com.splitexpense.data.model.centsToAmount
import com.splitexpense.data.model.mergeBalancesByAccount
import com.splitexpense.data.model.reconcileToTotal
import com.splitexpense.data.model.splitItemsIntoCents
import com.splitexpense.data.model.toCents
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.splitexpense.data.db.entity.ItemSplitMode
import java.util.UUID

/** Describes one line item from a scanned bill for use with [addExpenseWithItems]. */
data class BillItemData(
    /** Stable row ID — preserved from the DB for existing items, fresh UUID for new ones. */
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    /** Always the **total** cost for this item (unit × qty for QUANTITY mode). */
    val amount: Double,
    /** Member IDs — used only when [splitMode] is EQUAL. Empty = all [allMemberIds]. */
    val assignedMemberIds: List<String>,
    val splitMode: ItemSplitMode = ItemSplitMode.EQUAL,
    /** For PERCENTAGE: memberId→percentage (sum≈100). For QUANTITY: memberId→unit count. */
    val memberWeights: Map<String, Double> = emptyMap(),
    /** Tax / fee / discount / round-off line — persisted as `expense_items.is_adjustment`. */
    val isAdjustment: Boolean = false
)

class ExpenseRepository(private val db: AppDatabase) {

    // ─── Groups ────────────────────────────────────────────────────────────────

    fun getAllGroups(): Flow<List<Group>> = db.groupDao().getAllGroups()

    fun getGroupById(id: String): Flow<Group?> = db.groupDao().getGroupById(id)

    /** Returns a map of groupId → total expense amount. */
    fun getGroupExpenseTotals(): Flow<Map<String, Double>> =
        db.expenseDao().getGroupExpenseTotals()
            .map { list -> list.associate { it.groupId to it.total } }

    /** Returns a map of groupId → member count. */
    fun getGroupMemberCounts(): Flow<Map<String, Int>> =
        db.memberDao().getGroupMemberCounts()
            .map { list -> list.associate { it.groupId to it.count } }

    /** Returns a map of groupId → sum of settlement amounts. */
    fun getGroupSettledAmounts(): Flow<Map<String, Double>> =
        db.settlementDao().getGroupSettledAmounts()
            .map { list -> list.associate { it.groupId to it.settled } }

    suspend fun createGroup(name: String, description: String, emoji: String, currencyCode: String = "INR") {
        db.groupDao().insertGroup(
            Group(
                id           = UUID.randomUUID().toString(),
                name         = name,
                description  = description,
                emoji        = emoji,
                currencyCode = currencyCode
            )
        )
    }

    suspend fun updateGroup(group: Group) = db.groupDao().updateGroup(group)

    suspend fun deleteGroup(group: Group) = db.groupDao().deleteGroup(group)

    // ─── Members ───────────────────────────────────────────────────────────────

    fun getMembersForGroup(groupId: String): Flow<List<Member>> =
        db.memberDao().getMembersForGroup(groupId)

    /** All members across all groups — for home-screen avatar display. */
    fun getAllMembers(): Flow<List<Member>> = db.memberDao().getAllMembers()

    suspend fun addMember(groupId: String, name: String, email: String, avatarColor: Long) {
        db.memberDao().insertMember(
            Member(
                id          = UUID.randomUUID().toString(),
                groupId     = groupId,
                name        = name,
                email       = email,
                avatarColor = avatarColor
            )
        )
    }

    /** Deletes the member; dissolves their linked account if fewer than two members would remain. */
    suspend fun deleteMember(member: Member) {
        db.withTransaction {
            db.memberDao().deleteMember(member)
            val accountId = member.accountId ?: return@withTransaction
            val remaining = db.memberDao().getMembersInAccount(accountId)
            if (remaining.size < 2) {
                db.memberDao().setAccountId(remaining.map { it.id }, null)
                db.memberAccountDao().getAccountById(accountId)?.let { db.memberAccountDao().deleteAccount(it) }
            }
        }
    }

    // ─── Linked accounts ───────────────────────────────────────────────────────

    fun getAccountsForGroup(groupId: String): Flow<List<MemberAccount>> =
        db.memberAccountDao().getAccountsForGroup(groupId)

    /** Links [memberIds] (≥ 2) into a new named account that settles up as one party. */
    suspend fun linkMembers(groupId: String, name: String, memberIds: List<String>) {
        require(memberIds.size >= 2) { "An account needs at least two members" }
        require(name.isNotBlank()) { "Account name is required" }
        val account = MemberAccount(UUID.randomUUID().toString(), groupId, name.trim())
        db.withTransaction {
            db.memberAccountDao().insertAccount(account)
            db.memberDao().setAccountId(memberIds, account.id)
        }
    }

    suspend fun renameAccount(account: MemberAccount, newName: String) {
        require(newName.isNotBlank()) { "Account name is required" }
        db.memberAccountDao().updateAccount(account.copy(name = newName.trim()))
    }

    /** Returns every linked member to solo and removes the account row. */
    suspend fun unlinkAccount(account: MemberAccount) {
        db.withTransaction {
            val ids = db.memberDao().getMembersInAccount(account.id).map { it.id }
            db.memberDao().setAccountId(ids, null)
            db.memberAccountDao().deleteAccount(account)
        }
    }

    // ─── Expenses ──────────────────────────────────────────────────────────────

    fun getExpensesForGroup(groupId: String): Flow<List<Expense>> =
        db.expenseDao().getExpensesForGroup(groupId)

    /** All expenses across all groups — for home-screen pending calculation. */
    fun getAllExpenses(): Flow<List<Expense>> = db.expenseDao().getAllExpenses()

    /**
     * [splits] are (memberId, amount) pairs that should already sum to [amount] in whole cents
     * (see [com.splitexpense.data.model.splitEvenly] / [com.splitexpense.data.model.allocateByWeight]).
     * Rounding drift of up to one cent per split is reconciled; anything larger throws.
     */
    suspend fun addExpense(
        groupId: String,
        description: String,
        amount: Double,
        paidById: String,
        category: Category,
        splitType: SplitType,
        splits: List<Pair<String, Double>>,
        date: Long = System.currentTimeMillis()
    ) {
        val expenseId = UUID.randomUUID().toString()
        val amountCents = amount.toCents()
        val splitRows = standardSplitRows(expenseId, amountCents, splitType, splits)
        db.withTransaction {
            db.expenseDao().insertExpense(
                Expense(
                    id          = expenseId,
                    groupId     = groupId,
                    description = description,
                    amount      = amountCents.centsToAmount(),
                    paidById    = paidById,
                    category    = category,
                    splitType   = splitType,
                    date        = date
                )
            )
            db.expenseSplitDao().insertSplits(splitRows)
        }
    }

    suspend fun getExpenseById(id: String): Expense? = db.expenseDao().getExpenseById(id)

    suspend fun updateExpense(expense: Expense, splits: List<Pair<String, Double>>) {
        val amountCents = expense.amount.toCents()
        val splitRows = standardSplitRows(expense.id, amountCents, expense.splitType, splits)
        db.withTransaction {
            // Always save with isItemised = false on the standard path so that
            // converting an itemised expense back to a regular one is fully clean.
            db.expenseDao().updateExpense(expense.copy(amount = amountCents.centsToAmount(), isItemised = false))
            db.expenseSplitDao().deleteSplitsForExpense(expense.id)
            db.expenseSplitDao().insertSplits(splitRows)
            // Remove any leftover items from a previous itemised state.
            db.expenseItemDao().deleteItemsForExpense(expense.id)
        }
    }

    suspend fun deleteExpense(expense: Expense) {
        // expense_splits cascade-delete via FK; explicit delete kept for ordering clarity
        db.withTransaction {
            db.expenseSplitDao().deleteSplitsForExpense(expense.id)
            db.expenseDao().deleteExpense(expense)
        }
    }

    // ─── Expense Items ─────────────────────────────────────────────────────────

    fun getItemsForGroup(groupId: String): Flow<List<ExpenseItem>> =
        db.expenseItemDao().getItemsForGroup(groupId)

    suspend fun getItemsForExpenseOnce(expenseId: String): List<ExpenseItem> =
        db.expenseItemDao().getItemsForExpenseOnce(expenseId)

    fun getItemSharesForGroup(groupId: String): Flow<List<ExpenseItemShare>> =
        db.expenseItemShareDao().getSharesForGroup(groupId)

    suspend fun getItemSharesForGroupOnce(groupId: String): List<ExpenseItemShare> =
        db.expenseItemShareDao().getSharesForGroupOnce(groupId)

    suspend fun getItemSharesForExpenseOnce(expenseId: String): List<ExpenseItemShare> =
        db.expenseItemShareDao().getSharesForExpenseOnce(expenseId)

    suspend fun getItemsForGroupOnce(groupId: String): List<ExpenseItem> =
        db.expenseItemDao().getItemsForGroupOnce(groupId)

    /**
     * Creates an expense with itemized line items (from bill scanning).
     * Splits are derived from item assignments; items are stored for display.
     */
    suspend fun addExpenseWithItems(
        groupId: String,
        description: String,
        paidById: String,
        category: Category,
        items: List<BillItemData>,
        allMemberIds: List<String>,
        date: Long = System.currentTimeMillis()
    ) {
        val expenseId = UUID.randomUUID().toString()
        // Item amounts are rounded to cents, then the item total is split into whole cents per member
        // that add up to it exactly (shares accumulated unrounded, rounded once per member).
        val split = splitItemsIntoCents(items.map { it.toSplitSpec() }, allMemberIds)

        db.withTransaction {
            db.expenseDao().insertExpense(
                Expense(
                    id          = expenseId,
                    groupId     = groupId,
                    description = description,
                    amount      = split.totalCents.centsToAmount(),
                    paidById    = paidById,
                    category    = category,
                    splitType   = SplitType.AMOUNT,
                    isItemised  = true,
                    date        = date
                )
            )
            db.expenseSplitDao().insertSplits(itemisedSplitRows(expenseId, split.memberCents))
            db.expenseItemDao().insertItems(items.map { it.toEntity(expenseId) })
            db.expenseItemShareDao().insertShares(items.flatMap { it.toShares(allMemberIds) })
        }
    }

    /**
     * Updates an existing expense that has (or is being given) itemized line items.
     * Recalculates splits from item assignments and applies minimal item changes in one transaction:
     *  - Only [deletedItemIds] are removed from the DB (items the user explicitly removed).
     *  - All current [items] are upserted (REPLACE) — new rows are inserted, existing rows
     *    are updated in-place, and unchanged rows are rewritten with the same values.
     * This avoids the wipe-and-re-insert anti-pattern that would discard unmodified rows.
     */
    suspend fun updateExpenseWithItems(
        expense: Expense,
        items: List<BillItemData>,
        deletedItemIds: List<String>,
        allMemberIds: List<String>
    ) {
        val split = splitItemsIntoCents(items.map { it.toSplitSpec() }, allMemberIds)

        db.withTransaction {
            db.expenseDao().updateExpense(
                expense.copy(amount = split.totalCents.centsToAmount(), splitType = SplitType.AMOUNT, isItemised = true)
            )
            db.expenseSplitDao().deleteSplitsForExpense(expense.id)
            db.expenseSplitDao().insertSplits(itemisedSplitRows(expense.id, split.memberCents))
            if (deletedItemIds.isNotEmpty()) {
                db.expenseItemDao().deleteItemsByIds(deletedItemIds)
            }
            db.expenseItemDao().insertItems(items.map { it.toEntity(expense.id) })
            // Shares are rewritten wholesale (cheap, and an item's member list may have shrunk).
            db.expenseItemShareDao().deleteSharesForExpense(expense.id)
            db.expenseItemShareDao().insertShares(items.flatMap { it.toShares(allMemberIds) })
        }
    }

    // ─── Splits ────────────────────────────────────────────────────────────────

    fun getSplitsForGroup(groupId: String): Flow<List<ExpenseSplit>> =
        db.expenseSplitDao().getSplitsForGroup(groupId)

    /** All splits across all groups — for home-screen pending calculation. */
    fun getAllSplits(): Flow<List<ExpenseSplit>> = db.expenseSplitDao().getAllSplits()

    suspend fun getSplitsForGroupOnce(groupId: String): List<ExpenseSplit> =
        db.expenseSplitDao().getSplitsForGroupOnce(groupId)

    suspend fun getSplitsForExpenseOnce(expenseId: String): List<ExpenseSplit> =
        db.expenseSplitDao().getSplitsForExpenseOnce(expenseId)

    // ─── Settlements ───────────────────────────────────────────────────────────

    fun getSettlementsForGroup(groupId: String): Flow<List<Settlement>> =
        db.settlementDao().getSettlementsForGroup(groupId)

    /** All settlements across all groups — for home-screen accurate pending calculation. */
    fun getAllSettlements(): Flow<List<Settlement>> = db.settlementDao().getAllSettlements()

    suspend fun addSettlement(
        groupId: String,
        fromId: String,
        toId: String,
        fromName: String,
        toName: String,
        amount: Double,
        date: Long = System.currentTimeMillis()
    ) {
        db.settlementDao().insertSettlement(
            Settlement(
                id       = UUID.randomUUID().toString(),
                groupId  = groupId,
                fromId   = fromId,
                toId     = toId,
                fromName = fromName,
                toName   = toName,
                amount   = amount.toCents().centsToAmount(),
                date     = date
            )
        )
    }

    suspend fun deleteSettlement(settlement: Settlement) =
        db.settlementDao().deleteSettlement(settlement)

    // ─── Balance helpers ───────────────────────────────────────────────────────

    // Implementations live in data/model/BalanceMath.kt as pure functions (unit-testable).

    /** Per-member net balances. See [com.splitexpense.data.model.calculateBalances]. */
    fun calculateBalances(
        members: List<Member>,
        expenses: List<Expense>,
        splits: List<ExpenseSplit>,
        settlements: List<Settlement> = emptyList()
    ): List<MemberBalance> =
        com.splitexpense.data.model.calculateBalances(members, expenses, splits, settlements)

    /** Pass account-merged balances so linked members settle as one party. */
    fun simplifyDebts(balances: List<MemberBalance>): List<DebtTransaction> =
        com.splitexpense.data.model.simplifyDebts(balances)

    fun categorySpending(
        expenses: List<Expense>,
        splits: List<ExpenseSplit>,
        memberId: String?
    ): Map<Category, Double> {
        val expenseMap = expenses.associateBy { it.id }
        return if (memberId == null) {
            expenses.groupBy { it.category }
                .mapValues { (_, list) -> list.sumOf { it.amount } }
        } else {
            splits.filter { it.memberId == memberId }
                .groupBy { expenseMap[it.expenseId]?.category ?: Category.OTHER }
                .mapValues { (_, list) -> list.sumOf { it.amount } }
        }
    }

    // ─── Home-screen balances helper ───────────────────────────────────────────

    /**
     * Account-merged balances for every group, from raw lists — lets HomeViewModel derive each
     * group's pending total and the user's own balance from the flows it already observes.
     * Linked members are folded first, so debts inside an account don't count as pending.
     */
    fun mergedBalancesPerGroup(
        groups: List<Group>,
        allMembers: List<Member>,
        allExpenses: List<Expense>,
        allSplits: List<ExpenseSplit>,
        allSettlements: Map<String, List<Settlement>>   // groupId → settlements
    ): Map<String, List<MemberBalance>> {
        val membersByGroup  = allMembers.groupBy  { it.groupId }
        val expensesByGroup = allExpenses.groupBy { it.groupId }
        val expenseGroup    = allExpenses.associate { it.id to it.groupId }
        val splitsByGroup   = allSplits.groupBy { expenseGroup[it.expenseId] }

        return groups.associate { group ->
            val gMembers = membersByGroup[group.id] ?: emptyList()
            group.id to mergeBalancesByAccount(
                gMembers,
                calculateBalances(
                    gMembers,
                    expensesByGroup[group.id] ?: emptyList(),
                    splitsByGroup[group.id] ?: emptyList(),
                    allSettlements[group.id] ?: emptyList()
                )
            )
        }
    }

    // ─── Item split helpers ────────────────────────────────────────────────────

    /** Expense-split rows for the standard path: amounts reconciled to sum exactly to [amountCents]. */
    private fun standardSplitRows(
        expenseId: String,
        amountCents: Long,
        splitType: SplitType,
        splits: List<Pair<String, Double>>
    ): List<ExpenseSplit> {
        val cents = reconcileToTotal(amountCents, splits.associate { (id, amt) -> id to amt.toCents() })
        return cents.map { (memberId, c) ->
            ExpenseSplit(
                id         = UUID.randomUUID().toString(),
                expenseId  = expenseId,
                memberId   = memberId,
                amount     = c.centsToAmount(),
                percentage = if (splitType == SplitType.PERCENTAGE && amountCents != 0L) c * 100.0 / amountCents else 0.0
            )
        }
    }

    private fun itemisedSplitRows(expenseId: String, memberCents: Map<String, Long>): List<ExpenseSplit> =
        memberCents.map { (memberId, c) ->
            ExpenseSplit(
                id        = UUID.randomUUID().toString(),
                expenseId = expenseId,
                memberId  = memberId,
                amount    = c.centsToAmount()
            )
        }

    private fun BillItemData.toSplitSpec() =
        ItemSplitSpec(name, amount.toCents(), splitMode, assignedMemberIds.toSet(), memberWeights)

    private fun BillItemData.toEntity(expenseId: String) = ExpenseItem(
        id           = id,
        expenseId    = expenseId,
        name         = name,
        amount       = amount.toCents().centsToAmount(),
        splitMode    = splitMode.name,
        isAdjustment = isAdjustment
    )

    /**
     * Share rows for this item: EQUAL → weight 1.0 for each assignee (empty = everyone, resolved here
     * so stored lists are always explicit); PERCENTAGE / QUANTITY → the positive weights.
     */
    private fun BillItemData.toShares(allMemberIds: List<String>): List<ExpenseItemShare> =
        when (splitMode) {
            ItemSplitMode.EQUAL -> assignedMemberIds.ifEmpty { allMemberIds }.distinct().map { ExpenseItemShare(id, it, 1.0) }
            else -> memberWeights.filterValues { it > 0 }.map { (memberId, w) -> ExpenseItemShare(id, memberId, w) }
        }
}
