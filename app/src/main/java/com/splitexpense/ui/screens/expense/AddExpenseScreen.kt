@file:OptIn(ExperimentalLayoutApi::class)

package com.splitexpense.ui.screens.expense

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.db.entity.SplitType
import com.splitexpense.data.model.allocateByWeight
import com.splitexpense.data.model.centsToAmount
import com.splitexpense.data.model.formatMoney
import com.splitexpense.data.model.parseAmount
import com.splitexpense.data.model.sanitizeDecimalInput
import com.splitexpense.data.model.splitEvenly
import com.splitexpense.data.model.toCents
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.*
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * G1–G6 — Add / Edit expense. ✕ + title (the amount appears on the right once the amount card has
 * scrolled away), the amount card (or "Total from items"), Description, Paid by | Date, category
 * chips, then either the Equal / Percent / Amount split with "Bill items (optional)" + Add item, or
 * the bill items. A sticky Save bar sits above the keyboard. Edit mode shows a skeleton while it
 * loads. Back (gesture or ✕) asks before discarding typed input.
 */
@Composable
fun AddExpenseScreen(
    groupId: String,
    expenseId: String? = null,
    onBack: () -> Unit,
    viewModel: AddExpenseViewModel = viewModel(
        key = "add_expense_${groupId}_${expenseId ?: "new"}",
        factory = AddExpenseViewModel.factory(groupId, expenseId)
    )
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val hasItems = state.expenseItems.isNotEmpty()
    val meId = rememberMeId(state.members)
    var showItemsWarning by rememberSaveable { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val p = MaterialTheme.palette

    // I5: only warn when adding items would throw away an amount or custom splits already entered.
    val hasSplitData = state.amount.isNotBlank() || state.customSplits.values.any { it.isNotBlank() }
    val onAddFirstItem: () -> Unit = { if (!hasItems && hasSplitData) showItemsWarning = true else viewModel.onAddItem() }

    LaunchedEffect(state.saved) { if (state.saved) onBack() }

    // Back (system / predictive gesture or the ✕) asks before throwing away typed input (I6).
    val requestBack: () -> Unit = { if (viewModel.hasUnsavedChanges()) showDiscardDialog = true else onBack() }
    BackHandler(onBack = requestBack)

    // Compact bar: the amount moves to the right once the amount card is scrolled away (G2).
    val amountCardPx = with(LocalDensity.current) { 120.dp.toPx() }
    val scrolled by remember { derivedStateOf { scroll.value > amountCardPx } }
    val headerAmount = if (hasItems) state.itemsTotal else parseAmount(state.amount) ?: 0.0

    Scaffold(
        containerColor = p.bg,
        topBar = {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(p.bg)
                    .drawBehind { if (scrolled) drawLine(p.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
                    .statusBarsPadding()
                    .heightIn(min = 56.dp)
                    .padding(start = 4.dp, end = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = requestBack) { Icon(Lucide.X, contentDescription = "Close", tint = p.ink) }
                Text(if (viewModel.isEditing) "Edit expense" else "Add expense", style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (scrolled && !state.isInitializing) {
                    Text(formatMoney(headerAmount, state.currencySymbol), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(horizontal = 12.dp))
                }
                if (viewModel.isEditing && !state.isInitializing) {
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Icon(Lucide.Trash, contentDescription = "Delete expense", tint = MaterialTheme.money.owe)
                    }
                }
            }
        },
        bottomBar = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(p.bg)
                    .drawBehind { drawLine(p.line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp)
            ) {
                PillButton(
                    if (viewModel.isEditing) "Save changes" else "Save expense",
                    onClick = viewModel::saveExpense,
                    modifier = Modifier.fillMaxWidth(),
                    icon = Lucide.Check,
                    loading = state.isLoading,
                    enabled = !state.isInitializing,
                )
            }
        }
    ) { padding ->
        if (state.isInitializing) {
            FormSkeleton(Modifier.padding(padding))
            return@Scaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scroll)
                .padding(horizontal = Space.page)
                .padding(top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (hasItems) ItemsTotalCard(state.itemsTotal, state.currencySymbol)
            else AmountCard(state.amount, viewModel::onAmountChange, state.currencySymbol)

            FairTextField(
                value = state.description,
                onValueChange = viewModel::onDescriptionChange,
                label = "Description *",
                placeholder = "What's this expense for?",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )

            // Paid by | Date side by side (stacked at large font sizes).
            if (LocalDensity.current.fontScale >= 1.3f) {
                PaidBySelector(state.members, state.paidById, viewModel::onPaidByChange, Modifier.fillMaxWidth(), meId)
                ExpenseDateField(date = state.date, onDateChange = viewModel::onDateChange)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PaidBySelector(state.members, state.paidById, viewModel::onPaidByChange, Modifier.weight(1f), meId)
                    ExpenseDateField(date = state.date, onDateChange = viewModel::onDateChange, modifier = Modifier.weight(1f))
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FormLabel("Category", Modifier.padding(top = 2.dp))
                CategoryChips(selected = state.category, onSelect = viewModel::onCategoryChange)
            }

            if (hasItems) {
                BillItemsSection(
                    items              = state.expenseItems,
                    members            = state.members,
                    currencySymbol     = state.currencySymbol,
                    onAddItem          = viewModel::onAddItem,
                    onRemoveItem       = viewModel::onRemoveItem,
                    onItemNameChange   = viewModel::onItemNameChange,
                    onItemAmountChange = viewModel::onItemAmountChange,
                    onToggleMember     = viewModel::onItemToggleMember,
                    onSplitModeChange  = viewModel::onItemSplitModeChange,
                    onWeightChange     = viewModel::onItemWeightChange,
                    onDiscountToggle   = viewModel::onItemDiscountToggle,
                    proportionalMode   = state.splitAdjustmentsProportionally,
                    onAdjustmentToggle = viewModel::onItemAdjustmentToggle,
                    onProportionalToggle = viewModel::onToggleProportionalAdjustments,
                )
            } else {
                SplitTypeSelector(state.splitType, viewModel::onSplitTypeChange)
                MemberSplitSection(
                    members             = state.members,
                    meId                = meId,
                    selectedIds         = state.selectedMemberIds,
                    splitType           = state.splitType,
                    amount              = parseAmount(state.amount) ?: 0.0,
                    customSplits        = state.customSplits,
                    currencySymbol      = state.currencySymbol,
                    onToggleMember      = viewModel::onMemberToggle,
                    onCustomSplitChange = viewModel::onCustomSplitChange
                )
                Row(Modifier.padding(top = 6.dp)) {
                    Text("Bill items", style = MaterialTheme.typography.labelLarge, modifier = Modifier.semantics { heading() })
                    Text(" (optional)", style = MaterialTheme.typography.bodyMedium, color = p.ink2)
                }
                DashedAddButton("Add item", onAddFirstItem)
            }

            state.error?.let { FairBanner(it, PillTone.Owe, Lucide.TriangleAlert) }
        }
    }

    // ── Dialogs ───────────────────────────────────────────────────────────────────────────────
    if (showDiscardDialog) {
        ConfirmDialog(
            title = if (viewModel.isEditing) "Discard changes?" else "Discard this expense?",
            body = "What you've entered so far will be lost.",
            confirmText = "Discard",
            dismissText = "Keep editing",
            destructive = true,
            onConfirm = { showDiscardDialog = false; onBack() },
            onDismiss = { showDiscardDialog = false }
        )
    }

    if (showItemsWarning) {
        ConfirmDialog(
            title = "Replace split data?",
            body = "Adding bill items replaces the split you set above. The amount will be calculated from the items.",
            icon = Lucide.TriangleAlert,
            iconTone = DialogTone.Warning,
            confirmText = "Continue",
            destructive = true,
            onConfirm = { showItemsWarning = false; viewModel.onAddItem() },
            onDismiss = { showItemsWarning = false }
        )
    }

    if (showDeleteDialog) {
        val amount = if (hasItems) state.itemsTotal else parseAmount(state.amount)
        ConfirmDialog(
            title = "Delete expense?",
            body = "\"${state.description}\"" + (amount?.let { " (${formatMoney(it, state.currencySymbol)})" } ?: "") +
                " will be permanently deleted.",
            icon = Lucide.Trash,
            iconTone = DialogTone.Destructive,
            confirmText = "Delete",
            destructive = true,
            onConfirm = { showDeleteDialog = false; viewModel.deleteExpense() },
            onDismiss = { showDeleteDialog = false }
        )
    }
}

// ── Amount card ────────────────────────────────────────────────────────────────────────────────

/** "Amount" over "₹" (28/700 ink2) and the value (40/800). Numeric keypad. */
@Composable
private fun AmountCard(amount: String, onAmountChange: (String) -> Unit, currencySymbol: String) {
    val p = MaterialTheme.palette
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val focus = remember { FocusRequester() }
    FairCard(
        Modifier.fillMaxWidth(),
        // The whole card focuses the field (and opens the numeric keypad).
        onClick = { runCatching { focus.requestFocus() } },
        onClickLabel = "Enter amount",
        border = if (focused) p.ink else p.line,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Text("Amount", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = p.ink2)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(currencySymbol, style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold), color = p.ink2)
            BasicTextField(
                value = amount,
                onValueChange = { v -> sanitizeDecimalInput(v)?.let(onAmountChange) },
                singleLine = true,
                textStyle = MaterialTheme.typography.displayLarge.copy(color = p.ink),
                cursorBrush = SolidColor(p.accent),
                interactionSource = source,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Amount" },
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (amount.isEmpty()) Text("0.00", style = MaterialTheme.typography.displayLarge, color = p.chip)
                        inner()
                    }
                }
            )
        }
    }
}

