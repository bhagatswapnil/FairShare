package com.splitexpense.ui.components

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.db.entity.SplitType
import com.splitexpense.data.model.centsToAmount
import com.splitexpense.data.model.parseAmount
import com.splitexpense.data.model.sanitizeDecimalInput
import com.splitexpense.data.model.splitEvenly
import com.splitexpense.data.model.toCents
import com.splitexpense.ui.screens.ItemFormState
import com.splitexpense.ui.screens.home.darkFieldColors
import com.splitexpense.ui.theme.*
import com.splitexpense.util.color
import com.splitexpense.util.displayName
import com.splitexpense.util.formatCurrency
import com.splitexpense.util.icon
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Form fields shared by Add / Edit Expense and Scan Bill review. Each screen used to keep its own
// copy (the bill-item row alone was 267 identical lines); change them here, once.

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
    val amtColor = if (item.isDiscount) NeonRed else Text1
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface2, RoundedCornerShape(12.dp))
            .border(1.dp, if (item.isDiscount) NeonRed.copy(alpha = 0.35f) else Border, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Name + Remove
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("${index + 1}.", color = Text2,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.width(20.dp))
            OutlinedTextField(
                value = item.name,
                onValueChange = onNameChange,
                placeholder = { Text("Item name", color = Text3, style = MaterialTheme.typography.bodyMedium) },
                singleLine = true,
                colors = darkFieldColors(),
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Text1)
            )
            TapTarget(onClick = onRemove) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(NeonRedDim, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove item",
                        tint = NeonRed, modifier = Modifier.size(16.dp))
                }
            }
        }

        // Amount + discount on their own line, so the item name gets the full width.
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = item.amount,
                onValueChange = { v ->
                    sanitizeDecimalInput(v)?.let(onAmountChange)
                },
                placeholder = { Text("0.00", color = Text3, style = MaterialTheme.typography.bodySmall) },
                prefix = { Text(if (item.isDiscount) "-$currencySymbol" else currencySymbol, color = amtColor, style = MaterialTheme.typography.bodySmall) },
                suffix = if (item.splitMode == ItemSplitMode.QUANTITY) {
                    { Text("/unit", color = Text3, style = MaterialTheme.typography.labelSmall) }
                } else null,
                singleLine = true,
                colors = darkFieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = amtColor)
            )
            // Discount toggle (-/+)
            // 48 dp switch; TalkBack hears "Discount, switch, on/off" instead of "plus slash minus".
            Box(
                modifier = Modifier
                    .sizeIn(minWidth = MinTouchTarget, minHeight = MinTouchTarget)
                    .clip(RoundedCornerShape(8.dp))
                    .toggleable(value = item.isDiscount, role = Role.Switch, onValueChange = { onDiscountToggle() })
                    .clearAndSetSemantics { contentDescription = "Discount" },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(if (item.isDiscount) NeonRedDim else Surface3, RoundedCornerShape(8.dp))
                        .border(1.dp, if (item.isDiscount) NeonRed.copy(alpha = 0.4f) else Border, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (item.isDiscount) "−" else "+/−", color = if (item.isDiscount) NeonRed else Text3,
                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Proportional mode: let the user mark the row as tax / fee / discount
        if (proportionalMode) AdjustmentCheckbox(checked = item.isAdjustment, onToggle = onAdjustmentToggle)

        if (proportional) {
            ProportionalSplitNote()
            return@Column
        }

        // Split mode toggle: = | % | qty
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Surface3, RoundedCornerShape(8.dp))
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            ItemSplitMode.entries.forEach { mode ->
                val selected = item.splitMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) NeonGreen else Color.Transparent)
                        .selectable(selected = selected, role = Role.RadioButton) { onSplitModeChange(mode) }
                        .clearAndSetSemantics {
                            contentDescription = when (mode) {
                                ItemSplitMode.EQUAL      -> "Split equally"
                                ItemSplitMode.PERCENTAGE -> "Split by percentage"
                                ItemSplitMode.QUANTITY   -> "Split by quantity"
                            }
                        }
                        .heightIn(min = MinTouchTarget)
                        .padding(vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        when (mode) {
                            ItemSplitMode.EQUAL -> "="
                            ItemSplitMode.PERCENTAGE -> "%"
                            ItemSplitMode.QUANTITY -> "qty"
                        },
                        color = if (selected) Bg else Text3,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }

        // Member section — varies by mode
        if (members.isNotEmpty()) {
            when (item.splitMode) {
                ItemSplitMode.EQUAL -> {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("For:", color = Text2, style = MaterialTheme.typography.labelMedium)
                        members.forEach { member ->
                            val active = member.id in item.assignedMemberIds
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()   // 48 dp touch, chip stays compact
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (active) NeonGreenDim else Surface3)
                                    .border(1.dp,
                                        if (active) NeonGreen.copy(alpha = 0.6f) else Border,
                                        RoundedCornerShape(6.dp))
                                    .toggleable(value = active, role = Role.Checkbox) { onToggleMember(member.id) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(member.name.take(10),
                                    color = if (active) NeonGreen else Text2,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    val assigneeCount = item.assignedMemberIds.size
                    val amt = item.parsedAmount
                    if (amt > 0.01 && assigneeCount > 1) {
                        Text("${formatCurrency(amt / assigneeCount, currencySymbol)}/person",
                            color = Text3, style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(start = 30.dp))
                    }
                }

                ItemSplitMode.PERCENTAGE -> {
                    val totalPct = item.memberWeights.values.sumOf { parseAmount(it) ?: 0.0 }
                    val pctOk = kotlin.math.abs(totalPct - 100.0) < 0.5
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        members.forEach { member ->
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(member.name.take(10), color = Text2,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f))
                                OutlinedTextField(
                                    value = item.memberWeights[member.id] ?: "",
                                    onValueChange = { v ->
                                        sanitizeDecimalInput(v)?.let { onWeightChange(member.id, it) }
                                    },
                                    placeholder = { Text("0", color = Text3,
                                        style = MaterialTheme.typography.labelSmall) },
                                    suffix = { Text("%", color = Text3,
                                        style = MaterialTheme.typography.labelSmall) },
                                    singleLine = true,
                                    colors = darkFieldColors(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.width(80.dp),
                                    textStyle = MaterialTheme.typography.bodySmall.copy(color = Text1)
                                )
                            }
                        }
                        Text(
                            "Total: ${"%.1f".format(totalPct)}% ${if (pctOk) "✓" else "— must equal 100%"}",
                            color = if (pctOk) NeonGreen else NeonRed,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                ItemSplitMode.QUANTITY -> {
                    val totalQty = item.memberWeights.values.sumOf { parseAmount(it) ?: 0.0 }
                    val unitPrice = parseAmount(item.amount) ?: 0.0
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        members.forEach { member ->
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(member.name.take(10), color = Text2,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f))
                                OutlinedTextField(
                                    value = item.memberWeights[member.id] ?: "",
                                    onValueChange = { v ->
                                        sanitizeDecimalInput(v)?.let { onWeightChange(member.id, it) }
                                    },
                                    placeholder = { Text("0", color = Text3,
                                        style = MaterialTheme.typography.labelSmall) },
                                    suffix = { Text("×", color = Text3,
                                        style = MaterialTheme.typography.labelSmall) },
                                    singleLine = true,
                                    colors = darkFieldColors(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.width(80.dp),
                                    textStyle = MaterialTheme.typography.bodySmall.copy(color = Text1)
                                )
                            }
                        }
                        if (totalQty > 0 && unitPrice > 0) {
                            Text(
                                "${"%.2f".format(totalQty)} units × ${formatCurrency(unitPrice, currencySymbol)} = ${formatCurrency(unitPrice * totalQty, currencySymbol)}",
                                color = Text3, style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaidBySelector(members: List<Member>, selectedId: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selected = members.firstOrNull { it.id == selectedId }

    Column {
        Text("PAID BY", style = MaterialTheme.typography.labelSmall, color = Text3, letterSpacing = 0.8.sp)
        Spacer(Modifier.height(6.dp))
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = selected?.name ?: "",
                onValueChange = {},
                readOnly = true,
                leadingIcon = {
                    if (selected != null) {
                        Box(
                            modifier = Modifier.size(24.dp).clip(CircleShape).background(Color(selected.avatarColor)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(selected.name.first().uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 9.sp)
                        }
                    } else {
                        Icon(Icons.Filled.Person, contentDescription = null, tint = Text3, modifier = Modifier.size(16.dp))
                    }
                },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                colors = darkFieldColors(),
                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.background(Surface2)
            ) {
                members.forEach { member ->
                    DropdownMenuItem(
                        text = { Text(member.name, style = MaterialTheme.typography.bodySmall, color = Text1) },
                        onClick = { onSelect(member.id); expanded = false },
                        leadingIcon = {
                            Box(
                                modifier = Modifier.size(24.dp).clip(CircleShape).background(Color(member.avatarColor)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(member.name.first().uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 9.sp)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun CategoryGrid(selected: Category, onSelect: (Category) -> Unit) {
    val cats = Category.entries
    // 2 columns at large font sizes, where "Entertainment" can't fit a quarter of the width.
    val columns = if (LocalDensity.current.fontScale >= 1.3f) 2 else 4
    val rows = cats.chunked(columns)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { cat ->
                    val active = cat == selected
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(
                                if (active) cat.color().copy(alpha = 0.15f) else Surface2,
                                RoundedCornerShape(10.dp)
                            )
                            .border(
                                1.dp,
                                if (active) cat.color() else Border,
                                RoundedCornerShape(10.dp)
                            )
                            .clip(RoundedCornerShape(10.dp))
                            .selectable(selected = active, role = Role.RadioButton) { onSelect(cat) }
                            .heightIn(min = MinTouchTarget)
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Icon(cat.icon(), contentDescription = null,
                                tint = if (active) cat.color() else Text3,
                                modifier = Modifier.size(16.dp))
                            Text(cat.displayName(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) cat.color() else Text3,
                                maxLines = 1)
                        }
                    }
                }
                // Pad incomplete rows
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
