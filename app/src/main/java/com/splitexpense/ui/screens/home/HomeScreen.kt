package com.splitexpense.ui.screens.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.splitexpense.data.db.entity.Group
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.model.findMe
import com.splitexpense.data.model.formatMoney
import com.splitexpense.data.model.formatMoneyCompact
import com.splitexpense.data.model.toCents
import com.splitexpense.ui.components.*
import com.splitexpense.ui.screens.settings.YourNameSheet
import com.splitexpense.ui.screens.settings.memberNameSuggestions
import com.splitexpense.ui.theme.*
import kotlin.math.abs

/** Group badges offered when creating a group (A5), 6 × 2. */
val groupEmojis = listOf("🏖️", "🏠", "🍕", "🎸", "✈️", "🎉", "🛒", "🍻", "⚽", "🎓", "💼", "🚗")

@Composable
fun HomeScreen(
    onGroupClick: (String) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var searching by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showCreateSheet by rememberSaveable { mutableStateOf(false) }
    var showNameSheet by rememberSaveable { mutableStateOf(false) }

    fun closeSearch() { searching = false; searchQuery = "" }
    BackHandler(enabled = searching) { closeSearch() }

    // Search matches group name, description or any member's name.
    val query = searchQuery.trim()
    val filtered = if (!searching || query.isEmpty()) state.groups else state.groups.filter { g ->
        g.name.contains(query, ignoreCase = true) ||
            g.description.contains(query, ignoreCase = true) ||
            state.groupMembers[g.id].orEmpty().any { it.name.contains(query, ignoreCase = true) }
    }
    val listState = rememberLazyListState()
    // The extended FAB shrinks to a circle once the list is scrolled.
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    // Personal views need the user's name to match a member somewhere (A2); otherwise A4.
    val personal = state.groupMyBalances.isNotEmpty()
    val p = MaterialTheme.palette

    Scaffold(
        containerColor = p.bg,
        topBar = {
            if (searching) {
                SearchBar(query = searchQuery, onQueryChange = { searchQuery = it }, onClose = ::closeSearch)
            } else {
                HomeAppBar(onSearch = { searching = true }, onSettings = onOpenSettings)
            }
        },
        floatingActionButton = {
            if (!searching) {
                FairExtendedFab("New group", Lucide.Plus, onClick = { showCreateSheet = true }, expanded = fabExpanded)
            }
        }
    ) { padding ->
        // The splash already waited for the database, so the first emission is a frame away:
        // show the empty page rather than flashing a spinner.
        if (state.isLoading) return@Scaffold
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = Space.page, end = Space.page,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + Space.fabClearance
            ),
            verticalArrangement = Arrangement.spacedBy(Space.cardGap),
            modifier = Modifier.fillMaxSize()
        ) {
            if (!searching && state.groups.isNotEmpty()) {
                item(key = "summary") {
                    // Currency is app-wide, so summing across groups is safe.
                    SummaryCard(
                        groupCount = state.groups.size,
                        totalSpent = state.groupTotals.values.sum(),
                        totalPending = state.groupPendingAmounts.values.sum(),
                        symbol = state.currencySymbol,
                        myNet = state.myNetTotal.takeIf { personal },
                        owedToYou = state.myOwedTotal,
                        youOwe = state.myOweTotal,
                    )
                }
                if (state.myName.isBlank()) {
                    item(key = "name-prompt") {
                        NameBanner(
                            suggestions = memberNameSuggestions(state.groupMembers),
                            onPick = { viewModel.setMyName(it) },
                            onTypeName = { showNameSheet = true }
                        )
                    }
                }
            }

            when {
                state.groups.isEmpty() -> item(key = "empty") {
                    FairEmptyState(
                        icon = Lucide.Users,
                        title = "No groups yet",
                        body = "Create a group for a trip, your flat or a dinner out, then add the people you split with.",
                        action = { PillButton("New group", { showCreateSheet = true }, icon = Lucide.Plus, size = PillSize.Medium) }
                    )
                }
                searching && query.isNotEmpty() && filtered.isEmpty() -> item(key = "no-match") {
                    FairEmptyState(
                        icon = Lucide.Search,
                        title = "No matches",
                        body = "Nothing matches “$query”. Try a group or member name.",
                        action = { PillButton("Clear search", { searchQuery = "" }, style = PillStyle.Outlined, size = PillSize.Medium) }
                    )
                }
                else -> {
                    item(key = "header") {
                        if (searching) {
                            Text(
                                "${filtered.size} of ${state.groups.size} ${if (state.groups.size == 1) "group" else "groups"}",
                                style = MaterialTheme.typography.bodySmall, color = p.ink2,
                                modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 0.dp)
                            )
                        } else {
                            SectionHeader(
                                "Active groups",
                                trailing = "${filtered.size} ${if (filtered.size == 1) "group" else "groups"}",
                                modifier = Modifier.padding(top = 0.dp)
                            )
                        }
                    }
                    items(filtered, key = { it.id }) { group ->
                        val members = state.groupMembers[group.id].orEmpty()
                        GroupCard(
                            group = group,
                            total = state.groupTotals[group.id] ?: 0.0,
                            pending = state.groupPendingAmounts[group.id] ?: 0.0,
                            settled = state.groupSettledAmounts[group.id] ?: 0.0,
                            members = members,
                            meId = findMe(members, state.myName)?.id,
                            myBalance = state.groupMyBalances[group.id],
                            personal = personal,
                            symbol = state.currencySymbol,
                            highlight = if (searching) query else "",
                            // A3: search results drop the avatar row unless a member's name is what matched.
                            showMembers = !searching || query.isEmpty() ||
                                (!group.name.contains(query, true) && !group.description.contains(query, true)),
                            onClick = { onGroupClick(group.id) }
                        )
                    }
                    if (searching && query.isNotEmpty()) {
                        item(key = "search-hint") {
                            Text(
                                "Matches group names, descriptions and members.",
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp), color = p.ink2,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateSheet) {
        CreateGroupSheet(
            onDismiss = { showCreateSheet = false },
            onCreate = { name, desc, emoji ->
                viewModel.createGroup(name, desc, emoji)
                showCreateSheet = false
            }
        )
    }
    if (showNameSheet) {
        YourNameSheet(
            currentName = state.myName,
            groupMembers = state.groupMembers,
            onSave = { viewModel.setMyName(it); showNameSheet = false },
            onDismiss = { showNameSheet = false }
        )
    }
}

// ── App bar & search ───────────────────────────────────────────────────────────────────────────

/** 64 dp: "Fair**Share**" wordmark (22/800, "Share" in accent), search and settings icon buttons. */
@Composable
private fun HomeAppBar(onSearch: () -> Unit, onSettings: () -> Unit) {
    val p = MaterialTheme.palette
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .heightIn(min = 64.dp)
            .padding(start = 20.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            buildAnnotatedString {
                append("Fair")
                withStyle(SpanStyle(color = p.accent)) { append("Share") }
            },
            style = MaterialTheme.typography.headlineMedium,
            color = p.ink,
            modifier = Modifier.weight(1f).semantics { heading(); contentDescription = "FairShare" }
        )
        IconButton(onClick = onSearch) { Icon(Lucide.Search, contentDescription = "Search groups", tint = p.ink) }
        IconButton(onClick = onSettings) { Icon(Lucide.Settings2, contentDescription = "Settings", tint = p.ink) }
    }
}

/** A3: 56 dp `field` pill with back, the query (17 sp) and clear. Opens focused. */
@Composable
private fun SearchBar(query: String, onQueryChange: (String) -> Unit, onClose: () -> Unit) {
    val p = MaterialTheme.palette
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .heightIn(min = 56.dp)
            .clip(ShapeFull)
            .background(p.field)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        IconButton(onClick = onClose) { Icon(Lucide.ArrowLeft, contentDescription = "Close search", tint = p.ink) }
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, color = p.ink),
            cursorBrush = SolidColor(p.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text("Search groups or members", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
                            color = p.ink2, maxLines = 1)
                    }
                    inner()
                }
            },
            modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Search groups or members" }
        )
        if (query.isNotEmpty()) {
            IconButton(onClick = { onQueryChange("") }) { Icon(Lucide.X, contentDescription = "Clear search", tint = p.ink) }
        } else {
            Spacer(Modifier.width(48.dp))
        }
    }
}

