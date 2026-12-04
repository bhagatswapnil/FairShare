package com.splitexpense.ui.screens.group

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitexpense.data.db.entity.Expense
import com.splitexpense.data.db.entity.ExpenseSplit
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.db.entity.Settlement
import com.splitexpense.data.model.DebtTransaction
import com.splitexpense.data.model.MemberBalance
import com.splitexpense.data.model.centsToAmount
import com.splitexpense.data.model.formatMoney
import com.splitexpense.data.model.formatShare
import com.splitexpense.data.model.parseAmount
import com.splitexpense.data.model.sanitizeDecimalInput
import com.splitexpense.data.model.toAmountInput
import com.splitexpense.data.model.toCents
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saveable key for the payment sheet pre-filled from [debt]. */
internal fun paymentKeyFor(debt: DebtTransaction) = "${debt.fromId}_${debt.toId}"

/**
 * E1 / E2 — Balances: Settle up (count pill, Record a payment, debt rows with ✓ Settle), Settled
 * (payment rows with Undo → I4), Total spend (each person's share from their split amounts, with
 * the "Paid ₹X − gets back ₹Y" formula, expanding to a per-expense list ending in "Expenses X paid ›")
 * and Who paid what (tap a row → Expenses filtered by that payer).
 */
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
    /** Opens the payment sheet (hosted by GroupScreen): "" = blank, "from_to" = pre-filled from that debt. */
    onOpenPayment: (String) -> Unit,
    onUndoSettle: (Settlement) -> Unit,
    /** Jumps to the Expenses tab filtered to what this member paid. */
    onShowPaidBy: (String) -> Unit = {},
) {
    // The user's own debts first — that's what they open this tab for.
    val sortedDebts = remember(debts, meIds) { debts.sortedByDescending { it.fromId in meIds || it.toId in meIds } }
    var undoSettlementId by rememberSaveable { mutableStateOf<String?>(null) }
    val undoTarget = settlements.find { it.id == undoSettlementId }
    // memberId → linked account name, for members that settle as part of an account.
    val accountNameByMember = remember(accountBalances) {
        accountBalances.filter { it.memberIds.size > 1 }.flatMap { b -> b.memberIds.map { it to b.memberName } }.toMap()
    }
    // Per-member total paid, highest first.
    val (memberSpend, totalSpent) = remember(expenses, members) {
        val spend = members
            .map { m -> m to expenses.filter { it.paidById == m.id }.sumOf { it.amount } }
            .sortedByDescending { it.second }
        spend to expenses.sumOf { it.amount }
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
    val p = MaterialTheme.palette

    LazyColumn(
        contentPadding = PaddingValues(start = Space.page, end = Space.page, top = 4.dp, bottom = Space.xl),
        modifier = Modifier.fillMaxSize()
    ) {
        // Order: what to do (settle up, payment history) first; the analysis after.
        item(key = "settle_header") {
            BalancesHeader("Settle up", if (debts.isNotEmpty()) "${debts.size} ${if (debts.size == 1) "payment" else "payments"}" else null,
                PillTone.Neutral, top = 12.dp)
        }
        if (accountBalances.size >= 2) {
            item(key = "record") {
                PillButton("Record a payment", { onOpenPayment("") }, Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    style = PillStyle.Outlined, size = PillSize.Medium, icon = Lucide.Plus)
            }
        }
        item(key = "debts") {
            if (debts.isEmpty()) {
                FairCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatusCircle(Lucide.Check)
                        Column {
                            Text("All settled up!", style = MaterialTheme.typography.titleSmall)
                            Text("No outstanding payments.", style = MaterialTheme.typography.bodySmall, color = p.ink2)
                        }
                    }
                }
            } else {
                FairCard(Modifier.fillMaxWidth().animateContentSize(tween(Motion.SHEET_MS)), contentPadding = PaddingValues(0.dp)) {
                    sortedDebts.forEachIndexed { i, debt ->
                        if (i > 0) FairDivider()
                        DebtRow(debt, meIds, pluralIds, currencySymbol) { onOpenPayment(paymentKeyFor(debt)) }
                    }
                }
            }
        }

        if (settlements.isNotEmpty()) {
            item(key = "settled_header") { BalancesHeader("Settled", "${settlements.size}", PillTone.Owed) }
            item(key = "settled") {
                FairCard(Modifier.fillMaxWidth().animateContentSize(tween(Motion.SHEET_MS)), contentPadding = PaddingValues(0.dp)) {
                    settlements.forEachIndexed { i, settlement ->
                        if (i > 0) FairDivider()
                        SettledRow(settlement, currencySymbol, settlement.fromId in meIds, settlement.toId in meIds) {
                            undoSettlementId = settlement.id
                        }
                    }
                }
            }
        }

        if (memberTotalSpend.isNotEmpty() && totalSpent > 0.01) {
            item(key = "total_spend_header") { BalancesHeader("Total spend") }
            item(key = "total_spend") {
                FairCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                    memberTotalSpend.forEachIndexed { i, (member, paid, effectiveCost) ->
                        if (i > 0) FairDivider()
                        TotalSpendRow(
                            member        = member,
                            isMe          = member.id in meIds && accountNameByMember[member.id] == null,
                            totalPaid     = paid,
                            effectiveCost = effectiveCost,
                            netBalance    = balances.find { it.memberId == member.id }?.netBalance ?: 0.0,
                            breakdown     = memberBreakdown[member.id]?.sortedByDescending { it.second } ?: emptyList(),
                            currencySymbol = currencySymbol,
                            accountName   = accountNameByMember[member.id],
                            onShowPaid    = { onShowPaidBy(member.id) }
                        )
                    }
                }
            }
        }

        if (memberSpend.isNotEmpty() && totalSpent > 0.01) {
            item(key = "spend_header") { BalancesHeader("Who paid what") }
            item(key = "spend_card") {
                FairCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                    memberSpend.forEach { (member, spent) ->
                        WhoPaidRow(member, spent, totalSpent, currencySymbol, onClick = { onShowPaidBy(member.id) })
                    }
                }
            }
        }
    }

    // I4 — a recorded payment can be weeks old; removing it reopens the debt, so confirm first.
    undoTarget?.let { settlement ->
        val date = remember(settlement.date) { SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(settlement.date)) }
        val from = if (settlement.fromId in meIds) "You" else settlement.fromName
        val to = if (settlement.toId in meIds) "you" else settlement.toName
        ConfirmDialog(
            title = "Remove this payment?",
            body = "$from paid $to ${formatMoney(settlement.amount, currencySymbol)} on $date. Removing it puts the amount back as owed.",
            icon = Lucide.Undo2,
            confirmText = "Remove",
            destructive = true,
            onConfirm = { onUndoSettle(settlement); undoSettlementId = null },
            onDismiss = { undoSettlementId = null }
        )
    }
}

