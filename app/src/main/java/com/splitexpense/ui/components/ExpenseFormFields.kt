package com.splitexpense.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splitexpense.SplitExpenseApplication
import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.model.findMe
import com.splitexpense.ui.theme.*

// Form fields shared by Add / Edit Expense and Scan Bill review. Change them here, once.

/** What TalkBack reads for an item split mode (the visible labels are "= Equal", "% Share", "× Qty"). */
fun ItemSplitMode.spokenLabel(): String = when (this) {
    ItemSplitMode.EQUAL -> "Split equally"
    ItemSplitMode.PERCENTAGE -> "Split by percentage"
    ItemSplitMode.QUANTITY -> "Split by quantity"
}

/** The member in [members] that is "you" (the app-wide name from Settings), or null. */
@Composable
fun rememberMeId(members: List<Member>): String? {
    val context = LocalContext.current
    val settings = remember { (context.applicationContext as SplitExpenseApplication).appSettingsManager }
    val myName by settings.myName.collectAsStateWithLifecycle()
    return remember(members, myName) { findMe(members, myName)?.id }
}

/**
 * G1 / G3 — Paid by: a select field (avatar + name) opening a menu of avatar rows; the selected
 * row sits on `tile` with a ✓, and "you" reads "Swapnil (you)".
 */
@Composable
fun PaidBySelector(
    members: List<Member>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    meId: String? = rememberMeId(members),
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = members.firstOrNull { it.id == selectedId }
    val p = MaterialTheme.palette
    Box(modifier) {
        FairSelectField(
            label = "Paid by",
            value = selected?.name ?: "Choose",
            onClick = { expanded = true },
            onClickLabel = "Change who paid",
            modifier = Modifier.fillMaxWidth(),
            leading = selected?.let { s -> { Avatar(s.name, size = 20.dp, isYou = s.id == meId) } }
        )
        FairDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.widthIn(min = 260.dp)) {
            members.forEach { member ->
                val isSel = member.id == selectedId
                DropdownMenuItem(
                    text = {
                        Text(
                            if (member.id == meId) "${member.name} (you)" else member.name,
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp,
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal)
                        )
                    },
                    leadingIcon = { Avatar(member.name, size = 30.dp, isYou = member.id == meId) },
                    trailingIcon = if (isSel) ({ Icon(Lucide.Check, contentDescription = "Selected", tint = p.ink) }) else null,
                    onClick = { onSelect(member.id); expanded = false },
                    modifier = Modifier.heightIn(min = 52.dp).background(if (isSel) p.tile else Color.Transparent)
                )
            }
        }
    }
}

/**
 * Category chips with icons and full names (README › Category chips). Wrapping rows on Add expense
 * (G1); [singleRow] scrolls them sideways (Scan review, H4).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryChips(selected: Category, onSelect: (Category) -> Unit, modifier: Modifier = Modifier, singleRow: Boolean = false) {
    if (singleRow) {
        Row(
            modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Category.entries.forEach { CategoryChip(it, it == selected, { onSelect(it) }) }
        }
    } else {
        FlowRow(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Category.entries.forEach { CategoryChip(it, it == selected, { onSelect(it) }) }
        }
    }
}

/** "Category" label + chips (kept under the old name used by Scan review). */
@Composable
fun CategoryGrid(selected: Category, onSelect: (Category) -> Unit) = CategoryChips(selected, onSelect)

/** 14 sp / 600 form section label ("Category", "Split among · 3"). */
@Composable
fun FormLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelLarge, modifier = modifier.semantics { heading() })
}

/** 26 dp `field` circle with a 12 sp / 700 number (bill item index). */
@Composable
fun IndexCircle(number: Int, modifier: Modifier = Modifier) {
    Box(modifier.size(26.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.palette.actionContainer),
        contentAlignment = androidx.compose.ui.Alignment.Center) {
        Text("$number", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.palette.onActionContainer)
    }
}