/** G5 — "Total from items" with the computed figure and "Auto-calculated from bill items below". */
@Composable
private fun ItemsTotalCard(total: Double, currencySymbol: String) {
    val p = MaterialTheme.palette
    FairCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)) {
        Text("Total from items", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = p.ink2)
        Text(formatMoney(total, currencySymbol), style = MaterialTheme.typography.displayLarge, maxLines = 1)
        Text("Auto-calculated from bill items below", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = p.ink2)
    }
}

// ── Split ──────────────────────────────────────────────────────────────────────────────────────

/** Equal | Percent | Amount — the shared segmented control. */
@Composable
private fun SplitTypeSelector(selected: SplitType, onSelect: (SplitType) -> Unit) {
    FairSegmented(
        options = SplitType.entries,
        selected = selected,
        onSelect = onSelect,
        label = { when (it) { SplitType.EQUAL -> "Equal"; SplitType.PERCENTAGE -> "Percent"; SplitType.AMOUNT -> "Amount" } },
        a11yLabel = { when (it) { SplitType.EQUAL -> "Split equally"; SplitType.PERCENTAGE -> "Split by percentage"; SplitType.AMOUNT -> "Split by amount" } },
    )
}

/**
 * "Split among · n" with "₹480.00/person" / "Total 100.0% ✓" / "₹X of ₹Y", then one card of
 * member rows: checkbox, avatar, name (+ live share under it for % and amount), and the share, a
 * value box, or "not involved".
 */
