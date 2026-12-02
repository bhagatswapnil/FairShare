package com.splitexpense.ui.screens.group

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.platform.LocalDensity
import com.splitexpense.ui.components.TapTarget
import com.splitexpense.ui.components.MinTouchTarget
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.db.entity.Expense
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.db.entity.MemberAccount
import com.splitexpense.data.db.entity.Settlement
import com.splitexpense.data.model.DebtTransaction
import com.splitexpense.data.model.MemberBalance
import com.splitexpense.data.model.centsToAmount
import com.splitexpense.data.model.myExpenseImpact
import com.splitexpense.data.model.parseAmount
import com.splitexpense.data.model.sanitizeDecimalInput
import com.splitexpense.data.model.toAmountInput
import com.splitexpense.data.model.toCents
import com.splitexpense.ui.components.ExpenseDateField
import com.splitexpense.ui.components.InteractivePieChart
import com.splitexpense.ui.components.ChartEntry
import com.splitexpense.ui.components.HorizontalBarChart
import com.splitexpense.ui.screens.home.darkFieldColors
import com.splitexpense.ui.theme.*
import com.splitexpense.util.color
import com.splitexpense.util.displayName
import com.splitexpense.util.formatCurrency
import com.splitexpense.util.icon
import com.splitexpense.util.itemShareLabel
import com.splitexpense.util.nameToAvatarColor
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupScreen(
    groupId: String,
    onBack: () -> Unit,
    onAddExpense: () -> Unit,
    onScanBill: () -> Unit = {},
    onEditExpense: (String) -> Unit = {},
    viewModel: GroupViewModel = viewModel(factory = GroupViewModel.factory(groupId))
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Sourced from the single app-wide currency setting (AppSettingsManager) — see
    // GroupUiState.currencySymbol. No longer derived from this group's own field.
    val currencySymbol = state.currencySymbol
    val context = LocalContext.current
    val tabs = listOf("Expenses", "Members", "Balances", "Charts")
    val pagerState = rememberPagerState(pageCount = { tabs.size })
    val coroutineScope = rememberCoroutineScope()
    // Saveable so open dialogs survive rotation. Targets are kept as ids (looked up in live state)
    // because entities can't go in a Bundle — and if the row disappears, the dialog just closes.
    var showAddMemberDialog by rememberSaveable { mutableStateOf(false) }
    var showEditGroupDialog by rememberSaveable { mutableStateOf(false) }
    var showNoMembersDialog by rememberSaveable { mutableStateOf(false) }
    var fabExpanded by remember { mutableStateOf(false) }
    var deleteExpenseId by rememberSaveable { mutableStateOf<String?>(null) }
    val deleteExpenseTarget = state.expenses.find { it.id == deleteExpenseId }
    var showOverflow by remember { mutableStateOf(false) }
    var showDeleteGroupDialog by rememberSaveable { mutableStateOf(false) }

    // Navigate back after the group has been deleted from the DB
    LaunchedEffect(state.groupDeleted) {
        if (state.groupDeleted) onBack()
    }

    LaunchedEffect(state.exportUri) {
        state.exportUri?.let { uri ->
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share Expense Report"))
            viewModel.clearExportState()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Bg)) {
        Column(modifier = Modifier.fillMaxSize()) {

            // ── App Bar ───────────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Surface1)
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp)
                    .padding(top = 16.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Back button
                SmallIconBtn(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Text2, modifier = Modifier.size(18.dp))
                }

                // Title
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.group?.let { g ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(g.emoji, fontSize = 18.sp)
                            Text(
                                g.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = Text1,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val desc = buildString {
                            if (g.description.isNotBlank()) append(g.description)
                            if (g.description.isNotBlank() && state.members.isNotEmpty()) append(" · ")
                            if (state.members.isNotEmpty()) append("${state.members.size} members")
                        }
                        if (desc.isNotBlank()) {
                            Text(
                                desc.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Text3,
                                letterSpacing = 1.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Add member shortcut
                SmallIconBtn(onClick = { showAddMemberDialog = true }) {
                    Icon(Icons.Filled.PersonAdd, contentDescription = "Add member", tint = Text2, modifier = Modifier.size(18.dp))
                }

                // More / export / edit
                if (state.isExporting) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = NeonGreen, strokeWidth = 2.dp)
                } else {
                    Box {
                        SmallIconBtn(onClick = { showOverflow = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Group options", tint = Text2, modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(
                            expanded = showOverflow,
                            onDismissRequest = { showOverflow = false },
                            modifier = Modifier.background(Surface2).border(1.dp, Border, RoundedCornerShape(8.dp))
                        ) {
                            DropdownMenuItem(
                                text = { Text("Edit Group", style = MaterialTheme.typography.bodySmall, color = Text1) },
                                onClick = { showOverflow = false; showEditGroupDialog = true },
                                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null, tint = Text2, modifier = Modifier.size(14.dp)) }
                            )
                            DropdownMenuItem(
                                text = { Text("Export PDF", style = MaterialTheme.typography.bodySmall, color = Text1) },
                                onClick = { showOverflow = false; viewModel.exportPdf(context) },
                                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null, tint = Text2, modifier = Modifier.size(14.dp)) }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                color = Border
                            )
                            DropdownMenuItem(
                                text = { Text("Delete Group", style = MaterialTheme.typography.bodySmall, color = NeonRed) },
                                onClick = { showOverflow = false; showDeleteGroupDialog = true },
                                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = NeonRed, modifier = Modifier.size(14.dp)) }
                            )
                        }
                    }
                }
            }

            // border under app bar
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Border))

            // ── Stats Strip ───────────────────────────────────────────────────
            // Account-merged so debts between linked members don't count as pending.
            val pendingAmt = state.accountBalances.sumOf { if (it.netBalance < -0.01) -it.netBalance else 0.0 }
            StatsStrip(
                listOf(
                    Triple(formatCurrency(state.totalExpense, currencySymbol), "TOTAL SPENT", Text1),
                    Triple("${state.expenses.size}", "EXPENSES", Text1),
                    Triple(
                        if (pendingAmt < 0.01) "Settled" else formatCurrency(pendingAmt, currencySymbol),
                        "PENDING",
                        if (pendingAmt < 0.01) NeonGreen else AmberAccent
                    )
                )
            )

            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Border))

            // ── Tab Row ───────────────────────────────────────────────────────
            // Equal widths when the labels fit; with a large system font the row scrolls sideways
            // instead of breaking "EXPENSES" into "EXPENS / ES".
            BoxWithConstraints(modifier = Modifier.fillMaxWidth().background(Surface1)) {
            val minTabWidth = (maxWidth - 8.dp) / tabs.size
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp)
            ) {
                tabs.forEachIndexed { i, title ->
                    val active = pagerState.currentPage == i
                    Column(
                        modifier = Modifier
                            .widthIn(min = minTabWidth)
                            .width(IntrinsicSize.Max)
                            .heightIn(min = MinTouchTarget)
                            // selectable + Role.Tab: TalkBack says "Balances, tab, 3 of 4, selected".
                            .selectable(selected = active, role = Role.Tab) {
                                coroutineScope.launch { pagerState.animateScrollToPage(i) }
                            }
                            .padding(horizontal = 4.dp, vertical = 0.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Text(
                            title.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) Text1 else Text3,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            letterSpacing = 0.8.sp,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp).align(Alignment.CenterHorizontally)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(if (active) NeonGreen else Color.Transparent)
                        )
                    }
                }
            }
            }
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Border))

            // HorizontalPager fills remaining space; swipe switches tabs
            if (state.isLoading) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = NeonGreen, strokeWidth = 2.dp)
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f)
                ) { page ->
                    when (page) {
                        0 -> ExpensesTab(
                            expenses              = state.expenses,
                            members               = state.members,
                            splitCountByExpenseId = state.splitCountByExpenseId,
                            splitsByExpenseId     = state.splitsByExpenseId,
                            expenseItemsByExpenseId = state.expenseItemsByExpenseId,
                            itemSharesByItemId    = state.itemSharesByItemId,
                            currencySymbol        = currencySymbol,
                            meId                  = state.me?.id,
                            myBalance             = state.myBalance,
                            debts                 = state.simplifiedDebts,
                            pendingAmt            = pendingAmt,
                            onOpenBalances        = { coroutineScope.launch { pagerState.animateScrollToPage(2) } },
                            onDelete              = { deleteExpenseId = it.id },
                            onEdit                = { expense -> onEditExpense(expense.id) }
                        )
                        1 -> MembersTab(
                            groupId             = groupId,
                            meId                = state.me?.id,
                            members             = state.members,
                            balances            = state.balances,
                            accountBalances     = state.accountBalances,
                            accounts            = state.accounts,
                            membersWithExpenses = state.membersWithExpenses,
                            currencySymbol      = currencySymbol,
                            onAddMember         = { showAddMemberDialog = true },
                            onDeleteMember      = { viewModel.deleteMember(it) },
                            onLinkMembers       = { name, ids -> viewModel.linkMembers(name, ids) },
                            onRenameAccount     = { account, name -> viewModel.renameAccount(account, name) },
                            onUnlinkAccount     = { viewModel.unlinkAccount(it) }
                        )
                        2 -> BalancesTab(
                            debts             = state.simplifiedDebts,
                            expenses          = state.expenses,
                            members           = state.members,
                            balances          = state.balances,
                            accountBalances   = state.accountBalances,
                            settlements       = state.settlements,
                            splitsByExpenseId = state.splitsByExpenseId,
                            currencySymbol    = currencySymbol,
                            meIds             = state.myBalance?.memberIds?.toSet() ?: emptySet(),
                            onRecordPayment   = viewModel::recordPayment,
                            onUndoSettle      = { viewModel.deleteSettlement(it) }
                        )
                        3 -> ChartsTab(state.categorySpending, state.balances, state.expenses.size, currencySymbol)
                        else -> Box(Modifier.fillMaxSize())
                    }
                }
            }
        }

        // ── Speed-dial FAB — only on Expenses tab ────────────────────────────
        if (pagerState.currentPage == 0) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 22.dp, bottom = 28.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Mini action buttons — visible when expanded
                androidx.compose.animation.AnimatedVisibility(
                    visible = fabExpanded,
                    enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it },
                    exit  = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it }
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Scan Bill
                        // Label + icon are one tap target (tapping the words works too; read once by TalkBack).
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Button) {
                                    fabExpanded = false
                                    if (state.members.isEmpty()) showNoMembersDialog = true else onScanBill()
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(Surface1, RoundedCornerShape(8.dp))
                                    .border(1.dp, Border, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text("Scan Bill", color = Text1,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold)
                            }
                            Box(
                                modifier = Modifier
                                    .size(MinTouchTarget)
                                    .background(Surface2, RoundedCornerShape(12.dp))
                                    .border(1.dp, BorderHi, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.DocumentScanner, contentDescription = null,
                                    tint = NeonGreen, modifier = Modifier.size(20.dp))
                            }
                        }
                        // Add Manually
                        // Label + icon are one tap target (tapping the words works too; read once by TalkBack).
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Button) {
                                    fabExpanded = false
                                    if (state.members.isEmpty()) showNoMembersDialog = true else onAddExpense()
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(Surface1, RoundedCornerShape(8.dp))
                                    .border(1.dp, Border, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text("Add Manually", color = Text1,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold)
                            }
                            Box(
                                modifier = Modifier
                                    .size(MinTouchTarget)
                                    .background(Surface2, RoundedCornerShape(12.dp))
                                    .border(1.dp, BorderHi, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = null,
                                    tint = Text1, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }

                // Main FAB — toggles speed dial
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Text1)
                        .clickable(role = Role.Button) { fabExpanded = !fabExpanded }
                        .semantics { stateDescription = if (fabExpanded) "Menu open" else "Menu closed" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (fabExpanded) Icons.Filled.Close else Icons.Filled.Add,
                        contentDescription = if (fabExpanded) "Close add menu" else "Add expense",
                        tint = Bg,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }

    // ── Dialogs ───────────────────────────────────────────────────────────────
    if (showAddMemberDialog) {
        AddMemberDialog(
            existingMembers = state.members,
            onDismiss = { showAddMemberDialog = false },
            onAdd = { name, email ->
                viewModel.addMember(name, email, nameToAvatarColor(name))
                // dialog stays open — user taps Done when finished
            }
        )
    }

    if (showNoMembersDialog) {
        AlertDialog(
            onDismissRequest = { showNoMembersDialog = false },
            containerColor = Surface2,
            shape = RoundedCornerShape(16.dp),
            icon = { Icon(Icons.Filled.PersonAdd, contentDescription = null, tint = AmberAccent) },
            title = {
                Text("Add a member first", color = Text1, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium)
            },
            text = {
                Text(
                    "This group has no members yet. Add at least one member before recording an expense.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Text2
                )
            },
            confirmButton = {
                TextButton(onClick = { showNoMembersDialog = false; showAddMemberDialog = true }) {
                    Text("Add Member", color = NeonGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNoMembersDialog = false }) {
                    Text("Cancel", color = Text3)
                }
            }
        )
    }

    if (showEditGroupDialog) {
        state.group?.let { group ->
            EditGroupDialog(
                initialName = group.name,
                initialDescription = group.description,
                initialEmoji = group.emoji,
                onDismiss = { showEditGroupDialog = false },
                onSave = { name, description, emoji ->
                    viewModel.editGroup(name, description, emoji)
                    showEditGroupDialog = false
                }
            )
        }
    }

    deleteExpenseTarget?.let { expense ->
        AlertDialog(
            onDismissRequest = { deleteExpenseId = null },
            containerColor = Surface2,
            titleContentColor = Text1,
            textContentColor = Text2,
            title = { Text("Delete expense?") },
            text = { Text("\"${expense.description}\" (${formatCurrency(expense.amount, currencySymbol)}) will be permanently deleted.") },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteExpense(expense); deleteExpenseId = null }) {
                    Text("Delete", color = NeonRed)
                }
            },
            dismissButton = { TextButton(onClick = { deleteExpenseId = null }) { Text("Cancel", color = Text2) } }
        )
    }

    state.exportError?.let { error ->
        AlertDialog(
            onDismissRequest = { viewModel.clearExportState() },
            containerColor = Surface2,
            titleContentColor = Text1,
            textContentColor = Text2,
            title = { Text("Export failed") },
            text = { Text(error) },
            confirmButton = { TextButton(onClick = { viewModel.clearExportState() }) { Text("OK", color = NeonGreen) } }
        )
    }

    if (showDeleteGroupDialog) {
        val groupName = state.group?.name ?: "this group"
        AlertDialog(
            onDismissRequest = { showDeleteGroupDialog = false },
            containerColor = Surface2,
            titleContentColor = Text1,
            textContentColor = Text2,
            title = { Text("Delete $groupName?") },
            text = { Text("All expenses, members, and settlements will be permanently deleted. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = { showDeleteGroupDialog = false; viewModel.deleteGroup() }) {
                    Text("Delete", color = NeonRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteGroupDialog = false }) { Text("Cancel", color = Text2) }
            }
        )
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
    pendingAmt: Double,
    currencySymbol: String,
    onOpenBalances: () -> Unit
) {
    fun money(amount: Double) = formatCurrency(amount, currencySymbol)
    val meIds = myBalance?.memberIds?.toSet().orEmpty()
    val myCents = myBalance?.netBalance?.toCents()

    val (headline, color) = when {
        myCents == null && pendingAmt.toCents() > 0 -> "${money(pendingAmt)} to settle" to AmberAccent
        myCents == null -> "All settled up" to NeonGreen
        myCents < 0     -> "You owe ${money(-myBalance.netBalance)}" to NeonRed
        myCents > 0     -> "You're owed ${money(myBalance.netBalance)}" to NeonGreen
        else            -> "You're settled up" to NeonGreen
    }
    // Same wording as the Balances rows. With "you" known, only the payments that involve you.
    val lines = if (myCents != null) {
        debts.filter { it.fromId in meIds || it.toId in meIds }.map { d ->
            if (d.fromId in meIds) "You owe ${d.toName} ${money(d.amount)}" else "${d.fromName} owes you ${money(d.amount)}"
        }
    } else {
        debts.map { "${it.fromName} owes ${it.toName} ${money(it.amount)}" }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .background(Surface2, RoundedCornerShape(14.dp))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            if (myCents != null) "YOUR BALANCE" else "GROUP BALANCE",
            style = MaterialTheme.typography.labelSmall, color = Text3, letterSpacing = 1.sp
        )
        Text(headline, style = MaterialTheme.typography.titleLarge, color = color, fontWeight = FontWeight.Bold)
        lines.take(3).forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = Text2) }
        if (lines.size > 3) {
            Text("+${lines.size - 3} more", style = MaterialTheme.typography.bodySmall, color = Text3)
        }
        if (myCents == 0L && debts.isNotEmpty()) {
            Text("Others still have ${money(pendingAmt)} to settle.", style = MaterialTheme.typography.bodySmall, color = Text3)
        }
        if (myCents == null) {
            Text(
                "Tip: set your name (Home ⋮ → Your name) to see your own share.",
                style = MaterialTheme.typography.bodySmall, color = Text3
            )
        }
        if (debts.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onOpenBalances,
                modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Surface3, contentColor = Text1)
            ) {
                Text(
                    if (lines.isNotEmpty() && myCents != null) "Settle up" else "View balances",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

// ── Stats strip ───────────────────────────────────────────────────────────────

/**
 * Four (value, label, colour) stats in one row — or a 2 × 2 grid when the user's font size is large
 * (≥ 130 %), where four monospace labels no longer fit side by side and would break mid-word.
 */
@Composable
private fun StatsStrip(cells: List<Triple<String, String, Color>>) {
    val large = LocalDensity.current.fontScale >= 1.3f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface2)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        cells.chunked(if (large) 2 else cells.size).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                row.forEachIndexed { i, (value, label, color) ->
                    if (i > 0) Box(modifier = Modifier.width(1.dp).height(32.dp).background(Border))
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        StatCell(value, label, color)
                    }
                }
            }
        }
    }
}


