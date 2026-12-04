package com.splitexpense.ui.screens.group

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import java.text.BreakIterator
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.splitexpense.data.db.entity.Member
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.*

// ── Wording ───────────────────────────────────────────────────────────────────

/**
 * "You owe Asha", "Asha owes you", "Rahul & Neha owe you" — a linked account ([pluralIds]) reads
 * as plural, including custom names ("The Bhagats owe you").
 */
internal fun owesPhrase(
    fromId: String, fromName: String, toId: String, toName: String,
    meIds: Set<String>, pluralIds: Set<String>
): String {
    val from = if (fromId in meIds) "You" else fromName
    val to = if (toId in meIds) "you" else toName
    val verb = if (fromId in meIds || fromId in pluralIds) "owe" else "owes"
    return "$from $verb $to"
}

/**
 * [owesPhrase] with the design's emphasis: names and amount in ink 600, the verb in ink2 —
 * "**Arjun** owes **you** **₹6,248.98**".
 */
@Composable
internal fun owesAnnotated(
    fromId: String, fromName: String, toId: String, toName: String,
    meIds: Set<String>, pluralIds: Set<String>, amount: String? = null,
): AnnotatedString {
    val from = if (fromId in meIds) "You" else fromName
    val to = if (toId in meIds) "you" else toName
    val verb = if (fromId in meIds || fromId in pluralIds) "owe" else "owes"
    val strong = SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.palette.ink)
    return buildAnnotatedString {
        withStyle(strong) { append(from) }
        withStyle(SpanStyle(color = MaterialTheme.palette.ink2)) { append(" $verb ") }
        withStyle(strong) { append(to) }
        if (amount != null) { append(" "); withStyle(strong) { append(amount) } }
    }
}

// ── Dialogs ───────────────────────────────────────────────────────────────────

/** Confirmation for a destructive action (I2–I4): owe-filled confirm, text Cancel. */
@Composable
internal fun DestructiveDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismiss: String = "Cancel",
    icon: ImageVector? = Lucide.Trash,
) = ConfirmDialog(
    title = title, body = text, confirmText = confirm, dismissText = dismiss,
    onConfirm = onConfirm, onDismiss = onDismiss,
    icon = icon, iconTone = DialogTone.Destructive, destructive = true,
)

/**
 * D2 — adds members one after another: name field + inline Add, "Added just now" chips, and Done.
 * The field clears and keeps focus after each add. Email stays available as an optional field.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddMembersSheet(
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit
) {
    val p = MaterialTheme.palette
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var added by rememberSaveable { mutableStateOf(listOf<String>()) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun add() {
        if (name.isBlank()) return
        onAdd(name.trim(), email.trim())
        added = added + name.trim()
        name = ""
        email = ""
        runCatching { focus.requestFocus() }
    }

    FairBottomSheet(
        onDismissRequest = onDismiss,
        title = "Add members",
        actions = { PillButton("Done", onDismiss, Modifier.weight(1f), style = PillStyle.Outlined) }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FairTextField(
                value = name, onValueChange = { name = it }, label = "Member name",
                modifier = Modifier.weight(1f).focusRequester(focus),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
            )
            PillButton("Add", ::add, enabled = name.isNotBlank(), size = PillSize.Large,
                modifier = Modifier.heightIn(min = 56.dp))
        }
        FairTextField(
            value = email, onValueChange = { email = it }, label = "Email (optional)",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
        )
        if (added.isNotEmpty()) {
            FieldCaption("Added just now")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                added.forEach { StatusPill(it, PillTone.Owed, leadingIcon = Lucide.Check, large = true) }
            }
        }
        Text("The field clears after each add, so you can keep typing names.",
            style = MaterialTheme.typography.bodySmall, color = p.ink2)
    }
}

/** Number of user-perceived characters (an emoji with a modifier counts as one). */
private fun graphemeCount(text: String): Int {
    val it = BreakIterator.getCharacterInstance()
    it.setText(text)
    var n = 0
    while (it.next() != BreakIterator.DONE) n++
    return n
}

/** C6 — Edit group: Emoji (≤ 2 characters) + Group name side by side, Description, Cancel / Save. */
@Composable
internal fun EditGroupSheet(
    initialName: String,
    initialDescription: String,
    initialEmoji: String,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String, emoji: String) -> Unit
) {
    var name        by rememberSaveable { mutableStateOf(initialName) }
    var description by rememberSaveable { mutableStateOf(initialDescription) }
    var emoji       by rememberSaveable { mutableStateOf(initialEmoji) }

    FairBottomSheet(
        onDismissRequest = onDismiss,
        title = "Edit group",
        actions = {
            SheetActions("Save", onConfirm = { if (name.isNotBlank()) onSave(name, description, emoji) },
                onCancel = onDismiss, confirmEnabled = name.isNotBlank())
        }
    ) {
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FairTextField(
                    value = emoji, onValueChange = { if (graphemeCount(it) <= 2) emoji = it },
                    label = "Emoji", modifier = Modifier.width(84.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 22.sp),
                )
                FairTextField(
                    value = name, onValueChange = { name = it }, label = "Group name *",
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }
            Text("Emoji: up to 2 characters", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = MaterialTheme.palette.ink2, modifier = Modifier.padding(top = 6.dp))
        }
        FairTextField(
            value = description, onValueChange = { description = it }, label = "Description",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        // Currency isn't edited per group — it's one app-wide setting (Settings › Currency).
    }
}

/** I8 — rename a linked account: one field, Cancel / Save. */
@Composable
internal fun RenameAccountDialog(initialName: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    ConfirmDialog(
        title = "Rename account",
        confirmText = "Save",
        confirmEnabled = name.isNotBlank(),
        onConfirm = { if (name.isNotBlank()) onSave(name.trim()) },
        onDismiss = onDismiss,
    ) {
        FairTextField(value = name, onValueChange = { name = it }, label = "Account name *",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
    }
}