@Composable
private fun MemberSplitSection(
    members: List<Member>,
    meId: String?,
    selectedIds: Set<String>,
    splitType: SplitType,
    amount: Double,
    customSplits: Map<String, String>,
    currencySymbol: String,
    onToggleMember: (String) -> Unit,
    onCustomSplitChange: (String, String) -> Unit
) {
    val p = MaterialTheme.palette
    val m = MaterialTheme.money
    val totalCents = amount.takeIf { it > 0 }?.toCents() ?: 0L
    val selectedInOrder = members.map { it.id }.filter { it in selectedIds }
    // Exactly what will be saved: whole cents, spare cents to the first members (100 / 3 → 33.34, 33.33, 33.33).
    val evenShares = remember(selectedInOrder, totalCents) { splitEvenly(totalCents, selectedInOrder) }
    val pctShares = remember(selectedInOrder, customSplits, totalCents) {
        allocateByWeight(totalCents, selectedInOrder.associateWith { parseAmount(customSplits[it] ?: "") ?: 0.0 })
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FormLabel("Split among · ${selectedIds.size}", Modifier.weight(1f))
            when (splitType) {
                SplitType.EQUAL -> if (selectedIds.isNotEmpty() && amount > 0) {
                    Text("${formatMoney(amount / selectedIds.size, currencySymbol)}/person", style = MaterialTheme.typography.labelLarge)
                }
                SplitType.PERCENTAGE -> {
                    val total = selectedInOrder.sumOf { parseAmount(customSplits[it] ?: "") ?: 0.0 }
                    val ok = kotlin.math.abs(total - 100.0) < 0.01
                    TotalLine("Total ${BigDecimal.valueOf(total).setScale(1, RoundingMode.HALF_UP).toPlainString()}%", ok)
                }
                SplitType.AMOUNT -> {
                    val sum = selectedInOrder.sumOf { (parseAmount(customSplits[it] ?: "") ?: 0.0).toCents() }
                    TotalLine("${formatMoney(sum.centsToAmount(), currencySymbol)} of ${formatMoney(amount, currencySymbol)}",
                        sum == totalCents && totalCents > 0)
                }
            }
        }
        FairCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
            members.forEachIndexed { i, member ->
                if (i > 0) FairDivider()
                val isSelected = member.id in selectedIds
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(value = isSelected, role = Role.Checkbox) { onToggleMember(member.id) }
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FairCheckbox(isSelected)
                    Avatar(member.name, size = 32.dp, isYou = member.id == meId)
                    Column(Modifier.weight(1f)) {
                        Row {
                            Text(member.name, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                                color = if (isSelected) p.ink else p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false))
                            if (member.id == meId) Text(" (you)", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), color = p.ink2)
                        }
                        if (isSelected && splitType == SplitType.PERCENTAGE && totalCents > 0) {
                            Text(formatMoney((pctShares[member.id] ?: 0L).centsToAmount(), currencySymbol),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = p.ink2)
                        }
                    }
                    when {
                        !isSelected -> Text("not involved", style = MaterialTheme.typography.bodySmall, color = p.ink2)
                        splitType == SplitType.EQUAL -> if (totalCents > 0) {
                            Text(formatMoney((evenShares[member.id] ?: 0L).centsToAmount(), currencySymbol), style = NumBody)
                        }
                        else -> ValueBox(
                            value = customSplits[member.id] ?: "",
                            onValueChange = { v -> sanitizeDecimalInput(v)?.let { onCustomSplitChange(member.id, it) } },
                            prefix = if (splitType == SplitType.AMOUNT) currencySymbol else null,
                            suffix = if (splitType == SplitType.PERCENTAGE) "%" else null,
                            contentDescription = "${member.name} ${if (splitType == SplitType.PERCENTAGE) "percent" else "amount"}",
                            width = if (splitType == SplitType.AMOUNT) 112.dp else 84.dp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TotalLine(text: String, ok: Boolean) {
    val m = MaterialTheme.money
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (ok) m.owed else m.pending)
        if (ok) Icon(Lucide.Check, contentDescription = null, tint = m.owed, modifier = Modifier.size(18.dp))
    }
}