/** 15/600 section header with an optional count pill (`field`, or `owedBg` for Settled). */
@Composable
private fun BalancesHeader(text: String, count: String? = null, tone: PillTone = PillTone.Neutral, top: androidx.compose.ui.unit.Dp = 20.dp) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = top, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).semantics { heading() })
        if (count != null) {
            val (bg, fg) = if (tone == PillTone.Owed) MaterialTheme.money.owedContainer to MaterialTheme.money.owed
                else MaterialTheme.palette.field to MaterialTheme.palette.ink
            Text(count, style = MaterialTheme.typography.labelSmall, color = fg,
                modifier = Modifier.clip(ShapeFull).background(bg).padding(horizontal = 10.dp, vertical = 3.dp))
        }
    }
}

/** 40 dp `owedBg` circle with an icon (settled payments, "All settled up!"). */
@Composable
private fun StatusCircle(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.money.owedContainer), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.money.owed, modifier = Modifier.size(22.dp))
    }
}

/** "**Arjun** owes **you**" over the amount in `owe`, the payer's initial on `oweBg`, and ✓ Settle. */
@Composable
private fun DebtRow(
    debt: DebtTransaction,
    meIds: Set<String>,
    pluralIds: Set<String>,
    currencySymbol: String,
    onSettle: () -> Unit
) {
    val m = MaterialTheme.money
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Avatar(if (debt.fromId in meIds) "You" else debt.fromName, size = 40.dp, container = m.oweContainer, content = m.owe)
        Column(Modifier.weight(1f)) {
            Text(owesAnnotated(debt.fromId, debt.fromName, debt.toId, debt.toName, meIds, pluralIds),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp))
            Text(formatMoney(debt.amount, currencySymbol), style = NumBody, color = m.owe)
        }
        PillButton("Settle", onSettle, size = PillSize.Small, icon = Lucide.Check)
    }
}

