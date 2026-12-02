package com.splitexpense.ui.screens.group

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.db.entity.Expense
import com.splitexpense.data.db.entity.ExpenseItem
import com.splitexpense.data.db.entity.ExpenseItemShare
import com.splitexpense.data.db.entity.ExpenseSplit
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.model.DebtTransaction
import com.splitexpense.data.model.MemberBalance
import com.splitexpense.data.model.formatPercent
import com.splitexpense.data.model.myExpenseImpact
import com.splitexpense.data.model.toCents
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.*
import com.splitexpense.util.displayName
import com.splitexpense.util.formatCurrency
import com.splitexpense.util.icon
import com.splitexpense.util.itemShareLabel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ExpensesTab(
    expenses: List<Expense>,
    members: List<Member>,
    splitCountByExpenseId: Map<String, Int>,
    splitsByExpenseId: Map<String, List<ExpenseSplit>>,
    expenseItemsByExpenseId: Map<String, List<ExpenseItem>>,
    itemSharesByItemId: Map<String, List<ExpenseItemShare>>,
    currencySymbol: String,
    meId: String?,
    myBalance: MemberBalance?,
    debts: List<DebtTransaction>,
    pluralIds: Set<String>,
    pendingAmt: Double,
    onOpenBalances: () -> Unit,
    onDelete: (Expense) -> Unit,
    onEdit: (Expense) -> Unit
) {
    val memberMap = remember(members) { members.associateBy { it.id } }
    val dayFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    if (expenses.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(horizontal = Space.page)) {
            EmptyState(
                icon = Icons.Outlined.ReceiptLong,
                title = "No expenses yet",
                body = "Tap + to scan a bill or add an expense by hand."
            )
        }
        return
    }

    // Category filter: only categories that have expenses; "All" = null. Saved by name.
    var filterName by rememberSaveable { mutableStateOf<String?>(null) }
    val presentCategories = remember(expenses) {
        Category.entries.filter { c -> expenses.any { it.category == c } }
    }
    val filter = presentCategories.find { it.name == filterName }
    val shown = if (filter == null) expenses else expenses.filter { it.category == filter }
    val grouped = remember(shown) { shown.sortedByDescending { it.date }.groupBy { dayFmt.format(Date(it.date)) } }

    LazyColumn(
        contentPadding = PaddingValues(start = Space.page, end = Space.page, top = Space.xs, bottom = Space.fabClearance + Space.lg),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "settle_up_card") {
            SettleUpCard(myBalance, debts, pluralIds, pendingAmt, currencySymbol, onOpenBalances)
        }
        if (presentCategories.size >= 2) {
            item(key = "filters") {
                CategoryFilterRow(presentCategories, filter) { filterName = it?.name }
            }
        }
        grouped.forEach { (day, dayExpenses) ->
            item(key = "header_$day") {
                Row(
                    Modifier.fillMaxWidth().padding(top = Space.sm, bottom = Space.xxs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(day.uppercase(), style = MonoCaption, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).semantics { heading() })
                    Text(formatCurrency(dayExpenses.sumOf { it.amount }, currencySymbol), style = MonoCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(dayExpenses, key = { it.id }) { expense ->
                ExpenseCard(
                    expense            = expense,
                    payerName          = if (expense.paidById == meId) "you" else memberMap[expense.paidById]?.name ?: "Unknown",
                    meId               = meId,
                    memberCount        = splitCountByExpenseId[expense.id] ?: members.size,
                    billItems          = expenseItemsByExpenseId[expense.id] ?: emptyList(),
                    itemSharesByItemId = itemSharesByItemId,
                    splits             = splitsByExpenseId[expense.id] ?: emptyList(),
                    memberMap          = memberMap,
                    currencySymbol     = currencySymbol,
                    onDelete           = onDelete,
                    onEdit             = onEdit
                )
            }
        }
        if (grouped.isEmpty()) {
            item(key = "no_match") {
                EmptyState(
                    icon = Icons.Outlined.FilterAltOff,
                    title = "Nothing in this category",
                    body = "No expenses are filed under ${filter?.displayName() ?: "it"}.",
                    action = { OutlinedPillButton("Show all", { filterName = null }) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryFilterRow(categories: List<Category>, selected: Category?, onSelect: (Category?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = Space.xxs),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = selected == null,
            onClick = { onSelect(null) },
            label = { Text("All") },
            shape = ShapeFull,
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        )
        categories.forEach { c ->
            FilterChip(
                selected = selected == c,
                onClick = { onSelect(if (selected == c) null else c) },
                label = { Text(c.displayName()) },
                leadingIcon = { Icon(c.icon(), contentDescription = null, modifier = Modifier.size(16.dp)) },
                shape = ShapeFull,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            )
        }
    }
}

// ── Settle-up card ────────────────────────────────────────────────────────────

/**
 * Top of the Expenses tab: "who owes what" without opening Balances. With the user's name matched,
 * their balance and the payments that involve them; otherwise the group's outstanding total and
 * suggested payments. The button jumps to the Balances tab, where payments are recorded.
 */
@Composable
private fun SettleUpCard(
    myBalance: MemberBalance?,
    debts: List<DebtTransaction>,
    pluralIds: Set<String>,
    pendingAmt: Double,
    currencySymbol: String,
    onOpenBalances: () -> Unit
) {
    val fs = MaterialTheme.fs
    val meIds = myBalance?.memberIds?.toSet().orEmpty()
    val myCents = myBalance?.netBalance?.toCents()

    // (headline, amount to show big, tone)
    val (headline, amount, tone) = when {
        myCents == null && pendingAmt.toCents() > 0 -> Triple("To settle in this group", pendingAmt, fs.pending)
        myCents == null -> Triple("All settled up", null, fs.income)
        myCents < 0     -> Triple("You owe", -myBalance.netBalance, fs.expense)
        myCents > 0     -> Triple("You're owed", myBalance.netBalance, fs.income)
        else            -> Triple("You're settled up", null, fs.income)
    }
    // With "you" known, only the payments that involve you.
    val shownDebts = if (myCents != null) debts.filter { it.fromId in meIds || it.toId in meIds } else debts

    HeroCard(Modifier.fillMaxWidth()) {
        SectionLabel(if (myCents != null) "Your balance" else "Group balance")
        Spacer(Modifier.height(6.dp))
        Text(headline, style = MaterialTheme.typography.headlineSmall)
        if (amount != null) MoneyText(amount, currencySymbol, style = MonoHero, color = tone.color)

        if (shownDebts.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                shownDebts.take(3).forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            owesPhrase(d.fromId, d.fromName, d.toId, d.toName, meIds, pluralIds),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Text(formatCurrency(d.amount, currencySymbol), style = MonoAmount,
                            color = if (d.fromId in meIds) fs.expense.color else if (d.toId in meIds) fs.income.color
                            else MaterialTheme.colorScheme.onSurface)
                    }
                }
                if (shownDebts.size > 3) {
                    Text("+${shownDebts.size - 3} more", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (myCents == 0L && debts.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Others still have ${formatCurrency(pendingAmt, currencySymbol)} to settle.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (myCents == null) {
            Spacer(Modifier.height(8.dp))
            Text("Tip: set your name (Home ⋮ → Your name) to see your own share.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (debts.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            if (shownDebts.isNotEmpty() && myCents != null) {
                PrimaryPillButton("Settle up", onOpenBalances, Modifier.fillMaxWidth(), icon = Icons.Outlined.Handshake)
            } else {
                TonalPillButton("View balances", onOpenBalances, Modifier.fillMaxWidth())
            }
        }
    }
}

// ── Expense card ──────────────────────────────────────────────────────────────

@Composable
private fun ExpenseCard(
    expense: Expense,
    payerName: String,
    meId: String?,
    memberCount: Int,
    billItems: List<ExpenseItem>,
    itemSharesByItemId: Map<String, List<ExpenseItemShare>>,
    splits: List<ExpenseSplit>,
    memberMap: Map<String, Member>,
    currencySymbol: String,
    onDelete: (Expense) -> Unit,
    onEdit: (Expense) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var expanded by rememberSaveable(expense.id) { mutableStateOf(false) }
    val fs = MaterialTheme.fs
    val hasItems = expense.isItemised || billItems.isNotEmpty()
    // Standard expenses expand to the per-member split breakdown.
    val canExpand = hasItems || splits.isNotEmpty()

    FsCard(Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (canExpand) Modifier
                            .clickable(onClickLabel = if (expanded) "Hide details" else "Show details", role = Role.Button) {
                                expanded = !expanded
                            }
                            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                        else Modifier
                    )
                    .padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CategoryTile(expense.category, size = 44.dp)

                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(expense.description, style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Paid by $payerName · ${expense.category.displayName()}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (meId != null) {
                        // What this expense means for you: paid minus your share.
                        val impact = myExpenseImpact(
                            expense.paidById, expense.amount, splits.firstOrNull { it.memberId == meId }?.amount, meId
                        )
                        when {
                            impact == null -> TonePill("not involved", null, textStyle = MaterialTheme.typography.labelSmall)
                            impact.toCents() > 0 -> TonePill("you lent ${formatCurrency(impact, currencySymbol)}", fs.income,
                                textStyle = MonoCaption)
                            impact.toCents() < 0 -> TonePill("you borrowed ${formatCurrency(-impact, currencySymbol)}", fs.expense,
                                textStyle = MonoCaption)
                            else -> TonePill("no balance", null, textStyle = MaterialTheme.typography.labelSmall)
                        }
                    } else if (memberCount > 1 && !hasItems) {
                        Text("${formatCurrency(expense.amount / memberCount, currencySymbol)} / person",
                            style = MonoCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    MoneyText(expense.amount, currencySymbol)
                    if (canExpand) {
                        Icon(
                            if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = null,  // visual hint; the whole row is the toggle
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "Options for ${expense.description}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, shape = ShapeDefault) {
                        DropdownMenuItem(
                            text = { Text("Edit") },
                            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                            onClick = { menuExpanded = false; onEdit(expense) }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { menuExpanded = false; onDelete(expense) }
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = canExpand && expanded,
                enter = expandVertically(tween(Motion.QUICK_MS, easing = Motion.quick)),
                exit = shrinkVertically(tween(Motion.QUICK_MS, easing = Motion.quick))
            ) {
                Column {
                    Hairline(Modifier.padding(horizontal = 12.dp))
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (hasItems) ItemBreakdown(billItems, itemSharesByItemId, memberMap, currencySymbol)
                        else SplitBreakdown(expense, splits, memberMap, currencySymbol)
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemBreakdown(
    items: List<ExpenseItem>,
    sharesByItemId: Map<String, List<ExpenseItemShare>>,
    memberMap: Map<String, Member>,
    currencySymbol: String,
) {
    val fs = MaterialTheme.fs
    // Adjustment lines saved as PERCENTAGE were split in proportion to each person's items.
    val proportional = items.any { it.isAdjustment && it.splitMode == ItemSplitMode.PERCENTAGE.name }
    SectionLabel("Bill items · ${items.size}")
    items.forEach { item ->
        val label = itemShareLabel(item.splitMode, sharesByItemId[item.id].orEmpty(), memberMap.size) { id -> memberMap[id]?.name }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.name, style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (item.isAdjustment) TonePill("Tax/fee", fs.pending, textStyle = MaterialTheme.typography.labelSmall, shape = ShapeSm)
                }
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(formatCurrency(item.amount, currencySymbol), style = MonoAmount,
                color = if (item.amount < 0) fs.expense.color else MaterialTheme.colorScheme.onSurface)
        }
    }
    if (proportional) {
        MessageBanner(
            "Tax, charges and discounts were split in proportion to each person's items.",
            tone = fs.pending, icon = Icons.Outlined.DonutSmall
        )
    }
}

@Composable
private fun SplitBreakdown(expense: Expense, splits: List<ExpenseSplit>, memberMap: Map<String, Member>, currencySymbol: String) {
    SectionLabel("Split between ${splits.size}")
    // Percentage is recalculated from amount / expense.amount — the stored percentage is only
    // meaningful for PERCENTAGE splits.
    splits.sortedByDescending { it.amount }.forEach { split ->
        val member = memberMap[split.memberId]
        val pct = if (expense.amount > 0.01) split.amount / expense.amount * 100 else 0.0
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (member != null) MemberAvatar(member.name, member.avatarColor, size = 28.dp)
            Text(member?.name ?: "Unknown", style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(formatPercent(pct), style = MonoCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatCurrency(split.amount, currencySymbol), style = MonoAmount)
        }
    }
}
