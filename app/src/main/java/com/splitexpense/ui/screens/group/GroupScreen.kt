package com.splitexpense.ui.screens.group

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.*
import com.splitexpense.util.formatCurrency
import com.splitexpense.util.nameToAvatarColor
import kotlinx.coroutines.launch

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
    // The single app-wide currency (AppSettingsManager), not this group's vestigial field.
    val currencySymbol = state.currencySymbol
    val context = LocalContext.current
    val tabs = listOf("Expenses", "Members", "Balances", "Charts")
    val pagerState = rememberPagerState(pageCount = { tabs.size })
    val scope = rememberCoroutineScope()
    // Saveable so open dialogs survive rotation. Targets are kept as ids (looked up in live state)
    // because entities can't go in a Bundle — and if the row disappears, the dialog just closes.
    var showAddMemberDialog by rememberSaveable { mutableStateOf(false) }
    var showEditGroupDialog by rememberSaveable { mutableStateOf(false) }
    var showNoMembersDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteGroupDialog by rememberSaveable { mutableStateOf(false) }
    var deleteExpenseId by rememberSaveable { mutableStateOf<String?>(null) }
    val deleteExpenseTarget = state.expenses.find { it.id == deleteExpenseId }
    var fabExpanded by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }

    LaunchedEffect(state.groupDeleted) { if (state.groupDeleted) onBack() }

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

    // Account-merged so debts between linked members don't count as pending.
    val pendingAmt = state.accountBalances.sumOf { if (it.netBalance < -0.01) -it.netBalance else 0.0 }
    // Settle-up parties that are linked accounts read as plural ("Rahul & Neha owe you").
    val pluralIds = remember(state.accountBalances) {
        state.accountBalances.filter { it.memberIds.size > 1 }.map { it.memberId }.toSet()
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                GroupTopBar(
                    emoji = state.group?.emoji,
                    name = state.group?.name.orEmpty(),
                    description = state.group?.description.orEmpty(),
                    memberCount = state.members.size,
                    isExporting = state.isExporting,
                    showOverflow = showOverflow,
                    onOverflow = { showOverflow = it },
                    onBack = onBack,
                    onAddMember = { showAddMemberDialog = true },
                    onEdit = { showEditGroupDialog = true },
                    onExport = { viewModel.exportPdf(context) },
                    onDelete = { showDeleteGroupDialog = true }
                )
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
                StatsStrip(
                    totalSpent = formatCurrency(state.totalExpense, currencySymbol),
                    expenseCount = state.expenses.size,
                    pending = pendingAmt,
                    currencySymbol = currencySymbol
                )
                GroupTabs(tabs, pagerState.currentPage) { i -> scope.launch { pagerState.animateScrollToPage(i) } }

                if (state.isLoading) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
                        when (page) {
                            0 -> ExpensesTab(
                                expenses                = state.expenses,
                                members                 = state.members,
                                splitCountByExpenseId   = state.splitCountByExpenseId,
                                splitsByExpenseId       = state.splitsByExpenseId,
                                expenseItemsByExpenseId = state.expenseItemsByExpenseId,
                                itemSharesByItemId      = state.itemSharesByItemId,
                                currencySymbol          = currencySymbol,
                                meId                    = state.me?.id,
                                myBalance               = state.myBalance,
                                debts                   = state.simplifiedDebts,
                                pluralIds               = pluralIds,
                                pendingAmt              = pendingAmt,
                                onOpenBalances          = { scope.launch { pagerState.animateScrollToPage(2) } },
                                onDelete                = { deleteExpenseId = it.id },
                                onEdit                  = { onEditExpense(it.id) }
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
                                pluralIds         = pluralIds,
                                onRecordPayment   = viewModel::recordPayment,
                                onUndoSettle      = { viewModel.deleteSettlement(it) }
                            )
                            3 -> ChartsTab(state.categorySpending, state.balances, state.expenses.size, currencySymbol)
                            else -> Box(Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }

        // ── Speed-dial (Expenses tab only) with a 60 % scrim ──────────────────
        val onExpenses = pagerState.currentPage == 0
        LaunchedEffect(onExpenses) { if (!onExpenses) fabExpanded = false }
        val scrimAlpha by animateFloatAsState(
            if (fabExpanded) Motion.SCRIM_ALPHA else 0f,
            tween(Motion.SHEET_MS, easing = Motion.decelerate), label = "scrim"
        )
        if (scrimAlpha > 0f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = scrimAlpha))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "Close add menu",
                        role = Role.Button
                    ) { fabExpanded = false }
            )
        }
        if (onExpenses) {
            SpeedDial(
                expanded = fabExpanded,
                onToggle = { fabExpanded = !fabExpanded },
                onScan = {
                    fabExpanded = false
                    if (state.members.isEmpty()) showNoMembersDialog = true else onScanBill()
                },
                onManual = {
                    fabExpanded = false
                    if (state.members.isEmpty()) showNoMembersDialog = true else onAddExpense()
                },
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(Space.md)
            )
        }
    }

    // ── Dialogs ───────────────────────────────────────────────────────────────
    if (showAddMemberDialog) {
        AddMemberDialog(
            existingMembers = state.members,
            onDismiss = { showAddMemberDialog = false },
            // The dialog stays open after each add — the user taps Done when finished.
            onAdd = { name, email -> viewModel.addMember(name, email, nameToAvatarColor(name)) }
        )
    }

    if (showNoMembersDialog) {
        AlertDialog(
            onDismissRequest = { showNoMembersDialog = false },
            icon = { Icon(Icons.Outlined.PersonAdd, contentDescription = null) },
            title = { Text("Add a member first") },
            text = { Text("This group has no members yet. Add at least one member before recording an expense.") },
            confirmButton = {
                Button(onClick = { showNoMembersDialog = false; showAddMemberDialog = true }) { Text("Add member") }
            },
            dismissButton = { TextButton(onClick = { showNoMembersDialog = false }) { Text("Cancel") } }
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
        DestructiveDialog(
            title = "Delete expense?",
            text = "“${expense.description}” (${formatCurrency(expense.amount, currencySymbol)}) will be permanently deleted.",
            confirm = "Delete",
            onConfirm = { viewModel.deleteExpense(expense); deleteExpenseId = null },
            onDismiss = { deleteExpenseId = null }
        )
    }

    state.exportError?.let { error ->
        AlertDialog(
            onDismissRequest = { viewModel.clearExportState() },
            icon = { Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Export failed") },
            text = { Text(error) },
            confirmButton = { TextButton(onClick = { viewModel.clearExportState() }) { Text("OK") } }
        )
    }

    if (showDeleteGroupDialog) {
        DestructiveDialog(
            title = "Delete ${state.group?.name ?: "this group"}?",
            text = "All expenses, members and settlements will be permanently deleted. This can't be undone.",
            confirm = "Delete group",
            onConfirm = { showDeleteGroupDialog = false; viewModel.deleteGroup() },
            onDismiss = { showDeleteGroupDialog = false }
        )
    }
}

// ── Top bar ───────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GroupTopBar(
    emoji: String?,
    name: String,
    description: String,
    memberCount: Int,
    isExporting: Boolean,
    showOverflow: Boolean,
    onOverflow: (Boolean) -> Unit,
    onBack: () -> Unit,
    onAddMember: () -> Unit,
    onEdit: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (emoji != null) Text(emoji, fontSize = 18.sp)
                    Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CountPill("$memberCount ${if (memberCount == 1) "member" else "members"}")
                    if (description.isNotBlank()) {
                        Text(description, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        actions = {
            IconButton(onClick = onAddMember) { Icon(Icons.Outlined.PersonAdd, contentDescription = "Add member") }
            if (isExporting) {
                Box(Modifier.size(MinTouchTarget), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                }
            } else {
                Box {
                    IconButton(onClick = { onOverflow(true) }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "Group options")
                    }
                    DropdownMenu(expanded = showOverflow, onDismissRequest = { onOverflow(false) }, shape = ShapeDefault) {
                        DropdownMenuItem(
                            text = { Text("Edit group") },
                            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                            onClick = { onOverflow(false); onEdit() }
                        )
                        DropdownMenuItem(
                            text = { Text("Export PDF") },
                            leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, contentDescription = null) },
                            onClick = { onOverflow(false); onExport() }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DropdownMenuItem(
                            text = { Text("Delete group", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { onOverflow(false); onDelete() }
                        )
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
    )
}

// ── Stats strip ───────────────────────────────────────────────────────────────

/** Total spent | Expenses | Pending — one row, or two per row at large font sizes. */
@Composable
private fun StatsStrip(totalSpent: String, expenseCount: Int, pending: Double, currencySymbol: String) {
    val fs = MaterialTheme.fs
    val settled = pending < 0.01
    val cells = listOf(
        Triple(totalSpent, "Total spent", MaterialTheme.colorScheme.onSurface),
        Triple("$expenseCount", "Expenses", MaterialTheme.colorScheme.onSurface),
        Triple(
            if (settled) "Settled" else formatCurrency(pending, currencySymbol),
            "Pending",
            if (settled) fs.income.color else fs.pending.color
        )
    )
    val large = LocalDensity.current.fontScale >= 1.3f
    FsCard(Modifier.fillMaxWidth().padding(horizontal = Space.page, vertical = Space.xs)) {
        Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            cells.chunked(if (large) 2 else 3).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                    row.forEachIndexed { i, (value, label, color) ->
                        if (i > 0) VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(value, style = MonoAmount, color = color, maxLines = 1, softWrap = false)
                            Text(label, style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

// ── Tabs ──────────────────────────────────────────────────────────────────────

/** M3 primary tabs with a 4 dp rounded indicator; scrollable at large font sizes so labels never wrap. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupTabs(tabs: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val indicator: @Composable TabIndicatorScope.() -> Unit = {
        TabRowDefaults.PrimaryIndicator(
            Modifier.tabIndicatorOffset(selected, matchContentSize = true),
            width = Dp.Unspecified,
            height = 3.dp,
            shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)
        )
    }
    val tabContent: @Composable () -> Unit = {
        tabs.forEachIndexed { i, title ->
            Tab(
                selected = selected == i,
                onClick = { onSelect(i) },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = { Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false) },
                modifier = Modifier.heightIn(min = MinTouchTarget)
            )
        }
    }
    if (LocalDensity.current.fontScale >= 1.3f) {
        PrimaryScrollableTabRow(
            selectedTabIndex = selected,
            containerColor = MaterialTheme.colorScheme.surface,
            edgePadding = Space.page,
            indicator = indicator,
            divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) },
            tabs = tabContent
        )
    } else {
        PrimaryTabRow(
            selectedTabIndex = selected,
            containerColor = MaterialTheme.colorScheme.surface,
            indicator = indicator,
            divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) },
            tabs = tabContent
        )
    }
}

// ── Speed-dial FAB ────────────────────────────────────────────────────────────

@Composable
private fun SpeedDial(
    expanded: Boolean,
    onToggle: () -> Unit,
    onScan: () -> Unit,
    onManual: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rotation by animateFloatAsState(if (expanded) 45f else 0f, tween(Motion.SHEET_MS, easing = Motion.decelerate), label = "fab")
    Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(Motion.SHEET_MS)) + slideInVertically(tween(Motion.SHEET_MS, easing = Motion.decelerate)) { it / 2 },
            exit = fadeOut(tween(Motion.QUICK_MS)) + slideOutVertically(tween(Motion.QUICK_MS)) { it / 2 }
        ) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SpeedDialAction("Scan bill", Icons.Outlined.DocumentScanner, onScan)
                SpeedDialAction("Add manually", Icons.Outlined.EditNote, onManual)
            }
        }
        FloatingActionButton(
            onClick = onToggle,
            shape = ShapeMd,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.semantics { stateDescription = if (expanded) "Menu open" else "Menu closed" }
        ) {
            Icon(Icons.Outlined.Add, contentDescription = if (expanded) "Close add menu" else "Add expense",
                modifier = Modifier.rotate(rotation))
        }
    }
}

/** Label pill + small FAB; the whole row is one tap target, read once by TalkBack. */
@Composable
private fun SpeedDialAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(ShapeFull)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(shape = ShapeFull, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Text(label, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
        }
        Box(
            Modifier.size(MinTouchTarget).clip(ShapeDefault).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

