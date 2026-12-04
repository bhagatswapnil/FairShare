package com.splitexpense.ui.screens.group

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.model.MemberBalance
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.Space
import com.splitexpense.ui.theme.palette
import com.splitexpense.util.color
import com.splitexpense.util.displayName

/** F1 / F2 — Spending by category (donut + legend) and Member balances (diverging bars). */
@Composable
internal fun ChartsTab(
    categorySpending: Map<Category, Double>,
    balances: List<MemberBalance>,
    expenseCount: Int,
    currencySymbol: String
) {
    if (categorySpending.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            FairEmptyState(
                icon = Lucide.ChartPie,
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
            .padding(start = Space.page, end = Space.page, top = 14.dp, bottom = Space.xl),
        verticalArrangement = Arrangement.spacedBy(Space.cardGap)
    ) {
        FairCard(Modifier.fillMaxWidth()) {
            Text("Spending by category", style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
            val entries = categorySpending.entries.sortedByDescending { it.value }
                .map { (cat, amt) -> ChartEntry(cat.displayName(), amt, cat.color()) }
            InteractivePieChart(entries = entries, modifier = Modifier.fillMaxWidth(), currencySymbol = currencySymbol)
        }

        // Per member (not account-merged) — only when someone has a non-zero balance.
        val nonZero = balances.filter { kotlin.math.abs(it.netBalance) > 0.01 }
        if (nonZero.isNotEmpty()) {
            FairCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Member balances", style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f).semantics { heading() })
                    Text("owes ← · → owed", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MaterialTheme.palette.ink2)
                }
                Spacer(Modifier.height(12.dp))
                MemberBalanceChart(
                    balances = nonZero.sortedByDescending { kotlin.math.abs(it.netBalance) }.map { it.memberName to it.netBalance },
                    currencySymbol = currencySymbol,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
