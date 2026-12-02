package com.splitexpense.ui.screens.group

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.splitexpense.data.db.entity.Expense
import com.splitexpense.data.db.entity.ExpenseSplit
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.db.entity.Settlement
import com.splitexpense.data.model.DebtTransaction
import com.splitexpense.data.model.MemberBalance
import com.splitexpense.data.model.centsToAmount
import com.splitexpense.data.model.formatPercent
import com.splitexpense.data.model.parseAmount
import com.splitexpense.data.model.sanitizeDecimalInput
import com.splitexpense.data.model.toAmountInput
import com.splitexpense.data.model.toCents
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.*
import com.splitexpense.util.formatCurrency
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun BalancesTab(
    debts: List<DebtTransaction>,
    expenses: List<Expense>,
    members: List<Member>,
    balances: List<MemberBalance>,
    accountBalances: List<MemberBalance>,
    settlements: List<Settlement>,
    splitsByExpenseId: Map<String, List<ExpenseSplit>>,
    currencySymbol: String,
    /** Member ids covered by the user's settle-up balance (their linked account's, if linked); empty = no "you". */
    meIds: Set<String>,
    pluralIds: Set<String>,
    onRecordPayment: (fromId: String, fromName: String, toId: String, toName: String, amount: Double, date: Long) -> Unit,
    onUndoSettle: (Settlement) -> Unit
) {
    // Payment sheet: null = closed, "" = blank "Record a payment", "from_to" = pre-filled from that
    // suggested debt. A saveable key (not the debt itself) so the sheet survives rotation.
    var paymentKey by rememberSaveable { mutableStateOf<String?>(null) }
    val paymentDebt = debts.find { "${it.fromId}_${it.toId}" == paymentKey }
    // The user's own debts first — that's what they open this tab for.
    val sortedDebts = remember(debts, meIds) { debts.sortedByDescending { it.fromId in meIds || it.toId in meIds } }
    var undoSettlementId by rememberSaveable { mutableStateOf<String?>(null) }
    val undoTarget = settlements.find { it.id == undoSettlementId }
    val partyById = remember(accountBalances) { accountBalances.associateBy { it.memberId } }
    // memberId → linked account name, for members that settle as part of an account.
    val accountNameByMember = remember(accountBalances) {
        accountBalances.filter { it.memberIds.size > 1 }.flatMap { b -> b.memberIds.map { it to b.memberName } }.toMap()
    }
    // Per-member total paid, highest first.
    val (memberSpend, totalSpent, maxSpend) = remember(expenses, members) {
        val spend = members
            .map { m -> m to expenses.filter { it.paidById == m.id }.sumOf { it.amount } }
            .sortedByDescending { it.second }
        Triple(spend, expenses.sumOf { it.amount }, spend.maxOfOrNull { it.second }?.coerceAtLeast(1.0) ?: 1.0)
    }
    // Per-member cost breakdown from ExpenseSplit amounts — correct regardless of settlements. Do NOT
    // derive it from `paid - netBalance`: netBalance includes settlements (same invariant as the PDF's
    // "Share" column — see PdfExporter / CLAUDE.md).
    val expenseDescById = remember(expenses) { expenses.associateBy({ it.id }, { it.description }) }
    val memberBreakdown = remember(splitsByExpenseId, expenseDescById) {
        val map = mutableMapOf<String, MutableList<Pair<String, Double>>>()
        splitsByExpenseId.forEach { (expenseId, splitList) ->
            val desc = expenseDescById[expenseId] ?: "Unknown"
            splitList.forEach { split -> map.getOrPut(split.memberId) { mutableListOf() }.add(desc to split.amount) }
        }
        map
    }
    val memberTotalSpend = remember(memberSpend, memberBreakdown) {
        memberSpend.map { (member, paid) ->
            Triple(member, paid, memberBreakdown[member.id]?.sumOf { it.second } ?: 0.0)
        }.sortedByDescending { it.third }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = Space.page, end = Space.page, top = Space.sm, bottom = Space.xl),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
        modifier = Modifier.fillMaxSize()
    ) {
        // Order: what to do (settle up, payment history) first; the analysis after.
        item(key = "settle_header") {
            SectionLabel("Settle up", trailing = {
                if (debts.isNotEmpty()) CountPill("${debts.size} ${if (debts.size == 1) "payment" else "payments"}")
            })
        }
        if (accountBalances.size >= 2) {
            item(key = "record") {
                OutlinedPillButton("Record a payment", { paymentKey = "" }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Add)
            }
        }
        if (debts.isEmpty()) {
            item(key = "all_settled") {
                FsCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(Space.md), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(44.dp).clip(ShapeDefault).background(MaterialTheme.fs.income.container),
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.TaskAlt, contentDescription = null, tint = MaterialTheme.fs.income.onContainer)
                        }
                        Column {
                            Text("All settled up!", style = MaterialTheme.typography.titleSmall)
                            Text("No outstanding payments.", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        } else {
            items(sortedDebts, key = { "${it.fromId}_${it.toId}" }) { debt ->
                DebtRow(
                    debt = debt,
                    from = partyById[debt.fromId],
                    to = partyById[debt.toId],
                    meIds = meIds,
                    pluralIds = pluralIds,
                    currencySymbol = currencySymbol,
                    onSettle = { paymentKey = "${debt.fromId}_${debt.toId}" }
                )
            }
        }

        if (settlements.isNotEmpty()) {
            item(key = "settled_header") {
                SectionLabel("Settled", Modifier.padding(top = Space.md), trailing = { CountPill("${settlements.size}") })
            }
            items(settlements, key = { it.id }) { settlement ->
                SettledRow(settlement, currencySymbol, settlement.fromId in meIds, settlement.toId in meIds) {
                    undoSettlementId = settlement.id
                }
            }
        }

        if (memberTotalSpend.isNotEmpty() && totalSpent > 0.01) {
            item(key = "total_spend_header") {
                Column(Modifier.padding(top = Space.md)) {
                    SectionLabel("Total spend")
                    Text("Each person's share of the group's expenses, whatever's been settled.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(memberTotalSpend, key = { "ts_${it.first.id}" }) { (member, paid, effectiveCost) ->
                TotalSpendRow(
                    member        = member,
                    totalPaid     = paid,
                    effectiveCost = effectiveCost,
                    netBalance    = balances.find { it.memberId == member.id }?.netBalance ?: 0.0,
                    breakdown     = memberBreakdown[member.id]?.sortedByDescending { it.second } ?: emptyList(),
                    currencySymbol = currencySymbol,
                    accountName   = accountNameByMember[member.id]
                )
            }
        }

        if (memberSpend.isNotEmpty() && totalSpent > 0.01) {
            item(key = "spend_header") { SectionLabel("Who paid what", Modifier.padding(top = Space.md)) }
            item(key = "spend_card") {
                FsCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(Space.md), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        memberSpend.forEach { (member, spent) ->
                            WhoPaidRow(member, spent, totalSpent, maxSpend, currencySymbol)
                        }
                    }
                }
            }
        }
    }

    if (paymentKey != null && (paymentKey == "" || paymentDebt != null) && accountBalances.size >= 2) {
        PaymentSheet(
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
            SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(settlement.date))
        }
        DestructiveDialog(
            title = "Remove this payment?",
            text = "${settlement.fromName} paid ${settlement.toName} ${formatCurrency(settlement.amount, currencySymbol)} on $date.\n" +
                "Removing it puts the amount back as owed.",
            confirm = "Remove",
            dismiss = "Keep",
            onConfirm = { onUndoSettle(settlement); undoSettlementId = null },
            onDismiss = { undoSettlementId = null }
        )
    }
}