/** "**Priya** paid **you**", "₹5,000.00 · 27 Nov", and an outlined Undo. */
@Composable
private fun SettledRow(settlement: Settlement, currencySymbol: String, fromIsMe: Boolean, toIsMe: Boolean, onUndo: () -> Unit) {
    val fmt = remember { SimpleDateFormat("d MMM", Locale.getDefault()) }
    val p = MaterialTheme.palette
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StatusCircle(Lucide.Check)
        Column(Modifier.weight(1f)) {
            val strong = SpanStyle(fontWeight = FontWeight.SemiBold, color = p.ink)
            Text(
                buildAnnotatedString {
                    withStyle(strong) { append(if (fromIsMe) "You" else settlement.fromName) }
                    withStyle(SpanStyle(color = p.ink2)) { append(" paid ") }
                    withStyle(strong) { append(if (toIsMe) "you" else settlement.toName) }
                },
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp)
            )
            Text("${formatMoney(settlement.amount, currencySymbol)} · ${fmt.format(Date(settlement.date))}",
                style = MaterialTheme.typography.bodySmall, color = p.ink2)
        }
        PillButton("Undo", onUndo, style = PillStyle.Outlined, size = PillSize.Small, icon = Lucide.Undo2)
    }
}

/**
 * Name, the formula ("Paid ₹X − gets back ₹Y", "Paid ₹X + owes ₹Y", "Paid ₹X · part of A & B")
 * and the share in ink; tap to list the expenses that make up the share.
 */
