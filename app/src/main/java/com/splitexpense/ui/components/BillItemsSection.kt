package com.splitexpense.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.model.MINUS_SIGN
import com.splitexpense.data.model.formatPercent
import com.splitexpense.data.model.parseAmount
import com.splitexpense.data.model.sanitizeDecimalInput
import com.splitexpense.data.model.toWeightInput
import com.splitexpense.ui.screens.ItemFormState
import com.splitexpense.ui.theme.*
import com.splitexpense.util.formatCurrency

/**
 * The bill-items section shared by Add / Edit Expense and Scan Bill review: header with the total,
 * the proportional-adjustments setting, then one card listing every item as a one-line summary.
 * Tapping a line opens its editor — one at a time — so a 14-line receipt stays scannable.
 * Newly added (still unnamed) items open automatically.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BillItemsSection(
    items: List<ItemFormState>,
    members: List<Member>,
    currencySymbol: String,
    proportionalMode: Boolean,
    onProportionalToggle: () -> Unit,
    onAddItem: () -> Unit,
    onRemoveItem: (Int) -> Unit,
    onItemNameChange: (Int, String) -> Unit,
    onItemAmountChange: (Int, String) -> Unit,
    onToggleMember: (Int, String) -> Unit,
    onSplitModeChange: (Int, ItemSplitMode) -> Unit,
    onWeightChange: (Int, String, String) -> Unit,
    onDiscountToggle: (Int) -> Unit,
    onAdjustmentToggle: (Int) -> Unit,
) {
    // The open editor, by item id (saveable). Starts on an unnamed item — the one just added.
    var expandedId by rememberSaveable { mutableStateOf(items.firstOrNull { it.name.isBlank() }?.id) }
    var knownIds by remember { mutableStateOf(items.map { it.id }.toSet()) }
    LaunchedEffect(items.map { it.id }) {
        val ids = items.map { it.id }
        ids.lastOrNull { it !in knownIds }?.let { expandedId = it }   // a new item: open it
        knownIds = ids.toSet()
    }

    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        SectionLabel("Bill items · ${items.size}", trailing = {
            Text(formatCurrency(items.sumOf { it.parsedAmount }, currencySymbol), style = MonoCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        })
        if (items.isNotEmpty()) {
            ProportionalAdjustmentsToggle(
                checked = proportionalMode,
                adjustmentCount = items.count { it.isAdjustment },
                onToggle = onProportionalToggle
            )
        }
        if (items.isNotEmpty()) {
            FsCard(Modifier.fillMaxWidth()) {
                Column(Modifier.animateContentSize(tween(Motion.QUICK_MS, easing = Motion.quick))) {
                    items.forEachIndexed { index, item ->
                        if (index > 0) Hairline(Modifier.padding(horizontal = 12.dp))
                        if (item.id == expandedId) {
                            BillItemEditor(
                                item = item,
                                members = members,
                                currencySymbol = currencySymbol,
                                proportionalMode = proportionalMode,
                                onNameChange = { onItemNameChange(index, it) },
                                onAmountChange = { onItemAmountChange(index, it) },
                                onToggleMember = { onToggleMember(index, it) },
                                onSplitModeChange = { onSplitModeChange(index, it) },
                                onWeightChange = { id, v -> onWeightChange(index, id, v) },
                                onDiscountToggle = { onDiscountToggle(index) },
                                onAdjustmentToggle = { onAdjustmentToggle(index) },
                                onRemove = { expandedId = null; onRemoveItem(index) },
                                onCollapse = { expandedId = null }
                            )
                        } else {
                            BillItemSummary(item, members, currencySymbol, proportionalMode) { expandedId = item.id }
                        }
                    }
                }
            }
        }
        OutlinedPillButton("Add item", onAddItem, Modifier.fillMaxWidth(), icon = Icons.Outlined.Add)
    }
}

// ── Collapsed line ────────────────────────────────────────────────────────────

/** "Everyone", "Asha, Bilal", "Asha 60% · Bilal 40%", "Asha ×2", or the proportional note. */
private fun itemShareSummary(item: ItemFormState, members: List<Member>, proportionalMode: Boolean): String {
    if (proportionalMode && item.isAdjustment) return "In proportion to everyone's items"
    val nameOf = members.associate { it.id to it.name }
    return when (item.splitMode) {
        ItemSplitMode.EQUAL -> {
            val ids = item.assignedMemberIds
            if (ids.isEmpty() || members.all { it.id in ids }) "Everyone"
            else members.filter { it.id in ids }.joinToString(", ") { it.name }
        }
        ItemSplitMode.PERCENTAGE -> item.memberWeights
            .mapNotNull { (id, w) -> parseAmount(w)?.takeIf { it > 0 }?.let { nameOf[id]?.let { n -> "$n ${formatPercent(it)}" } } }
            .joinToString(" · ").ifEmpty { "Set percentages" }
        ItemSplitMode.QUANTITY -> item.memberWeights
            .mapNotNull { (id, w) -> parseAmount(w)?.takeIf { it > 0 }?.let { nameOf[id]?.let { n -> "$n ×${it.toWeightInput()}" } } }
            .joinToString(" · ").ifEmpty { "Set quantities" }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BillItemSummary(
    item: ItemFormState,
    members: List<Member>,
    currencySymbol: String,
    proportionalMode: Boolean,
    onClick: () -> Unit,
) {
    val fs = MaterialTheme.fs
    val unnamed = item.name.isBlank()
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Edit ${item.name.ifBlank { "item" }}", role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                item.name.ifBlank { "Untitled item" },
                style = MaterialTheme.typography.bodyMedium,
                color = if (unnamed) fs.pending.color else MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.isAdjustment && proportionalMode) {
                    Icon(Icons.Outlined.DonutSmall, contentDescription = null, tint = fs.pending.color, modifier = Modifier.size(14.dp))
                }
                Text(
                    itemShareSummary(item, members, proportionalMode),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            formatCurrency(item.parsedAmount, currencySymbol),
            style = MonoAmount,
            color = if (item.isDiscount) fs.expense.color else MaterialTheme.colorScheme.onSurface
        )
        Icon(Icons.Outlined.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp))
    }
}

