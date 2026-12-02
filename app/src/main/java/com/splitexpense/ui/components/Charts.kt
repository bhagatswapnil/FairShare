package com.splitexpense.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.splitexpense.data.model.formatPercent
import com.splitexpense.ui.theme.*
import com.splitexpense.util.formatCurrency
import kotlin.math.atan2
import kotlin.math.sqrt

data class ChartEntry(val label: String, val value: Double, val color: Color)

// ── Interactive donut ─────────────────────────────────────────────────────────
// Tapping a slice (or its legend row) highlights it — others dim, a gap separates it — and shows
// its amount, label and share in the hole. The legend lists every entry (never truncated), each
// with its amount and percentage, so the chart is never colour-only.

@Composable
fun InteractivePieChart(
    entries: List<ChartEntry>,
    modifier: Modifier = Modifier,
    chartSize: Dp = 220.dp,
    currencySymbol: String = "₹",
    /** Colour behind the donut (the hole and the selection gap). */
    holeColor: Color = MaterialTheme.fs.card,
) {
    if (entries.isEmpty()) return

    val total = entries.sumOf { it.value }.coerceAtLeast(0.01)
    var selectedIndex by remember(entries) { mutableIntStateOf(-1) }
    val sliceAngles: List<Pair<Float, Float>> = remember(entries, total) {
        var start = -90f
        entries.map { entry ->
            val sweep = (entry.value / total * 360.0).toFloat()
            (start to sweep).also { start += sweep }
        }
    }
    val innerRatio = 0.62f

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(chartSize), contentAlignment = Alignment.Center) {
            Canvas(
                Modifier
                    .size(chartSize)
                    .pointerInput(entries) {
                        detectTapGestures { tap ->
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val dx = tap.x - cx
                            val dy = tap.y - cy
                            val dist = sqrt(dx * dx + dy * dy)
                            val outerR = minOf(size.width, size.height) / 2f
                            if (dist < outerR * innerRatio || dist > outerR) {
                                selectedIndex = -1
                                return@detectTapGestures
                            }
                            // Angle measured clockwise from 12 o'clock, matching the slices.
                            val angle = ((Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) + 90.0 + 360.0) % 360.0).toFloat()
                            var cum = 0f
                            var found = -1
                            sliceAngles.forEachIndexed { i, (_, sweep) ->
                                if (found == -1 && angle >= cum && angle < cum + sweep) found = i
                                cum += sweep
                            }
                            selectedIndex = if (found == selectedIndex) -1 else found
                        }
                    }
            ) {
                val outerR = size.minDimension / 2f
                val innerR = outerR * innerRatio
                val midR = (innerR + outerR) / 2f
                val ringW = outerR - innerR
                val center = Offset(size.width / 2f, size.height / 2f)
                val topLeft = Offset(center.x - midR, center.y - midR)
                val arcSize = Size(midR * 2f, midR * 2f)
                val hasSel = selectedIndex >= 0
                val gapPx = 2.5.dp.toPx()
                val single = entries.size == 1

                sliceAngles.forEachIndexed { i, (start, sweep) ->
                    if (i != selectedIndex) {
                        drawArc(
                            color = entries[i].color.copy(alpha = if (hasSel) 0.3f else 1f),
                            startAngle = start,
                            sweepAngle = if (single) sweep else (sweep - 1f).coerceAtLeast(0.1f),
                            useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(width = ringW)
                        )
                    }
                }
                if (hasSel) {
                    val (start, sweep) = sliceAngles[selectedIndex]
                    drawArc(holeColor, start, sweep, false, topLeft, arcSize, style = Stroke(width = ringW + gapPx * 2f))
                    drawArc(
                        entries[selectedIndex].color, start,
                        if (single) sweep else (sweep - 1f).coerceAtLeast(0.1f),
                        false, topLeft, arcSize, style = Stroke(width = ringW + gapPx)
                    )
                }
                drawCircle(holeColor, radius = innerR - gapPx, center = center)
            }

            // Centre text
            val sel = entries.getOrNull(selectedIndex)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.widthIn(max = chartSize * innerRatio * 0.95f)
            ) {
                Text(
                    formatCurrency(sel?.value ?: total, currencySymbol),
                    style = MonoAmount, color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center, maxLines = 1, softWrap = false
                )
                Text(
                    sel?.label ?: "Total spent",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (sel != null) {
                    Text(formatPercent(Math.round(sel.value / total * 1000) / 10.0), style = MonoCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            entries.forEachIndexed { i, entry ->
                val isSelected = i == selectedIndex
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(ShapeDefault)
                        .background(if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
                        .selectable(selected = isSelected, role = Role.Button) { selectedIndex = if (isSelected) -1 else i }
                        .heightIn(min = MinTouchTarget)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(entry.color))
                    Text(
                        entry.label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(formatCurrency(entry.value, currencySymbol), style = MonoAmount)
                    Text(
                        formatPercent(Math.round(entry.value / total * 100).toDouble()),
                        style = MonoCaption, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 40.dp)
                    )
                }
            }
        }
    }
}

// ── Member balances ───────────────────────────────────────────────────────────

/**
 * One row per member: name, signed amount (+ owed / − owes) and an Owed / Owes badge, then a bar
 * scaled to the largest balance — sign, word and colour together, never colour alone.
 */
@Composable
fun MemberBalanceChart(balances: List<Pair<String, Double>>, currencySymbol: String, modifier: Modifier = Modifier) {
    if (balances.isEmpty()) return
    val fs = MaterialTheme.fs
    val max = balances.maxOf { kotlin.math.abs(it.second) }.coerceAtLeast(0.01)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        balances.forEach { (name, balance) ->
            val tone = if (balance >= 0) fs.income else fs.expense
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(formatCurrency(balance, currencySymbol, signed = true), style = MonoAmount, color = tone.color)
                    TonePill(if (balance >= 0) "Owed" else "Owes", tone,
                        textStyle = MaterialTheme.typography.labelSmall, shape = ShapeSm)
                }
                LinearProgressIndicator(
                    progress = { (kotlin.math.abs(balance) / max).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(ShapeFull),
                    color = tone.color,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    gapSize = 0.dp,
                    drawStopIndicator = {}
                )
            }
        }
    }
}
