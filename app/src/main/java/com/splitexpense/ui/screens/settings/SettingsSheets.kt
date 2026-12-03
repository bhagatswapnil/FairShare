package com.splitexpense.ui.screens.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.model.findMe
import com.splitexpense.data.model.normaliseName
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.ThemeMode
import com.splitexpense.ui.theme.money
import com.splitexpense.ui.theme.palette
import com.splitexpense.util.SUPPORTED_CURRENCIES

// ── Name matching (shared by Settings › Your name and Home's "Which member are you?") ─────────

/** Distinct member names across groups, most common first — usually "you" is in the most groups. */
fun memberNameSuggestions(groupMembers: Map<String, List<Member>>, max: Int = 8): List<String> =
    groupMembers.values.flatten()
        .groupBy { normaliseName(it.name) }
        .values.sortedWith(compareByDescending<List<Member>> { it.size }.thenBy { normaliseName(it.first().name) })
        .map { it.first().name.trim() }
        .take(max)

/** How many groups (with at least one member) [name] matches a member in, and of how many. */
fun nameMatches(groupMembers: Map<String, List<Member>>, name: String): Pair<Int, Int> {
    val groups = groupMembers.values.filter { it.isNotEmpty() }
    return groups.count { findMe(it, name) != null } to groups.size
}

fun groupsWord(n: Int) = if (n == 1) "group" else "groups"

// ── B2 Your name ───────────────────────────────────────────────────────────────────────────────

/**
 * B2 — the user's app-wide name, with a live "Found in N of M groups" and the member names already
 * in their groups as one-tap chips. Saving a blank name clears it (no personal views).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun YourNameSheet(
    currentName: String,
    groupMembers: Map<String, List<Member>>,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(currentName) }
    val (matched, total) = nameMatches(groupMembers, name)
    val suggestions = remember(groupMembers) { memberNameSuggestions(groupMembers) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    FairBottomSheet(
        onDismissRequest = onDismiss,
        title = "Your name",
        actions = {
            SheetActions(
                confirmText = if (name.isBlank() && currentName.isNotBlank()) "Clear" else "Save",
                onConfirm = { onSave(name) },
                onCancel = onDismiss,
            )
        }
    ) {
        Text(
            "Use the name you have in your groups. The app then says \"you\" and shows your own balance everywhere.",
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp), color = MaterialTheme.palette.ink2
        )
        FairTextField(
            value = name,
            onValueChange = { name = it },
            label = "Name",
            modifier = Modifier.focusRequester(focus),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSave(name) }),
        )
        if (name.isNotBlank() && total > 0) {
            val found = matched > 0
            val tone = if (found) MaterialTheme.money.owed else MaterialTheme.money.pending
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (found) Icon(Lucide.Check, contentDescription = null, tint = tone, modifier = Modifier.size(18.dp))
                else Icon(Lucide.TriangleAlert, contentDescription = null, tint = tone, modifier = Modifier.size(18.dp))
                Text(
                    if (found) "Found in $matched of $total ${groupsWord(total)}"
                    else "No member called “${name.trim()}” in any group yet",
                    style = MaterialTheme.typography.labelMedium, color = tone
                )
            }
        }
        if (suggestions.isNotEmpty()) {
            FieldCaption("Members in your groups")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestions.forEach { s ->
                    FairChip(
                        text = s,
                        selected = normaliseName(s) == normaliseName(name),
                        onClick = { name = s },
                        checkWhenSelected = true,
                    )
                }
            }
        }
    }
}

// ── B4 Currency ────────────────────────────────────────────────────────────────────────────────

/** B4 — app-wide currency: radio rows (symbol, name, code), 12 currencies in a scrolling list. */
@Composable
fun CurrencySheet(currentCode: String, onApply: (String) -> Unit, onDismiss: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf(currentCode) }
    FairBottomSheet(
        onDismissRequest = onDismiss,
        title = "App currency",
        actions = { SheetActions("Apply", onConfirm = { onApply(selected) }, onCancel = onDismiss) }
    ) {
        Text("Applies to every group. Amounts are relabelled, not converted.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.palette.ink2)
        Column {
            // About six rows tall; the rest scroll ("12 currencies · scroll for more").
            Column(
                Modifier.heightIn(max = 58.dp * 6).verticalScroll(rememberScrollState()).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SUPPORTED_CURRENCIES.forEach { c ->
                    RadioRow(
                        selected = c.code == selected,
                        onClick = { selected = c.code },
                        label = c.label,
                        leading = c.symbol,
                        trailing = c.code,
                    )
                }
            }
            Text(
                "${SUPPORTED_CURRENCIES.size} currencies · scroll for more",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = MaterialTheme.palette.ink2,
                modifier = Modifier.padding(start = 14.dp, top = 12.dp)
            )
        }
    }
}

// ── Theme ──────────────────────────────────────────────────────────────────────────────────────

fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "System default"
    ThemeMode.LIGHT -> "Light"
    ThemeMode.DARK -> "Dark"
}

/** Settings › Theme: System default / Light / Dark. */
@Composable
fun ThemeSheet(current: ThemeMode, onApply: (ThemeMode) -> Unit, onDismiss: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf(current) }
    FairBottomSheet(
        onDismissRequest = onDismiss,
        title = "Theme",
        actions = { SheetActions("Apply", onConfirm = { onApply(selected) }, onCancel = onDismiss) }
    ) {
        Text("System default follows your phone's light or dark setting.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.palette.ink2)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ThemeMode.entries.forEach { mode ->
                RadioRow(selected = mode == selected, onClick = { selected = mode }, label = mode.label())
            }
        }
    }
}

