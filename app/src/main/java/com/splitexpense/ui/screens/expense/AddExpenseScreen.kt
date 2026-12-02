@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.splitexpense.ui.screens.expense

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.db.entity.SplitType
import com.splitexpense.data.model.centsToAmount
import com.splitexpense.data.model.parseAmount
import com.splitexpense.data.model.sanitizeDecimalInput
import com.splitexpense.data.model.splitEvenly
import com.splitexpense.data.model.toCents
import com.splitexpense.ui.components.*
import com.splitexpense.ui.screens.ItemFormState
import com.splitexpense.ui.theme.*
import com.splitexpense.util.formatCurrency

/** The split selector's four choices: the three standard split types plus itemised bill items. */
private enum class SplitChoice(val label: String) {
    EQUAL("Equal"), PERCENT("Percent"), AMOUNT("Amount"), ITEMISED("Itemised");

    val splitType: SplitType?
        get() = when (this) {
            EQUAL -> SplitType.EQUAL
            PERCENT -> SplitType.PERCENTAGE
            AMOUNT -> SplitType.AMOUNT
            ITEMISED -> null
        }

    companion object {
        fun of(type: SplitType) = when (type) {
            SplitType.EQUAL -> EQUAL
            SplitType.PERCENTAGE -> PERCENT
            SplitType.AMOUNT -> AMOUNT
        }
    }
}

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
    var showItemsWarning by rememberSaveable { mutableStateOf(false) }
    // Split type to switch to after confirming that the bill items will be removed.
    var pendingSplitType by rememberSaveable { mutableStateOf<SplitType?>(null) }
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }

    // Only warn when switching to items would throw away an amount or custom splits already entered.
    val hasSplitData = state.amount.isNotBlank() || state.customSplits.values.any { it.isNotBlank() }
    val onAddFirstItem: () -> Unit = {
        if (!hasItems && hasSplitData) showItemsWarning = true else viewModel.onAddItem()
    }
    val onChoice: (SplitChoice) -> Unit = { choice ->
        val type = choice.splitType
        when {
            type == null -> if (!hasItems) onAddFirstItem()
            hasItems -> pendingSplitType = type
            else -> viewModel.onSplitTypeChange(type)
        }
    }

    LaunchedEffect(state.saved) { if (state.saved) onBack() }

    // Back (system gesture or the ✕) asks before throwing away typed input.
    val requestBack: () -> Unit = { if (viewModel.hasUnsavedChanges()) showDiscardDialog = true else onBack() }
    BackHandler(onBack = requestBack)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = requestBack) { Icon(Icons.Outlined.Close, contentDescription = "Close") }
                },
                title = { Text(if (viewModel.isEditing) "Edit expense" else "Add expense", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    if (viewModel.isEditing && !state.isInitializing) {
                        FilledIconButton(
                            onClick = { showDeleteDialog = true },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.fs.expense.color
                            ),
                            modifier = Modifier.padding(end = 8.dp)
                        ) { Icon(Icons.Outlined.Delete, contentDescription = "Delete expense") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        bottomBar = {
            if (!state.isInitializing) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.navigationBarsPadding().imePadding()) {
                        Hairline()
                        PrimaryPillButton(
                            if (viewModel.isEditing) "Save changes" else "Save expense",
                            onClick = viewModel::saveExpense,
                            loading = state.isLoading,
                            icon = Icons.Outlined.Check,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.page, vertical = Space.sm)
                        )
                    }
                }
            }
        }
    ) { padding ->
        if (state.isInitializing) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.page, vertical = Space.xs),
            verticalArrangement = Arrangement.spacedBy(Space.md + Space.xxs)
        ) {
            if (hasItems) ComputedAmountHero(state.itemsTotal, state.currencySymbol)
            else AmountHero(state.amount, viewModel::onAmountChange, state.currencySymbol)

            Column {
                FieldLabel("Description *")
                OutlinedTextField(
                    value = state.description,
                    onValueChange = viewModel::onDescriptionChange,
                    placeholder = { Text("What's this expense for?") },
                    leadingIcon = { Icon(Icons.Outlined.Notes, contentDescription = null) },
                    singleLine = true, shape = ShapeDefault, colors = fsFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Paid by | Date side by side (stacked at large font sizes).
            if (LocalDensity.current.fontScale >= 1.3f) {
                PaidBySelector(state.members, state.paidById, viewModel::onPaidByChange)
                ExpenseDateField(date = state.date, onDateChange = viewModel::onDateChange)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    PaidBySelector(state.members, state.paidById, viewModel::onPaidByChange, Modifier.weight(1f))
                    ExpenseDateField(date = state.date, onDateChange = viewModel::onDateChange, modifier = Modifier.weight(1f))
                }
            }

            Column {
                FieldLabel("Category")
                CategoryGrid(selected = state.category, onSelect = viewModel::onCategoryChange)
            }

            Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                FieldLabel("Split")
                SplitChoiceSelector(
                    selected = if (hasItems) SplitChoice.ITEMISED else SplitChoice.of(state.splitType),
                    onSelect = onChoice
                )
                if (hasItems) {
                    ItemsEditor(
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
                        onProportionalToggle = viewModel::onToggleProportionalAdjustments
                    )
                } else {
                    MemberSplitSection(
                        members             = state.members,
                        selectedIds         = state.selectedMemberIds,
                        splitType           = state.splitType,
                        amount              = parseAmount(state.amount) ?: 0.0,
                        customSplits        = state.customSplits,
                        currencySymbol      = state.currencySymbol,
                        onToggleMember      = viewModel::onMemberToggle,
                        onCustomSplitChange = viewModel::onCustomSplitChange
                    )
                }
            }

            state.error?.let { MessageBanner(it, MaterialTheme.fs.expense, Icons.Outlined.ErrorOutline) }
            Spacer(Modifier.height(Space.md))
        }
    }

    // ── Dialogs ───────────────────────────────────────────────────────────────
    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(if (viewModel.isEditing) "Discard changes?" else "Discard this expense?") },
            text = {
                Text(if (viewModel.isEditing) "Your edits to this expense won't be saved." else "What you've entered so far will be lost.")
            },
            confirmButton = {
                Button(
                    onClick = { showDiscardDialog = false; onBack() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
                ) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { showDiscardDialog = false }) { Text("Keep editing") } }
        )
    }

    if (showItemsWarning) {
        AlertDialog(
            onDismissRequest = { showItemsWarning = false },
            icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.fs.pending.color) },
            title = { Text("Replace split data?") },
            text = { Text("Switching to bill items replaces the amount and split you've entered with the items' total.") },
            confirmButton = { Button(onClick = { showItemsWarning = false; viewModel.onAddItem() }) { Text("Continue") } },
            dismissButton = { TextButton(onClick = { showItemsWarning = false }) { Text("Cancel") } }
        )
    }

    pendingSplitType?.let { type ->
        AlertDialog(
            onDismissRequest = { pendingSplitType = null },
            icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.fs.pending.color) },
            title = { Text("Remove bill items?") },
            text = { Text("All ${state.expenseItems.size} items will be removed. Their total stays as the amount.") },
            confirmButton = { Button(onClick = { viewModel.onClearItems(type); pendingSplitType = null }) { Text("Remove items") } },
            dismissButton = { TextButton(onClick = { pendingSplitType = null }) { Text("Keep items") } }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete expense?") },
            text = { Text("“${state.description}” will be permanently deleted.") },
            confirmButton = {
                Button(
                    onClick = { showDeleteDialog = false; viewModel.deleteExpense() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") } }
        )
    }
}

