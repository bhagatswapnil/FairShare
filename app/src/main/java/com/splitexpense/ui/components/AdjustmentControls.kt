package com.splitexpense.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DonutSmall
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.splitexpense.ui.theme.*

/**
 * Section-level setting: split tax / fee / discount lines in proportion to each person's items
 * (checked) or by each line's own split — equal by default (unchecked).
 * Shared by Add/Edit Expense and Scan Bill.
 */
@Composable
fun ProportionalAdjustmentsToggle(
    checked: Boolean,
    adjustmentCount: Int,
    onToggle: () -> Unit
) {
    val pending = MaterialTheme.fs.pending
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShapeMd)
            .background(if (checked) pending.container else MaterialTheme.colorScheme.surfaceContainerHigh)
            // One checkbox for TalkBack (label + state), not a row plus a separate checkbox.
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val fg = if (checked) pending.onContainer else MaterialTheme.colorScheme.onSurface
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(
                checkedColor = pending.color,
                checkmarkColor = pending.onColor,
                uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Split tax, charges & discounts proportionally",
                style = MaterialTheme.typography.labelLarge, color = fg)
            Text(
                when {
                    !checked -> "Off: split equally among everyone (or as set on each line)"
                    adjustmentCount == 0 -> "No tax, fee or discount lines marked yet — tick them below"
                    else -> "$adjustmentCount line${if (adjustmentCount == 1) "" else "s"} split by each person's share of the items"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (checked) pending.onContainer else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Replaces a row's split controls when it's split proportionally. */
@Composable
fun ProportionalSplitNote() {
    val pending = MaterialTheme.fs.pending
    Row(
        Modifier.fillMaxWidth().clip(ShapeDefault).background(pending.container).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Outlined.DonutSmall, contentDescription = null, tint = pending.onContainer, modifier = Modifier.size(16.dp))
        Text("Split in proportion to each person's items",
            style = MaterialTheme.typography.labelMedium, color = pending.onContainer)
    }
}
