package com.splitexpense.ui.screens.group

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.db.entity.Expense
import com.splitexpense.data.db.entity.ExpenseItem
import com.splitexpense.data.db.entity.ExpenseItemShare
import com.splitexpense.data.db.entity.ExpenseSplit
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.model.DebtTransaction
import com.splitexpense.data.model.MemberBalance
import com.splitexpense.data.model.formatMoney
import com.splitexpense.data.model.formatPercent
import com.splitexpense.data.model.myExpenseImpact
import com.splitexpense.data.model.toCents
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.*
import com.splitexpense.util.displayName
import com.splitexpense.util.itemShareLabel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * C1 / C2 / C4 — the Expenses tab. [header] (large title, subtitle, stat tiles) is the first item,
 * so it scrolls away and the top bar collapses to the small title. Then the balance card with
 * per-debt Settle buttons, the category filter, and one card per day of two-line expense rows:
 * tap expands the split / bill items, long-press opens Edit / Delete, swipe left deletes (with
 * the usual confirmation).
 */
@Composable
internal fun ExpensesTab(
    listState: LazyListState,
    header: @Composable () -> Unit,
    expenses: List<Expense>,
    members: List<Member>,
    splitsByExpenseId: Map<String, List<ExpenseSplit>>,
    expenseItemsByExpenseId: Map<String, List<ExpenseItem>>,
    itemSharesByItemId: Map<String, List<ExpenseItemShare>>,
    currencySymbol: String,
    meId: String?,
    myBalance: MemberBalance?,
    debts: List<DebtTransaction>,
    pluralIds: Set<String>,
    pendingAmt: Double,
    onSettle: (DebtTransaction) -> Unit,
    onOpenBalances: () -> Unit,
    onDelete: (Expense) -> Unit,
    onEdit: (Expense) -> Unit
) {
    val memberMap = remember(members) { members.associateBy { it.id } }
    val dayFmt = remember { SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()) }

    // Category filter: only categories that have expenses; "All" = null. Saved by name.
    var filterName by rememberSaveable { mutableStateOf<String?>(null) }
    val presentCategories = remember(expenses) { Category.entries.filter { c -> expenses.any { it.category == c } } }
    val filter = presentCategories.find { it.name == filterName }
    val shown = if (filter == null) expenses else expenses.filter { it.category == filter }
    val grouped = remember(shown) {
        shown.sortedByDescending { it.date }.groupBy { dayKey(it.date) }.values.toList()
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = Space.page, end = Space.page, bottom = Space.fabClearance + Space.md),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "header") { header() }

        if (expenses.isEmpty()) {
            item(key = "empty") {
                Box(Modifier.fillParentMaxHeight(0.7f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    EmptyExpenses()
                }
            }
            return@LazyColumn
        }

        item(key = "balance") {
            BalanceCard(myBalance, debts, pluralIds, pendingAmt, currencySymbol, onSettle, onOpenBalances,
                Modifier.padding(top = 12.dp))
        }
        if (presentCategories.size >= 2) {
            item(key = "filters") { CategoryFilterRow(presentCategories, filter) { filterName = it?.name } }
        }
        grouped.forEach { dayExpenses ->
            val first = dayExpenses.first()
            item(key = "day_${dayKey(first.date)}") {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 18.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(dayFmt.format(Date(first.date)), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.palette.ink2, modifier = Modifier.weight(1f).semantics { heading() })
                        // The day's total — kept from the previous design, in the header's own style.
                        Text(formatMoney(dayExpenses.sumOf { it.amount }, currencySymbol),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.palette.ink2)
                    }
                    FairCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                        dayExpenses.forEachIndexed { i, expense ->
                            if (i > 0) FairDivider()
                            ExpenseRow(
                                expense = expense,
                                payerName = if (expense.paidById == meId) "you" else memberMap[expense.paidById]?.name ?: "Unknown",
                                billItems = expenseItemsByExpenseId[expense.id].orEmpty(),
                                itemSharesByItemId = itemSharesByItemId,
                                splits = splitsByExpenseId[expense.id].orEmpty(),
                                memberMap = memberMap,
                                meId = meId,
                                currencySymbol = currencySymbol,
                                onDelete = onDelete,
                                onEdit = onEdit
                            )
                        }
                    }
                }
            }
        }
        if (grouped.isEmpty()) {
            item(key = "no_match") {
                FairEmptyState(
                    icon = filter?.lucideIcon ?: Lucide.Receipt,
                    title = "Nothing in this category",
                    body = "No expenses are filed under ${filter?.displayName() ?: "it"}.",
                    action = { PillButton("Show all", { filterName = null }, style = PillStyle.Outlined, size = PillSize.Medium) }
                )
            }
        }
    }
}

/** Calendar day of [millis] in local time, as a stable key. */
private fun dayKey(millis: Long): Long {
    val c = Calendar.getInstance().apply { timeInMillis = millis }
    return c.get(Calendar.YEAR) * 1000L + c.get(Calendar.DAY_OF_YEAR)
}

