package com.splitexpense.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitexpense.ui.theme.palette

/**
 * G4 / G5 — section-level setting: split tax / fee / discount lines in proportion to each person's
 * items (ticked) or like any other line. A compact brown `note` row: checkbox, one-line label and
 * an info button that explains the option (and what it's doing right now). Shared by Add / Edit
 * Expense and Scan Bill.
 */
@Composable
fun ProportionalAdjustmentsToggle(
    checked: Boolean,
    adjustmentCount: Int,
    onToggle: () -> Unit
) {
    val p = MaterialTheme.palette
    var showInfo by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(p.noteContainer),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier
                .weight(1f)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
                .heightIn(min = MinTouchTarget)
                .padding(start = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FairCheckbox(checked, color = p.note, checkColor = p.noteContainer, size = 18.dp)
            Text("Split tax & discounts proportionally",
                style = MaterialTheme.typography.labelMedium, color = p.note,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        TapTarget(onClick = { showInfo = true }, shape = CircleShape) {
            Icon(Lucide.Info, contentDescription = "What does this do?", tint = p.note, modifier = Modifier.size(18.dp))
        }
    }

    if (showInfo) {
        ConfirmDialog(
            title = "Split tax & discounts proportionally",
            icon = Lucide.Info,
            body = "Tax, service charge, fees, discounts and round-off are shared in proportion to what each " +
                "person ordered. If Asha's items are 60% of the bill, she pays 60% of the tax and gets 60% " +
                "of the discount.\n\nMark those lines with \"Tax, fee or discount\" on each item. " +
                "Turn this off to split them like any other item.\n\n" + when {
                    !checked -> "Now: off — tax, fee and discount lines are split like any other item."
                    adjustmentCount == 0 -> "Now: on, but no lines are marked as tax, fee or discount yet."
                    else -> "Now: $adjustmentCount ${if (adjustmentCount == 1) "line is" else "lines are"} split by each person's share of the items."
                },
            confirmText = "Got it",
            dismissText = null,
            onConfirm = { showInfo = false },
            onDismiss = { showInfo = false },
        )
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
