package com.splitexpense.ui.screens.group

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.splitexpense.data.model.formatMoney
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.*
import com.splitexpense.util.nameToAvatarColor
import kotlinx.coroutines.launch

/**
 * Group shell (C1–C6): a top bar that shows the small "🏖️ Goa Trip" title once the Expenses
 * header has scrolled away (and always on the other tabs), the four tabs in a HorizontalPager kept
 * in sync with the bottom navigation, the "Add expense" FAB menu over a scrim, the group menu, and
 * the sheets / confirmations. The payment sheet lives here so the Expenses balance card and the
 * Balances tab can both open it.
 */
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
    val p = MaterialTheme.palette
    val pagerState = rememberPagerState(pageCount = { 4 })
    val expensesList = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    // Saveable so open dialogs / sheets survive rotation. Targets are kept as ids (looked up in live
    // state) because entities can't go in a Bundle — and if the row disappears, the dialog closes.
    var showAddMember by rememberSaveable { mutableStateOf(false) }
    var showEditGroup by rememberSaveable { mutableStateOf(false) }
    var showNoMembers by rememberSaveable { mutableStateOf(false) }
    var showDeleteGroup by rememberSaveable { mutableStateOf(false) }
    var fabMenuOpen by rememberSaveable { mutableStateOf(false) }
    var deleteExpenseId by rememberSaveable { mutableStateOf<String?>(null) }
    val deleteExpenseTarget = state.expenses.find { it.id == deleteExpenseId }
    // Payment sheet: null = closed, "" = blank "Record a payment", "from_to" = pre-filled from that debt.
    var paymentKey by rememberSaveable { mutableStateOf<String?>(null) }
    // Expenses "Paid by" filter (member id); hoisted so Balances can jump to it.
    var payerFilterId by rememberSaveable { mutableStateOf<String?>(null) }
    val paymentDebt = state.simplifiedDebts.find { paymentKeyFor(it) == paymentKey }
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
    // C5: "Preparing PDF…" with a spinner while the report renders (cancelled → hidden when done).
    LaunchedEffect(state.isExporting) {
        if (state.isExporting) snackbar.showSnackbar(FairSnackbarVisuals("Preparing PDF… then the share sheet opens", loading = true))
    }

    // E3: after a payment is recorded, offer Undo for the row that just appeared in Settled.
    var awaitingRecordedPayment by rememberSaveable { mutableStateOf(false) }
    var knownSettlementIds by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(state.settlements, state.isLoading) {
        if (state.isLoading) return@LaunchedEffect
        val previous = knownSettlementIds
        knownSettlementIds = state.settlements.map { it.id }.toSet()
        if (!awaitingRecordedPayment || previous == null) return@LaunchedEffect
        val recorded = state.settlements.firstOrNull { it.id !in previous } ?: return@LaunchedEffect
        awaitingRecordedPayment = false
        scope.launch {
            val result = snackbar.showSnackbar(FairSnackbarVisuals("Payment recorded", actionLabel = "Undo", duration = SnackbarDuration.Long))
            if (result == SnackbarResult.ActionPerformed) viewModel.deleteSettlement(recorded)
        }
    }

    // Account-merged so debts between linked members don't count as pending.
    val pendingAmt = state.accountBalances.sumOf { if (it.netBalance < -0.01) -it.netBalance else 0.0 }
    // Settle-up parties that are linked accounts read as plural ("Rahul & Neha owe you").
    val pluralIds = remember(state.accountBalances) {
        state.accountBalances.filter { it.memberIds.size > 1 }.map { it.memberId }.toSet()
    }

    // The small title appears once the large one has scrolled under the bar (or on other tabs).
    val headerScrollPx = with(LocalDensity.current) { 56.dp.toPx() }
    val collapsedFraction by remember {
        derivedStateOf {
            when {
                pagerState.currentPage != 0 -> 1f
                expensesList.firstVisibleItemIndex > 0 -> 1f
                else -> (expensesList.firstVisibleItemScrollOffset / headerScrollPx).coerceIn(0f, 1f)
            }
        }
    }
    val fabExpanded by remember { derivedStateOf { expensesList.firstVisibleItemIndex == 0 } }
    val onExpenses = pagerState.currentPage == 0
    LaunchedEffect(onExpenses) { if (!onExpenses) fabMenuOpen = false }
    BackHandler(enabled = fabMenuOpen) { fabMenuOpen = false }
    var navHeightPx by remember { mutableIntStateOf(0) }

    fun startExpense(action: () -> Unit) {
        fabMenuOpen = false
        if (state.members.isEmpty()) showNoMembers = true else action()
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = p.bg,
            topBar = {
                GroupTopBar(
                    title = listOfNotNull(state.group?.emoji, state.group?.name).joinToString(" "),
                    collapsedFraction = collapsedFraction,
                    menuOpen = showOverflow,
                    onMenu = { showOverflow = it },
                    onBack = onBack,
                    onAddMember = { showAddMember = true },
                    onEdit = { showEditGroup = true },
                    onExport = { viewModel.exportPdf(context) },
                    onDelete = { showDeleteGroup = true },
                    exporting = state.isExporting,
                )
            },
            bottomBar = {
                GroupBottomNav(
                    selected = pagerState.targetPage,
                    onSelect = { i -> scope.launch { pagerState.animateScrollToPage(i) } },
                    modifier = Modifier.onSizeChanged { navHeightPx = it.height }
                )
            },
            snackbarHost = { FairSnackbarHost(snackbar) },
            floatingActionButton = {
                if (onExpenses && !fabMenuOpen && !state.isLoading) {
                    FairExtendedFab("Add expense", Lucide.Plus, onClick = { fabMenuOpen = true }, expanded = fabExpanded)
                }
            }
        ) { padding ->
            if (state.isLoading) {
                Box(Modifier.fillMaxSize().padding(padding))
                return@Scaffold
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
            ) { page ->
                when (page) {
                    0 -> ExpensesTab(
                        listState               = expensesList,
                        header                  = {
                            GroupHeader(
                                emoji = state.group?.emoji.orEmpty(),
                                name = state.group?.name.orEmpty(),
                                description = state.group?.description.orEmpty(),
                                memberCount = state.members.size,
                                totalSpent = state.totalExpense,
                                expenseCount = state.expenses.size,
                                pending = pendingAmt,
                                currencySymbol = currencySymbol,
                                alpha = 1f - collapsedFraction,
                                // No name set: the balance card already shows the group's pending total.
                                showStatus = state.myBalance != null || state.expenses.isEmpty(),
                            )
                        },
                        expenses                = state.expenses,
                        members                 = state.members,
                        splitsByExpenseId       = state.splitsByExpenseId,
                        expenseItemsByExpenseId = state.expenseItemsByExpenseId,
                        itemSharesByItemId      = state.itemSharesByItemId,
                        currencySymbol          = currencySymbol,
                        meId                    = state.me?.id,
                        myBalance               = state.myBalance,
                        debts                   = state.simplifiedDebts,
                        pluralIds               = pluralIds,
                        pendingAmt              = pendingAmt,
                        onSettle                = { paymentKey = paymentKeyFor(it) },
                        onOpenBalances          = { scope.launch { pagerState.animateScrollToPage(2) } },
                        onDelete                = { deleteExpenseId = it.id },
                        onEdit                  = { onEditExpense(it.id) },
                        payerFilterId           = payerFilterId,
                        onPayerFilterChange     = { payerFilterId = it }
                    )
                    1 -> MembersTab(
                        groupId             = groupId,
                        meId                = state.me?.id,
                        members             = state.members,
                        accounts            = state.accounts,
                        membersWithExpenses = state.membersWithExpenses,
                        balances            = state.balances,
                        accountBalances     = state.accountBalances,
                        currencySymbol      = currencySymbol,
                        onAddMember         = { showAddMember = true },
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
                        onOpenPayment     = { paymentKey = it },
                        onUndoSettle      = { viewModel.deleteSettlement(it) },
                        onShowPaidBy      = { memberId ->
                            payerFilterId = memberId
                            scope.launch {
                                pagerState.animateScrollToPage(0)
                                // Header (0) and balance card (1) scroll away: the filter row and results lead.
                                if (state.expenses.isNotEmpty()) expensesList.animateScrollToItem(2)
                            }
                        }
                    )
                    3 -> ChartsTab(state.categorySpending, state.balances, state.expenses.size, currencySymbol)
                    else -> Box(Modifier.fillMaxSize())
                }
            }
        }

        // ── C3: FAB menu over a scrim (covers the bottom nav too) ─────────────────────────────
        val scrimAlpha by animateFloatAsState(if (fabMenuOpen) 1f else 0f, tween(Motion.SHEET_MS, easing = Motion.decelerate), label = "scrim")
        if (scrimAlpha > 0f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .alpha(scrimAlpha)
                    .background(p.scrim)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "Close add menu",
                        role = Role.Button
                    ) { fabMenuOpen = false }
            )
        }
        val navHeight = with(LocalDensity.current) { navHeightPx.toDp() }
        AnimatedVisibility(
            visible = fabMenuOpen,
            enter = fadeIn(tween(Motion.SHEET_MS)) + slideInVertically(tween(Motion.SHEET_MS, easing = Motion.decelerate)) { it / 4 },
            exit = fadeOut(tween(Motion.QUICK_MS)) + slideOutVertically(tween(Motion.QUICK_MS)) { it / 4 },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = navHeight + 16.dp)
        ) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FabMenuAction("Scan bill", Lucide.ScanLine) { startExpense(onScanBill) }
                FabMenuAction("Add manually", Lucide.Pencil) { startExpense(onAddExpense) }
                Surface(
                    onClick = { fabMenuOpen = false },
                    shape = CircleShape,
                    color = p.action,
                    contentColor = p.onAction,
                    modifier = Modifier.size(56.dp).semantics { contentDescription = "Close add menu" }
                ) {
                    Box(contentAlignment = Alignment.Center) { Icon(Lucide.X, contentDescription = null) }
                }
            }
        }
    }

    // ── Sheets & dialogs ────────────────────────────────────────────────────────────────────────
    if (showAddMember) {
        AddMembersSheet(
            onDismiss = { showAddMember = false },
            // Stays open after each add — the user taps Done when finished.
            onAdd = { name, email -> viewModel.addMember(name, email, nameToAvatarColor(name)) }
        )
    }

    if (showNoMembers) {
        ConfirmDialog(
            title = "Add a member first",
            body = "Expenses need at least one member to split between.",
            icon = Lucide.UserPlus,
            confirmText = "Add member",
            onConfirm = { showNoMembers = false; showAddMember = true },
            onDismiss = { showNoMembers = false }
        )
    }

    if (showEditGroup) {
        state.group?.let { group ->
            EditGroupSheet(
                initialName = group.name,
                initialDescription = group.description,
                initialEmoji = group.emoji,
                onDismiss = { showEditGroup = false },
                onSave = { name, description, emoji ->
                    viewModel.editGroup(name, description, emoji)
                    showEditGroup = false
                }
            )
        }
    }

    if (paymentKey != null && (paymentKey == "" || paymentDebt != null) && state.accountBalances.size >= 2) {
        PaymentSheet(
            parties        = state.accountBalances,
            meIds          = state.myBalance?.memberIds?.toSet() ?: emptySet(),
            suggested      = paymentDebt,
            currencySymbol = currencySymbol,
            onDismiss      = { paymentKey = null },
            onRecord       = { from, to, amount, date ->
                awaitingRecordedPayment = true
                viewModel.recordPayment(from.memberId, from.memberName, to.memberId, to.memberName, amount, date)
                paymentKey = null
            }
        )
    }

    deleteExpenseTarget?.let { expense ->
        DestructiveDialog(
            title = "Delete expense?",
            text = "\"${expense.description}\" (${formatMoney(expense.amount, currencySymbol)}) will be permanently deleted.",
            confirm = "Delete",
            onConfirm = { viewModel.deleteExpense(expense); deleteExpenseId = null },
            onDismiss = { deleteExpenseId = null }
        )
    }

    state.exportError?.let { error ->
        ConfirmDialog(
            title = "Export failed",
            body = error,
            icon = Lucide.TriangleAlert,
            iconTone = DialogTone.Destructive,
            confirmText = "OK",
            dismissText = null,
            onConfirm = { viewModel.clearExportState() },
            onDismiss = { viewModel.clearExportState() }
        )
    }

    if (showDeleteGroup) {
        DestructiveDialog(
            title = "Delete ${state.group?.name ?: "this group"}?",
            text = "All expenses, members, and settlements will be permanently deleted. This cannot be undone.",
            confirm = "Delete group",
            onConfirm = { showDeleteGroup = false; viewModel.deleteGroup() },
            onDismiss = { showDeleteGroup = false }
        )
    }
}

