package com.splitexpense.ui.screens.home

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.splitexpense.data.db.entity.Group
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.model.findMe
import com.splitexpense.data.model.normaliseName
import com.splitexpense.data.model.toCents
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.*
import com.splitexpense.util.ApiKeyManager
import com.splitexpense.util.SUPPORTED_CURRENCIES
import com.splitexpense.util.formatCurrency
import java.math.BigDecimal
import java.math.RoundingMode

val groupEmojis = listOf("💰","✈️","🏠","🍕","🎉","🛒","🏖️","🎸","🍺","🏋️","🎬","🚗")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onGroupClick: (String) -> Unit,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
) {
    val state               by viewModel.uiState.collectAsStateWithLifecycle()
    val backupRestoreState  by viewModel.backupRestoreState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val apiKeyManager = remember { ApiKeyManager(context) }

    var searchQuery         by rememberSaveable { mutableStateOf("") }
    var showCreateDialog    by rememberSaveable { mutableStateOf(false) }
    var showApiKeyDialog    by rememberSaveable { mutableStateOf(false) }
    var showCurrencyDialog  by rememberSaveable { mutableStateOf(false) }
    var showNameDialog      by rememberSaveable { mutableStateOf(false) }
    var showOverflowMenu    by remember { mutableStateOf(false) }
    // URI chosen by the file picker — held until the user confirms the restore dialog.
    var pendingRestoreUri   by rememberSaveable { mutableStateOf<android.net.Uri?>(null) }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) pendingRestoreUri = uri }

    LaunchedEffect(backupRestoreState) {
        when (val s = backupRestoreState) {
            is BackupRestoreState.BackupReady -> {
                Toast.makeText(context, "Backup saved to ${s.savedPath}", Toast.LENGTH_LONG).show()
                viewModel.resetBackupRestoreState()
            }
            is BackupRestoreState.RestoreComplete -> {
                Toast.makeText(context, "Backup restored successfully!", Toast.LENGTH_SHORT).show()
                viewModel.resetBackupRestoreState()
            }
            else -> Unit
        }
    }

    // Search matches group name, description or any member's name.
    val query = searchQuery.trim()
    val filtered = if (query.isEmpty()) state.groups else state.groups.filter { g ->
        g.name.contains(query, ignoreCase = true) ||
            g.description.contains(query, ignoreCase = true) ||
            state.groupMembers[g.id].orEmpty().any { it.name.contains(query, ignoreCase = true) }
    }
    val listState = rememberLazyListState()
    // Extended FAB shrinks to an icon once the list is scrolled, M3-style.
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex < 2 } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            Modifier.size(40.dp).clip(ShapeDefault).background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(22.dp))
                        }
                        Column {
                            Text("FairShare", style = MaterialTheme.typography.titleLarge)
                            Text("Track & settle shared costs", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                        }
                        HomeOverflowMenu(
                            expanded = showOverflowMenu,
                            myName = state.myName,
                            onDismiss = { showOverflowMenu = false },
                            onName = { showNameDialog = true },
                            onApiKey = { showApiKeyDialog = true },
                            onCurrency = { showCurrencyDialog = true },
                            onBackup = { viewModel.createBackup() },
                            onRestore = { restoreLauncher.launch("*/*") }
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text("New group", style = MaterialTheme.typography.labelLarge) },
                expanded = fabExpanded,
                shape = ShapeMd,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        }
    ) { padding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = Space.page, end = Space.page,
                top = padding.calculateTopPadding() + Space.xxs,
                bottom = padding.calculateBottomPadding() + Space.fabClearance
            ),
            verticalArrangement = Arrangement.spacedBy(Space.sm),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "search") {
                SearchPill(value = searchQuery, onValueChange = { searchQuery = it })
            }
            item(key = "hero") {
                // Currency is app-wide (AppSettingsManager), so summing across groups is safe.
                BalanceHeroCard(
                    groupCount = state.groups.size,
                    totalExpense = state.groupTotals.values.sum(),
                    totalPending = state.groupPendingAmounts.values.sum(),
                    currencySymbol = state.currencySymbol,
                    myNet = state.myNetTotal.takeIf { state.groupMyBalances.isNotEmpty() },
                    owedToYou = state.myOwedTotal,
                    youOwe = state.myOweTotal
                )
            }
            if (state.myName.isBlank() && state.groups.isNotEmpty()) {
                item(key = "name-prompt") { NamePromptCard(onSetName = { showNameDialog = true }) }
            }

            if (filtered.isEmpty()) {
                item(key = "empty") {
                    if (state.groups.isEmpty()) {
                        EmptyState(
                            icon = Icons.Outlined.Groups,
                            title = "No groups yet",
                            body = "Create a group for a trip, your flat or a dinner out, then add the people you split with.",
                            action = { PrimaryPillButton("New group", { showCreateDialog = true }, icon = Icons.Outlined.Add) }
                        )
                    } else {
                        EmptyState(
                            icon = Icons.Outlined.SearchOff,
                            title = "No matches",
                            body = "Nothing matches “$query”. Try a group or member name.",
                            action = { OutlinedPillButton("Clear search", { searchQuery = "" }) }
                        )
                    }
                }
            } else {
                item(key = "header") {
                    SectionLabel(
                        if (query.isEmpty()) "Your groups" else "Results",
                        modifier = Modifier.padding(top = Space.xs),
                        trailing = { CountPill("${filtered.size} ${if (filtered.size == 1) "group" else "groups"}") }
                    )
                }
                items(filtered, key = { it.id }) { group ->
                    GroupCard(
                        group          = group,
                        total          = state.groupTotals[group.id] ?: 0.0,
                        pending        = state.groupPendingAmounts[group.id] ?: 0.0,
                        settled        = state.groupSettledAmounts[group.id] ?: 0.0,
                        members        = state.groupMembers[group.id] ?: emptyList(),
                        myBalance      = state.groupMyBalances[group.id],
                        currencySymbol = state.currencySymbol,
                        onClick        = { onGroupClick(group.id) }
                    )
                }
            }
        }
    }

    // ── Dialogs ───────────────────────────────────────────────────────────────

    if (showCreateDialog) {
        CreateGroupDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, desc, emoji ->
                viewModel.createGroup(name, desc, emoji)
                showCreateDialog = false
            }
        )
    }

    if (showCurrencyDialog) {
        CurrencyPickerDialog(
            currentCode = state.currencyCode,
            onSave = { code -> viewModel.setCurrencyCode(code); showCurrencyDialog = false },
            onDismiss = { showCurrencyDialog = false }
        )
    }

    if (showNameDialog) {
        MyNameDialog(
            currentName  = state.myName,
            groupMembers = state.groupMembers,
            onSave       = { viewModel.setMyName(it); showNameDialog = false },
            onDismiss    = { showNameDialog = false }
        )
    }

    if (showApiKeyDialog) {
        ApiKeyDialog(
            currentKey = apiKeyManager.getKey(),
            onSave     = { key -> apiKeyManager.setKey(key); showApiKeyDialog = false },
            onDismiss  = { showApiKeyDialog = false }
        )
    }

    pendingRestoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Restore backup?") },
            text  = {
                Text("This permanently replaces ALL current data with the contents of the selected backup file. " +
                    "This can't be undone.")
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.restoreBackup(uri); pendingRestoreUri = null },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { pendingRestoreUri = null }) { Text("Cancel") } }
        )
    }

    if (backupRestoreState is BackupRestoreState.InProgress) {
        AlertDialog(
            onDismissRequest = { /* non-dismissable while working */ },
            title = { Text("Working…") },
            text  = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    Text("Please wait")
                }
            },
            confirmButton = {}
        )
    }

    (backupRestoreState as? BackupRestoreState.Error)?.let { err ->
        AlertDialog(
            onDismissRequest = { viewModel.resetBackupRestoreState() },
            icon = { Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Something went wrong") },
            text  = { Text(err.message) },
            confirmButton = { TextButton(onClick = { viewModel.resetBackupRestoreState() }) { Text("OK") } }
        )
    }
}

