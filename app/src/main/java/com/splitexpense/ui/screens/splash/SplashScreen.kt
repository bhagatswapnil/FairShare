package com.splitexpense.ui.screens.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import com.splitexpense.R
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SplashBg     = Color(0xFF0D0D0D)
private val SplashBorder = Color(0xFF2E2E2E)
private val SplashText   = Color(0xFFF2F2F2)
private val SplashText3  = Color(0xFF5A5A5A)

@Composable
fun SplashScreen(onComplete: () -> Unit) {

    val logoScale  = remember { Animatable(0.25f) }
    val logoAlpha  = remember { Animatable(0f) }
    val textAlpha  = remember { Animatable(0f) }
    val textOffset = remember { Animatable(32f) }
    val tagAlpha   = remember { Animatable(0f) }
    val dotsAlpha  = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch { logoAlpha.animateTo(1f, tween(350)) }
        launch {
            logoScale.animateTo(
                1f,
                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
            )
        }
        delay(300)
        launch { textAlpha.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
        launch { textOffset.animateTo(0f, tween(450, easing = FastOutSlowInEasing)) }
        delay(200)
        launch { tagAlpha.animateTo(1f, tween(400)) }
        delay(200)
        launch { dotsAlpha.animateTo(1f, tween(300)) }
        delay(1400)
        onComplete()
    }

    Box(
        modifier = Modifier.fillMaxSize().background(SplashBg),
        contentAlignment = Alignment.Center
    ) {
        // Subtle grid
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 32.dp.toPx()
            val gridColor = SplashBorder.copy(alpha = 0.4f)
            var x = 0f
            while (x <= size.width) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), 0.5f)
                x += step
            }
            var y = 0f
            while (y <= size.height) {
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 0.5f)
                y += step
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        ) {
            // Logo tile — cream background matches launcher icon
            Box(
                modifier = Modifier
                    .size(110.dp)
                    .scale(logoScale.value)
                    .alpha(logoAlpha.value)
                    .clip(RoundedCornerShape(28.dp))
                    .background(colorResource(id = R.color.ic_launcher_background)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.mipmap.ic_launcher_foreground),
                    contentDescription = "App Icon",
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.height(36.dp))

            Text(
                text          = "FairShare",
                fontSize      = 42.sp,
                fontWeight    = FontWeight.Bold,
                color         = SplashText,
                letterSpacing = (-1).sp,
                textAlign     = TextAlign.Center,
                modifier      = Modifier
                    .alpha(textAlpha.value)
                    .padding(bottom = (textOffset.value * 0.5f).dp)
            )

            Spacer(Modifier.height(10.dp))

            Text(
                text       = "Split bills. Not friendships.",
                fontSize   = 15.sp,
                fontWeight = FontWeight.Medium,
                color      = SplashText.copy(alpha = 0.75f),
                textAlign  = TextAlign.Center,
                modifier   = Modifier.alpha(tagAlpha.value)
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 56.dp)
                .alpha(dotsAlpha.value),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FeaturePills()
        }
    }
}

@Composable
private fun FeaturePills() {
    val pills = listOf("Fair splits", "Settle up", "PDF export")
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        pills.forEach { label ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF1C1C1C))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text          = label,
                    fontSize      = 10.sp,
                    color         = SplashText3,
                    fontWeight    = FontWeight.Normal,
                    letterSpacing = 0.5.sp
                )
            }
        }
    }
}
