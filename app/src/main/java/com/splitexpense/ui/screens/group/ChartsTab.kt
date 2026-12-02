package com.splitexpense.ui.screens.group

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.model.MemberBalance
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.Space
import com.splitexpense.util.color
import com.splitexpense.util.displayName

@Composable
internal fun ChartsTab(
    categorySpending: Map<Category, Double>,
    balances: List<MemberBalance>,
    expenseCount: Int,
    currencySymbol: String
) {
    if (categorySpending.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(horizontal = Space.page)) {
            EmptyState(
                icon = Icons.Outlined.DonutLarge,
                title = "No chart data yet",
                body = if (expenseCount == 0) "Add an expense to see spending by category."
                else "$expenseCount expense(s) found but category data is still loading."
            )
        }
        return
    }

    // Column + verticalScroll (not LazyColumn) avoids unbounded-height Canvas measurement.
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = Space.page, end = Space.page, top = Space.sm, bottom = Space.xl),
        verticalArrangement = Arrangement.spacedBy(Space.sm)
    ) {
        ChartCard("Spending by category") {
            val entries = categorySpending.entries.sortedByDescending { it.value }
                .map { (cat, amt) -> ChartEntry(cat.displayName(), amt, cat.color()) }
            InteractivePieChart(entries = entries, modifier = Modifier.fillMaxWidth(), currencySymbol = currencySymbol)
        }

        // Per member (not account-merged) — only when someone has a non-zero balance.
        val nonZero = balances.filter { kotlin.math.abs(it.netBalance) > 0.01 }
        if (nonZero.isNotEmpty()) {
            ChartCard("Member balances") {
                Text("+ is owed to them, − is what they owe.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                MemberBalanceChart(
                    balances = nonZero.sortedByDescending { it.netBalance }.map { it.memberName to it.netBalance },
                    currencySymbol = currencySymbol,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun ChartCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    FsCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Space.md)) {
            SectionLabel(title)
            Spacer(Modifier.height(Space.md))
            content()
        }
    }
}
