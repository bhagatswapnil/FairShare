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
import com.splitexpense.ui.theme.AccentColor
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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

/**
 * Settings › Appearance: Mode (System default / Light / Dark) and Colour (the [AccentColor]
 * swatches). Both apply immediately so the app behind the sheet previews them; Done closes it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceSheet(
    mode: ThemeMode,
    accent: AccentColor,
    wallpaperColours: Boolean,
    onModeChange: (ThemeMode) -> Unit,
    onAccentChange: (AccentColor) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = MaterialTheme.palette
    FairBottomSheet(
        onDismissRequest = onDismiss,
        title = "Appearance",
        actions = { PillButton("Done", onDismiss, Modifier.weight(1f)) }
    ) {
        FieldCaption("Mode")
        FairSegmented(
            options = ThemeMode.entries,
            selected = mode,
            onSelect = onModeChange,
            label = { when (it) { ThemeMode.SYSTEM -> "System"; ThemeMode.LIGHT -> "Light"; ThemeMode.DARK -> "Dark" } },
            a11yLabel = { it.label() },
        )
        FieldCaption("Colour")
        if (wallpaperColours) {
            Text("Match wallpaper colours is on, so the wallpaper decides. Turn it off to use these.",
                style = MaterialTheme.typography.bodySmall, color = p.ink2)
        }
        val columns = if (LocalDensity.current.fontScale >= 1.3f) 3 else 4
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AccentColor.entries.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { a -> AccentSwatch(a, a == accent, p.isDark, Modifier.weight(1f)) { onAccentChange(a) } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Text("Money colours stay the same: green for owed to you, red for you owe, amber for pending.",
            style = MaterialTheme.typography.bodySmall, color = p.ink2)
    }
}

/** A 44 dp circle in the accent's primary colour (container ring), ✓ when chosen, name below. */
@Composable
private fun AccentSwatch(accent: AccentColor, selected: Boolean, dark: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = MaterialTheme.palette
    val t = accent.tones(dark)
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) p.tile else Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(t.container)
                .padding(5.dp)
                .clip(CircleShape)
                .background(t.primary),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Icon(Lucide.Check, contentDescription = null, tint = t.onPrimary, modifier = Modifier.size(20.dp))
        }
        Text(accent.label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (selected) p.ink else p.ink2, textAlign = TextAlign.Center, maxLines = 2)
    }
}
