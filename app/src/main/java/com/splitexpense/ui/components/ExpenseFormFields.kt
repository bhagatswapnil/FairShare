package com.splitexpense.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.model.MINUS_SIGN
import com.splitexpense.data.model.formatPercent
import com.splitexpense.data.model.parseAmount
import com.splitexpense.data.model.sanitizeDecimalInput
import com.splitexpense.data.model.toWeightInput
import com.splitexpense.ui.screens.ItemFormState
import com.splitexpense.ui.theme.*
import com.splitexpense.util.color
import com.splitexpense.util.displayName
import com.splitexpense.util.formatCurrency
import com.splitexpense.util.icon

// Form fields shared by Add / Edit Expense and Scan Bill review. Change them here, once.

/** What TalkBack reads for an item split mode (the visible labels are "=", "%", "Qty"). */
fun ItemSplitMode.spokenLabel(): String = when (this) {
    ItemSplitMode.EQUAL -> "Split equally"
    ItemSplitMode.PERCENTAGE -> "Split by percentage"
    ItemSplitMode.QUANTITY -> "Split by quantity"
}

/**
 * One editable bill line, in the dense item-editor style:
 * line 1 — index, name, remove; line 2 — amount and the = / % / Qty toggle;
 * line 3 — Discount and (in proportional mode) Tax/fee chips; then who shares it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BillItemRow(
    item: ItemFormState,
    index: Int,
    members: List<Member>,
    currencySymbol: String,
    onNameChange: (String) -> Unit,
    onAmountChange: (String) -> Unit,
    onToggleMember: (String) -> Unit,
    onSplitModeChange: (ItemSplitMode) -> Unit,
    onWeightChange: (memberId: String, value: String) -> Unit,
    onDiscountToggle: () -> Unit,
    proportionalMode: Boolean,
    onAdjustmentToggle: () -> Unit,
    onRemove: () -> Unit
) {
    // Adjustment rows in proportional mode have no manual split — it's derived from the other items.
    val proportional = proportionalMode && item.isAdjustment
    val fs = MaterialTheme.fs
    val amountColor = if (item.isDiscount) fs.expense.color else MaterialTheme.colorScheme.onSurface

    FsCard(Modifier.fillMaxWidth(), shape = ShapeDefault) {
        Column(Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Line 1: index + name + remove
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${index + 1}", style = MonoCaption, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(min = 16.dp))
                CompactField(
                    value = item.name,
                    onValueChange = onNameChange,
                    placeholder = "Item name",
                    contentDescription = "Item ${index + 1} name",
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onRemove, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Remove item ${index + 1}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }

            // Line 2: amount + split mode
            Row(
                Modifier.padding(start = 24.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompactField(
                    value = item.amount,
                    onValueChange = { v -> sanitizeDecimalInput(v)?.let(onAmountChange) },
                    placeholder = "0.00",
                    prefix = if (item.isDiscount) "$MINUS_SIGN$currencySymbol" else currencySymbol,
                    suffix = if (item.splitMode == ItemSplitMode.QUANTITY) "/unit" else null,
                    textStyle = MonoAmount,
                    textColor = amountColor,
                    keyboardType = KeyboardType.Decimal,
                    contentDescription = "Item ${index + 1} amount",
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

            // Line 3: discount / tax-fee flags
            FlowRow(
                Modifier.padding(start = 24.dp, end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MiniChip("Discount", item.isDiscount, onDiscountToggle, icon = Icons.Outlined.Sell, tone = fs.expense,
                    role = Role.Switch)
                if (proportionalMode) {
                    MiniChip("Tax / fee", item.isAdjustment, onAdjustmentToggle, icon = Icons.Outlined.Percent, tone = fs.pending)
                }
            }

            Column(Modifier.padding(start = 24.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (proportional) {
                    ProportionalSplitNote()
                    return@Column
                }
                if (members.isEmpty()) return@Column
                when (item.splitMode) {
                    ItemSplitMode.EQUAL -> {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            members.forEach { member ->
                                MiniChip(member.name, member.id in item.assignedMemberIds, { onToggleMember(member.id) },
                                    modifier = Modifier.widthIn(max = 160.dp))
                            }
                        }
                        val count = item.assignedMemberIds.size
                        val amt = item.parsedAmount
                        Text(
                            when {
                                count == 0 -> "Nobody picked — splits equally among everyone"
                                amt > 0.01 && count > 1 -> "${formatCurrency(amt / count, currencySymbol)} / person"
                                else -> "For ${count} ${if (count == 1) "person" else "people"}"
                            },
                            style = MonoCaption, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    ItemSplitMode.PERCENTAGE -> {
                        members.forEach { member ->
                            WeightRow(member, item.memberWeights[member.id] ?: "", "%") { onWeightChange(member.id, it) }
                        }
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

                    ItemSplitMode.QUANTITY -> {
                        members.forEach { member ->
                            WeightRow(member, item.memberWeights[member.id] ?: "", "×") { onWeightChange(member.id, it) }
                        }
                        val totalQty = item.memberWeights.values.sumOf { parseAmount(it) ?: 0.0 }
                        val unitPrice = parseAmount(item.amount) ?: 0.0
                        if (totalQty > 0 && unitPrice > 0) {
                            Text(
                                "${totalQty.toWeightInput()} × ${formatCurrency(unitPrice, currencySymbol)} = " +
                                    formatCurrency(unitPrice * totalQty, currencySymbol),
                                style = MonoCaption, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaidBySelector(
    members: List<Member>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = members.firstOrNull { it.id == selectedId }

    Column(modifier) {
        FieldLabel("Paid by")
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = selected?.name ?: "",
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                leadingIcon = {
                    if (selected != null) MemberAvatar(selected.name, selected.avatarColor, size = 24.dp)
                    else Icon(Icons.Outlined.Person, contentDescription = null)
                },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                shape = ShapeDefault,
                colors = fsFieldColors(),
                textStyle = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                members.forEach { member ->
                    DropdownMenuItem(
                        text = { Text(member.name, style = MaterialTheme.typography.bodyMedium) },
                        onClick = { onSelect(member.id); expanded = false },
                        leadingIcon = { MemberAvatar(member.name, member.avatarColor, size = 28.dp) },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                    )
                }
            }
        }
    }
}

/**
 * All 9 categories as a 3×3 grid of radio tiles (2 columns at large font sizes, where
 * "Entertainment" can't fit a third of the width).
 */
@Composable
fun CategoryGrid(selected: Category, onSelect: (Category) -> Unit) {
    val columns = if (LocalDensity.current.fontScale >= 1.3f) 2 else 3
    val dark = MaterialTheme.fs.isDark
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Category.entries.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { cat ->
                    val active = cat == selected
                    val (tile, accent) = categoryTileColors(cat.color(), dark)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(ShapeDefault)
                            .background(if (active) tile else MaterialTheme.colorScheme.surfaceContainerHigh)
                            .then(if (active) Modifier.border(BorderStroke(1.5.dp, accent), ShapeDefault) else Modifier)
                            .selectable(selected = active, role = Role.RadioButton) { onSelect(cat) }
                            .heightIn(min = 52.dp)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                    ) {
                        Icon(cat.icon(), contentDescription = null,
                            tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp))
                        Text(
                            cat.displayName(),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
