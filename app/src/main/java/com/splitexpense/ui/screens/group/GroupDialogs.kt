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

// ── Dialogs ───────────────────────────────────────────────────────────────────

/** Confirmation for a destructive action: error-coloured confirm button, plain cancel. */
@Composable
internal fun DestructiveDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismiss: String = "Cancel",
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismiss) } }
    )
}

/** Adds members one after another; stays open (listing who's in the group) until Done. */
@Composable
internal fun AddMemberDialog(
    existingMembers: List<Member>,
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.PersonAdd, contentDescription = null) },
        title = { Text("Add members") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Name *") }, singleLine = true,
                    shape = ShapeDefault, colors = fsFieldColors(), modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = email, onValueChange = { email = it },
                    label = { Text("Email (optional)") }, singleLine = true,
                    shape = ShapeDefault, colors = fsFieldColors(), modifier = Modifier.fillMaxWidth()
                )
                TonalPillButton(
                    "Add member",
                    onClick = {
                        if (name.isNotBlank()) {
                            onAdd(name.trim(), email.trim())
                            name = ""
                            email = ""
                        }
                    },
                    enabled = name.isNotBlank(),
                    icon = Icons.Outlined.PersonAdd,
                    modifier = Modifier.fillMaxWidth()
                )
                if (existingMembers.isNotEmpty()) {
                    Hairline()
                    SectionLabel("${existingMembers.size} ${if (existingMembers.size == 1) "member" else "members"} in this group")
                    existingMembers.forEach { member ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MemberAvatar(member.name, member.avatarColor, size = 32.dp)
                            Column {
                                Text(member.name, style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (member.email.isNotBlank()) {
                                    Text(member.email, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
internal fun EditGroupDialog(
    initialName: String,
    initialDescription: String,
    initialEmoji: String,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String, emoji: String) -> Unit
) {
    var name        by rememberSaveable { mutableStateOf(initialName) }
    var description by rememberSaveable { mutableStateOf(initialDescription) }
    var emoji       by rememberSaveable { mutableStateOf(initialEmoji) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = emoji, onValueChange = { if (it.length <= 2) emoji = it },
                        label = { Text("Badge") }, singleLine = true,
                        shape = ShapeDefault, colors = fsFieldColors(), modifier = Modifier.width(88.dp)
                    )
                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        label = { Text("Group name *") }, singleLine = true,
                        shape = ShapeDefault, colors = fsFieldColors(), modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = description, onValueChange = { description = it },
                    label = { Text("Description (optional)") }, singleLine = true,
                    shape = ShapeDefault, colors = fsFieldColors(), modifier = Modifier.fillMaxWidth()
                )
                // Currency isn't edited per group — it's one app-wide setting (Home ⋮ → Currency).
            }
        },
        confirmButton = {
            Button(onClick = { if (name.isNotBlank()) onSave(name, description, emoji) }, enabled = name.isNotBlank()) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun RenameAccountDialog(initialName: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename account") },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("Account name *") }, singleLine = true,
                shape = ShapeDefault, colors = fsFieldColors(), modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { if (name.isNotBlank()) onSave(name.trim()) }, enabled = name.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