// ── Top bar ────────────────────────────────────────────────────────────────────────────────────

/**
 * 56 dp bar: back, the small title (18/700, fades in as the large one scrolls away), add member
 * and the group menu (C5). A 1 dp `line` appears under it once collapsed.
 */
@Composable
private fun GroupTopBar(
    title: String,
    collapsedFraction: Float,
    menuOpen: Boolean,
    onMenu: (Boolean) -> Unit,
    onBack: () -> Unit,
    onAddMember: () -> Unit,
    onEdit: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    exporting: Boolean,
) {
    val p = MaterialTheme.palette
    Row(
        Modifier
            .fillMaxWidth()
            .background(p.bg)
            .drawBehind {
                if (collapsedFraction >= 1f) drawLine(p.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            }
            .statusBarsPadding()
            .heightIn(min = 56.dp)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) { Icon(Lucide.ArrowLeft, contentDescription = "Back", tint = p.ink) }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).graphicsLayer { alpha = collapsedFraction }
        )
        IconButton(onClick = onAddMember) { Icon(Lucide.UserPlus, contentDescription = "Add member", tint = p.ink) }
        Box {
            IconButton(
                onClick = { onMenu(true) },
                enabled = !exporting,
                modifier = Modifier.clip(CircleShape).background(if (menuOpen) p.field else androidx.compose.ui.graphics.Color.Transparent)
            ) { Icon(Lucide.EllipsisVertical, contentDescription = "Group options", tint = p.ink) }
            FairDropdownMenu(expanded = menuOpen, onDismissRequest = { onMenu(false) }) {
                FairMenuItem("Edit group", Lucide.Pencil, { onMenu(false); onEdit() })
                FairMenuItem("Export PDF", Lucide.FileText, { onMenu(false); onExport() })
                FairDivider(Modifier.padding(vertical = 4.dp))
                FairMenuItem("Delete group", Lucide.Trash, { onMenu(false); onDelete() }, destructive = true)
            }
        }
    }
}