@Composable
private fun StatCell(value: String, label: String, valueColor: Color = Text1) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, style = MaterialTheme.typography.titleSmall, color = valueColor, fontWeight = FontWeight.Bold,
            maxLines = 1, softWrap = false)
        Text(label, style = MaterialTheme.typography.labelSmall, color = Text3, letterSpacing = 0.8.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

// ── Expenses Tab ──────────────────────────────────────────────────────────────

@Composable
private fun ExpensesTab(
    expenses: List<Expense>,
    members: List<Member>,
    splitCountByExpenseId: Map<String, Int>,
    splitsByExpenseId: Map<String, List<com.splitexpense.data.db.entity.ExpenseSplit>>,
    expenseItemsByExpenseId: Map<String, List<com.splitexpense.data.db.entity.ExpenseItem>>,
    itemSharesByItemId: Map<String, List<com.splitexpense.data.db.entity.ExpenseItemShare>>,
    currencySymbol: String,
    meId: String?,
    myBalance: MemberBalance?,
    debts: List<DebtTransaction>,
    pendingAmt: Double,
    onOpenBalances: () -> Unit,
    onDelete: (Expense) -> Unit,
    onEdit: (Expense) -> Unit
) {
    val memberMap = remember(members) { members.associateBy { it.id } }
    val fmt = remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }
    val dayFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    if (expenses.isEmpty()) {
        EmptyTab("No expenses yet", "Tap + to add your first expense", "🧾")
        return
    }

    val grouped = remember(expenses) {
        expenses.sortedByDescending { it.date }.groupBy { dayFmt.format(Date(it.date)) }
    }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "settle_up_card") {
            SettleUpCard(myBalance, debts, pendingAmt, currencySymbol, onOpenBalances)
        }
        grouped.forEach { (day, dayExpenses) ->
            item(key = "header_$day") {
                Text(
                    day.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Text3,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 10.dp)
                )
            }
            items(dayExpenses, key = { it.id }) { expense ->
                ExpenseItem(
                    expense      = expense,
                    payerName    = if (expense.paidById == meId) "you" else memberMap[expense.paidById]?.name ?: "Unknown",
                    meId         = meId,
                    memberCount  = splitCountByExpenseId[expense.id] ?: members.size,
                    billItems    = expenseItemsByExpenseId[expense.id] ?: emptyList(),
                    itemSharesByItemId = itemSharesByItemId,
                    splits       = splitsByExpenseId[expense.id] ?: emptyList(),
                    memberMap    = memberMap,
                    currencySymbol = currencySymbol,
                    onDelete     = onDelete,
                    onEdit       = onEdit,
                    fmt          = fmt
                )
                Spacer(Modifier.height(8.dp))
            }
        }
        item { Spacer(Modifier.height(100.dp)) }
    }
}

