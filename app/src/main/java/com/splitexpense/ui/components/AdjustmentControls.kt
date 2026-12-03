package com.splitexpense.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitexpense.ui.theme.palette

/**
 * G4 / G5 — section-level setting: split tax / fee / discount lines in proportion to each person's
 * items (ticked) or like any other line. A `tile` row with a checkbox and a status line that says
 * what will happen. Shared by Add / Edit Expense and Scan Bill.
 */
@Composable
fun ProportionalAdjustmentsToggle(
    checked: Boolean,
    adjustmentCount: Int,
    onToggle: () -> Unit
) {
    val p = MaterialTheme.palette
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.tile)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        FairCheckbox(checked, Modifier.padding(top = 1.dp))
        Column {
            Text("Split tax, charges & discounts proportionally", style = MaterialTheme.typography.labelLarge)
            Text(
                when {
                    !checked -> "Tax, fee and discount lines are split like any other item"
                    adjustmentCount == 0 -> "No tax/fee/discount lines marked — tick them below"
                    else -> "$adjustmentCount ${if (adjustmentCount == 1) "line" else "lines"} split by each person's share of the items"
                },
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = p.ink2,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/** Replaces a row's split controls when it's split proportionally: "∝ Split in proportion to each person's items". */
@Composable
fun ProportionalSplitNote(modifier: Modifier = Modifier) {
    val p = MaterialTheme.palette
    Text(
        "∝ Split in proportion to each person's items",
        style = MaterialTheme.typography.bodySmall,
        color = p.ink2,
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.tile).padding(horizontal = 12.dp, vertical = 8.dp)
    )
}
