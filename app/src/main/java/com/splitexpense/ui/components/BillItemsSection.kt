package com.splitexpense.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.model.MINUS_SIGN
import com.splitexpense.data.model.formatMoney
import com.splitexpense.data.model.parseAmount
import com.splitexpense.data.model.sanitizeDecimalInput
import com.splitexpense.data.model.toWeightInput
import com.splitexpense.ui.screens.ItemFormState
import com.splitexpense.ui.theme.*
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * G4 / G5 — the bill-items section shared by Add / Edit Expense and Scan Bill review: "Bill items ·
 * n" with the total, the proportional option, then one card per item. An open card is the full
 * editor (name, remove, amount + discount, tax flag, = / % / × mode, who shares it); a closed card
 * is one line (index, name, discount mark, amount). Tapping the card opens / closes it (taps on
 * its fields and controls go to them). New items open; items loaded from a scan or an existing expense start closed.
 * "Add item" (dashed) sits below.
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
    // Open editors, by item id (saveable). Starts with any unnamed item — the one just added.
    var openIds by rememberSaveable { mutableStateOf(items.filter { it.name.isBlank() }.map { it.id }.toSet()) }
    var knownIds by remember { mutableStateOf(items.map { it.id }.toSet()) }
    LaunchedEffect(items.map { it.id }) {
        val ids = items.map { it.id }
        val added = ids.filter { it !in knownIds }
        if (added.isNotEmpty() && knownIds.isNotEmpty() || added.size == 1) openIds = openIds + added  // a new item: open it
        knownIds = ids.toSet()
    }
    val p = MaterialTheme.palette

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FormLabel("Bill items · ${items.size}", Modifier.weight(1f))
            Text(formatMoney(items.sumOf { it.parsedAmount }, currencySymbol), style = MaterialTheme.typography.labelLarge)
        }
        if (items.isNotEmpty()) {
            ProportionalAdjustmentsToggle(
                checked = proportionalMode,
                adjustmentCount = items.count { it.isAdjustment },
                onToggle = onProportionalToggle
            )
        }
        items.forEachIndexed { index, item ->
            val open = item.id in openIds
            val label = item.name.ifBlank { "item" }
            // Tapping the card (anywhere that isn't a field or control) opens / closes it.
            FairCard(
                Modifier.fillMaxWidth().animateContentSize(tween(Motion.EXPAND_MS, easing = Motion.decelerate)),
                onClick = { openIds = if (open) openIds - item.id else openIds + item.id },
                onClickLabel = if (open) "Done editing $label" else "Edit $label",
                contentPadding = PaddingValues(12.dp)
            ) {
                if (open) {
                    BillItemEditor(
                        number = index + 1,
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
                        onRemove = { openIds = openIds - item.id; onRemoveItem(index) },
                    )
                } else {
                    BillItemSummary(index + 1, item, members, proportionalMode, currencySymbol)
                }
            }
        }
        DashedAddButton("Add item", onAddItem)
    }
}

/** 48 dp pill with a 1 dp dashed `chip` outline ("+ Add item"). */
@Composable
fun DashedAddButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = MaterialTheme.palette
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(ShapeFull)
            .clickable(role = Role.Button, onClick = onClick)
            .dashedBorder(p.chip),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Lucide.Plus, contentDescription = null, tint = p.ink, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

private fun Modifier.dashedBorder(color: Color) = drawBehind {
    val stroke = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
    val r = size.height / 2f
    drawRoundRect(color, cornerRadius = CornerRadius(r, r), style = stroke)
}

// ── Closed card ──────────────────────────────────────────────────────────────────────────────────

/** "Everyone", "Asha, Bilal", "Asha 60% · Bilal 40%", "Asha ×2", or the proportional note. */
private fun itemShareSummary(item: ItemFormState, members: List<Member>, proportionalMode: Boolean): String {
    if (proportionalMode && item.isAdjustment) return "∝ In proportion to everyone's items"
    val nameOf = members.associate { it.id to it.name }
    return when (item.splitMode) {
        ItemSplitMode.EQUAL -> {
            val ids = item.assignedMemberIds
            if (ids.isEmpty() || members.all { it.id in ids }) "Everyone"
            else members.filter { it.id in ids }.joinToString(", ") { it.name }
        }
        ItemSplitMode.PERCENTAGE -> item.memberWeights
            .mapNotNull { (id, w) -> parseAmount(w)?.takeIf { it > 0 }?.let { nameOf[id]?.let { n -> "$n ${w.trim()}%" } } }
            .joinToString(" · ").ifEmpty { "Set percentages" }
        ItemSplitMode.QUANTITY -> item.memberWeights
            .mapNotNull { (id, w) -> parseAmount(w)?.takeIf { it > 0 }?.let { nameOf[id]?.let { n -> "$n ×${it.toWeightInput()}" } } }
            .joinToString(" · ").ifEmpty { "Set quantities" }
    }
}

/**
 * Closed item (G5 / H4): index, name with who shares it underneath, a discount mark, the amount
 * and a chevron. The card's tap opens the editor.
 */