@Composable
private fun ExpenseItem(
    expense: Expense,
    payerName: String,
    meId: String?,
    memberCount: Int,
    billItems: List<com.splitexpense.data.db.entity.ExpenseItem>,
    itemSharesByItemId: Map<String, List<com.splitexpense.data.db.entity.ExpenseItemShare>>,
    splits: List<com.splitexpense.data.db.entity.ExpenseSplit>,
    memberMap: Map<String, com.splitexpense.data.db.entity.Member>,
    currencySymbol: String,
    onDelete: (Expense) -> Unit,
    onEdit: (Expense) -> Unit,
    fmt: SimpleDateFormat
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var itemsExpanded by remember { mutableStateOf(false) }
    val catColor = expense.category.color()
    val shareAmt = if (memberCount > 0) expense.amount / memberCount else 0.0
    // Prefer the DB flag (fast, no list traversal); fall back to list check for safety.
    val hasItems = expense.isItemised || billItems.isNotEmpty()
    // Normal (non-itemised) expenses can still expand to show the per-member split breakdown.
    val canExpand = hasItems || splits.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface2, RoundedCornerShape(12.dp))
            .border(1.dp, Border, RoundedCornerShape(12.dp))
    ) {
        // Main row — tapping it shows/hides the details (a whole-row target instead of an 18 dp chevron)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (canExpand) Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            onClickLabel = if (itemsExpanded) "Hide details" else "Show details",
                            role = Role.Button
                        ) { itemsExpanded = !itemsExpanded }
                        .semantics { stateDescription = if (itemsExpanded) "Expanded" else "Collapsed" }
                    else Modifier
                )
                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Category icon
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(catColor.copy(alpha = 0.12f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(expense.category.icon(), contentDescription = null, tint = catColor, modifier = Modifier.size(18.dp))
            }

            // Info — description, payer, and what it means for you (or the per-person share).
            // The impact line lives here, not under the amount, so the amount column stays narrow
            // and "Paid by … · Category" doesn't get squeezed onto several lines.
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(expense.description, style = MaterialTheme.typography.titleSmall,
                    color = Text1, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Text("Paid by $payerName · ${expense.category.displayName()}",
                    style = MaterialTheme.typography.bodySmall, color = Text3)
                if (meId != null) {
                    // What this expense means for you: paid minus your share.
                    val impact = myExpenseImpact(
                        expense.paidById, expense.amount, splits.firstOrNull { it.memberId == meId }?.amount, meId
                    )
                    val (text, color) = when {
                        impact == null      -> "not involved" to Text3
                        impact.toCents() > 0 -> "you lent ${formatCurrency(impact, currencySymbol)}" to NeonGreen
                        impact.toCents() < 0 -> "you borrowed ${formatCurrency(-impact, currencySymbol)}" to NeonRed
                        else                -> "no balance" to Text3
                    }
                    Text(text, style = MaterialTheme.typography.labelMedium, color = color)
                } else if (memberCount > 1 && !hasItems) {
                    Text("${formatCurrency(shareAmt, currencySymbol)}/person",
                        style = MaterialTheme.typography.labelMedium, color = Text3)
                }
            }

            // Amount
            Text(formatCurrency(expense.amount, currencySymbol), style = MaterialTheme.typography.titleSmall,
                color = Text1, fontWeight = FontWeight.Bold)

            // Chevron: a visual hint only — the whole row is the toggle.
            if (canExpand) {
                Icon(
                    if (itemsExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = Text3,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Edit / delete menu
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Options for ${expense.description}",
                        tint = Text2, modifier = Modifier.size(20.dp))
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.background(Surface2).border(1.dp, Border, RoundedCornerShape(8.dp))
                ) {
                    DropdownMenuItem(
                        text = { Text("Edit", color = Text1, style = MaterialTheme.typography.bodySmall) },
                        onClick = { menuExpanded = false; onEdit(expense) },
                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null, tint = Text2, modifier = Modifier.size(14.dp)) }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = NeonRed, style = MaterialTheme.typography.bodySmall) },
                        onClick = { menuExpanded = false; onDelete(expense) },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = NeonRed, modifier = Modifier.size(14.dp)) }
                    )
                }
            }
        }

        // Expandable details — bill items for itemised expenses, split breakdown otherwise
        if (canExpand && itemsExpanded) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Border))
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (hasItems) {
                    billItems.forEach { item ->
                        val assignedNames = itemShareLabel(
                            item.splitMode, itemSharesByItemId[item.id].orEmpty(), memberMap.size
                        ) { id -> memberMap[id]?.name }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, color = Text2,
                                    style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                                Text(assignedNames, color = Text3,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                            Text(formatCurrency(item.amount, currencySymbol), color = Text2,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium)
                        }
                    }
                } else {
                    // Per-member split breakdown for a standard (non-itemised) expense.
                    // Percentage is always recalculated from amount/expense.amount — the
                    // stored ExpenseSplit.percentage field is only meaningful for PERCENTAGE splits.
                    splits.sortedByDescending { it.amount }.forEach { split ->
                        val name = memberMap[split.memberId]?.name ?: "Unknown"
                        val pct  = if (expense.amount > 0.01) split.amount / expense.amount * 100 else 0.0

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(name, color = Text2,
                                    style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                                Text("${"%.1f".format(pct)}% share", color = Text3,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                            Text(formatCurrency(split.amount, currencySymbol), color = Text2,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

// ── Members Tab ───────────────────────────────────────────────────────────────

/** One row of the Members tab: a solo member, or a linked account with its members. */
private sealed interface MemberEntry {
    data class Solo(val member: Member) : MemberEntry
    data class Linked(val account: MemberAccount, val members: List<Member>) : MemberEntry
}

@Composable
private fun MembersTab(
    groupId: String,
    meId: String?,
    members: List<Member>,
    balances: List<MemberBalance>,
    accountBalances: List<MemberBalance>,
    accounts: List<MemberAccount>,
    membersWithExpenses: Set<String>,
    currencySymbol: String,
    onAddMember: () -> Unit,
    onDeleteMember: (Member) -> Unit,
    onLinkMembers: (name: String, memberIds: List<String>) -> Unit,
    onRenameAccount: (MemberAccount, String) -> Unit,
    onUnlinkAccount: (MemberAccount) -> Unit
) {
    val balanceMap = remember(balances) { balances.associateBy { it.memberId } }
    // memberId → merged account balance (keyed by every member the balance covers)
    val accountBalanceByMember = remember(accountBalances) {
        accountBalances.flatMap { b -> b.memberIds.map { it to b } }.toMap()
    }
    // Same grouping rule as mergeBalancesByAccount: an accountId shared by < 2 members is solo.
    val entries = remember(members, accounts) {
        val accountById = accounts.associateBy { it.id }
        val linked = members.filter { it.accountId != null }
            .groupBy { it.accountId!! }
            .filterValues { it.size >= 2 }
        val emitted = mutableSetOf<String>()
        members.mapNotNull { m ->
            val accountId = m.accountId
            val accountMembers = if (accountId != null) linked[accountId] else null
            if (accountId == null || accountMembers == null) return@mapNotNull MemberEntry.Solo(m)
            if (!emitted.add(accountId)) return@mapNotNull null
            MemberEntry.Linked(
                // Synthesised fallback keeps the card usable if the account row is missing.
                account = accountById[accountId]
                    ?: MemberAccount(accountId, groupId, accountMembers.joinToString(" & ") { it.name }),
                members = accountMembers
            )
        }
    }
    val soloMembers = remember(entries) { entries.filterIsInstance<MemberEntry.Solo>().map { it.member } }

    // Ids, not entities, so the dialogs survive rotation (see GroupScreen).
    var deletePendingId by rememberSaveable { mutableStateOf<String?>(null) }
    var showLinkDialog by rememberSaveable { mutableStateOf(false) }
    var renameTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var unlinkTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    val deletePending = members.find { it.id == deletePendingId }
    val linkedEntries = entries.filterIsInstance<MemberEntry.Linked>()
    val renameTarget = linkedEntries.find { it.account.id == renameTargetId }?.account
    val unlinkTarget = linkedEntries.find { it.account.id == unlinkTargetId }

    Column(modifier = Modifier.fillMaxSize()) {
        // Add / Link CTAs — pinned at the top of the tab
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MembersTabCta(Icons.Filled.PersonAdd, "Add Member", onAddMember, Modifier.weight(1f))
            if (soloMembers.size >= 2) {
                MembersTabCta(Icons.Filled.Link, "Link Members", { showLinkDialog = true }, Modifier.weight(1f))
            }
        }

        if (members.isEmpty()) {
            EmptyTab(
                title    = "No members yet",
                subtitle = "Tap \"Add Member\" above to add people",
                emoji    = "👥",
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(entries, key = {
                    when (it) {
                        is MemberEntry.Solo   -> it.member.id
                        is MemberEntry.Linked -> "acct_${it.account.id}"
                    }
                }) { entry ->
                    when (entry) {
                        is MemberEntry.Solo -> MemberItem(
                            member          = entry.member,
                            isMe            = entry.member.id == meId,
                            balance         = balanceMap[entry.member.id]?.netBalance ?: 0.0,
                            hasExpenses     = entry.member.id in membersWithExpenses,
                            currencySymbol  = currencySymbol,
                            onDeleteRequest = { deletePendingId = entry.member.id }
                        )
                        is MemberEntry.Linked -> LinkedAccountCard(
                            account             = entry.account,
                            meId                = meId,
                            members             = entry.members,
                            balance             = accountBalanceByMember[entry.members.first().id]?.netBalance ?: 0.0,
                            membersWithExpenses = membersWithExpenses,
                            currencySymbol      = currencySymbol,
                            onRename            = { renameTargetId = entry.account.id },
                            onUnlink            = { unlinkTargetId = entry.account.id },
                            onDeleteRequest     = { deletePendingId = it.id }
                        )
                    }
                }
                item { Spacer(Modifier.height(40.dp)) }
            }
        }
    }

    if (showLinkDialog) {
        LinkMembersDialog(
            candidates = soloMembers,
            onDismiss  = { showLinkDialog = false },
            onLink     = { name, ids -> onLinkMembers(name, ids); showLinkDialog = false }
        )
    }

    renameTarget?.let { account ->
        RenameAccountDialog(
            initialName = account.name,
            onDismiss   = { renameTargetId = null },
            onSave      = { name -> onRenameAccount(account, name); renameTargetId = null }
        )
    }

    unlinkTarget?.let { entry ->
        AlertDialog(
            onDismissRequest  = { unlinkTargetId = null },
            containerColor    = Surface2,
            titleContentColor = Text1,
            textContentColor  = Text2,
            title = { Text("Unlink account?") },
            text  = {
                Text(
                    "\"${entry.account.name}\" will be split back into individual members who settle up separately. " +
                    "Settlements already recorded for this account stay against ${entry.members.first().name}."
                )
            },
            confirmButton = {
                TextButton(onClick = { onUnlinkAccount(entry.account); unlinkTargetId = null }) {
                    Text("Unlink", color = NeonRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { unlinkTargetId = null }) { Text("Cancel", color = Text2) }
            }
        )
    }

    // Confirm before removing
    deletePending?.let { member ->
        AlertDialog(
            onDismissRequest = { deletePendingId = null },
            containerColor   = Surface2,
            titleContentColor = Text1,
            textContentColor  = Text2,
            title = { Text("Remove member?") },
            text  = { Text("Remove \"${member.name}\" from this group? Their expenses will remain.") },
            confirmButton = {
                TextButton(onClick = { onDeleteMember(member); deletePendingId = null }) {
                    Text("Remove", color = NeonRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletePendingId = null }) { Text("Cancel", color = Text2) }
            }
        )
    }
}

/** Balance badge text + colour shared by member rows and linked-account headers. */
@Composable
private fun balanceBadge(balance: Double, currencySymbol: String): Pair<String, Color> = when {
    balance > 0.01  -> "+${formatCurrency(balance, currencySymbol)}" to NeonGreen
    balance < -0.01 -> formatCurrency(balance, currencySymbol) to NeonRed
    else            -> "Settled" to Text3
}

@Composable
private fun MembersTabCta(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(Surface3, RoundedCornerShape(10.dp))
            .border(1.dp, BorderHi, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = MinTouchTarget)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = NeonGreen, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Linked members who settle up as one party: header with combined balance, then each member. */
@Composable
private fun LinkedAccountCard(
    account: MemberAccount,
    meId: String?,
    members: List<Member>,
    balance: Double,
    membersWithExpenses: Set<String>,
    currencySymbol: String,
    onRename: () -> Unit,
    onUnlink: () -> Unit,
    onDeleteRequest: (Member) -> Unit
) {
    val (balText, balColor) = balanceBadge(balance, currencySymbol)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface1, RoundedCornerShape(14.dp))
            .border(1.dp, BorderHi, RoundedCornerShape(14.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Filled.Link, contentDescription = null, tint = AmberAccent, modifier = Modifier.size(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    account.name, style = MaterialTheme.typography.titleSmall, color = Text1,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    "SETTLES AS ONE · ${members.size} MEMBERS", style = MaterialTheme.typography.labelSmall,
                    color = Text3, letterSpacing = 0.8.sp
                )
            }
            Text(balText, style = MaterialTheme.typography.labelMedium, color = balColor, fontWeight = FontWeight.Bold)
            SmallIconBtn(onClick = onRename) {
                Icon(Icons.Filled.Edit, contentDescription = "Rename account", tint = Text2, modifier = Modifier.size(18.dp))
            }
            SmallIconBtn(onClick = onUnlink) {
                Icon(Icons.Filled.LinkOff, contentDescription = "Unlink account", tint = Text2, modifier = Modifier.size(18.dp))
            }
        }
        members.forEach { member ->
            MemberItem(
                member          = member,
                isMe            = member.id == meId,
                balance         = 0.0,
                hasExpenses     = member.id in membersWithExpenses,
                currencySymbol  = currencySymbol,
                onDeleteRequest = { onDeleteRequest(member) },
                // Individual nets are misleading inside an account: settlements are recorded
                // against the representative member only. The header shows the true total.
                showBalance     = false
            )
        }
    }
}

@Composable
private fun MemberItem(
    member: Member,
    isMe: Boolean,
    balance: Double,
    hasExpenses: Boolean,
    currencySymbol: String,
    onDeleteRequest: () -> Unit,
    showBalance: Boolean = true
) {
    val initials = member.name.split(" ").take(2).joinToString("") { it.firstOrNull()?.uppercase() ?: "" }
    val (balText, balColor) = balanceBadge(balance, currencySymbol)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface2, RoundedCornerShape(12.dp))
            .border(1.dp, Border, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Avatar circle
        Box(
            modifier = Modifier.size(36.dp).background(Color(member.avatarColor), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(initials, style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
        }

        // Name + email
        Column(modifier = Modifier.weight(1f)) {
            Text(
                buildAnnotatedString {
                    append(member.name)
                    if (isMe) withStyle(SpanStyle(color = NeonGreen, fontWeight = FontWeight.Normal)) { append(" (you)") }
                },
                style = MaterialTheme.typography.titleSmall, color = Text1, fontWeight = FontWeight.SemiBold
            )
            if (member.email.isNotBlank()) {
                Text(member.email, style = MaterialTheme.typography.bodySmall, color = Text3)
            }
        }

        // Balance badge
        if (showBalance) {
            Text(balText, style = MaterialTheme.typography.labelMedium, color = balColor, fontWeight = FontWeight.Bold)
        }

        // Remove button — locked if member is on any expense/split
        if (hasExpenses) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(Surface3, RoundedCornerShape(8.dp))
                    .border(1.dp, Border, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Lock, contentDescription = "${member.name} has expenses and can't be removed", tint = Text3, modifier = Modifier.size(16.dp))
            }
        } else {
            TapTarget(onClick = onDeleteRequest) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(NeonRedDim, RoundedCornerShape(8.dp))
                        .border(1.dp, NeonRed.copy(alpha = 0.25f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.PersonRemove, contentDescription = "Remove ${member.name}", tint = NeonRed, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

// ── Net balance row ───────────────────────────────────────────────────────────

@Composable
private fun MemberTotalSpendItem(
    member: Member,
    totalPaid: Double,
    effectiveCost: Double,
    netBalance: Double,
    breakdown: List<Pair<String, Double>>,
    currencySymbol: String,
    /** Non-null when this member settles as part of a linked account. */
    accountName: String? = null
) {
    var expanded by remember { mutableStateOf(false) }
    val isOwed = netBalance > 0.01
    val owes   = netBalance < -0.01

    // e.g. "Paid ₹1,000 − gets back ₹300" or "Paid ₹200 + owes ₹500".
    // Linked members' individual nets are misleading (settlements land on the account's
    // representative), so they show the account they settle through instead.
    val formula = when {
        accountName != null -> "Paid ${formatCurrency(totalPaid, currencySymbol)} · part of $accountName"
        isOwed -> "Paid ${formatCurrency(totalPaid, currencySymbol)} − gets back ${formatCurrency(netBalance, currencySymbol)}"
        owes   -> "Paid ${formatCurrency(totalPaid, currencySymbol)} + owes ${formatCurrency(-netBalance, currencySymbol)}"
        else   -> "Paid ${formatCurrency(totalPaid, currencySymbol)}"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface2, RoundedCornerShape(12.dp))
            .border(1.dp, Border, RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (breakdown.isNotEmpty()) Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            onClickLabel = if (expanded) "Hide breakdown" else "Show breakdown",
                            role = Role.Button
                        ) { expanded = !expanded }
                        .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                    else Modifier
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Avatar
            val initials = member.name.split(" ").take(2)
                .joinToString("") { it.firstOrNull()?.uppercase() ?: "" }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(Color(member.avatarColor), androidx.compose.foundation.shape.CircleShape)
                    .border(1.dp, Border, androidx.compose.foundation.shape.CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    initials,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }

            // Name + formula breakdown
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    member.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = Text1,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    formula,
                    style = MaterialTheme.typography.labelSmall,
                    color = Text3,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Effective cost — how much this trip actually cost them (settlement-independent)
            Text(
                formatCurrency(effectiveCost, currencySymbol),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = AmberAccent
            )

            // Expand toggle — per-expense breakdown of this member's share
            if (breakdown.isNotEmpty()) {
                Icon(
                    if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,   // visual hint; the whole row is the toggle
                    tint = Text3,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Expandable breakdown — same visual pattern as itemised-expense bill items
        if (expanded && breakdown.isNotEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Border))
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                breakdown.forEach { (description, amount) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            description, color = Text2,
                            style = MaterialTheme.typography.bodySmall, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                        )
                        Text(
                            formatCurrency(amount, currencySymbol), color = Text2,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

// ── Balances Tab ──────────────────────────────────────────────────────────────

@Composable
private fun BalancesTab(
    debts: List<DebtTransaction>,
    expenses: List<Expense>,
    members: List<Member>,
    balances: List<MemberBalance>,
    accountBalances: List<MemberBalance>,
    settlements: List<Settlement>,
    splitsByExpenseId: Map<String, List<com.splitexpense.data.db.entity.ExpenseSplit>>,
    currencySymbol: String,
    /** Member ids covered by the user's settle-up balance (their linked account's, if linked); empty = no "you". */
    meIds: Set<String>,
    onRecordPayment: (fromId: String, fromName: String, toId: String, toName: String, amount: Double, date: Long) -> Unit,
    onUndoSettle: (Settlement) -> Unit
) {
    // Payment dialog: null = closed, "" = blank "Record a payment", "from_to" = pre-filled from that
    // suggested debt. A saveable key (not the debt itself) so the dialog survives rotation.
    var paymentKey by rememberSaveable { mutableStateOf<String?>(null) }
    val paymentDebt = debts.find { "${it.fromId}_${it.toId}" == paymentKey }
    // The user's own debts first — that's what they open this tab for.
    val sortedDebts = remember(debts, meIds) {
        debts.sortedByDescending { it.fromId in meIds || it.toId in meIds }
    }
    var undoSettlementId by rememberSaveable { mutableStateOf<String?>(null) }
    val undoTarget = settlements.find { it.id == undoSettlementId }
    // memberId → linked account name, for members that settle as part of an account.
    val accountNameByMember = remember(accountBalances) {
        accountBalances.filter { it.memberIds.size > 1 }
            .flatMap { b -> b.memberIds.map { it to b.memberName } }
            .toMap()
    }
    // Per-member total paid, sorted highest → lowest.
    val (memberSpend, totalSpent, maxSpend) = remember(expenses, members) {
        val spend = members
            .map { m -> m to expenses.filter { it.paidById == m.id }.sumOf { it.amount } }
            .sortedByDescending { it.second }
        val total = expenses.sumOf { it.amount }
        val max   = spend.maxOfOrNull { it.second }?.coerceAtLeast(1.0) ?: 1.0
        Triple(spend, total, max)
    }
    // Per-member "cost of the trip" breakdown — built directly from ExpenseSplit amounts so
    // it stays correct regardless of settlement status. Do NOT derive this from
    // `paid - netBalance`: netBalance includes settlement adjustments, so that formula would
    // make a member's effective cost shift every time a debt gets settled, even though their
    // actual share of the group's expenses never changed. (Same invariant as the PDF's
    // "Share" column — see PdfExporter / CLAUDE.md.)
    val expenseDescById = remember(expenses) { expenses.associateBy({ it.id }, { it.description }) }
    val memberBreakdown = remember(splitsByExpenseId, expenseDescById) {
        val map = mutableMapOf<String, MutableList<Pair<String, Double>>>()
        splitsByExpenseId.forEach { (expenseId, splitList) ->
            val desc = expenseDescById[expenseId] ?: "Unknown"
            splitList.forEach { split ->
                map.getOrPut(split.memberId) { mutableListOf() }.add(desc to split.amount)
            }
        }
        map
    }
    val memberShareMap = remember(memberBreakdown) {
        memberBreakdown.mapValues { (_, list) -> list.sumOf { it.second } }
    }
    // Per-member effective cost = sum of their ExpenseSplit amounts (settlement-independent).
    val memberTotalSpend = remember(memberSpend, memberShareMap) {
        memberSpend.map { (member, paid) ->
            val effectiveCost = memberShareMap[member.id] ?: 0.0
            Triple(member, paid, effectiveCost)
        }.sortedByDescending { it.third }
    }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Order: what to do (settle up, payment history) first; the analysis (who spent / paid what) after.
        // ── SETTLE UP ─────────────────────────────────────────────────────────
        item(key = "settle_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "SETTLE UP",
                    style = MaterialTheme.typography.labelSmall,
                    color = Text3,
                    letterSpacing = 1.2.sp
                )
                if (debts.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .background(Surface3, RoundedCornerShape(4.dp))
                            .border(1.dp, Border, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "${debts.size} txns",
                            style = MaterialTheme.typography.labelSmall,
                            color = Text3
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            if (accountBalances.size >= 2) {
                OutlinedButton(
                    onClick = { paymentKey = "" },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BorderHi),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Text1)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Record a payment", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        if (debts.isEmpty()) {
            item(key = "settled") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("✅", fontSize = 28.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "All settled up!",
                        style = MaterialTheme.typography.titleSmall,
                        color = Text1,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "No outstanding debts",
                        style = MaterialTheme.typography.bodySmall,
                        color = Text3
                    )
                }
            }
        } else {
            items(sortedDebts, key = { "${it.fromId}_${it.toId}" }) { debt ->
                DebtItem(
                    debt = debt, currencySymbol = currencySymbol,
                    fromIsMe = debt.fromId in meIds, toIsMe = debt.toId in meIds,
                    onSettle = { paymentKey = "${debt.fromId}_${debt.toId}" }
                )
            }
        }

        // ── SETTLED (history) ─────────────────────────────────────────────────
        if (settlements.isNotEmpty()) {
            item(key = "settled_header") {
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Border))
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "SETTLED",
                        style = MaterialTheme.typography.labelSmall,
                        color = Text3,
                        letterSpacing = 1.2.sp
                    )
                    Box(
                        modifier = Modifier
                            .background(NeonGreenDim, RoundedCornerShape(4.dp))
                            .border(1.dp, NeonGreen.copy(alpha = 0.25f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("${settlements.size}", style = MaterialTheme.typography.labelSmall, color = NeonGreen)
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            items(settlements, key = { it.id }) { settlement ->
                SettledItem(
                    settlement = settlement, currencySymbol = currencySymbol,
                    fromIsMe = settlement.fromId in meIds, toIsMe = settlement.toId in meIds,
                    onUndo = { undoSettlementId = settlement.id }
                )
            }
        }


        // ── TOTAL SPEND PER MEMBER ───────────────────────────────────────────
        if (memberTotalSpend.isNotEmpty() && totalSpent > 0.01) {
            item(key = "total_spend_header") {
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Border))
                Spacer(Modifier.height(16.dp))
                Text(
                    "TOTAL SPEND",
                    style = MaterialTheme.typography.labelSmall,
                    color = Text3,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp)
                )
                Spacer(Modifier.height(6.dp))
            }
            items(memberTotalSpend, key = { "ts_${it.first.id}" }) { (member, paid, effectiveCost) ->
                val net = balances.find { it.memberId == member.id }?.netBalance ?: 0.0
                MemberTotalSpendItem(
                    member        = member,
                    totalPaid     = paid,
                    effectiveCost = effectiveCost,
                    netBalance    = net,
                    breakdown     = memberBreakdown[member.id]?.sortedByDescending { it.second } ?: emptyList(),
                    currencySymbol = currencySymbol,
                    accountName   = accountNameByMember[member.id]
                )
            }
        }

        // ── WHO PAID WHAT ─────────────────────────────────────────────────────
        if (memberSpend.isNotEmpty() && totalSpent > 0.01) {
            item(key = "spend_header") {
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Border))
                Spacer(Modifier.height(16.dp))
                Text(
                    "WHO PAID WHAT",
                    style = MaterialTheme.typography.labelSmall,
                    color = Text3,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp)
                )
                Spacer(Modifier.height(6.dp))
            }
            items(memberSpend, key = { "spend_${it.first.id}" }) { (member, spent) ->
                MemberSpendItem(
                    member   = member,
                    spent    = spent,
                    total    = totalSpent,
                    maxSpend = maxSpend,
                    currencySymbol = currencySymbol
                )
            }
        }

        item { Spacer(Modifier.height(100.dp)) }
    }

    // ── Confirmation dialog ────────────────────────────────────────────────────
    if (paymentKey != null && (paymentKey == "" || paymentDebt != null)) {
        PaymentDialog(
            parties        = accountBalances,
            meIds          = meIds,
            suggested      = paymentDebt,
            currencySymbol = currencySymbol,
            onDismiss      = { paymentKey = null },
            onRecord       = { from, to, amount, date ->
                onRecordPayment(from.memberId, from.memberName, to.memberId, to.memberName, amount, date)
                paymentKey = null
            }
        )
    }

    // A recorded payment can be weeks old — removing it reopens the debt, so confirm first.
    undoTarget?.let { settlement ->
        val date = remember(settlement.date) {
            java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(settlement.date))
        }
        AlertDialog(
            onDismissRequest  = { undoSettlementId = null },
            containerColor    = Surface2,
            titleContentColor = Text1,
            textContentColor  = Text2,
            title = { Text("Remove this payment?") },
            text = {
                Text(
                    "${settlement.fromName} paid ${settlement.toName} " +
                    "${formatCurrency(settlement.amount, currencySymbol)} on $date.\n" +
                    "Removing it puts the amount back as owed."
                )
            },
            confirmButton = {
                TextButton(onClick = { onUndoSettle(settlement); undoSettlementId = null }) {
                    Text("Remove", color = NeonRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { undoSettlementId = null }) { Text("Keep", color = Text2) }
            }
        )
    }
}

@Composable
private fun MemberSpendItem(
    member: Member,
    spent: Double,
    total: Double,
    maxSpend: Double,
    currencySymbol: String
) {
    val initials = member.name
        .split(" ")
        .take(2)
        .joinToString("") { it.firstOrNull()?.uppercase() ?: "" }
    val fraction = (spent / maxSpend).coerceIn(0.0, 1.0).toFloat()
    val pct = if (total > 0) spent / total * 100 else 0.0

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface2, RoundedCornerShape(12.dp))
            .border(1.dp, Border, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Avatar
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(Color(member.avatarColor), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                initials,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        }

        // Name + bar
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    member.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = Text1,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    formatCurrency(spent, currencySymbol),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (spent > 0.01) NeonGreen else Text3
                )
            }
            // Proportional spend bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(Surface3, RoundedCornerShape(2.dp))
            ) {
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .background(NeonGreen.copy(alpha = 0.65f), RoundedCornerShape(2.dp))
                    )
                }
            }
        }

        // Percentage
        Text(
            "${"%.0f".format(pct)}%",
            style = MaterialTheme.typography.labelSmall,
            color = Text3,
            modifier = Modifier.width(30.dp),
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun DebtItem(
    debt: DebtTransaction,
    currencySymbol: String,
    fromIsMe: Boolean,
    toIsMe: Boolean,
    onSettle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface2, RoundedCornerShape(12.dp))
            .border(1.dp, Border, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // From avatar
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(NeonRedDim, CircleShape)
                .border(1.dp, NeonRed.copy(alpha = 0.3f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                debt.fromName.firstOrNull()?.uppercase() ?: "?",
                style = MaterialTheme.typography.labelSmall,
                color = NeonRed,
                fontWeight = FontWeight.Bold
            )
        }

        // Description
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = NeonRed, fontWeight = FontWeight.SemiBold)) { append(if (fromIsMe) "You" else debt.fromName) }
                    withStyle(SpanStyle(color = Text3)) { append(if (fromIsMe) " owe " else " owes ") }
                    withStyle(SpanStyle(color = NeonGreen, fontWeight = FontWeight.SemiBold)) { append(if (toIsMe) "you" else debt.toName) }
                },
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                formatCurrency(debt.amount, currencySymbol),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = NeonRed
            )
        }

        // Settle button — 48 dp target around the pill
        TapTarget(onClick = onSettle, onClickLabel = "Settle up") {
            Box(
                modifier = Modifier
                    .background(NeonGreenDim, RoundedCornerShape(8.dp))
                    .border(1.dp, NeonGreen.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = NeonGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        "Settle",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = NeonGreen
                    )
                }
            }
        }
    }
}