/** 84×40 (or wider) `field` box with a right-aligned 15/600 value and a % or ₹ affix. */
@Composable
private fun ValueBox(
    value: String,
    onValueChange: (String) -> Unit,
    prefix: String?,
    suffix: String?,
    contentDescription: String,
    width: Dp,
) {
    val p = MaterialTheme.palette
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.titleSmall.copy(color = p.ink, textAlign = TextAlign.End),
        cursorBrush = SolidColor(p.accent),
        interactionSource = source,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.width(width).semantics { this.contentDescription = contentDescription },
        decorationBox = { inner ->
            Row(
                Modifier
                    .heightIn(min = 40.dp)
                    .clip(shape)
                    .background(p.field)
                    .then(if (focused) Modifier.border(2.dp, p.ink, shape) else Modifier)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (prefix != null) Text(prefix, style = MaterialTheme.typography.titleSmall, color = p.ink2)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    if (value.isEmpty()) Text("0", style = MaterialTheme.typography.titleSmall, color = p.chip)
                    inner()
                }
                if (suffix != null) Text(suffix, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Normal), color = p.ink2)
            }
        }
    )
}

// ── G6 skeleton ────────────────────────────────────────────────────────────────────────────────

/** Field-coloured blocks in the form's shape while an expense loads (instead of a spinner). */
@Composable
private fun FormSkeleton(modifier: Modifier = Modifier) {
    val f = MaterialTheme.palette.field
    @Composable fun block(h: Dp, mod: Modifier = Modifier.fillMaxWidth(), r: Dp = 14.dp) =
        Box(mod.height(h).clip(RoundedCornerShape(r)).background(f))
    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = Space.page)
            .padding(top = 4.dp)
            .semantics { contentDescription = "Loading expense" },
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        block(104.dp, r = 20.dp)
        block(56.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { block(56.dp, Modifier.weight(1f)); block(56.dp, Modifier.weight(1f)) }
        block(14.dp, Modifier.width(90.dp), r = 7.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(82.dp, 96.dp, 90.dp, 130.dp).forEach { block(36.dp, Modifier.width(it), r = 18.dp) }
        }
        block(44.dp, r = 22.dp)
        block(180.dp, r = 20.dp)
    }
}

