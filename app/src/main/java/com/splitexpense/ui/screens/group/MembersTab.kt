package com.splitexpense.ui.screens.group

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.db.entity.MemberAccount
import com.splitexpense.data.model.MemberBalance
import com.splitexpense.data.model.formatMoney
import com.splitexpense.data.model.toCents
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.*

/**
 * D1 — Members: Add member / Link members pills (Link only with ≥ 2 solo members), one card of
 * solo members (avatar, name, signed balance, lock or remove), then a card per linked account
 * (header tile with the account's balance, rename and unlink, then indented member rows), and the
 * footnote about locked members.
 */
@Composable
internal fun MembersTab(
    groupId: String,
    meId: String?,
    members: List<Member>,
    accounts: List<MemberAccount>,
    membersWithExpenses: Set<String>,
    /** Per-member balances (unmerged), for solo rows. */
    balances: List<MemberBalance>,
    /** Account-merged balances, for linked-account headers. */
    accountBalances: List<MemberBalance>,
    currencySymbol: String,
    onAddMember: () -> Unit,
    onDeleteMember: (Member) -> Unit,
    onLinkMembers: (name: String, memberIds: List<String>) -> Unit,
    onRenameAccount: (MemberAccount, String) -> Unit,
    onUnlinkAccount: (MemberAccount) -> Unit
) {
    // Same grouping rule as mergeBalancesByAccount: an accountId shared by < 2 members is solo.
    val (soloMembers, linkedAccounts) = remember(members, accounts) {
        val accountById = accounts.associateBy { it.id }
        val linked = members.filter { it.accountId != null }.groupBy { it.accountId!! }.filterValues { it.size >= 2 }
        val solo = members.filter { it.accountId == null || it.accountId !in linked }
        solo to linked.map { (accountId, accountMembers) ->
            // Synthesised fallback keeps the card usable if the account row is missing.
            (accountById[accountId] ?: MemberAccount(accountId, groupId, accountMembers.joinToString(" & ") { it.name })) to accountMembers
        }.sortedBy { it.first.name.lowercase() }
    }
    val balanceById = remember(balances) { balances.associate { it.memberId to it.netBalance } }

    // Ids, not entities, so the dialogs survive rotation (see GroupScreen).
    var deletePendingId by rememberSaveable { mutableStateOf<String?>(null) }
    var showLinkSheet by rememberSaveable { mutableStateOf(false) }
    var renameTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var unlinkTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    val deletePending = members.find { it.id == deletePendingId }
    val renameTarget = linkedAccounts.find { it.first.id == renameTargetId }?.first
    val unlinkTarget = linkedAccounts.find { it.first.id == unlinkTargetId }

    LazyColumn(
        contentPadding = PaddingValues(start = Space.page, end = Space.page, top = 14.dp, bottom = Space.xl),
        verticalArrangement = Arrangement.spacedBy(Space.cardGap),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "ctas") {
            val canLink = soloMembers.size >= 2
            if (LocalDensity.current.fontScale >= 1.3f) {
                // Stacked at large font sizes so neither label is squeezed.
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Add member", onAddMember, Modifier.fillMaxWidth(), style = PillStyle.Outlined,
                        size = PillSize.Medium, icon = Lucide.UserPlus)
                    if (canLink) PillButton("Link members", { showLinkSheet = true }, Modifier.fillMaxWidth(),
                        style = PillStyle.Outlined, size = PillSize.Medium, icon = Lucide.Link)
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Add member", onAddMember, Modifier.weight(1f), style = PillStyle.Outlined,
                        size = PillSize.Medium, icon = Lucide.UserPlus)
                    if (canLink) PillButton("Link members", { showLinkSheet = true }, Modifier.weight(1f),
                        style = PillStyle.Outlined, size = PillSize.Medium, icon = Lucide.Link)
                }
            }
        }
        if (members.isEmpty()) {
            item(key = "empty") {
                FairEmptyState(Lucide.Users, "No members yet", "Add the people you split costs with.")
            }
        }
        if (soloMembers.isNotEmpty()) {
            item(key = "solo") {
                FairCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                    soloMembers.forEachIndexed { i, member ->
                        if (i > 0) FairDivider()
                        MemberRow(
                            member = member,
                            isMe = member.id == meId,
                            balance = balanceById[member.id],
                            currencySymbol = currencySymbol,
                            hasExpenses = member.id in membersWithExpenses,
                            onDeleteRequest = { deletePendingId = member.id },
                        )
                    }
                }
            }
        }
        items(linkedAccounts, key = { "acct_${it.first.id}" }) { (account, accountMembers) ->
            LinkedAccountCard(
                account = account,
                meId = meId,
                members = accountMembers,
                balance = accountBalances.firstOrNull { b -> accountMembers.any { it.id in b.memberIds } }?.netBalance,
                currencySymbol = currencySymbol,
                membersWithExpenses = membersWithExpenses,
                onRename = { renameTargetId = account.id },
                onUnlink = { unlinkTargetId = account.id },
                onDeleteRequest = { deletePendingId = it.id }
            )
        }
        if (members.any { it.id in membersWithExpenses }) {
            item(key = "footnote") {
                Row(
                    Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Lucide.Lock, contentDescription = null, tint = MaterialTheme.palette.ink2, modifier = Modifier.size(16.dp))
                    Text("Members with expenses can't be removed", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MaterialTheme.palette.ink2)
                }
            }
        }
    }

    if (showLinkSheet) {
        LinkMembersSheet(
            candidates = soloMembers,
            meId = meId,
            onDismiss = { showLinkSheet = false },
            onLink = { name, ids -> onLinkMembers(name, ids); showLinkSheet = false }
        )
    }

    renameTarget?.let { account ->
        RenameAccountDialog(
            initialName = account.name,
            onDismiss = { renameTargetId = null },
            onSave = { name -> onRenameAccount(account, name); renameTargetId = null }
        )
    }

    unlinkTarget?.let { (account, accountMembers) ->
        DestructiveDialog(
            title = "Unlink account?",
            text = "“${account.name}” will be split back into individual members who settle up separately. " +
                "Settlements already recorded for this account stay against ${accountMembers.first().name}.",
            confirm = "Unlink",
            icon = Lucide.Unlink,
            onConfirm = { onUnlinkAccount(account); unlinkTargetId = null },
            onDismiss = { unlinkTargetId = null }
        )
    }

    deletePending?.let { member ->
        DestructiveDialog(
            title = "Remove member?",
            text = "Remove “${member.name}” from this group?",
            confirm = "Remove",
            onConfirm = { onDeleteMember(member); deletePendingId = null },
            onDismiss = { deletePendingId = null }
        )
    }
}