/** C4 — 72 dp receipt tile, "No expenses yet", "Tap + to add your first expense". */
@Composable
private fun EmptyExpenses() {
    val p = MaterialTheme.palette
    Column(
        Modifier.padding(horizontal = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        IconTile(Lucide.Receipt, size = 72.dp, iconSize = 32.dp, shape = RoundedCornerShape(24.dp), tint = p.ink2)
        Text("No expenses yet", style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp))
        Text("Tap + to add your first expense", style = MaterialTheme.typography.bodyMedium, color = p.ink2,
            textAlign = TextAlign.Center)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryFilterRow(categories: List<Category>, selected: Category?, onSelect: (Category?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FairChip("All", selected == null, { onSelect(null) })
        categories.forEach { c -> CategoryChip(c, selected == c, { onSelect(if (selected == c) null else c) }) }
    }
}

// ── Balance card ───────────────────────────────────────────────────────────────────────────────

/**
 * "Your balance · you're owed / you owe" with the figure (32/800) on owedBg / oweBg, and up to three
 * of your payments, each with an ink Settle pill that opens the payment sheet pre-filled. Without a
 * name: "Group balance · ₹X to settle", the suggested payments and a tip to set the name.
 */
@Composable
private fun BalanceCard(
    myBalance: MemberBalance?,
    debts: List<DebtTransaction>,
    pluralIds: Set<String>,
    pendingAmt: Double,
    currencySymbol: String,
    onSettle: (DebtTransaction) -> Unit,
    onOpenBalances: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = MaterialTheme.palette
    val m = MaterialTheme.money
    val meIds = myBalance?.memberIds?.toSet().orEmpty()
    val myCents = myBalance?.netBalance?.toCents()
    val pendingCents = pendingAmt.toCents()

    // (label, amount, tone colour, container)
    data class Look(val label: String, val amount: Double?, val tone: androidx.compose.ui.graphics.Color, val bg: androidx.compose.ui.graphics.Color)
    val look = when {
        myCents == null && pendingCents > 0 -> Look("Group balance · ${formatMoney(pendingAmt, currencySymbol)} to settle", null, m.pending, m.pendingContainer)
        myCents == null -> Look("Group balance · all settled up", null, m.owed, m.owedContainer)
        myCents > 0 -> Look("Your balance · you're owed", myBalance.netBalance, m.owed, m.owedContainer)
        myCents < 0 -> Look("Your balance · you owe", -myBalance.netBalance, m.owe, m.oweContainer)
        else -> Look("Your balance · you're settled up", 0.0, p.ink, p.tile)
    }
    // With "you" known, only the payments that involve you; yours first.
    val shownDebts = if (myCents != null) debts.filter { it.fromId in meIds || it.toId in meIds } else debts

    Column(
        modifier.fillMaxWidth().clip(ShapeCard).background(look.bg).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
    ) {
        Text(look.label, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = look.tone)
        if (look.amount != null) {
            Text(formatMoney(look.amount, currencySymbol), style = MaterialTheme.typography.displayMedium.copy(lineHeight = 37.sp),
                color = look.tone, maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        shownDebts.take(3).forEach { d ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    owesAnnotated(d.fromId, d.fromName, d.toId, d.toName, meIds, pluralIds, formatMoney(d.amount, currencySymbol)),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                PillButton("Settle", { onSettle(d) }, size = PillSize.Small)
            }
        }
        if (shownDebts.size > 3) {
            TextButton(onClick = onOpenBalances, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Text("+${shownDebts.size - 3} more · see Balances", style = MaterialTheme.typography.labelLarge, color = p.ink)
            }
        }
        val note = when {
            myCents == 0L && debts.isNotEmpty() -> "Others still have ${formatMoney(pendingAmt, currencySymbol)} to settle."
            myCents == null -> "Set your name in Settings to see your own balance."
            else -> null
        }
        if (note != null) {
            Text(note, style = MaterialTheme.typography.bodySmall, color = p.ink2, modifier = Modifier.padding(vertical = 6.dp))
        } else if (shownDebts.isEmpty()) {
            Spacer(Modifier.height(8.dp))
        }
    }
}

// ── Expense row ────────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ExpenseRow(
    expense: Expense,
    payerName: String,
    billItems: List<ExpenseItem>,
    itemSharesByItemId: Map<String, List<ExpenseItemShare>>,
    splits: List<ExpenseSplit>,
    memberMap: Map<String, Member>,
    meId: String?,
    currencySymbol: String,
    onDelete: (Expense) -> Unit,
    onEdit: (Expense) -> Unit
) {
    val p = MaterialTheme.palette
    val m = MaterialTheme.money
    var expanded by rememberSaveable(expense.id) { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val hasItems = expense.isItemised || billItems.isNotEmpty()

    // What this expense means for you: paid minus your share.
    val impact = meId?.let { id ->
        myExpenseImpact(expense.paidById, expense.amount, splits.find { it.memberId == id }?.amount, id)
    }

    // Swipe left → delete (asks first; the row springs back either way).
    val swipe = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
        if (value == SwipeToDismissBoxValue.EndToStart) onDelete(expense)
        false
    })

    Column {
        SwipeToDismissBox(
            state = swipe,
            enableDismissFromStartToEnd = false,
            backgroundContent = {
                Box(Modifier.fillMaxSize().background(m.oweContainer).padding(end = 20.dp), contentAlignment = Alignment.CenterEnd) {
                    Icon(Lucide.Trash, contentDescription = null, tint = m.owe)
                }
            }
        ) {
            Box(Modifier.background(p.card)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            role = Role.Button,
                            onClickLabel = if (expanded) "Hide details" else "Show details",
                            onLongClickLabel = "Edit or delete",
                            onLongClick = { menuOpen = true },
                            onClick = { expanded = !expanded }
                        )
                        .semantics {
                            stateDescription = if (expanded) "Expanded" else "Collapsed"
                            customActions = listOf(
                                CustomAccessibilityAction("Edit") { onEdit(expense); true },
                                CustomAccessibilityAction("Delete") { onDelete(expense); true },
                            )
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconTile(expense.category.lucideIcon, tint = p.ink2)
                    Column(Modifier.weight(1f)) {
                        Text(expense.description, style = MaterialTheme.typography.titleSmall)
                        val sub = buildList {
                            add("Paid by $payerName")
                            add(expense.category.displayName())
                            if (hasItems && billItems.isNotEmpty()) add("${billItems.size} ${if (billItems.size == 1) "item" else "items"}")
                        }.joinToString(" · ")
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = p.ink2)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(formatMoney(expense.amount, currencySymbol), style = NumBody, maxLines = 1)
                        val cents = impact?.toCents() ?: 0L
                        if (cents != 0L) {
                            Text(
                                (if (cents > 0) "you lent " else "you borrowed ") + formatMoney(abs(impact!!), currencySymbol),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                                color = if (cents > 0) m.owed else m.owe, maxLines = 1
                            )
                        }
                    }
                }
                FairDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    FairMenuItem("Edit", Lucide.Pencil, { menuOpen = false; onEdit(expense) })
                    FairMenuItem("Delete", Lucide.Trash, { menuOpen = false; onDelete(expense) }, destructive = true)
                }
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(Motion.EXPAND_MS, easing = Motion.decelerate)) + fadeIn(tween(Motion.EXPAND_MS)),
            exit = shrinkVertically(tween(Motion.EXPAND_MS, easing = Motion.decelerate)) + fadeOut(tween(Motion.QUICK_MS))
        ) {
            Column {
                Column(
                    Modifier
                        .padding(horizontal = 14.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.tile)
                        .padding(horizontal = 14.dp, vertical = if (hasItems) 4.dp else 6.dp)
                ) {
                    if (hasItems) ItemBreakdown(billItems, itemSharesByItemId, memberMap, currencySymbol)
                    else SplitBreakdown(expense, splits, memberMap, meId, currencySymbol)
                }
                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Edit", { onEdit(expense) }, style = PillStyle.Outlined, size = PillSize.Compact, icon = Lucide.Pencil)
                    PillButton("Delete", { onDelete(expense) }, style = PillStyle.OutlinedDestructive, size = PillSize.Compact, icon = Lucide.Trash)
                }
            }
        }
    }
}