@Composable
private fun SettledItem(
    settlement: Settlement,
    currencySymbol: String,
    fromIsMe: Boolean,
    toIsMe: Boolean,
    onUndo: () -> Unit
) {
    val fmt = remember { java.text.SimpleDateFormat("dd MMM", java.util.Locale.getDefault()) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface2, RoundedCornerShape(12.dp))
            .border(1.dp, Border, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Tick icon
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(NeonGreenDim, CircleShape)
                .border(1.dp, NeonGreen.copy(alpha = 0.3f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = NeonGreen,
                modifier = Modifier.size(14.dp)
            )
        }

        // Description
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Text1, fontWeight = FontWeight.SemiBold)) { append(if (fromIsMe) "You" else settlement.fromName) }
                    withStyle(SpanStyle(color = Text3)) { append(" paid ") }
                    withStyle(SpanStyle(color = Text1, fontWeight = FontWeight.SemiBold)) { append(if (toIsMe) "you" else settlement.toName) }
                },
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "${formatCurrency(settlement.amount, currencySymbol)} · ${fmt.format(java.util.Date(settlement.date))}",
                style = MaterialTheme.typography.labelSmall,
                color = Text3
            )
        }

        // Undo button
        TapTarget(onClick = onUndo, onClickLabel = "Remove this payment") {
            Box(
                modifier = Modifier
                    .background(Surface3, RoundedCornerShape(6.dp))
                    .border(1.dp, Border, RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text("Undo", style = MaterialTheme.typography.labelMedium, color = Text2)
            }
        }
    }
}