/** Signed balance, 15/600: "+₹19,006.87" owed (green), "−₹6,248.98" owes (red); nothing when square. */
@Composable
private fun SignedBalance(balance: Double?, currencySymbol: String) {
    if (balance == null || balance.toCents() == 0L) return
    Text(
        formatMoney(balance, currencySymbol, signed = true),
        style = NumBody,
        color = MaterialTheme.money.forBalance(balance) ?: MaterialTheme.palette.ink,
        maxLines = 1
    )
}

/**
 * Header tile of a linked account (link icon, name and "Settles as one" on one line
 * each, balance, ⋮ menu with Rename / Unlink), then its members indented.
 */
@Composable
private fun LinkedAccountCard(
    account: MemberAccount,
    meId: String?,
    members: List<Member>,
    balance: Double?,
    currencySymbol: String,
    membersWithExpenses: Set<String>,
    onRename: () -> Unit,
    onUnlink: () -> Unit,
    onDeleteRequest: (Member) -> Unit
) {
    val p = MaterialTheme.palette
    var menuOpen by remember { mutableStateOf(false) }
    FairCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Row(
            Modifier.fillMaxWidth().background(p.tile).padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(p.card), contentAlignment = Alignment.Center) {
                Icon(Lucide.Link, contentDescription = null, tint = p.ink, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(account.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() })
                // The members are listed right below, so no count here (it truncated on ~384 dp screens).
                Text("Settles as one",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp), color = p.ink2,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            SignedBalance(balance, currencySymbol)
            // Rename / Unlink behind one ⋮ (two icon buttons squeezed the name on ~384 dp screens).
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.width(40.dp)) {
                    Icon(Lucide.EllipsisVertical, contentDescription = "${account.name} options", tint = p.ink)
                }
                FairDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    FairMenuItem("Rename", Lucide.Pencil, { menuOpen = false; onRename() })
                    FairMenuItem("Unlink", Lucide.Unlink, { menuOpen = false; onUnlink() })
                }
            }
        }
        members.forEach { member ->
            FairDivider()
            MemberRow(
                member = member,
                isMe = member.id == meId,
                balance = null,
                currencySymbol = currencySymbol,
                hasExpenses = member.id in membersWithExpenses,
                onDeleteRequest = { onDeleteRequest(member) },
                avatarSize = 34.dp,
                nested = true,
            )
        }
    }
}