// ── Summary ────────────────────────────────────────────────────────────────────────────────────

/**
 * A2: "You're owed / You owe" + the net (40/800, owed / owe colour) and Groups · Total · Pending
 * tiles. A4 (no name matched): "Pending across groups" in amber and Groups · Total.
 */
@Composable
private fun SummaryCard(
    groupCount: Int,
    totalSpent: Double,
    totalPending: Double,
    symbol: String,
    myNet: Double?,
    owedToYou: Double,
    youOwe: Double,
) {
    val p = MaterialTheme.palette
    val m = MaterialTheme.money
    FairCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp)) {
        if (myNet != null) {
            val cents = myNet.toCents()
            Text(
                when { cents > 0 -> "You're owed"; cents < 0 -> "You owe"; else -> "You're all settled up" },
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = p.ink2
            )
            Text(
                formatMoney(abs(myNet), symbol),
                style = MaterialTheme.typography.displayLarge,
                color = when { cents > 0 -> m.owed; cents < 0 -> m.owe; else -> p.ink },
                maxLines = 1
            )
            // When you're owed in one group and owe in another, the net hides both sides.
            if (owedToYou > 0.005 && youOwe > 0.005) {
                Text(
                    "${formatMoney(owedToYou, symbol)} owed to you · ${formatMoney(youOwe, symbol)} you owe",
                    style = MaterialTheme.typography.bodySmall, color = p.ink2,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        } else {
            Text("Pending across groups", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = p.ink2)
            Text(
                formatMoneyCompact(totalPending, symbol),
                style = MaterialTheme.typography.displayLarge,
                color = if (totalPending >= 0.005) m.pending else p.ink,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("$groupCount", if (groupCount == 1) "Group" else "Groups", Modifier.weight(1f).fillMaxHeight())
            StatTile(formatMoneyCompact(totalSpent, symbol), "Total", Modifier.weight(1f).fillMaxHeight())
            if (myNet != null) {
                StatTile(formatMoneyCompact(totalPending, symbol), "Pending", Modifier.weight(1f).fillMaxHeight(),
                    pending = totalPending >= 0.005)
            }
        }
    }
}

/** A4: ink card "Which member are you?" with member-name chips; tapping one sets the name. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NameBanner(suggestions: List<String>, onPick: (String) -> Unit, onTypeName: () -> Unit) {
    val p = MaterialTheme.palette
    Column(
        Modifier.fillMaxWidth().clip(ShapeCard).background(p.action).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Which member are you?", style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
            color = p.onAction, modifier = Modifier.semantics { heading() })
        Text(
            "Pick your name to see what you owe and what you're owed in every group.",
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp), color = p.onAction.copy(alpha = 0.85f)
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            suggestions.forEach { name -> BannerChip(name) { onPick(name) } }
            if (suggestions.isEmpty()) BannerChip("Type your name", onTypeName)
        }
    }
}

@Composable
private fun BannerChip(text: String, onClick: () -> Unit) {
    val p = MaterialTheme.palette
    Box(
        Modifier
            .heightIn(min = MinTouchTarget)
            .clip(ShapeFull)
            .selectable(selected = false, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = p.onAction,
            modifier = Modifier
                .clip(ShapeFull)
                .background(p.onAction.copy(alpha = 0.14f))
                .heightIn(min = 34.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

// ── Group card ─────────────────────────────────────────────────────────────────────────────────

/**
 * A2 group card. Full layout while money is outstanding: badge, name, description and your amount
 * ("you're owed" / "you owe"), then avatars + "N members · ₹X spent", then the settled bar, "%
 * settled" and the amber pending chip. Compact one-row layout for groups with no expenses, groups
 * that are all settled, and — without a matched name (A4) — every group.
 */
@Composable
private fun GroupCard(
    group: Group,
    total: Double,
    pending: Double,
    settled: Double,
    members: List<Member>,
    meId: String?,
    myBalance: Double?,
    personal: Boolean,
    symbol: String,
    highlight: String,
    showMembers: Boolean,
    onClick: () -> Unit,
) {
    val p = MaterialTheme.palette
    val m = MaterialTheme.money
    val hasExpenses = total > 0.01
    // Settled % is only meaningful once there have been expenses and some debt exists.
    val totalDebt = settled + pending
    val settledPct = if (totalDebt > 0.01) (settled / totalDebt * 100).toInt() else if (hasExpenses) 100 else 0
    val allSettled = hasExpenses && pending < 0.01
    val membersText = "${members.size} ${if (members.size == 1) "member" else "members"}"
    val spentText = "${formatMoneyCompact(total, symbol)} spent"

    val compact = !hasExpenses || allSettled || !personal
    if (compact) {
        FairCard(Modifier.fillMaxWidth(), onClick = onClick, onClickLabel = "Open ${group.name}") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EmojiTile(group.emoji)
                Column(Modifier.weight(1f)) {
                    Text(highlighted(group.name, highlight), style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = buildList {
                        add(membersText)
                        add(if (hasExpenses) spentText else "No expenses yet")
                        if (allSettled && myBalance != null) add("you're settled up")
                    }.joinToString(" · ")
                    Text(sub, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp), color = p.ink2)
                }
                when {
                    !hasExpenses -> StatusPill("No expenses", PillTone.Neutral)
                    allSettled -> StatusPill("All settled", PillTone.Owed, icon = Lucide.Check)
                    else -> StatusPill("${formatMoneyCompact(pending, symbol)} pending", PillTone.Pending)
                }
            }
        }
        return
    }

    FairCard(
        Modifier.fillMaxWidth(), onClick = onClick, onClickLabel = "Open ${group.name}",
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            EmojiTile(group.emoji)
            Column(Modifier.weight(1f)) {
                Text(highlighted(group.name, highlight), style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (group.description.isNotBlank()) {
                    Text(highlighted(group.description, highlight), style = MaterialTheme.typography.bodySmall,
                        color = p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (myBalance != null) {
                val cents = myBalance.toCents()
                Column(horizontalAlignment = Alignment.End) {
                    if (cents != 0L) {
                        val tone = if (cents > 0) m.owed else m.owe
                        Text(formatMoney(abs(myBalance), symbol), style = MaterialTheme.typography.titleMedium, color = tone, maxLines = 1)
                        Text(if (cents > 0) "you're owed" else "you owe",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp), color = tone)
                    } else {
                        Text("you're settled up", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = p.ink2,
                            textAlign = TextAlign.End)
                    }
                }
            }
        }
        if (showMembers) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AvatarStack(members.map { it.name to (it.id == meId) })
                Text("$membersText · $spentText", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = p.ink2, modifier = Modifier.weight(1f))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FairProgressBar(settledPct / 100f, Modifier.weight(1f).semantics { contentDescription = "$settledPct% settled" })
            Text("$settledPct% settled", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = p.ink2)
            StatusPill("${formatMoneyCompact(pending, symbol)} pending", PillTone.Pending)
        }
    }
}

/** The group's own (user-chosen) emoji badge on a 44 dp `field` tile. */
@Composable
private fun EmojiTile(emoji: String, size: androidx.compose.ui.unit.Dp = 44.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.palette.actionContainer),
        contentAlignment = Alignment.Center
    ) { Text(emoji, fontSize = 22.sp) }
}