// ── Charts Tab ────────────────────────────────────────────────────────────────

@Composable
private fun ChartsTab(
    categorySpending: Map<Category, Double>,
    balances: List<MemberBalance>,
    expenseCount: Int,
    currencySymbol: String
) {
    // No expenses — show an informative placeholder
    if (categorySpending.isEmpty()) {
        EmptyTab(
            title    = "No chart data yet",
            subtitle  = if (expenseCount == 0)
                            "You have 0 expenses. Tap + to add one."
                        else
                            "$expenseCount expense(s) found but category data is still loading.",
            emoji    = "📊"
        )
        return
    }

    // Use Column + verticalScroll (not LazyColumn) — avoids any unbounded-height
    // Canvas measurement issues that LazyColumn can cause for chart items.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Category breakdown chart
        ChartCard("SPENDING BY CATEGORY") {
            val entries = categorySpending.entries.sortedByDescending { it.value }
                .map { (cat, amt) -> ChartEntry(cat.displayName(), amt.toFloat(), cat.color()) }
            InteractivePieChart(entries = entries, modifier = Modifier.fillMaxWidth(), currencySymbol = currencySymbol)
        }

        // Member balance bar chart — only when balances are non-trivial
        if (balances.any { kotlin.math.abs(it.netBalance) > 0.01 }) {
            ChartCard("MEMBER BALANCES") {
                val entries = balances
                    .filter { kotlin.math.abs(it.netBalance) > 0.01 }
                    .sortedByDescending { kotlin.math.abs(it.netBalance) }
                    .map { b ->
                        ChartEntry(
                            b.memberName.split(" ").first(),
                            kotlin.math.abs(b.netBalance).toFloat(),
                            if (b.netBalance >= 0) NeonGreen else NeonRed
                        )
                    }
                HorizontalBarChart(entries = entries, modifier = Modifier.fillMaxWidth(), currencySymbol = currencySymbol)
            }
        }

        Spacer(Modifier.height(100.dp))
    }
}