/** Bill items: name, who shares it ("Swapnil ×2 · Rahul ×3", "Priya 60% · Neha 40%", "Everyone"), amount. */
@Composable
private fun ItemBreakdown(
    items: List<ExpenseItem>,
    sharesByItemId: Map<String, List<ExpenseItemShare>>,
    memberMap: Map<String, Member>,
    currencySymbol: String,
) {
    val p = MaterialTheme.palette
    items.forEach { item ->
        val label = itemShareLabel(item.splitMode, sharesByItemId[item.id].orEmpty(), memberMap.size) { id -> memberMap[id]?.name }
        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.bodyMedium)
                Text(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp), color = p.ink2)
            }
            Text(formatMoney(item.amount, currencySymbol), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/** Standard split: member · % · amount (percentage recalculated from the amounts). */
@Composable
private fun SplitBreakdown(
    expense: Expense,
    splits: List<ExpenseSplit>,
    memberMap: Map<String, Member>,
    meId: String?,
    currencySymbol: String,
) {
    val p = MaterialTheme.palette
    splits.sortedBy { memberMap[it.memberId]?.name?.lowercase() ?: "" }.forEach { split ->
        val pct = if (expense.amount > 0.01) split.amount / expense.amount * 100 else 0.0
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f)) {
                Text(memberMap[split.memberId]?.name ?: "Unknown", style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (split.memberId == meId) Text(" (you)", style = MaterialTheme.typography.bodyMedium, color = p.ink2)
            }
            Text(formatPercent(pct), style = MaterialTheme.typography.bodyMedium, color = p.ink2,
                textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 56.dp))
            Text(formatMoney(split.amount, currencySymbol), style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 96.dp), maxLines = 1)
        }
    }
}
