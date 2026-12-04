package com.splitexpense.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * Who shares one bill item, and in what proportion (v10 — replaced the JSON in
 * `expense_items.assignedMemberIds`). One row per member on the item.
 *
 * [weight] by the item's [ExpenseItem.splitMode]:
 *  - EQUAL:      1.0 for every member sharing it (the list is always explicit — no "empty = everyone")
 *  - PERCENTAGE: the member's percentage (normalised by the actual sum when splitting)
 *  - QUANTITY:   the member's unit count
 */
@Entity(
    tableName = "expense_item_shares",
    primaryKeys = ["itemId", "memberId"],
    foreignKeys = [
        ForeignKey(
            entity = ExpenseItem::class,
            parentColumns = ["id"],
            childColumns = ["itemId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Member::class,
            parentColumns = ["id"],
            childColumns = ["memberId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("itemId"), Index("memberId")]
)
data class ExpenseItemShare(
    val itemId: String,
    val memberId: String,
    val weight: Double
)
