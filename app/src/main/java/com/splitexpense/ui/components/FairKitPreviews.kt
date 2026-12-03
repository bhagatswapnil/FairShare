package com.splitexpense.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.splitexpense.data.db.entity.Category
import com.splitexpense.ui.theme.FairShareTheme
import com.splitexpense.ui.theme.NumHeadline
import com.splitexpense.ui.theme.money
import com.splitexpense.ui.theme.palette

// Light + dark previews for every kit component. The same samples feed the debug-only component
// gallery (src/debug/…/ComponentGalleryActivity) so the kit can be checked on a device.

@Preview(name = "Light", showBackground = true, widthDp = 396)
@Preview(name = "Dark", showBackground = true, widthDp = 396, uiMode = Configuration.UI_MODE_NIGHT_YES)
annotation class LightDarkPreview

@Composable
private fun PreviewFrame(content: @Composable ColumnScope.() -> Unit) = FairShareTheme {
    Column(
        Modifier.background(MaterialTheme.palette.bg).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

@Composable
internal fun SampleCard() = FairCard(Modifier.fillMaxWidth()) {
    Text("Goa Trip", style = MaterialTheme.typography.titleMedium)
    Text("Beach week with the gang", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.palette.ink2)
}

@Composable
internal fun SampleTextFields() = Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
    var name by remember { mutableStateOf("Weekend Gig") }
    FairTextField(name, { name = it }, "Group name *")
    FairTextField("", {}, "Description", placeholder = "Optional")
    FairTextField("12a", {}, "Amount", prefix = "₹ ", error = "Enter a valid amount")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SampleChips() = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    var selected by remember { mutableStateOf("Swapnil") }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Swapnil", "Arjun", "Neha").forEach { FairChip(it, it == selected, { selected = it }, checkWhenSelected = true) }
    }
    var cat by remember { mutableStateOf(Category.FOOD) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Category.entries.forEach { CategoryChip(it, it == cat, { cat = it }) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SampleButtons() = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    PillButton("Save expense", {}, Modifier.fillMaxWidth(), icon = Lucide.Check)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PillButton("Cancel", {}, style = PillStyle.Outlined)
        PillButton("Delete", {}, style = PillStyle.Destructive, size = PillSize.Dialog)
        PillButton("Settle", {}, size = PillSize.Small, icon = Lucide.Check)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PillButton("Disabled", {}, enabled = false, size = PillSize.Dialog)
        PillButton("Saving", {}, loading = true, size = PillSize.Dialog)
        FairExtendedFab("New group", Lucide.Plus, {})
    }
}

@Composable
internal fun SampleSegmented() = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    var split by remember { mutableStateOf("Equal") }
    FairSegmented(listOf("Equal", "Percent", "Amount"), split, { split = it }, { it })
    var mode by remember { mutableStateOf("=") }
    FairSegmented(listOf("=", "%", "×"), mode, { mode = it },
        label = { when (it) { "=" -> "= Equal"; "%" -> "% Share"; else -> "× Qty" } },
        a11yLabel = { when (it) { "=" -> "Split equally"; "%" -> "Split by percentage"; else -> "Split by quantity" } })
}

@Composable
internal fun SampleMoneyAndAvatars() = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    MoneyText(12438.81, "₹", style = NumHeadline, colorByBalance = true)
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        MoneyText(-6248.98, "₹", colorByBalance = true, signed = true)
        MoneyText(19006.87, "₹", colorByBalance = true, signed = true)
        MoneyText(83663.5, "₹", compact = true)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Avatar("Arjun")
        Avatar("Swapnil", isYou = true)
        AvatarStack(listOf("Arjun" to false, "Neha" to false, "Priya" to false, "Rahul" to false, "Swapnil" to true))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatusPill("₹31.4K pending", PillTone.Pending)
        StatusPill("All settled", PillTone.Owed, icon = Lucide.Check)
        StatusPill("No expenses", PillTone.Neutral)
    }
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatTile("4", "Groups", Modifier.weight(1f))
        StatTile("₹1.54L", "Total", Modifier.weight(1f))
        StatTile("₹51.3K", "Pending", Modifier.weight(1f), pending = true)
    }
    FairProgressBar(0.37f, Modifier.fillMaxWidth())
}

@Composable
internal fun SampleRows() = FairCard(contentPadding = PaddingValues(0.dp)) {
    SettingsRow("Your name", subtitle = "Swapnil · found in 3 of 4 groups", icon = Lucide.User, chevron = true, onClick = {})
    FairDivider()
    var on by remember { mutableStateOf(false) }
    SettingsRow("Match wallpaper colours", subtitle = "Money colours stay fixed", onClick = { on = !on },
        trailing = { FairSwitch(on, null) })
    FairDivider()
    RadioRow(true, {}, "Indian Rupee", leading = "₹", trailing = "INR", modifier = Modifier.padding(8.dp))
}

@Composable
internal fun SampleNav() {
    var tab by remember { mutableIntStateOf(0) }
    GroupBottomNav(tab, { tab = it })
}

/** Dialog body as it renders inside [ConfirmDialog] (dialogs can't be shown inline in a preview). */
@Composable
internal fun SampleDialogBody() = Column(
    Modifier.fillMaxWidth().background(MaterialTheme.palette.card, com.splitexpense.ui.theme.ShapeDialog).padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
) {
    IconTile(Lucide.Trash, size = 44.dp, container = MaterialTheme.money.oweContainer, tint = MaterialTheme.money.owe)
    Text("Delete expense?", style = MaterialTheme.typography.headlineSmall)
    Text("\"Cashew & souvenirs\" (₹1,850.00) will be permanently deleted.", style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.palette.ink2)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End)) {
        PillButton("Cancel", {}, style = PillStyle.Text, size = PillSize.Dialog)
        PillButton("Delete", {}, style = PillStyle.Destructive, size = PillSize.Dialog)
    }
}

@LightDarkPreview @Composable private fun FairCardPreview() = PreviewFrame { SampleCard() }
@LightDarkPreview @Composable private fun FairTextFieldPreview() = PreviewFrame { SampleTextFields() }
@LightDarkPreview @Composable private fun FairChipPreview() = PreviewFrame { SampleChips() }
@LightDarkPreview @Composable private fun PillButtonPreview() = PreviewFrame { SampleButtons() }
@LightDarkPreview @Composable private fun FairSegmentedPreview() = PreviewFrame { SampleSegmented() }
@LightDarkPreview @Composable private fun MoneyAvatarPreview() = PreviewFrame { SampleMoneyAndAvatars() }
@LightDarkPreview @Composable private fun RowsPreview() = PreviewFrame { SampleRows() }
@LightDarkPreview @Composable private fun GroupBottomNavPreview() = PreviewFrame { SampleNav() }
@LightDarkPreview @Composable private fun ConfirmDialogPreview() = PreviewFrame { SampleDialogBody() }

/** Bottom sheet body as it renders inside [FairBottomSheet]. */
@LightDarkPreview @Composable private fun FairBottomSheetPreview() = PreviewFrame {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.palette.card, com.splitexpense.ui.theme.ShapeSheet).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Create group", style = MaterialTheme.typography.titleLarge)
        FairTextField("Weekend Gig", {}, "Group name *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { SheetActions("Create group", {}, {}) }
    }
}