/** Avatar, name ("(you)" in ink2), optional email, signed balance, then a lock or a remove ✕. */
@Composable
private fun MemberRow(
    member: Member,
    isMe: Boolean,
    balance: Double?,
    currencySymbol: String,
    hasExpenses: Boolean,
    onDeleteRequest: () -> Unit,
    avatarSize: Dp = 40.dp,
    nested: Boolean = false,
) {
    val p = MaterialTheme.palette
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (nested) 30.dp else 14.dp, end = 8.dp, top = if (nested) 10.dp else 12.dp, bottom = if (nested) 10.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Avatar(member.name, size = avatarSize, isYou = isMe)
        Column(Modifier.weight(1f)) {
            Row {
                Text(
                    member.name,
                    style = if (nested) MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp)
                        else MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                if (isMe) {
                    Text(" (you)", style = if (nested) MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp)
                        else MaterialTheme.typography.bodyLarge, color = p.ink2)
                }
            }
            if (member.email.isNotBlank()) {
                Text(member.email, style = MaterialTheme.typography.bodySmall, color = p.ink2,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        SignedBalance(balance, currencySymbol)
        // Members on any expense, split or settlement can't be removed.
        if (hasExpenses) {
            Box(
                Modifier.size(44.dp).semantics { contentDescription = "${member.name} has expenses and can't be removed" },
                contentAlignment = Alignment.Center
            ) {
                Icon(Lucide.Lock, contentDescription = null, tint = p.ink2, modifier = Modifier.size(16.dp))
            }
        } else {
            IconButton(onClick = onDeleteRequest, modifier = Modifier.size(44.dp)) {
                Icon(Lucide.Trash, contentDescription = "Remove ${member.name}", tint = MaterialTheme.money.owe,
                    modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** D3 — pick solo members (checkbox list in a tile) and name the account they'll settle up as. */
@Composable
private fun LinkMembersSheet(
    candidates: List<Member>,
    meId: String?,
    onDismiss: () -> Unit,
    onLink: (name: String, memberIds: List<String>) -> Unit
) {
    val p = MaterialTheme.palette
    var selected by rememberSaveable { mutableStateOf(setOf<String>()) }
    var name by rememberSaveable { mutableStateOf("") }
    // Name auto-fills from the selection ("A & B") until the user types their own.
    var nameEdited by rememberSaveable { mutableStateOf(false) }

    fun toggle(id: String) {
        selected = if (id in selected) selected - id else selected + id
        if (!nameEdited) name = candidates.filter { it.id in selected }.joinToString(" & ") { it.name }
    }

    FairBottomSheet(
        onDismissRequest = onDismiss,
        title = "Link members",
        actions = {
            SheetActions(
                confirmText = "Link",
                confirmIcon = Lucide.Link,
                onConfirm = { onLink(name.trim(), candidates.filter { it.id in selected }.map { it.id }) },
                onCancel = onDismiss,
                confirmEnabled = selected.size >= 2 && name.isNotBlank(),
            )
        }
    ) {
        Text(
            "Linked members settle as one account, for couples or families who pay together.",
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp), color = p.ink2
        )
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.tile)) {
            candidates.forEachIndexed { i, member ->
                if (i > 0) FairDivider()
                val checked = member.id in selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        // Whole row is one checkbox for TalkBack ("Priya, checkbox, checked").
                        .toggleable(value = checked, role = Role.Checkbox) { toggle(member.id) }
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FairCheckbox(checked)
                    Avatar(member.name, size = 32.dp, container = p.card)
                    Row(Modifier.weight(1f)) {
                        Text(member.name, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (member.id == meId) Text(" (you)", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), color = p.ink2)
                    }
                }
            }
        }
        FairTextField(
            value = name,
            onValueChange = { name = it; nameEdited = it.isNotEmpty() },
            label = if (nameEdited) "Account name *" else "Account name · auto-filled",
            placeholder = "e.g. The Bhagats",
            supporting = if (selected.size < 2) "Pick at least two members." else null,
        )
    }
}
