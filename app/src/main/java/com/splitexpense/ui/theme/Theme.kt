package com.splitexpense.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.ui.platform.LocalContext

/** Settings › Theme. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * The FairShare "Warm paper" theme. Follows the system light/dark setting unless [themeMode]
 * overrides it. [dynamicColor] ("Match wallpaper colours", Android 12+) swaps the paper and ink
 * roles for the wallpaper scheme; money colours are only harmonised, never replaced. Otherwise
 * [accent] (Settings › Appearance) colours actions, tiles and avatars.
 */
@Composable
fun FairShareTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    accent: AccentColor = AccentColor.DEFAULT,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val useDynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val baseMoney = if (dark) DarkMoney else LightMoney
    val (scheme, palette, money) = if (useDynamic) {
        val dyn = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        val money = remember(dyn.primary, dark) { baseMoney.harmonizedWith(dyn.primary) }
        Triple(dyn.copy(error = money.owe, errorContainer = money.oweContainer,
            onError = money.oweContainer, onErrorContainer = money.owe), paletteFromDynamic(dyn, dark), money)
    } else {
        val palette = remember(dark, accent) { paletteFor(dark, accent) }
        Triple(remember(dark, accent) { schemeFor(palette, baseMoney) }, palette, baseMoney)
    }

    CompositionLocalProvider(
        LocalPalette provides palette,
        LocalMoneyColors provides money,
    ) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes) {
            CompositionLocalProvider(
                // Brand accent for the text cursor and selection handles.
                LocalTextSelectionColors provides TextSelectionColors(
                    handleColor = palette.accent, backgroundColor = palette.accent.copy(alpha = 0.3f)
                ),
                LocalContentColor provides palette.ink,
                content = content
            )
        }
    }
}