@Composable
private fun ChartCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface2, RoundedCornerShape(14.dp))
            .border(1.dp, Border, RoundedCornerShape(14.dp))
            .padding(16.dp)
    ) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = Text3, letterSpacing = 1.2.sp)
        Spacer(Modifier.height(14.dp))
        content()
    }
}

// ── Shared helpers ────────────────────────────────────────────────────────────

@Composable
private fun EmptyTab(
    title: String,
    subtitle: String,
    emoji: String,
    modifier: Modifier = Modifier.fillMaxSize()
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(emoji, fontSize = 36.sp)
            Spacer(Modifier.height(12.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, color = Text1, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Text3,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 32.dp)
            )
        }
    }
}

@Composable
private fun SmallIconBtn(onClick: () -> Unit, content: @Composable () -> Unit) {
    // 40 dp tile inside a 48 dp touch target. The icon inside must carry the contentDescription.
    TapTarget(onClick = onClick) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(Surface3, RoundedCornerShape(10.dp))
                .border(1.dp, Border, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) { content() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddMemberDialog(
    existingMembers: List<Member>,
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface2,
        titleContentColor = Text1,
        textContentColor = Text2,
        title = { Text("Add Members") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Input fields
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name *", color = Text3) },
                    singleLine = true,
                    colors = darkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email (optional)", color = Text3) },
                    singleLine = true,
                    colors = darkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onAdd(name.trim(), email.trim())
                            name = ""
                            email = ""
                        }
                    },
                    enabled = name.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonGreen, contentColor = Bg),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Add Member", fontWeight = FontWeight.Bold) }

                // Already-added members list
                if (existingMembers.isNotEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Border))
                    Text(
                        "${existingMembers.size} member${if (existingMembers.size == 1) "" else "s"} added",
                        style = MaterialTheme.typography.labelSmall,
                        color = Text3,
                        letterSpacing = 0.8.sp
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        existingMembers.forEach { member ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .background(
                                            Color(member.avatarColor.toInt()),
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        member.name.take(1).uppercase(),
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                                Column {
                                    Text(member.name, color = Text1, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                    if (member.email.isNotBlank()) {
                                        Text(member.email, color = Text3, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = Surface3, contentColor = Text1)
            ) { Text("Done", fontWeight = FontWeight.Bold) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditGroupDialog(
    initialName: String,
    initialDescription: String,
    initialEmoji: String,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String, emoji: String) -> Unit
) {
    var name        by rememberSaveable { mutableStateOf(initialName) }
    var description by rememberSaveable { mutableStateOf(initialDescription) }
    var emoji       by rememberSaveable { mutableStateOf(initialEmoji) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface2,
        titleContentColor = Text1,
        textContentColor = Text2,
        title = { Text("Edit Group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Emoji row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = emoji,
                        onValueChange = { if (it.length <= 2) emoji = it },
                        label = { Text("Emoji", color = Text3) },
                        singleLine = true,
                        colors = darkFieldColors(),
                        modifier = Modifier.width(80.dp)
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Group name *", color = Text3) },
                        singleLine = true,
                        colors = darkFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)", color = Text3) },
                    singleLine = true,
                    colors = darkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                // Currency is no longer edited per group — it's a single app-wide setting
                // (Home screen overflow menu → Currency) so totals stay consistent everywhere.
            }
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onSave(name, description, emoji) },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = NeonGreen, contentColor = Bg)
            ) { Text("Save", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Text2) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkMembersDialog(
    candidates: List<Member>,
    onDismiss: () -> Unit,
    onLink: (name: String, memberIds: List<String>) -> Unit
) {
    var selected by rememberSaveable { mutableStateOf(setOf<String>()) }
    var name by rememberSaveable { mutableStateOf("") }
    // Name auto-fills from the selection ("A & B") until the user types their own.
    var nameEdited by rememberSaveable { mutableStateOf(false) }

    fun toggle(id: String) {
        selected = if (id in selected) selected - id else selected + id
        if (!nameEdited) name = candidates.filter { it.id in selected }.joinToString(" & ") { it.name }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface2,
        titleContentColor = Text1,
        textContentColor = Text2,
        title = { Text("Link Members") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Linked members keep their own share of each expense but settle up as one account.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Text3
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; nameEdited = it.isNotEmpty() },
                    label = { Text("Account name *", color = Text3) },
                    placeholder = { Text("e.g. The Bhagats", color = Text3) },
                    singleLine = true,
                    colors = darkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Column(
                    modifier = Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    candidates.forEach { member ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                // Whole row is one checkbox for TalkBack ("Priya, checkbox, checked").
                                .toggleable(value = member.id in selected, role = Role.Checkbox) { toggle(member.id) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Checkbox(
                                checked = member.id in selected,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(
                                    checkedColor = NeonGreen, uncheckedColor = Text3, checkmarkColor = Bg
                                )
                            )
                            Text(member.name, color = Text1, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onLink(name.trim(), candidates.filter { it.id in selected }.map { it.id }) },
                enabled = selected.size >= 2 && name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = NeonGreen, contentColor = Bg)
            ) { Text("Link", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Text2) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RenameAccountDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface2,
        titleContentColor = Text1,
        textContentColor = Text2,
        title = { Text("Rename Account") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Account name *", color = Text3) },
                singleLine = true,
                colors = darkFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onSave(name.trim()) },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = NeonGreen, contentColor = Bg)
            ) { Text("Save", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Text2) } }
    )
}

// ── Record payment ────────────────────────────────────────────────────────────

/**
 * Records a payment between two settle-up [parties] (solo members, or a linked account as one
 * party). With [suggested] it's "Settle up", pre-filled with that debt — the amount stays editable,
 * so partial payments work; blank, it's a free-form "Record a payment" (defaulting the payer to you).
 */
@Composable
private fun PaymentDialog(
    parties: List<MemberBalance>,
    meIds: Set<String>,
    suggested: DebtTransaction?,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onRecord: (from: MemberBalance, to: MemberBalance, amount: Double, date: Long) -> Unit
) {
    val mine = parties.firstOrNull { p -> p.memberIds.any { it in meIds } }
    // Saveable so a rotation keeps what was typed.
    var fromId by rememberSaveable { mutableStateOf(suggested?.fromId ?: mine?.memberId ?: parties.first().memberId) }
    var toId by rememberSaveable {
        mutableStateOf(suggested?.toId ?: parties.firstOrNull { it.memberId != fromId }?.memberId ?: "")
    }
    var amountText by rememberSaveable { mutableStateOf(suggested?.amount?.toAmountInput() ?: "") }
    var date by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }

    val from = parties.find { it.memberId == fromId }
    val to = parties.find { it.memberId == toId }
    val amountCents = parseAmount(amountText)?.takeIf { it > 0 }?.toCents() ?: 0L
    val samePerson = fromId == toId
    val valid = from != null && to != null && !samePerson && amountCents > 0
    fun label(b: MemberBalance) = if (b.memberIds.any { it in meIds }) "${b.memberName} (you)" else b.memberName

    AlertDialog(
        onDismissRequest  = onDismiss,
        containerColor    = Surface2,
        titleContentColor = Text1,
        textContentColor  = Text2,
        title = { Text(if (suggested != null) "Settle up" else "Record a payment") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PartyDropdown("PAID BY", parties, fromId, ::label) { fromId = it }
                PartyDropdown("PAID TO", parties, toId, ::label) { toId = it }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { v -> sanitizeDecimalInput(v)?.let { amountText = it } },
                    label = { Text("Amount", style = MaterialTheme.typography.bodySmall) },
                    prefix = { Text(currencySymbol, color = Text2) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = darkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                ExpenseDateField(date = date, onDateChange = { date = it })

                val owedCents = suggested?.amount?.toCents()
                val isSuggestedPair = suggested != null && fromId == suggested.fromId && toId == suggested.toId
                when {
                    samePerson -> Text("Pick two different people.", style = MaterialTheme.typography.bodySmall, color = NeonRed)
                    isSuggestedPair && owedCents != null && amountCents in 1 until owedCents -> Text(
                        "Partial payment — ${formatCurrency((owedCents - amountCents).centsToAmount(), currencySymbol)} will still be owed.",
                        style = MaterialTheme.typography.bodySmall, color = Text3
                    )
                    isSuggestedPair && owedCents != null && amountCents > owedCents -> Text(
                        "That's ${formatCurrency((amountCents - owedCents).centsToAmount(), currencySymbol)} more than owed — the extra will be owed back.",
                        style = MaterialTheme.typography.bodySmall, color = AmberAccent
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { if (from != null && to != null) onRecord(from, to, amountCents.centsToAmount(), date) }
            ) {
                Text("Record payment", color = if (valid) NeonGreen else Text3, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Text2) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PartyDropdown(
    label: String,
    parties: List<MemberBalance>,
    selectedId: String,
    nameOf: (MemberBalance) -> String,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = parties.find { it.memberId == selectedId }
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Text3, letterSpacing = 0.8.sp)
        Spacer(Modifier.height(6.dp))
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = selected?.let(nameOf) ?: "",
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                colors = darkFieldColors(),
                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.background(Surface2)
            ) {
                parties.forEach { p ->
                    DropdownMenuItem(
                        text = { Text(nameOf(p), color = Text1, style = MaterialTheme.typography.bodyMedium) },
                        onClick = { onSelect(p.memberId); expanded = false }
                    )
                }
            }
        }
    }
}