@Composable
private fun TotalSpendRow(
    member: Member,
    isMe: Boolean,
    totalPaid: Double,
    effectiveCost: Double,
    netBalance: Double,
    breakdown: List<Pair<String, Double>>,
    currencySymbol: String,
    /** Non-null when this member settles as part of a linked account. */
    accountName: String? = null,
    onShowPaid: () -> Unit = {},
) {
    val p = MaterialTheme.palette
    var expanded by rememberSaveable(member.id) { mutableStateOf(false) }
    // Linked members' individual nets are misleading (settlements land on the representative), so
    // they name the account instead.
    val paid = formatMoney(totalPaid, currencySymbol)
    val formula = when {
        accountName != null -> "Paid $paid · part of $accountName"
        netBalance > 0.01 -> "Paid $paid − gets back ${formatMoney(netBalance, currencySymbol)}"
        netBalance < -0.01 -> "Paid $paid + owes ${formatMoney(-netBalance, currencySymbol)}"
        else -> "Paid $paid"
    }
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
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Avatar(member.name, size = 40.dp, isYou = isMe)
            Column(Modifier.weight(1f)) {
                Text(member.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formula, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp), color = p.ink2)
            }
            Text(formatMoney(effectiveCost, currencySymbol), style = NumBody, maxLines = 1)
            if (breakdown.isNotEmpty()) {
                Icon(if (expanded) Lucide.ChevronUp else Lucide.ChevronDown, contentDescription = null, tint = p.ink,
                    modifier = Modifier.size(20.dp))
            }
        }
        AnimatedVisibility(
            visible = expanded && breakdown.isNotEmpty(),
            enter = expandVertically(tween(Motion.EXPAND_MS, easing = Motion.decelerate)) + fadeIn(tween(Motion.EXPAND_MS)),
            exit = shrinkVertically(tween(Motion.EXPAND_MS, easing = Motion.decelerate)) + fadeOut(tween(Motion.QUICK_MS))
        ) {
            Column(
                Modifier
                    .padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.tile)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                breakdown.forEach { (description, amount) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(description, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(formatMoney(amount, currencySymbol), style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (totalPaid > 0.005) {
                    FairDivider()
                    TextButton(onClick = onShowPaid, contentPadding = PaddingValues(horizontal = 0.dp)) {
                        Text("Expenses ${if (isMe) "you" else member.name} paid", style = MaterialTheme.typography.labelLarge, color = p.action)
                        Icon(Lucide.ChevronRight, contentDescription = null, tint = p.action, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

/**
 * Name, amount paid and % of the total (one rounding rule), over a 6 dp ink bar of that share.
 * Tap → the Expenses tab filtered to what this member paid.
 */
@Composable
private fun WhoPaidRow(member: Member, spent: Double, total: Double, currencySymbol: String, onClick: () -> Unit) {
    val p = MaterialTheme.palette
    Column(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClickLabel = "Show expenses ${member.name} paid", onClick = onClick)
            .padding(vertical = 8.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(member.name, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(formatMoney(spent, currencySymbol), style = MaterialTheme.typography.labelLarge)
            Text(formatShare(spent, total), style = MaterialTheme.typography.bodyMedium, color = p.ink2,
                textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 44.dp))
            Icon(Lucide.ChevronRight, contentDescription = null, tint = p.ink2, modifier = Modifier.padding(start = 4.dp).size(16.dp))
        }
        FairProgressBar(if (total > 0) (spent / total).toFloat() else 0f, Modifier.fillMaxWidth())
    }
}

// ── E3 Settle up / record a payment sheet ───────────────────────────────────────────────────────

/**
 * Records a payment between two settle-up [parties] (solo members, or a linked account as one
 * party). With [suggested] it's "Settle up", pre-filled with that debt — the amount stays editable,
 * so partial payments work; blank, it's "Record a payment" (payer defaults to you).
 */
@Composable
internal fun PaymentSheet(
    parties: List<MemberBalance>,
    meIds: Set<String>,
    suggested: DebtTransaction?,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onRecord: (from: MemberBalance, to: MemberBalance, amount: Double, date: Long) -> Unit
) {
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
    val amountStyle = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = 0.sp)

    FairBottomSheet(
        onDismissRequest = onDismiss,
        title = if (suggested != null) "Settle up" else "Record a payment",
        actions = {
            SheetActions(
                confirmText = "Record payment",
                onConfirm = { if (from != null && to != null) onRecord(from, to, amountCents.centsToAmount(), date) },
                onCancel = onDismiss,
                confirmEnabled = valid,
            )
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PartyDropdown("Paid by", parties, fromId, ::label, meIds, { fromId = it }, Modifier.weight(1f))
            PartyDropdown("Paid to", parties, toId, ::label, meIds, { toId = it }, Modifier.weight(1f))
        }

        FairTextField(
            value = amountText,
            onValueChange = { v -> sanitizeDecimalInput(v)?.let { amountText = it } },
            label = if (isSuggestedPair && owedCents != null) "Amount · owed ${formatMoney(suggested!!.amount, currencySymbol)}" else "Amount",
            placeholder = "0.00",
            prefix = currencySymbol,
            prefixStyle = amountStyle.copy(color = MaterialTheme.palette.ink),
            textStyle = amountStyle,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            trailing = if (isSuggestedPair && owedCents != null && amountCents != owedCents) {
                {
                    // Back to the full amount owed after a partial edit.
                    TextButton(onClick = { amountText = suggested!!.amount.toAmountInput() }) {
                        Text("Full", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.palette.action)
                    }
                }
            } else null,
        )

        when {
            samePerson -> FairBanner("Pick two different people.", PillTone.Owe, Lucide.TriangleAlert)
            isSuggestedPair && owedCents != null && amountCents in 1 until owedCents -> FairBanner(
                "Partial payment — ${formatMoney((owedCents - amountCents).centsToAmount(), currencySymbol)} will still be owed.",
                PillTone.Pending, Lucide.Info
            )
            isSuggestedPair && owedCents != null && amountCents > owedCents -> FairBanner(
                "That's ${formatMoney((amountCents - owedCents).centsToAmount(), currencySymbol)} more than owed — the extra will be owed back.",
                PillTone.Pending, Lucide.TriangleAlert
            )
        }

        ExpenseDateField(date = date, onDateChange = { date = it })
    }
}

/** Paid by / Paid to picker: a select field opening a menu of avatar rows (selected ✓ on `tile`). */
@Composable
private fun PartyDropdown(
    label: String,
    parties: List<MemberBalance>,
    selectedId: String,
    nameOf: (MemberBalance) -> String,
    meIds: Set<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = parties.find { it.memberId == selectedId }
    val p = MaterialTheme.palette
    Box(modifier) {
        FairSelectField(label, selected?.let(nameOf) ?: "Choose", onClick = { expanded = true }, modifier = Modifier.fillMaxWidth())
        FairDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            parties.forEach { party ->
                val isSel = party.memberId == selectedId
                DropdownMenuItem(
                    text = { Text(nameOf(party), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp)) },
                    leadingIcon = { Avatar(party.memberName, size = 32.dp, isYou = party.memberIds.any { it in meIds }) },
                    trailingIcon = if (isSel) ({ Icon(Lucide.Check, contentDescription = "Selected", tint = p.ink) }) else null,
                    onClick = { onSelect(party.memberId); expanded = false },
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSel) p.tile else androidx.compose.ui.graphics.Color.Transparent)
                )
            }
        }
    }
}