// ── Open editor ───────────────────────────────────────────────────────────────

/**
 * One item being edited (dense controls): name + collapse; amount + = / % / Qty; then who shares
 * it; then Discount / Tax-fee flags and Remove at the bottom, away from the fields.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BillItemEditor(
    item: ItemFormState,
    members: List<Member>,
    currencySymbol: String,
    proportionalMode: Boolean,
    onNameChange: (String) -> Unit,
    onAmountChange: (String) -> Unit,
    onToggleMember: (String) -> Unit,
    onSplitModeChange: (ItemSplitMode) -> Unit,
    onWeightChange: (memberId: String, value: String) -> Unit,
    onDiscountToggle: () -> Unit,
    onAdjustmentToggle: () -> Unit,
    onRemove: () -> Unit,
    onCollapse: () -> Unit,
) {
    // Adjustment rows in proportional mode have no manual split — it's derived from the other items.
    val proportional = proportionalMode && item.isAdjustment
    val fs = MaterialTheme.fs
    val amountColor = if (item.isDiscount) fs.expense.color else MaterialTheme.colorScheme.onSurface

    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .semantics { stateDescription = "Editing" }
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            CompactField(
                value = item.name,
                onValueChange = onNameChange,
                placeholder = "Item name",
                contentDescription = "Item name",
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onCollapse) {
                Icon(Icons.Outlined.ExpandLess, contentDescription = "Done editing ${item.name.ifBlank { "item" }}")
            }
        }

        Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CompactField(
                value = item.amount,
                onValueChange = { v -> sanitizeDecimalInput(v)?.let(onAmountChange) },
                placeholder = "0.00",
                prefix = if (item.isDiscount) "$MINUS_SIGN$currencySymbol" else currencySymbol,
                suffix = if (item.splitMode == ItemSplitMode.QUANTITY) "/unit" else null,
                textStyle = MonoAmount,
                textColor = amountColor,
                keyboardType = KeyboardType.Decimal,
                contentDescription = "Amount",
                modifier = Modifier.weight(1f)
            )
            if (!proportional) {
                MiniSegmented(
                    options = ItemSplitMode.entries,
                    selected = item.splitMode,
                    onSelect = onSplitModeChange,
                    label = { when (it) { ItemSplitMode.EQUAL -> "="; ItemSplitMode.PERCENTAGE -> "%"; ItemSplitMode.QUANTITY -> "Qty" } },
                    description = { it.spokenLabel() },
                    modifier = Modifier.width(132.dp)
                )
            }
        }

        // Who shares it
        Column(Modifier.padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when {
                proportional -> ProportionalSplitNote()
                members.isEmpty() -> Unit
                item.splitMode == ItemSplitMode.EQUAL -> {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        members.forEach { member ->
                            MiniChip(member.name, member.id in item.assignedMemberIds, { onToggleMember(member.id) },
                                modifier = Modifier.widthIn(max = 160.dp))
                        }
                    }
                    val count = item.assignedMemberIds.size
                    val amt = item.parsedAmount
                    if (count == 0) {
                        Text("Nobody picked — split equally among everyone", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (amt > 0.01 && count > 1) {
                        Text("${formatCurrency(amt / count, currencySymbol)} / person", style = MonoCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item.splitMode == ItemSplitMode.PERCENTAGE -> {
                    members.forEach { m -> WeightRow(m, item.memberWeights[m.id] ?: "", "%") { onWeightChange(m.id, it) } }
                    val totalPct = item.memberWeights.values.sumOf { parseAmount(it) ?: 0.0 }
                    val ok = kotlin.math.abs(totalPct - 100.0) < 0.5
                    val tone = if (ok) fs.income else fs.pending
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, null,
                            tint = tone.color, modifier = Modifier.size(14.dp))
                        Text("Total ${formatPercent(totalPct)}" + if (ok) "" else " — should equal 100%",
                            style = MonoCaption, color = tone.color)
                    }
                }
                else -> {
                    members.forEach { m -> WeightRow(m, item.memberWeights[m.id] ?: "", "×") { onWeightChange(m.id, it) } }
                    val totalQty = item.memberWeights.values.sumOf { parseAmount(it) ?: 0.0 }
                    val unitPrice = parseAmount(item.amount) ?: 0.0
                    if (totalQty > 0 && unitPrice > 0) {
                        Text("${totalQty.toWeightInput()} × ${formatCurrency(unitPrice, currencySymbol)} = " +
                            formatCurrency(unitPrice * totalQty, currencySymbol),
                            style = MonoCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Flags + remove
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MiniChip("Discount", item.isDiscount, onDiscountToggle, icon = Icons.Outlined.Sell, tone = fs.expense, role = Role.Switch)
            if (proportionalMode) {
                MiniChip("Tax / fee", item.isAdjustment, onAdjustmentToggle, icon = Icons.Outlined.Percent, tone = fs.pending)
            }
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = onRemove,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Remove", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun WeightRow(member: Member, value: String, suffix: String, onChange: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MemberAvatar(member.name, member.avatarColor, size = 24.dp)
        Text(member.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        CompactField(
            value = value,
            onValueChange = { v -> sanitizeDecimalInput(v)?.let(onChange) },
            placeholder = "0",
            suffix = suffix,
            textStyle = MonoAmount,
            keyboardType = KeyboardType.Decimal,
            alignEnd = true,
            contentDescription = "${member.name} $suffix",
            modifier = Modifier.width(96.dp)
        )
    }
}