// ── A5 Create group ────────────────────────────────────────────────────────────────────────────

@Composable
private fun CreateGroupSheet(onDismiss: () -> Unit, onCreate: (String, String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var desc by rememberSaveable { mutableStateOf("") }
    var selectedEmoji by rememberSaveable { mutableStateOf(groupEmojis.first()) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    FairBottomSheet(
        onDismissRequest = onDismiss,
        title = "Create group",
        actions = {
            SheetActions(
                confirmText = "Create group",
                onConfirm = { if (name.isNotBlank()) onCreate(name.trim(), desc.trim(), selectedEmoji) },
                onCancel = onDismiss,
                confirmEnabled = name.isNotBlank(),
            )
        }
    ) {
        FieldCaption("Icon")
        EmojiGrid(selected = selectedEmoji, onSelect = { selectedEmoji = it })
        FairTextField(
            value = name, onValueChange = { name = it }, label = "Group name *",
            modifier = Modifier.focusRequester(focus),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
        )
        FairTextField(
            value = desc, onValueChange = { desc = it }, label = "Description",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        )
    }
}

/** 6 × 2 emoji tiles, 52 dp tall, 14 dp corners; selected = `card` background with a 2 dp ink ring. */
@Composable
private fun EmojiGrid(selected: String, onSelect: (String) -> Unit) {
    val p = MaterialTheme.palette
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        groupEmojis.chunked(6).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { emoji ->
                    val isSelected = emoji == selected
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .clip(shape)
                            .background(if (isSelected) p.card else p.field)
                            .then(if (isSelected) Modifier.border(2.dp, p.action, shape) else Modifier)
                            .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(emoji) },
                        contentAlignment = Alignment.Center
                    ) { Text(emoji, fontSize = 24.sp) }
                }
            }
        }
    }
}
