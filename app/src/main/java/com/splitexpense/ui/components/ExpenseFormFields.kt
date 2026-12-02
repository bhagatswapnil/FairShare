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

/** Short visible label for an item split mode, and what TalkBack reads for it. */
fun ItemSplitMode.shortLabel(): String = when (this) {
    ItemSplitMode.EQUAL -> "= Equal"
    ItemSplitMode.PERCENTAGE -> "%"
    ItemSplitMode.QUANTITY -> "Qty"
}

fun ItemSplitMode.spokenLabel(): String = when (this) {
    ItemSplitMode.EQUAL -> "Split equally"
    ItemSplitMode.PERCENTAGE -> "Split by percentage"
    ItemSplitMode.QUANTITY -> "Split by quantity"
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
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
    val expense = MaterialTheme.fs.expense
    val amountColor = if (item.isDiscount) expense.color else MaterialTheme.colorScheme.onSurface

    FsCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Line 1: index + name (full width) + remove
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${index + 1}", style = MonoCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = item.name,
                    onValueChange = onNameChange,
                    placeholder = { Text("Item name") },
                    singleLine = true,
                    shape = ShapeDefault,
                    colors = fsFieldColors(),
                    textStyle = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onRemove) {
                    Icon(Icons.Outlined.Close, contentDescription = "Remove item ${index + 1}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Line 2: amount + discount switch
            Row(
                Modifier.fillMaxWidth().padding(start = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = item.amount,
                    onValueChange = { v -> sanitizeDecimalInput(v)?.let(onAmountChange) },
                    placeholder = { Text("0.00", style = MonoAmount) },
                    prefix = {
                        Text(if (item.isDiscount) "$MINUS_SIGN$currencySymbol" else currencySymbol,
                            style = MonoAmount, color = amountColor)
                    },
                    suffix = if (item.splitMode == ItemSplitMode.QUANTITY) {
                        { Text("/unit", style = MaterialTheme.typography.labelSmall) }
                    } else null,
                    singleLine = true,
                    shape = ShapeDefault,
                    colors = fsFieldColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    textStyle = MonoAmount.copy(color = amountColor),
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = item.isDiscount,
                    onClick = onDiscountToggle,
                    label = { Text("Discount") },
                    leadingIcon = { Icon(Icons.Outlined.Sell, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    shape = ShapeFull,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = expense.container,
                        selectedLabelColor = expense.onContainer,
                        selectedLeadingIconColor = expense.onContainer,
                    )
                )
            }

            if (proportionalMode) AdjustmentCheckbox(checked = item.isAdjustment, onToggle = onAdjustmentToggle)

            if (proportional) {
                ProportionalSplitNote()
                return@Column
            }

            FsSegmented(
                options = ItemSplitMode.entries,
                selected = item.splitMode,
                onSelect = onSplitModeChange,
                label = { it.shortLabel() },
                description = { it.spokenLabel() }
            )

            if (members.isEmpty()) return@Column
            when (item.splitMode) {
                ItemSplitMode.EQUAL -> {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        Text("For:", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterVertically))
                        members.forEach { member ->
                            MemberFilterChip(member, member.id in item.assignedMemberIds) { onToggleMember(member.id) }
                        }
                    }
                    val count = item.assignedMemberIds.size
                    val amt = item.parsedAmount
                    if (amt > 0.01 && count > 1) {
                        Text("${formatCurrency(amt / count, currencySymbol)} / person",
                            style = MonoCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                ItemSplitMode.PERCENTAGE -> {
                    val totalPct = item.memberWeights.values.sumOf { parseAmount(it) ?: 0.0 }
                    val ok = kotlin.math.abs(totalPct - 100.0) < 0.5
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        members.forEach { member ->
                            WeightRow(member, item.memberWeights[member.id] ?: "", "%") { onWeightChange(member.id, it) }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val tone = if (ok) MaterialTheme.fs.income else MaterialTheme.fs.pending
                            Icon(if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, null,
                                tint = tone.color, modifier = Modifier.size(16.dp))
                            Text(
                                "Total ${formatPercent(totalPct)}" + if (ok) "" else " — should equal 100%",
                                style = MonoCaption, color = tone.color
                            )
                        }
                    }
                }

                ItemSplitMode.QUANTITY -> {
                    val totalQty = item.memberWeights.values.sumOf { parseAmount(it) ?: 0.0 }
                    val unitPrice = parseAmount(item.amount) ?: 0.0
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        members.forEach { member ->
                            WeightRow(member, item.memberWeights[member.id] ?: "", "×") { onWeightChange(member.id, it) }
                        }
                        if (totalQty > 0 && unitPrice > 0) {
                            Text(
                                "${totalQty.toWeightInput()} units × ${formatCurrency(unitPrice, currencySymbol)} = " +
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

/** Selectable member chip ("For:" rows). Chips enforce a 48 dp touch target themselves. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemberFilterChip(member: Member, selected: Boolean, onToggle: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onToggle,
        label = { Text(member.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { MemberAvatar(member.name, member.avatarColor, size = 20.dp) },
        shape = ShapeFull,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        modifier = Modifier.widthIn(max = 180.dp)
    )
}

@Composable
private fun WeightRow(member: Member, value: String, suffix: String, onChange: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MemberAvatar(member.name, member.avatarColor, size = 28.dp)
        Text(member.name, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        OutlinedTextField(
            value = value,
            onValueChange = { v -> sanitizeDecimalInput(v)?.let(onChange) },
            placeholder = { Text("0", style = MonoAmount) },
            suffix = { Text(suffix, style = MonoCaption) },
            singleLine = true,
            shape = ShapeDefault,
            colors = fsFieldColors(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = MonoAmount.copy(textAlign = TextAlign.End),
            modifier = Modifier.width(104.dp)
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Category.entries.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            .heightIn(min = 64.dp)
                            .padding(horizontal = 6.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                    ) {
                        Icon(cat.icon(), contentDescription = null,
                            tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp))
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
