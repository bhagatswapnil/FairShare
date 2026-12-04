package com.splitexpense.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitexpense.data.model.formatMoney
import com.splitexpense.data.model.formatMoneyWhole
import com.splitexpense.data.model.formatShare
import com.splitexpense.ui.theme.*
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

data class ChartEntry(val label: String, val value: Double, val color: Color)

// ── Spending donut (F1 / F2) ───────────────────────────────────────────────────────────────────
// 200 dp donut, 28 dp ring, 3 dp gaps between slices. The exact total sits in the hole. Tapping a
// slice or its legend row selects it: the others fade to 25 % (150 ms), the selected ring thickens
// and the hole shows its label, amount and share. Every category is listed with amount and %, so
// the chart never relies on colour alone.

@Composable
fun InteractivePieChart(
    entries: List<ChartEntry>,
    modifier: Modifier = Modifier,
    chartSize: Dp = 200.dp,
    currencySymbol: String = "₹",
) {
    if (entries.isEmpty()) return
    val p = MaterialTheme.palette

    val total = entries.sumOf { it.value }.coerceAtLeast(0.01)
    var selectedIndex by rememberSaveable(entries.map { it.label }) { mutableIntStateOf(-1) }
    val sliceAngles: List<Pair<Float, Float>> = remember(entries, total) {
        var start = -90f
        entries.map { entry ->
            val sweep = (entry.value / total * 360.0).toFloat()
            (start to sweep).also { start += sweep }
        }
    }
    val alphas = entries.indices.map { i ->
        animateFloatAsState(if (selectedIndex < 0 || selectedIndex == i) 1f else 0.25f, tween(Motion.QUICK_MS), label = "slice$i")
    }
    val ring = 28.dp
    val selectedRing = 34.dp
    val sel = entries.getOrNull(selectedIndex)

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .padding(top = 14.dp, bottom = 10.dp)
                .size(chartSize)
                .semantics {
                    contentDescription = "Spending by category. Total ${formatMoney(total, currencySymbol)}." +
                        (sel?.let { " Selected ${it.label}, ${formatMoney(it.value, currencySymbol)}, ${formatShare(it.value, total)}." } ?: "")
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(entries) {
                        detectTapGestures { tap ->
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val dx = tap.x - cx
                            val dy = tap.y - cy
                            val dist = sqrt(dx * dx + dy * dy)
                            val outer = size.width * 0.5f
                            val inner = outer - selectedRing.toPx()
                            if (dist < inner || dist > outer) { selectedIndex = -1; return@detectTapGestures }
                            // Angle clockwise from 12 o'clock, matching the slices.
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
                // Ring centre-line radius: r = 70 of a 200 viewport, like the design.
                val r = size.minDimension * 0.35f
                val center = Offset(size.width / 2f, size.height / 2f)
                // 1.5 dp between slices (3 dp read as wide blank wedges, worst with many small slices).
                val gapDeg = if (entries.size == 1) 0f else Math.toDegrees((1.5.dp.toPx() / r).toDouble()).toFloat()
                sliceAngles.forEachIndexed { i, (start, sweep) ->
                    val width = if (i == selectedIndex) selectedRing.toPx() else ring.toPx()
                    drawArc(
                        color = entries[i].color.copy(alpha = alphas[i].value),
                        startAngle = start,
                        sweepAngle = (sweep - gapDeg).coerceAtLeast(0.5f),
                        useCenter = false,
                        topLeft = Offset(center.x - r, center.y - r),
                        size = Size(r * 2f, r * 2f),
                        style = Stroke(width = width)
                    )
                }
            }
            // Text fits inside the hole even with the thicker selected ring: inner radius =
            // 0.35·size − selectedRing/2, with ~12 % margin each side. Amounts shrink to fit.
            val holeText = (chartSize * 0.70f - selectedRing) * 0.76f
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(holeText)
            ) {
                if (sel != null) {
                    Text(sel.label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = p.ink2,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    FitText(formatMoney(sel.value, currencySymbol),
                        MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), holeText)
                    Text(formatShare(sel.value, total), style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = p.ink2)
                } else {
                    FitText(formatMoney(total, currencySymbol),
                        MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold), holeText)
                    Text("Total", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = p.ink2)
                }
            }
        }

        Column(Modifier.fillMaxWidth()) {
            entries.forEachIndexed { i, entry ->
                val isSelected = i == selectedIndex
                val dimmed = selectedIndex >= 0 && !isSelected
                if (i > 0 && !isSelected && i - 1 != selectedIndex) FairDivider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) p.field else Color.Transparent)
                        .selectable(selected = isSelected, role = Role.Button) { selectedIndex = if (isSelected) -1 else i }
                        .heightIn(min = MinTouchTarget)
                        .padding(horizontal = if (isSelected) 10.dp else 0.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(Modifier.size(12.dp).alpha(if (dimmed) 0.35f else 1f).clip(RoundedCornerShape(4.dp)).background(entry.color))
                    val weight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                    val color = if (dimmed) p.ink2 else p.ink
                    Text(entry.label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = weight), color = color,
                        modifier = Modifier.weight(1f))
                    Text(formatMoney(entry.value, currencySymbol),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (dimmed) FontWeight.Normal else FontWeight.SemiBold),
                        color = color, maxLines = 1)
                    Text(formatShare(entry.value, total), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = weight),
                        color = if (isSelected) p.ink else p.ink2, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 40.dp))
                }
            }
        }
    }
}

