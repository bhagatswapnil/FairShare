package com.splitexpense.ui.screens.splash

import androidx.compose.animation.core.Animatable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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

/** Minimum time the splash stays up, so it reads as a deliberate frame rather than a flicker. */
private const val MIN_SPLASH_MS = 600L

/**
 * A1 — paper background, brand stack in the bottom-left: 96 dp accent tile with "F", the
 * "Fair**Share**" wordmark, the tagline and three feature pills. Leaves as soon as the database is
 * open (first read of the groups table) and at least [MIN_SPLASH_MS] has passed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SplashScreen(onComplete: () -> Unit) {
    val context = LocalContext.current
    val alpha = remember { Animatable(0f) }
    val lift = remember { Animatable(16f) }

    LaunchedEffect(Unit) {
        val app = context.applicationContext as SplitExpenseApplication
        val dbReady = async { runCatching { app.repository.getAllGroups().first() } }
        val shown = async {
            async { alpha.animateTo(1f, tween(300)) }
            lift.animateTo(0f, tween(400))
            delay(MIN_SPLASH_MS)
        }
        dbReady.await()
        shown.await()
        onComplete()
    }

    val p = MaterialTheme.palette
    Column(
        Modifier
            .fillMaxSize()
            .background(p.bg)
            .systemBarsPadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 64.dp)
            .graphicsLayer { this.alpha = alpha.value; translationY = lift.value * density }
            .semantics(mergeDescendants = true) { contentDescription = "FairShare. Split bills. Not friendships." },
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.Bottom)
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