// ── Header (scrolls with the Expenses list) ─────────────────────────────────────────────────────

/**
 * "🏖️ Goa Trip" (28/800), "5 members · Beach week with the gang" (count first, never truncated),
 * then Total spent · Expenses · Pending tiles (Pending amber; "Settled / Status" green when clear).
 * [showStatus] false (no name set) drops the Pending / Settled tile — the balance card says it.
 */
@Composable
private fun GroupHeader(
    emoji: String,
    name: String,
    description: String,
    memberCount: Int,
    totalSpent: Double,
    expenseCount: Int,
    pending: Double,
    currencySymbol: String,
    alpha: Float,
    showStatus: Boolean = true,
) {
    val p = MaterialTheme.palette
    val m = MaterialTheme.money
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 14.dp).graphicsLayer { this.alpha = alpha.coerceAtLeast(0.15f) }) {
            Text(
                listOf(emoji, name).filter { it.isNotBlank() }.joinToString(" "),
                style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                listOf("$memberCount ${if (memberCount == 1) "member" else "members"}", description)
                    .filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = p.ink2,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        val settled = pending < 0.01
        val large = LocalDensity.current.fontScale >= 1.3f
        val total: @Composable (Modifier) -> Unit = { mod -> HeaderTile(formatMoney(totalSpent, currencySymbol), "Total spent", mod) }
        val count: @Composable (Modifier) -> Unit = { mod -> HeaderTile("$expenseCount", if (expenseCount == 1) "Expense" else "Expenses", mod) }
        val pend: @Composable (Modifier) -> Unit = { mod ->
            if (settled) HeaderTile("Settled", "Status", mod, tone = m.owed, bg = m.owedContainer)
            else HeaderTile(formatMoney(pending, currencySymbol), "Pending", mod, tone = m.pending, bg = m.pendingContainer)
        }
        if (!showStatus) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                total(Modifier.weight(1.3f).fillMaxHeight())
                count(Modifier.weight(1f).fillMaxHeight())
            }
        } else if (large) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    total(Modifier.weight(1f).fillMaxHeight()); count(Modifier.weight(1f).fillMaxHeight())
                }
                pend(Modifier.fillMaxWidth())
            }
        } else {
            // The count tile takes just what "35 / Expenses" needs; the two amounts share the rest
            // (a fixed 0.7 share broke "Expenses" over two lines on ~384 dp screens).
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                total(Modifier.weight(1f).fillMaxHeight())
                count(Modifier.fillMaxHeight())
                pend(Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun HeaderTile(
    value: String,
    label: String,
    modifier: Modifier,
    tone: androidx.compose.ui.graphics.Color? = null,
    bg: androidx.compose.ui.graphics.Color? = null,
) {
    val p = MaterialTheme.palette
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .clip(shape)
            .background(bg ?: p.card)
            .then(if (bg == null) Modifier.border(1.dp, p.line, shape) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {}
    ) {
        Text(value, style = NumBody, color = tone ?: p.ink, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        Text(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp), color = tone ?: p.ink2,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

// ── FAB menu action ────────────────────────────────────────────────────────────────────────────

/** 56 dp `card` pill: icon + 15/600 label; the whole pill is one tap target. */
@Composable
private fun FabMenuAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val p = MaterialTheme.palette
    Surface(onClick = onClick, shape = ShapeFull, color = p.card, contentColor = p.ink) {
        Row(
            Modifier.heightIn(min = 56.dp).padding(start = 18.dp, end = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
        }
    }
}
