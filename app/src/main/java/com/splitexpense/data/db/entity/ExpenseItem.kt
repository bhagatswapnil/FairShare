package com.splitexpense.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** How the cost of one line item is divided among its assigned members. */
enum class ItemSplitMode { EQUAL, PERCENTAGE, QUANTITY }

/**
 * A single line item of an itemised expense (bill items, scanned or typed).
 * Who shares it lives in [ExpenseItemShare] (one row per member); [splitMode] says how their
 * weights are read. For QUANTITY mode, [amount] stores the **total** cost (unitPrice × totalQty).
 */
@Entity(
    tableName = "expense_items",
    foreignKeys = [
        ForeignKey(
            entity = Expense::class,
            parentColumns = ["id"],
            childColumns = ["expenseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("expenseId")]
)
data class ExpenseItem(
    @PrimaryKey val id: String,
    val expenseId: String,
    val name: String,
    val amount: Double,
    @ColumnInfo(name = "split_mode") val splitMode: String = "EQUAL",
    /**
     * Tax / fee / discount / round-off line (v8). Persisted so editing can re-derive a
     * proportional split; when split proportionally the row itself is stored as PERCENTAGE.
     */
    @ColumnInfo(name = "is_adjustment", defaultValue = "0") val isAdjustment: Boolean = false
)
