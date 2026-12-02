package com.splitexpense.ui.screens.group

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.db.entity.MemberAccount
import com.splitexpense.data.model.MemberBalance
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.*

/** One row of the Members tab: a solo member, or a linked account with its members. */
private sealed interface MemberEntry {
    data class Solo(val member: Member) : MemberEntry
    data class Linked(val account: MemberAccount, val members: List<Member>) : MemberEntry
}

@Composable
internal fun MembersTab(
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
    var showLinkSheet by rememberSaveable { mutableStateOf(false) }
    var renameTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var unlinkTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    val deletePending = members.find { it.id == deletePendingId }
    val linkedEntries = entries.filterIsInstance<MemberEntry.Linked>()
    val renameTarget = linkedEntries.find { it.account.id == renameTargetId }?.account
    val unlinkTarget = linkedEntries.find { it.account.id == unlinkTargetId }

    LazyColumn(
        contentPadding = PaddingValues(start = Space.page, end = Space.page, top = Space.sm, bottom = Space.xl),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "ctas") {
            Row(Modifier.fillMaxWidth().padding(bottom = Space.xxs), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                TonalPillButton("Add member", onAddMember, Modifier.weight(1f), icon = Icons.Outlined.PersonAdd)
                if (soloMembers.size >= 2) {
                    OutlinedPillButton("Link members", { showLinkSheet = true }, Modifier.weight(1f), icon = Icons.Outlined.Link)
                }
            }
        }
        if (members.isEmpty()) {
            item(key = "empty") {
                EmptyState(Icons.Outlined.Groups, "No members yet", "Add the people you split costs with.")
            }
        }
        items(entries, key = {
            when (it) {
                is MemberEntry.Solo   -> it.member.id
                is MemberEntry.Linked -> "acct_${it.account.id}"
            }
        }) { entry ->
            when (entry) {
                is MemberEntry.Solo -> FsCard(Modifier.fillMaxWidth()) {
                    MemberRow(
                        member          = entry.member,
                        isMe            = entry.member.id == meId,
                        balance         = balanceMap[entry.member.id]?.netBalance ?: 0.0,
                        hasExpenses     = entry.member.id in membersWithExpenses,
                        currencySymbol  = currencySymbol,
                        onDeleteRequest = { deletePendingId = entry.member.id },
                        modifier        = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp)
                    )
                }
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
    }

    if (showLinkSheet) {
        LinkMembersSheet(
            candidates = soloMembers,
            onDismiss  = { showLinkSheet = false },
            onLink     = { name, ids -> onLinkMembers(name, ids); showLinkSheet = false }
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
        DestructiveDialog(
            title = "Unlink account?",
            text = "“${entry.account.name}” will be split back into individual members who settle up separately. " +
                "Settlements already recorded for this account stay against ${entry.members.first().name}.",
            confirm = "Unlink",
            onConfirm = { onUnlinkAccount(entry.account); unlinkTargetId = null },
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
    FsCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 12.dp, end = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(44.dp).clip(ShapeDefault).background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Link, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
                Column(Modifier.weight(1f)) {
                    Text(account.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Settles as one · ${members.size} members", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onRename) { Icon(Icons.Outlined.Edit, contentDescription = "Rename ${account.name}") }
                IconButton(onClick = onUnlink) { Icon(Icons.Outlined.LinkOff, contentDescription = "Unlink ${account.name}") }
            }
            BalancePill(balance, currencySymbol, Modifier.padding(start = 56.dp))
            Column(
                Modifier.fillMaxWidth().padding(end = 8.dp).clip(ShapeDefault).background(MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                members.forEachIndexed { i, member ->
                    if (i > 0) Hairline(Modifier.padding(horizontal = 12.dp))
                    MemberRow(
                        member          = member,
                        isMe            = member.id == meId,
                        balance         = 0.0,
                        hasExpenses     = member.id in membersWithExpenses,
                        currencySymbol  = currencySymbol,
                        onDeleteRequest = { onDeleteRequest(member) },
                        // Individual nets are misleading inside an account: settlements are recorded
                        // against the representative member only. The header shows the true total.
                        showBalance     = false,
                        avatarSize      = 32.dp,
                        modifier        = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MemberRow(
    member: Member,
    isMe: Boolean,
    balance: Double,
    hasExpenses: Boolean,
    currencySymbol: String,
    onDeleteRequest: () -> Unit,
    modifier: Modifier = Modifier,
    showBalance: Boolean = true,
    avatarSize: androidx.compose.ui.unit.Dp = 44.dp,
) {
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MemberAvatar(member.name, member.avatarColor, size = avatarSize)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(member.name, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (isMe) TonePill("You", MaterialTheme.fs.income, textStyle = MaterialTheme.typography.labelSmall, shape = ShapeSm)
            }
            if (member.email.isNotBlank()) {
                Text(member.email, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (showBalance) BalancePill(balance, currencySymbol)
        }
        // Members on any expense, split or settlement can't be removed.
        if (hasExpenses) {
            Box(Modifier.size(MinTouchTarget), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Lock, contentDescription = "${member.name} has expenses and can't be removed",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        } else {
            IconButton(onClick = onDeleteRequest) {
                Icon(Icons.Outlined.PersonRemove, contentDescription = "Remove ${member.name}",
                    tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** Bottom sheet: pick solo members and name the account they'll settle up as. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkMembersSheet(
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
            Text("Link members", style = MaterialTheme.typography.headlineSmall)
            Text("Linked members keep their own share of each expense but settle up as one account — handy for couples or households.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; nameEdited = it.isNotEmpty() },
                label = { Text("Account name *") },
                placeholder = { Text("e.g. The Bhagats") },
                singleLine = true, shape = ShapeDefault, colors = fsFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            FsCard(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh, border = false) {
                Column {
                    candidates.forEachIndexed { i, member ->
                        if (i > 0) Hairline(Modifier.padding(horizontal = 16.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                // Whole row is one checkbox for TalkBack ("Priya, checkbox, checked").
                                .toggleable(value = member.id in selected, role = Role.Checkbox) { toggle(member.id) }
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MemberAvatar(member.name, member.avatarColor, size = 36.dp)
                            Text(member.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Checkbox(checked = member.id in selected, onCheckedChange = null)
                        }
                    }
                }
            }
            Text(
                if (selected.size < 2) "Pick at least two members." else "${selected.size} members will settle as one.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PrimaryPillButton(
                "Link ${if (selected.size >= 2) "${selected.size} members" else "members"}",
                onClick = { onLink(name.trim(), candidates.filter { it.id in selected }.map { it.id }) },
                enabled = selected.size >= 2 && name.isNotBlank(),
                icon = Icons.Outlined.Link,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
