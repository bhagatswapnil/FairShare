package com.splitexpense.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.splitexpense.data.db.entity.ExpenseItemShare
import kotlinx.coroutines.flow.Flow

@Dao
interface ExpenseItemShareDao {

    @Query("SELECT * FROM expense_item_shares WHERE itemId IN (SELECT id FROM expense_items WHERE expenseId = :expenseId)")
    suspend fun getSharesForExpenseOnce(expenseId: String): List<ExpenseItemShare>

    @Query("""
        SELECT s.* FROM expense_item_shares s
        INNER JOIN expense_items ei ON s.itemId = ei.id
        INNER JOIN expenses e ON ei.expenseId = e.id
        WHERE e.groupId = :groupId
    """)
    fun getSharesForGroup(groupId: String): Flow<List<ExpenseItemShare>>

    @Query("""
        SELECT s.* FROM expense_item_shares s
        INNER JOIN expense_items ei ON s.itemId = ei.id
        INNER JOIN expenses e ON ei.expenseId = e.id
        WHERE e.groupId = :groupId
    """)
    suspend fun getSharesForGroupOnce(groupId: String): List<ExpenseItemShare>

    /** One-shot read of every share — used by [com.splitexpense.util.BackupManager]. */
    @Query("SELECT * FROM expense_item_shares")
    suspend fun getAllSharesOnce(): List<ExpenseItemShare>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShares(shares: List<ExpenseItemShare>)

    /** Clears every item's shares on [expenseId] before they're rewritten on save. */
    @Query("DELETE FROM expense_item_shares WHERE itemId IN (SELECT id FROM expense_items WHERE expenseId = :expenseId)")
    suspend fun deleteSharesForExpense(expenseId: String)
}