// ── Member balances (F2) ───────────────────────────────────────────────────────────────────────

/**
 * Diverging bars around a centre axis: what someone owes grows left in `owe`, what they're owed
 * grows right in `owed`, scaled to the largest balance. Each row also carries a signed label
 * ("+₹19,007" / "−₹15,483"), so the meaning never rests on colour or side alone.
 */
@Composable
fun MemberBalanceChart(balances: List<Pair<String, Double>>, currencySymbol: String, modifier: Modifier = Modifier) {
    if (balances.isEmpty()) return
    val p = MaterialTheme.palette
    val m = MaterialTheme.money
    val max = balances.maxOf { abs(it.second) }.coerceAtLeast(0.01)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        balances.forEach { (name, balance) ->
            val owed = balance >= 0
            val fraction = (abs(balance) / max).toFloat().coerceIn(0f, 1f)
            val label = formatMoneyWhole(balance, currencySymbol, signed = true)
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                    contentDescription = "$name, ${if (owed) "is owed" else "owes"} ${formatMoneyWhole(abs(balance), currencySymbol)}"
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(62.dp))
                // Left half: owes bars grow towards the axis from the left.
                Box(Modifier.weight(1f).height(14.dp), contentAlignment = Alignment.CenterEnd) {
                    if (!owed) {
                        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight()
                            .clip(RoundedCornerShape(topStart = 7.dp, bottomStart = 7.dp)).background(m.owe))
                    }
                }
                Box(Modifier.width(1.dp).height(14.dp).background(p.chip))
                Box(Modifier.weight(1f).height(14.dp), contentAlignment = Alignment.CenterStart) {
                    if (owed) {
                        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight()
                            .clip(RoundedCornerShape(topEnd = 7.dp, bottomEnd = 7.dp)).background(m.owed))
                    }
                }
                Text(label, style = MaterialTheme.typography.labelMedium, color = if (owed) m.owed else m.owe,
                    textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.widthIn(min = 78.dp))
            }
        }
    }
}

/**
 * One line of [text] in [style], shrunk (down to 9 sp) until it fits [maxWidth] — for amounts in
 * the donut hole, which can't wrap or ellipsize.
 */
@Composable
private fun FitText(text: String, style: TextStyle, maxWidth: Dp) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val fitted = remember(text, style, maxWidth, density) {
        val limit = with(density) { maxWidth.roundToPx() }
        var size = style.fontSize.value
        var s = style
        while (size > 9f && measurer.measure(text, s, softWrap = false, maxLines = 1).size.width > limit) {
            size -= 0.5f
            s = style.copy(fontSize = size.sp, lineHeight = (size * 1.25f).sp)
        }
        s
    }
    Text(text, style = fitted, maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
}