@Composable
private fun BillItemSummary(
    number: Int,
    item: ItemFormState,
    members: List<Member>,
    proportionalMode: Boolean,
    currencySymbol: String,
) {
    val p = MaterialTheme.palette
    val unnamed = item.name.isBlank()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IndexCircle(number)
        Column(Modifier.weight(1f)) {
            Text(
                item.name.ifBlank { "Untitled item" },
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                color = if (unnamed) MaterialTheme.money.pending else p.ink,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Text(itemShareSummary(item, members, proportionalMode),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp), color = p.ink2,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (item.isDiscount) {
            Text(MINUS_SIGN, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.money.owe,
                modifier = Modifier.clip(ShapeFull).background(MaterialTheme.money.oweContainer).padding(horizontal = 10.dp, vertical = 4.dp)
                    .clearAndSetSemantics { contentDescription = "Discount" })
        }
        Text(formatMoney(item.parsedAmount, currencySymbol), style = MaterialTheme.typography.titleSmall, maxLines = 1)
        Icon(Lucide.ChevronDown, contentDescription = null, tint = p.ink, modifier = Modifier.size(20.dp))
    }
}

// ── Open card ────────────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BillItemEditor(
    number: Int,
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
) {
    // Adjustment rows in proportional mode have no manual split — it's derived from the other items.
    val proportional = proportionalMode && item.isAdjustment
    val p = MaterialTheme.palette
    val m = MaterialTheme.money
    val indent = Modifier.padding(start = 34.dp)

    Column(Modifier.semantics { stateDescription = "Editing" }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Index · name · remove
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IndexCircle(number)
            DenseField(
                value = item.name, onValueChange = onNameChange, placeholder = "Item name",
                contentDescription = "Item name", modifier = Modifier.weight(1f),
                capitalize = true,
            )
            // 30 dp red circle inside a 40 dp touch area.
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .clickable(onClickLabel = "Remove ${item.name.ifBlank { "item" }}", role = Role.Button, onClick = onRemove),
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(30.dp).clip(CircleShape).background(m.oweContainer), contentAlignment = Alignment.Center) {
                    Icon(Lucide.Trash, contentDescription = "Remove ${item.name.ifBlank { "item" }}", tint = m.owe, modifier = Modifier.size(15.dp))
                }
            }
        }

        // Amount · discount (+/−)
        Row(indent, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DenseField(
                value = item.amount,
                onValueChange = { v -> sanitizeDecimalInput(v)?.let(onAmountChange) },
                placeholder = "0.00",
                prefix = if (item.isDiscount) "$MINUS_SIGN$currencySymbol" else currencySymbol,
                suffix = if (item.splitMode == ItemSplitMode.QUANTITY && !proportional) "/unit" else null,
                textStyle = MaterialTheme.typography.titleSmall,
                keyboardType = KeyboardType.Decimal,
                contentDescription = "Amount",
                modifier = Modifier.weight(1f)
            )
            // Discount: a small +/− pill (24 dp in a 40 dp touch area), red "−" when on.
            val on = item.isDiscount
            Box(
                Modifier
                    .heightIn(min = 40.dp)
                    .clip(ShapeFull)
                    .toggleable(value = on, role = Role.Switch, onValueChange = { onDiscountToggle() })
                    .semantics { contentDescription = "Discount" },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .heightIn(min = 24.dp)
                        .widthIn(min = 32.dp)
                        .clip(ShapeFull)
                        .background(if (on) m.oweContainer else Color.Transparent)
                        .border(1.dp, if (on) m.owe else p.chip, ShapeFull)
                        .padding(horizontal = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (on) MINUS_SIGN else "+/$MINUS_SIGN",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = if (on) 12.sp else 11.sp, lineHeight = 14.sp),
                        color = if (on) m.owe else p.ink, modifier = Modifier.clearAndSetSemantics { })
                }
            }
        }

        // Tax, fee or discount (only meaningful when proportional splitting is on)
        if (proportionalMode) {
            Row(
                indent.toggleable(value = item.isAdjustment, role = Role.Checkbox, onValueChange = { onAdjustmentToggle() })
                    .heightIn(min = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FairCheckbox(item.isAdjustment, Modifier.size(20.dp))
                Text("Tax, fee or discount", style = MaterialTheme.typography.bodySmall,
                    color = if (item.isAdjustment) p.ink else p.ink2)
            }
        }

        if (proportional) {
            ProportionalSplitNote(indent)
            return@Column
        }

        FairSegmented(
            options = ItemSplitMode.entries,
            selected = item.splitMode,
            onSelect = onSplitModeChange,
            label = { when (it) { ItemSplitMode.EQUAL -> "= Equal"; ItemSplitMode.PERCENTAGE -> "% Share"; ItemSplitMode.QUANTITY -> "× Qty" } },
            a11yLabel = { it.spokenLabel() },
            compact = true,
            modifier = indent
        )

        // Who shares it
        when {
            members.isEmpty() -> Unit
            item.splitMode == ItemSplitMode.EQUAL -> {
                FlowRow(indent, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    members.forEach { member ->
                        FairChip(member.name, member.id in item.assignedMemberIds, { onToggleMember(member.id) },
                            multiSelect = true, outlineWhenSelected = true)
                    }
                }
                val count = item.assignedMemberIds.size
                val amt = item.parsedAmount
                if (count == 0) {
                    Text("Nobody picked — split equally among everyone", style = MaterialTheme.typography.bodySmall,
                        color = p.ink2, modifier = indent)
                } else if (kotlin.math.abs(amt) > 0.01) {
                    Text("${formatMoney(amt / count, currencySymbol)}/person",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), modifier = indent)
                }
            }
            item.splitMode == ItemSplitMode.PERCENTAGE -> {
                WeightGrid(members, item.memberWeights, columns = 2, suffix = "%", prefix = null, indent, onWeightChange)
                val totalPct = item.memberWeights.values.sumOf { parseAmount(it) ?: 0.0 }
                val ok = kotlin.math.abs(totalPct - 100.0) < 0.5
                Row(indent, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Total: ${oneDecimal(totalPct)}%" + if (ok) "" else " — should equal 100%",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (ok) m.owed else m.pending)
                    if (ok) Icon(Lucide.Check, contentDescription = null, tint = m.owed, modifier = Modifier.size(16.dp))
                }
            }
            else -> {
                WeightGrid(members, item.memberWeights, columns = 3, suffix = null, prefix = "×", indent, onWeightChange)
                val totalQty = item.memberWeights.values.sumOf { parseAmount(it) ?: 0.0 }
                val unitPrice = parseAmount(item.amount) ?: 0.0
                if (totalQty > 0 && unitPrice > 0) {
                    Text(
                        buildAnnotatedString {
                            append("${twoDecimals(totalQty)} units × ${formatMoney(unitPrice, currencySymbol)} = ")
                            withStyle(SpanStyle(color = p.ink, fontWeight = FontWeight.SemiBold)) {
                                append(formatMoney(unitPrice * totalQty, currencySymbol))
                            }
                        },
                        style = MaterialTheme.typography.bodySmall, color = p.ink2, modifier = indent
                    )
                }
            }
        }
    }
}

