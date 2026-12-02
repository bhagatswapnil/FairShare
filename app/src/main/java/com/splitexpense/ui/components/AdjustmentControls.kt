package com.splitexpense.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.splitexpense.ui.theme.*

/**
 * Section-level CTA: split tax / fee / discount lines in proportion to each person's items
 * (checked) or by each line's own split — equal by default (unchecked).
 * Shared by Add/Edit Expense and Scan Bill.
 */
@Composable
fun ProportionalAdjustmentsToggle(
    checked: Boolean,
    adjustmentCount: Int,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (checked) AmberDim else Surface2, RoundedCornerShape(10.dp))
            .border(1.dp, if (checked) AmberAccent.copy(alpha = 0.35f) else Border, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            // One checkbox for TalkBack (label + state), not a row plus a separate checkbox.
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(
                checkedColor   = AmberAccent,
                uncheckedColor = Text3,
                checkmarkColor = Bg
            )
        )
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Split tax, charges & discounts proportionally",
                color = Text1, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            Text(
                when {
                    !checked -> "Off: split equally among everyone (or as set on each line)"
                    adjustmentCount == 0 -> "No tax/fee/discount lines marked — tick them below"
                    else -> "$adjustmentCount line${if (adjustmentCount == 1) "" else "s"} split by each person's share of the items"
                },
                color = Text3, style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

/** Per-row "Tax, fee or discount" checkbox, shown while proportional mode is on. */
@Composable
fun AdjustmentCheckbox(checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .heightIn(min = MinTouchTarget)
            .padding(vertical = 2.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            if (checked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
            contentDescription = null,
            tint = if (checked) AmberAccent else Text3,
            modifier = Modifier.size(20.dp)
        )
        Text("Tax, fee or discount",
            color = if (checked) AmberAccent else Text2,
            style = MaterialTheme.typography.labelMedium)
    }
}

/** Replaces a row's split controls when it's split proportionally. */
@Composable
fun ProportionalSplitNote() {
    Text("∝ Split in proportion to each person's items",
        color = Text3, style = MaterialTheme.typography.labelSmall)
}
