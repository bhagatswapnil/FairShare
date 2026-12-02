package com.splitexpense.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DonutSmall
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.splitexpense.ui.theme.*

/**
 * Section-level setting: split tax / fee / discount lines in proportion to each person's items
 * (on) or like any other line (off). A switch row with an info button that explains it.
 * Shared by Add/Edit Expense and Scan Bill.
 */
@Composable
fun ProportionalAdjustmentsToggle(
    checked: Boolean,
    adjustmentCount: Int,
    onToggle: () -> Unit
) {
    var showInfo by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Split tax & discounts proportionally", style = MaterialTheme.typography.bodyMedium)
            if (checked && adjustmentCount == 0) {
                Text("Mark lines as Tax / fee to use this", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        IconButton(onClick = { showInfo = true }) {
            Icon(Icons.Outlined.Info, contentDescription = "What does proportional split mean?",
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = { onToggle() },
            modifier = Modifier.semantics { contentDescription = "Split tax and discounts proportionally" }
        )
    }

    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            icon = { Icon(Icons.Outlined.DonutSmall, contentDescription = null) },
            title = { Text("Proportional tax & discounts") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("When this is on, lines marked Tax / fee — taxes, service charge, tips, discounts, round-off — " +
                        "are shared in proportion to what each person ordered.")
                    Text("Example: if Asha's items are 60% of the bill, she pays 60% of the tax and gets 60% of the discount.")
                    Text("When it's off, those lines are split like any other item: equally among everyone, " +
                        "unless you change who shares them.")
                    Text("Mark a line by opening it and tapping Tax / fee.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text("Got it") } }
        )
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