@Composable
private fun HomeOverflowMenu(
    expanded: Boolean,
    myName: String,
    onDismiss: () -> Unit,
    onName: () -> Unit,
    onApiKey: () -> Unit,
    onCurrency: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, shape = ShapeDefault) {
        @Composable
        fun item(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, action: () -> Unit) =
            DropdownMenuItem(
                text = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(icon, contentDescription = null) },
                onClick = { onDismiss(); action() }
            )
        item(if (myName.isBlank()) "Your name" else "Your name · $myName", Icons.Outlined.Person, onName)
        item("Gemini API key", Icons.Outlined.Key, onApiKey)
        item("Currency", Icons.Outlined.Payments, onCurrency)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        item("Back up data", Icons.Outlined.Backup, onBackup)
        item("Restore backup", Icons.Outlined.SettingsBackupRestore, onRestore)
    }
}

/** M3 pill search field. */
@Composable
private fun SearchPill(value: String, onValueChange: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(ShapeFull)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text("Search groups or members…", style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    inner()
                }
            },
            modifier = Modifier.weight(1f).semantics { contentDescription = "Search groups or members" }
        )
        if (value.isNotEmpty()) {
            IconButton(onClick = { onValueChange("") }) {
                Icon(Icons.Outlined.Close, contentDescription = "Clear search")
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}

/**
 * Net position across all groups (when the user's name matches a member somewhere) with
 * owed-to-you / you-owe pills, plus the group count, total spent and total pending.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BalanceHeroCard(
    groupCount: Int,
    totalExpense: Double,
    totalPending: Double,
    currencySymbol: String,
    myNet: Double?,
    owedToYou: Double,
    youOwe: Double,
) {
    val fs = MaterialTheme.fs
    HeroCard(Modifier.fillMaxWidth()) {
        if (myNet != null) {
            val cents = myNet.toCents()
            SectionLabel("Your balance")
            Spacer(Modifier.height(6.dp))
            Text(
                when { cents > 0 -> "You're owed"; cents < 0 -> "You owe"; else -> "You're all settled up" },
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (cents != 0L) {
                MoneyText(kotlin.math.abs(myNet), currencySymbol, style = MonoHero,
                    color = if (cents > 0) fs.income.color else fs.expense.color)
            }
            if (owedToYou > 0.005 || youOwe > 0.005) {
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Only the non-zero sides — "You owe ₹0.00" is noise.
                    if (owedToYou > 0.005) TonePill("Owed to you ${formatCurrency(owedToYou, currencySymbol)}", fs.income,
                        icon = Icons.Outlined.ArrowDownward, textStyle = MonoCaption.copy(fontWeight = FontWeight.SemiBold))
                    if (youOwe > 0.005) TonePill("You owe ${formatCurrency(youOwe, currencySymbol)}", fs.expense,
                        icon = Icons.Outlined.ArrowUpward, textStyle = MonoCaption.copy(fontWeight = FontWeight.SemiBold))
                }
            }
        } else {
            SectionLabel("Across all groups")
            Spacer(Modifier.height(6.dp))
            Text("Total spent", style = MaterialTheme.typography.headlineSmall)
            MoneyText(totalExpense, currencySymbol, style = MonoHero)
        }

        Spacer(Modifier.height(16.dp))
        Hairline()
        Spacer(Modifier.height(12.dp))
        val stats = buildList {
            add(Triple("$groupCount", if (groupCount == 1) "Group" else "Groups", null))
            if (myNet != null) add(Triple(formatCompact(totalExpense, currencySymbol), "Total spent", null))
            add(Triple(
                if (totalPending < 0.005) "None" else formatCompact(totalPending, currencySymbol),
                "Pending",
                fs.pending.takeIf { totalPending >= 0.005 }
            ))
        }
        if (LocalDensity.current.fontScale >= 1.3f) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                stats.forEach { (v, l, t) -> HeroStat(v, l, t) }
            }
        } else {
            Row(Modifier.fillMaxWidth()) {
                stats.forEach { (v, l, t) -> HeroStat(v, l, t, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun HeroStat(value: String, label: String, tone: ToneSet?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = MonoAmount, color = tone?.color ?: MaterialTheme.colorScheme.onSurface, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupCard(
    group: Group,
    total: Double,
    pending: Double,
    settled: Double,
    members: List<Member>,
    /** The user's settle-up balance in this group (+ owed, − owes); null when they aren't a member. */
    myBalance: Double?,
    currencySymbol: String,
    onClick: () -> Unit
) {
    val fs = MaterialTheme.fs
    val hasExpenses = total > 0.01
    // Settled % is only meaningful once there have been expenses and some debt exists.
    val totalDebt  = settled + pending
    val settledPct = if (totalDebt > 0.01) (settled / totalDebt * 100).toInt() else if (hasExpenses) 100 else 0
    val allSettled = hasExpenses && pending < 0.01

    FsCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Column(Modifier.padding(Space.md), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // ── Badge | name + description | your balance ─────────────────────
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // The emoji is the group's own (user-chosen) badge, not a UI icon.
                Box(
                    Modifier.size(48.dp).clip(ShapeDefault).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) { Text(group.emoji, fontSize = 22.sp) }

                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(group.name, style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (group.description.isNotBlank()) {
                        Text(group.description, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    if (myBalance != null && hasExpenses) {
                        val cents = myBalance.toCents()
                        val tone = fs.toneFor(myBalance)
                        Text(
                            if (cents == 0L) "Settled" else formatCurrency(kotlin.math.abs(myBalance), currencySymbol),
                            style = MonoAmount, color = tone?.color ?: MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            when { cents > 0 -> "you're owed"; cents < 0 -> "you owe"; else -> "you're square" },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (hasExpenses) {
                        Text(formatCompact(total, currencySymbol), style = MonoAmount)
                        Text("spent", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // ── Avatars + member count | pending status ───────────────────────
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val shown = members.take(4)
                    shown.forEach { MemberAvatar(it.name, it.avatarColor, size = 26.dp) }
                    if (members.size > shown.size) {
                        Box(
                            Modifier.size(26.dp).clip(ShapeFull).background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("+${members.size - shown.size}", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    CountPill("${members.size} ${if (members.size == 1) "member" else "members"}")
                }
                when {
                    !hasExpenses -> TonePill("No expenses", null)
                    allSettled -> TonePill("All settled", fs.income, icon = Icons.Outlined.CheckCircle)
                    else -> TonePill("${formatCompact(pending, currencySymbol)} pending", fs.pending,
                        icon = Icons.Outlined.Schedule)
                }
            }

            // ── Settled progress (only for groups with expenses) ──────────────
            if (hasExpenses) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { (settledPct / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(ShapeFull),
                        color = fs.income.color,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        gapSize = 0.dp,
                        drawStopIndicator = {}
                    )
                    Row(Modifier.fillMaxWidth()) {
                        Text("${formatCurrency(total, currencySymbol)} spent", style = MonoCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Text("$settledPct% settled", style = MonoCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/**
 * Compact amount for tight spots: ₹950, ₹3.2k, ₹1.2L (Indian lakh for ₹/₨) or $1.2M.
 * Locale-independent ("." always). Full amounts use [formatCurrency].
 */
private fun formatCompact(amount: Double, symbol: String): String {
    fun one(v: Double) = BigDecimal.valueOf(v).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    val indian = symbol == "₹" || symbol == "₨"
    val a = kotlin.math.abs(amount)
    val sign = if (amount < -0.005) com.splitexpense.data.model.MINUS_SIGN else ""
    return sign + symbol + when {
        indian && a >= 1_00_00_000 -> one(a / 1_00_00_000) + "Cr"
        indian && a >= 1_00_000 -> one(a / 1_00_000) + "L"
        !indian && a >= 1_000_000 -> one(a / 1_000_000) + "M"
        a >= 1_000 -> one(a / 1_000) + "k"
        else -> BigDecimal.valueOf(a).setScale(0, RoundingMode.HALF_UP).toPlainString()
    }
}

@Composable
private fun CreateGroupDialog(onDismiss: () -> Unit, onCreate: (String, String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var desc by rememberSaveable { mutableStateOf("") }
    var selectedEmoji by rememberSaveable { mutableStateOf("💰") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Group name *") },
                    singleLine = true, shape = ShapeDefault, colors = fsFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = desc, onValueChange = { desc = it },
                    label = { Text("Description") },
                    singleLine = true, shape = ShapeDefault, colors = fsFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                FieldLabel("Badge")
                EmojiGrid(selected = selectedEmoji, onSelect = { selectedEmoji = it })
            }
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onCreate(name.trim(), desc.trim(), selectedEmoji) },
                enabled = name.isNotBlank()
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurrencySelector(selected: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val option = SUPPORTED_CURRENCIES.find { it.code == selected } ?: SUPPORTED_CURRENCIES.first()

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = "${option.symbol}  ${option.code} — ${option.label}",
            onValueChange = {},
            readOnly = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            shape = ShapeDefault,
            colors = fsFieldColors(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SUPPORTED_CURRENCIES.forEach { c ->
                DropdownMenuItem(
                    text = { Text("${c.symbol}  ${c.code} — ${c.label}") },
                    onClick = { onSelect(c.code); expanded = false },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
        }
    }
}

/**
 * App-wide currency picker. There is deliberately no per-group equivalent — currency is a single
 * AppSettingsManager setting shared by every group, which keeps cross-group totals meaningful.
 */
@Composable
private fun CurrencyPickerDialog(currentCode: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var selected by rememberSaveable(currentCode) { mutableStateOf(currentCode) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Payments, contentDescription = null) },
        title = { Text("App currency") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Applies to every group — totals, charts and PDF exports. Amounts are relabelled, not converted.",
                    style = MaterialTheme.typography.bodyMedium)
                CurrencySelector(selected = selected, onSelect = { selected = it })
            }
        },
        confirmButton = { Button(onClick = { onSave(selected) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun EmojiGrid(selected: String, onSelect: (String) -> Unit) {
    // 4 per row so each tile can be a full 48 dp touch target inside the dialog.
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        groupEmojis.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { emoji ->
                    val isSelected = emoji == selected
                    Box(
                        Modifier
                            .size(52.dp)
                            .clip(ShapeDefault)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                            .then(if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, ShapeDefault) else Modifier)
                            .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(emoji) },
                        contentAlignment = Alignment.Center
                    ) { Text(emoji, fontSize = 22.sp) }
                }
            }
        }
    }
}

// ── "You" ─────────────────────────────────────────────────────────────────────

/** Shown on Home until the user sets their name — without it nothing can say "you owe". */
@Composable
private fun NamePromptCard(onSetName: () -> Unit) {
    FsCard(Modifier.fillMaxWidth(), onClick = onSetName, color = MaterialTheme.colorScheme.primaryContainer, border = false) {
        Row(
            Modifier.padding(Space.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Outlined.AccountCircle, contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(28.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Which member are you?", style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("Set your name to see what you owe and are owed in every group.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text("Set", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

/**
 * Sets the user's app-wide name. Shows live how many groups it matches a member in (names match
 * ignoring case and spaces), and offers the member names already in their groups as one-tap picks.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MyNameDialog(
    currentName: String,
    groupMembers: Map<String, List<Member>>,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf(currentName) }
    val groupsWithMembers = groupMembers.values.filter { it.isNotEmpty() }
    val matched = groupsWithMembers.count { findMe(it, name) != null }
    // Distinct names across groups, most common first — usually "you" is in the most groups.
    val suggestions = remember(groupMembers) {
        groupMembers.values.flatten()
            .groupBy { normaliseName(it.name) }
            .values.sortedByDescending { it.size }
            .map { it.first().name.trim() }
            .take(8)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon  = { Icon(Icons.Outlined.Person, contentDescription = null) },
        title = { Text("Your name") },
        text  = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Use the name you were added as in your groups. FairShare matches it to a member in each group to show what you owe.",
                    style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Your name") },
                    shape = ShapeDefault, colors = fsFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (name.isNotBlank() && groupsWithMembers.isNotEmpty()) {
                    val tone = if (matched == 0) MaterialTheme.fs.pending else MaterialTheme.fs.income
                    Text(
                        if (matched == 0) "No member called “${name.trim()}” in any group yet."
                        else "Found in $matched of ${groupsWithMembers.size} ${if (groupsWithMembers.size == 1) "group" else "groups"}.",
                        style = MaterialTheme.typography.bodySmall, color = tone.color
                    )
                }
                if (suggestions.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        suggestions.forEach { s ->
                            FilterChip(
                                selected = normaliseName(s) == normaliseName(name),
                                onClick = { name = s },
                                label = { Text(s) },
                                shape = ShapeFull
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(name) }) {
                Text(if (name.isBlank() && currentName.isNotBlank()) "Clear" else "Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