// ── Amount hero ───────────────────────────────────────────────────────────────

@Composable
private fun AmountHero(amount: String, onAmountChange: (String) -> Unit, currencySymbol: String) {
    HeroCard(Modifier.fillMaxWidth()) {
        Text("Amount", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        OutlinedTextField(
            value = amount,
            onValueChange = { v -> sanitizeDecimalInput(v)?.let(onAmountChange) },
            prefix = { Text(currencySymbol, style = MonoHero, color = MaterialTheme.colorScheme.primary) },
            placeholder = {
                Text("0.00", style = MonoHero, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            },
            textStyle = MonoHero.copy(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = Color.Transparent,
                focusedBorderColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                cursorColor = MaterialTheme.colorScheme.primary,
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ComputedAmountHero(total: Double, currencySymbol: String) {
    HeroCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("TOTAL FROM ITEMS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            MoneyText(total, currencySymbol, style = MonoHero)
            Text("Calculated from the bill items below", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ── Split selector ────────────────────────────────────────────────────────────

/** Equal | Percent | Amount | Itemised — segmented, or wrapping chips at large font sizes. */
@Composable
private fun SplitChoiceSelector(selected: SplitChoice, onSelect: (SplitChoice) -> Unit) {
    if (LocalDensity.current.fontScale >= 1.3f) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SplitChoice.entries.forEach { c ->
                FilterChip(
                    selected = c == selected, onClick = { onSelect(c) },
                    label = { Text(c.label) }, shape = ShapeFull
                )
            }
        }
    } else {
        FsSegmented(SplitChoice.entries, selected, onSelect, label = { it.label })
    }
}

// ── Bill items ────────────────────────────────────────────────────────────────

@Composable
private fun ItemsEditor(
    items: List<ItemFormState>,
    members: List<Member>,
    currencySymbol: String,
    onAddItem: () -> Unit,
    onRemoveItem: (Int) -> Unit,
    onItemNameChange: (Int, String) -> Unit,
    onItemAmountChange: (Int, String) -> Unit,
    onToggleMember: (Int, String) -> Unit,
    onSplitModeChange: (Int, ItemSplitMode) -> Unit,
    onWeightChange: (Int, String, String) -> Unit,
    onDiscountToggle: (Int) -> Unit,
    proportionalMode: Boolean,
    onAdjustmentToggle: (Int) -> Unit,
    onProportionalToggle: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        SectionLabel("Bill items · ${items.size}", trailing = {
            Text(formatCurrency(items.sumOf { it.parsedAmount }, currencySymbol), style = MonoCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        })
        ProportionalAdjustmentsToggle(
            checked = proportionalMode,
            adjustmentCount = items.count { it.isAdjustment },
            onToggle = onProportionalToggle
        )
        items.forEachIndexed { index, item ->
            BillItemRow(
                item              = item,
                index             = index,
                members           = members,
                currencySymbol    = currencySymbol,
                onNameChange      = { onItemNameChange(index, it) },
                onAmountChange    = { onItemAmountChange(index, it) },
                onToggleMember    = { onToggleMember(index, it) },
                onSplitModeChange = { onSplitModeChange(index, it) },
                onWeightChange    = { memberId, v -> onWeightChange(index, memberId, v) },
                onDiscountToggle  = { onDiscountToggle(index) },
                proportionalMode  = proportionalMode,
                onAdjustmentToggle = { onAdjustmentToggle(index) },
                onRemove          = { onRemoveItem(index) }
            )
        }
        OutlinedPillButton("Add item", onAddItem, Modifier.fillMaxWidth(), icon = Icons.Outlined.Add)
    }
}

// ── Standard split ────────────────────────────────────────────────────────────

@Composable
private fun MemberSplitSection(
    members: List<Member>,
    selectedIds: Set<String>,
    splitType: SplitType,
    amount: Double,
    customSplits: Map<String, String>,
    currencySymbol: String,
    onToggleMember: (String) -> Unit,
    onCustomSplitChange: (String, String) -> Unit
) {
    // Exactly what will be saved: whole cents, spare cents to the first members (100 / 3 → 33.34, 33.33, 33.33).
    val evenShares = remember(members, selectedIds, amount) {
        val cents = amount.takeIf { it > 0 }?.toCents() ?: 0L
        splitEvenly(cents, members.map { it.id }.filter { it in selectedIds })
    }
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        SectionLabel("Split among · ${selectedIds.size} of ${members.size}", trailing = {
            if (splitType == SplitType.EQUAL && selectedIds.isNotEmpty() && amount > 0) {
                Text("${formatCurrency(amount / selectedIds.size, currencySymbol)} / person", style = MonoCaption,
                    color = MaterialTheme.colorScheme.primary)
            }
        })
        FsCard(Modifier.fillMaxWidth()) {
            Column {
                members.forEachIndexed { i, member ->
                    if (i > 0) Hairline(Modifier.padding(horizontal = 12.dp))
                    val isSelected = member.id in selectedIds
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(value = isSelected, role = Role.Checkbox) { onToggleMember(member.id) }
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = isSelected, onCheckedChange = null, modifier = Modifier.padding(horizontal = 12.dp))
                        MemberAvatar(member.name, member.avatarColor, size = 32.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(member.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                            color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                        if (isSelected && splitType != SplitType.EQUAL) {
                            OutlinedTextField(
                                value = customSplits[member.id] ?: "",
                                onValueChange = { v -> sanitizeDecimalInput(v)?.let { onCustomSplitChange(member.id, it) } },
                                placeholder = { Text("0", style = MonoAmount) },
                                suffix = { Text(if (splitType == SplitType.PERCENTAGE) "%" else currencySymbol, style = MonoCaption) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true, shape = ShapeDefault, colors = fsFieldColors(),
                                textStyle = MonoAmount.copy(textAlign = TextAlign.End),
                                modifier = Modifier.width(112.dp).padding(end = 8.dp)
                            )
                        } else if (isSelected && amount > 0) {
                            Text(formatCurrency((evenShares[member.id] ?: 0L).centsToAmount(), currencySymbol),
                                style = MonoAmount, modifier = Modifier.padding(end = 12.dp))
                        }
                    }
                }
            }
        }
    }
}