@Composable
private fun DebtRow(
    debt: DebtTransaction,
    from: MemberBalance?,
    to: MemberBalance?,
    meIds: Set<String>,
    pluralIds: Set<String>,
    currencySymbol: String,
    onSettle: () -> Unit
) {
    val fs = MaterialTheme.fs
    val amountColor = when {
        debt.fromId in meIds -> fs.expense.color
        debt.toId in meIds -> fs.income.color
        else -> MaterialTheme.colorScheme.onSurface
    }
    FsCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                MemberAvatar(debt.fromName, from?.avatarColor ?: 0xFF78909CL, size = 32.dp)
                Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                MemberAvatar(debt.toName, to?.avatarColor ?: 0xFF78909CL, size = 32.dp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(owesPhrase(debt.fromId, debt.fromName, debt.toId, debt.toName, meIds, pluralIds),
                    style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(formatCurrency(debt.amount, currencySymbol), style = MonoAmount, color = amountColor)
            }
            FilledTonalButton(
                onClick = onSettle,
                shape = ShapeFull,
                modifier = Modifier.heightIn(min = MinTouchTarget),
                contentPadding = PaddingValues(horizontal = 16.dp)
            ) { Text("Settle", style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
private fun SettledRow(settlement: Settlement, currencySymbol: String, fromIsMe: Boolean, toIsMe: Boolean, onUndo: () -> Unit) {
    val fmt = remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }
    val income = MaterialTheme.fs.income
    FsCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(36.dp).clip(ShapeFull).background(income.container), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Check, contentDescription = null, tint = income.onContainer, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("${if (fromIsMe) "You" else settlement.fromName} paid ${if (toIsMe) "you" else settlement.toName}",
                    style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${formatCurrency(settlement.amount, currencySymbol)} · ${fmt.format(Date(settlement.date))}",
                    style = MonoCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onUndo, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Icon(Icons.Outlined.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Undo")
            }
        }
    }
}

@Composable
private fun TotalSpendRow(
    member: Member,
    totalPaid: Double,
    effectiveCost: Double,
    netBalance: Double,
    breakdown: List<Pair<String, Double>>,
    currencySymbol: String,
    /** Non-null when this member settles as part of a linked account. */
    accountName: String? = null
) {
    var expanded by rememberSaveable(member.id) { mutableStateOf(false) }
    // e.g. "Paid ₹1,000 − gets back ₹300" or "Paid ₹200 + owes ₹500". Linked members' individual
    // nets are misleading (settlements land on the representative), so they name the account instead.
    val paid = formatCurrency(totalPaid, currencySymbol)
    val formula = when {
        accountName != null -> "Paid $paid · part of $accountName"
        netBalance > 0.01 -> "Paid $paid − gets back ${formatCurrency(netBalance, currencySymbol)}"
        netBalance < -0.01 -> "Paid $paid + owes ${formatCurrency(-netBalance, currencySymbol)}"
        else -> "Paid $paid"
    }
    FsCard(Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (breakdown.isNotEmpty()) Modifier
                            .clickable(onClickLabel = if (expanded) "Hide breakdown" else "Show breakdown", role = Role.Button) {
                                expanded = !expanded
                            }
                            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                        else Modifier
                    )
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MemberAvatar(member.name, member.avatarColor, size = 36.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    // Row 1: name + the (amber) share, so the formula below gets the full width.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(member.name, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(formatCurrency(effectiveCost, currencySymbol), style = MonoAmount, color = MaterialTheme.fs.pending.color)
                    }
                    Text(formula, style = MonoCaption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (breakdown.isNotEmpty()) {
                    Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            AnimatedVisibility(
                visible = expanded && breakdown.isNotEmpty(),
                enter = expandVertically(tween(Motion.QUICK_MS, easing = Motion.quick)),
                exit = shrinkVertically(tween(Motion.QUICK_MS, easing = Motion.quick))
            ) {
                Column {
                    Hairline(Modifier.padding(horizontal = 12.dp))
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        breakdown.forEach { (description, amount) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(description, style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text(formatCurrency(amount, currencySymbol), style = MonoCaption)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WhoPaidRow(member: Member, spent: Double, total: Double, maxSpend: Double, currencySymbol: String) {
    val fraction = (spent / maxSpend).coerceIn(0.0, 1.0).toFloat()
    val pct = if (total > 0) spent / total * 100 else 0.0
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MemberAvatar(member.name, member.avatarColor, size = 32.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(member.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(formatCurrency(spent, currencySymbol), style = MonoAmount)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.weight(1f).height(6.dp).clip(ShapeFull),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    gapSize = 0.dp,
                    drawStopIndicator = {}
                )
                Text(formatPercent(Math.round(pct).toDouble()), style = MonoCaption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.widthIn(min = 36.dp))
            }
        }
    }
}

// ── Settle up / record a payment sheet ────────────────────────────────────────

/**
 * Records a payment between two settle-up [parties] (solo members, or a linked account as one
 * party). With [suggested] it's "Settle up", pre-filled with that debt — the amount stays editable
 * (with a Full chip), so partial payments work; blank, it's "Record a payment" (payer defaults to you).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PaymentSheet(
    parties: List<MemberBalance>,
    meIds: Set<String>,
    suggested: DebtTransaction?,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onRecord: (from: MemberBalance, to: MemberBalance, amount: Double, date: Long) -> Unit
) {
    val fs = MaterialTheme.fs
    val mine = parties.firstOrNull { p -> p.memberIds.any { it in meIds } }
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
    val owedCents = suggested?.amount?.toCents()
    val isSuggestedPair = suggested != null && fromId == suggested.fromId && toId == suggested.toId

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = Motion.SCRIM_ALPHA),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.lg)
                .padding(bottom = Space.lg)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(Space.md)
        ) {
            Text(if (suggested != null) "Settle up" else "Record a payment", style = MaterialTheme.typography.headlineSmall)

            // Payer → receiver
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PartyDropdown("Paid by", parties, fromId, ::label, { fromId = it }, Modifier.weight(1f))
                Box(Modifier.height(56.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = "to",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                PartyDropdown("Paid to", parties, toId, ::label, { toId = it }, Modifier.weight(1f))
            }

            Column {
                FieldLabel("Amount")
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { v -> sanitizeDecimalInput(v)?.let { amountText = it } },
                    prefix = { Text(currencySymbol, style = MonoHero.copy(fontSize = MonoHero.fontSize * 0.8f)) },
                    placeholder = { Text("0.00", style = MonoHero.copy(fontSize = MonoHero.fontSize * 0.8f)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    textStyle = MonoHero.copy(fontSize = MonoHero.fontSize * 0.8f, color = MaterialTheme.colorScheme.onSurface),
                    shape = ShapeMd,
                    colors = fsFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (suggested != null && owedCents != null) {
                    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(
                            onClick = { amountText = suggested.amount.toAmountInput() },
                            label = { Text("Full ${formatCurrency(suggested.amount, currencySymbol)}", style = MonoCaption) },
                            leadingIcon = { Icon(Icons.Outlined.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            shape = ShapeFull
                        )
                    }
                }
            }

            when {
                samePerson -> MessageBanner("Pick two different people.", fs.expense, Icons.Outlined.ErrorOutline)
                isSuggestedPair && owedCents != null && amountCents in 1 until owedCents -> MessageBanner(
                    "Partial payment — ${formatCurrency((owedCents - amountCents).centsToAmount(), currencySymbol)} will still be owed.",
                    fs.pending, Icons.Outlined.Info
                )
                isSuggestedPair && owedCents != null && amountCents > owedCents -> MessageBanner(
                    "That's ${formatCurrency((amountCents - owedCents).centsToAmount(), currencySymbol)} more than owed — the extra will be owed back.",
                    fs.pending, Icons.Outlined.WarningAmber
                )
            }

            ExpenseDateField(date = date, onDateChange = { date = it })

            PrimaryPillButton(
                "Record payment",
                onClick = { if (from != null && to != null) onRecord(from, to, amountCents.centsToAmount(), date) },
                enabled = valid,
                icon = Icons.Outlined.Check,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PartyDropdown(
    label: String,
    parties: List<MemberBalance>,
    selectedId: String,
    nameOf: (MemberBalance) -> String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = parties.find { it.memberId == selectedId }
    Column(modifier) {
        FieldLabel(label)
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = selected?.let(nameOf) ?: "",
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                leadingIcon = selected?.let { s -> { MemberAvatar(s.memberName, s.avatarColor, size = 24.dp) } },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                shape = ShapeDefault,
                colors = fsFieldColors(),
                textStyle = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                parties.forEach { p ->
                    DropdownMenuItem(
                        text = { Text(nameOf(p)) },
                        leadingIcon = { MemberAvatar(p.memberName, p.avatarColor, size = 28.dp) },
                        onClick = { onSelect(p.memberId); expanded = false },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                    )
                }
            }
        }
    }
}
