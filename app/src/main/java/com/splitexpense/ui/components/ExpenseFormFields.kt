package com.splitexpense.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.model.MINUS_SIGN
import com.splitexpense.data.model.formatPercent
import com.splitexpense.data.model.parseAmount
import com.splitexpense.data.model.sanitizeDecimalInput
import com.splitexpense.data.model.toWeightInput
import com.splitexpense.ui.screens.ItemFormState
import com.splitexpense.ui.theme.*
import com.splitexpense.util.color
import com.splitexpense.util.displayName
import com.splitexpense.util.formatCurrency
import com.splitexpense.util.icon

// Form fields shared by Add / Edit Expense and Scan Bill review. Change them here, once.

/** What TalkBack reads for an item split mode (the visible labels are "=", "%", "Qty"). */
fun ItemSplitMode.spokenLabel(): String = when (this) {
    ItemSplitMode.EQUAL -> "Split equally"
    ItemSplitMode.PERCENTAGE -> "Split by percentage"
    ItemSplitMode.QUANTITY -> "Split by quantity"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaidBySelector(
    members: List<Member>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = members.firstOrNull { it.id == selectedId }

    Column(modifier) {
        FieldLabel("Paid by")
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = selected?.name ?: "",
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                leadingIcon = {
                    if (selected != null) MemberAvatar(selected.name, selected.avatarColor, size = 24.dp)
                    else Icon(Icons.Outlined.Person, contentDescription = null)
                },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                shape = ShapeDefault,
                colors = fsFieldColors(),
                textStyle = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                members.forEach { member ->
                    DropdownMenuItem(
                        text = { Text(member.name, style = MaterialTheme.typography.bodyMedium) },
                        onClick = { onSelect(member.id); expanded = false },
                        leadingIcon = { MemberAvatar(member.name, member.avatarColor, size = 28.dp) },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                    )
                }
            }
        }
    }
}

/**
 * All 9 categories as a 3×3 grid of radio tiles (2 columns at large font sizes, where
 * "Entertainment" can't fit a third of the width).
 */
@Composable
fun CategoryGrid(selected: Category, onSelect: (Category) -> Unit) {
    val columns = if (LocalDensity.current.fontScale >= 1.3f) 2 else 3
    val dark = MaterialTheme.fs.isDark
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Category.entries.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { cat ->
                    val active = cat == selected
                    val (tile, accent) = categoryTileColors(cat.color(), dark)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(ShapeDefault)
                            .background(if (active) tile else MaterialTheme.colorScheme.surfaceContainerHigh)
                            .then(if (active) Modifier.border(BorderStroke(1.5.dp, accent), ShapeDefault) else Modifier)
                            .selectable(selected = active, role = Role.RadioButton) { onSelect(cat) }
                            .heightIn(min = 52.dp)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                    ) {
                        Icon(cat.icon(), contentDescription = null,
                            tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp))
                        Text(
                            cat.displayName(),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
