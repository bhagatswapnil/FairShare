package com.splitexpense.ui.screens.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.splitexpense.SplitExpenseApplication
import com.splitexpense.ui.theme.Archivo
import com.splitexpense.ui.theme.palette
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** The ring's sweep, then how long the finished splash holds before Home (≈ 1.8 s in all). */
private const val SWEEP_MS = 1100
private const val HOLD_MS = 700L

/**
 * A1 — paper background, brand stack in the bottom-left: 96 dp accent tile with "F", the
 * "Fair**Share**" wordmark, the tagline and three feature pills. Above it, filling the otherwise
 * empty top, a decorative split ring ([SplitMotif]) that sweeps in — the only animation; the brand
 * stack is there from the first frame. Leaves once the database is open (first read of the groups
 * table) and the ring has swept in ([SWEEP_MS]) and held for [HOLD_MS].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SplashScreen(onComplete: () -> Unit) {
    val context = LocalContext.current
    // The brand stack is drawn fully on the first frame (no fade-in: start-up already shows blank
    // paper); only the ring animates.
    val sweep = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        val app = context.applicationContext as SplitExpenseApplication
        val dbReady = async { runCatching { app.repository.getAllGroups().first() } }
        val shown = async {
            sweep.animateTo(1f, tween(SWEEP_MS, easing = FastOutSlowInEasing))
            delay(HOLD_MS)
        }
        dbReady.await()
        shown.await()
        onComplete()
    }

    val p = MaterialTheme.palette
    Column(Modifier.fillMaxSize().background(p.bg).systemBarsPadding()) {
        // The free space above the brand stack: the ring sizes itself to it, so short screens get a
        // smaller ring instead of an overlap.
        SplitMotif(sweep.value, Modifier.weight(1f).fillMaxWidth())
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 64.dp)
                .semantics(mergeDescendants = true) { contentDescription = "FairShare. Split bills. Not friendships." },
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                Modifier.size(96.dp).clip(RoundedCornerShape(28.dp)).background(p.accent),
                contentAlignment = Alignment.Center
            ) {
                Text("F", color = Color(0xFFF3F2F2), fontFamily = Archivo, fontWeight = FontWeight.ExtraBold, fontSize = 52.sp)
            }
            Text(
                buildAnnotatedString {
                    append("Fair")
                    withStyle(SpanStyle(color = p.accent)) { append("Share") }
                },
                style = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.ExtraBold, fontSize = 44.sp,
                    lineHeight = 44.sp, letterSpacing = (-0.03).em),
                color = p.ink
            )
            Text("Split bills. Not friendships.", style = TextStyle(fontFamily = Archivo, fontSize = 17.sp, lineHeight = 24.sp), color = p.ink2)
            FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Fair splits", "Settle up", "PDF export").forEach {
                    Text(
                        it,
                        style = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
                        color = p.ink,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(p.field).padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

/**
 * Decorative "split" ring, like the app's category donut: four slices (38 / 27 / 20 / 15 %) in
 * accent, ink, faded accent and chip, separated by small gaps, bleeding off the right edge.
 * [progress] 0→1 sweeps clockwise round the ring from 12 o'clock, filling the slices one after
 * another. Purely decorative (no semantics).
 */
@Composable
private fun SplitMotif(progress: Float, modifier: Modifier) {
    val p = MaterialTheme.palette
    val slices = listOf(
        0.38f to p.accent,
        0.27f to p.ink,
        0.20f to p.accent.copy(alpha = 0.4f),
        0.15f to p.chip,
    )
    Canvas(modifier) {
        val r = minOf(size.width * 0.62f, size.height * 0.46f)
        if (r <= 0f) return@Canvas
        val ring = r * 0.42f
        val arcR = r - ring / 2f
        val center = Offset(size.width - r * 0.38f, size.height * 0.52f)
        val gap = 4f
        val drawn = 360f * progress   // how far round the ring the sweep has reached
        var start = -90f
        var offset = 0f
        for ((share, color) in slices) {
            val full = 360f * share
            val sweepAngle = (minOf(drawn - offset, full) - gap).coerceAtLeast(0f)
            offset += full
            if (sweepAngle <= 0f) { start += full; continue }
            drawArc(
                color = color,
                startAngle = start + gap / 2f,
                sweepAngle = sweepAngle,
                useCenter = false,
                topLeft = center - Offset(arcR, arcR),
                size = Size(arcR * 2f, arcR * 2f),
                style = Stroke(width = ring)
            )
            start += full
        }
    }
}