private fun oneDecimal(v: Double) = BigDecimal.valueOf(v).setScale(1, RoundingMode.HALF_UP).toPlainString()
private fun twoDecimals(v: Double) = BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).toPlainString()

/**
 * Per-member value boxes: name (11 sp) over the value (15/600), [columns] across. Shared by bill
 * items (% / ×) and the standard split (% / ₹). [kind] is spoken after the name ("percent").
 */
@Composable
internal fun WeightGrid(
    members: List<Member>,
    weights: Map<String, String>,
    columns: Int,
    suffix: String?,
    prefix: String?,
    modifier: Modifier,
    onWeightChange: (String, String) -> Unit,
    kind: String = if (suffix == "%") "percent" else "quantity",
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        members.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { m ->
                    DenseField(
                        value = weights[m.id] ?: "",
                        onValueChange = { v -> sanitizeDecimalInput(v)?.let { onWeightChange(m.id, it) } },
                        placeholder = "0",
                        label = m.name,
                        prefix = prefix?.let { "$it " },
                        suffix = suffix,
                        textStyle = MaterialTheme.typography.titleSmall,
                        keyboardType = KeyboardType.Decimal,
                        contentDescription = "${m.name} $kind",
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Dense field for item editors: `field`, 12 dp corners, 10×14 padding (6×10 with a [label]),
 * 15 sp, 2 dp ink ring when focused, accent cursor.
 */
@Composable
private fun DenseField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    label: String? = null,
    prefix: String? = null,
    suffix: String? = null,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalize: Boolean = false,
    contentDescription: String? = null,
) {
    val p = MaterialTheme.palette
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = textStyle.copy(color = p.ink),
        cursorBrush = SolidColor(p.accent),
        interactionSource = source,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            capitalization = if (capitalize) KeyboardCapitalization.Sentences else KeyboardCapitalization.None
        ),
        modifier = modifier.then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier),
        decorationBox = { inner ->
            Column(
                Modifier
                    .heightIn(min = 44.dp)
                    .clip(shape)
                    .background(p.field)
                    .then(if (focused) Modifier.border(2.dp, p.action, shape) else Modifier)
                    .padding(horizontal = if (label != null) 10.dp else 14.dp, vertical = if (label != null) 6.dp else 10.dp),
                verticalArrangement = Arrangement.Center
            ) {
                if (label != null) {
                    Text(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 14.sp), color = p.ink2,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (prefix != null) Text(prefix, style = textStyle, color = p.ink)
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            Text(placeholder, style = textStyle, color = p.ink2, maxLines = 1)
                        }
                        inner()
                    }
                    if (suffix != null) {
                        Text(suffix, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), color = p.ink2,
                            textAlign = TextAlign.End, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
        }
    )
}
