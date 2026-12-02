package com.splitexpense.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

// ── Material 3 schemes ───────────────────────────────────────────────────────
// Neutral (zinc) surfaces with no green tint; emerald is reserved for primary actions, active
// states and money owed to you. Dynamic colour (Material You) is deliberately not used.

val LightScheme: ColorScheme = lightColorScheme(
    primary                 = Color(0xFF00633F),
    onPrimary               = Color(0xFFFFFFFF),
    primaryContainer        = Color(0xFFC6FFDB),
    onPrimaryContainer      = Color(0xFF002112),
    inversePrimary          = Color(0xFF78DAA6),
    secondary               = Color(0xFF436651),
    onSecondary             = Color(0xFFFFFFFF),
    secondaryContainer      = Color(0xFFC2E9CF),
    onSecondaryContainer    = Color(0xFF143725),
    tertiary                = Color(0xFF8F3B3B),
    onTertiary              = Color(0xFFFFFFFF),
    tertiaryContainer       = Color(0xFFFFDAD8),
    onTertiaryContainer     = Color(0xFF400106),
    error                   = Color(0xFFBA1A1A),
    onError                 = Color(0xFFFFFFFF),
    errorContainer          = Color(0xFFFFDAD6),
    onErrorContainer        = Color(0xFF410002),
    background              = Color(0xFFFAFAFA),
    onBackground            = Color(0xFF18181B),
    surface                 = Color(0xFFFAFAFA),
    onSurface               = Color(0xFF18181B),
    surfaceVariant          = Color(0xFFE4E4E7),
    onSurfaceVariant        = Color(0xFF52525B),
    surfaceTint             = Color(0xFF00633F),
    inverseSurface          = Color(0xFF27272A),
    inverseOnSurface        = Color(0xFFF4F4F5),
    outline                 = Color(0xFF71717A),
    outlineVariant          = Color(0xFFD4D4D8),
    scrim                   = Color(0xFF000000),
    surfaceBright           = Color(0xFFFAFAFA),
    surfaceDim              = Color(0xFFDADADD),
    surfaceContainerLowest  = Color(0xFFFFFFFF),
    surfaceContainerLow     = Color(0xFFF4F4F5),
    surfaceContainer        = Color(0xFFEEEEF0),
    surfaceContainerHigh    = Color(0xFFE4E4E7),
    surfaceContainerHighest = Color(0xFFD4D4D8),
)

val DarkScheme: ColorScheme = darkColorScheme(
    primary                 = Color(0xFF78DAA6),
    onPrimary               = Color(0xFF003822),
    primaryContainer        = Color(0xFF0A5236),
    onPrimaryContainer      = Color(0xFFC6FFDB),
    inversePrimary          = Color(0xFF00633F),
    secondary               = Color(0xFFA9CFB6),
    onSecondary             = Color(0xFF143725),
    secondaryContainer      = Color(0xFF2B4E3B),
    onSecondaryContainer    = Color(0xFFD3FAE0),
    tertiary                = Color(0xFFFFB3B0),
    onTertiary              = Color(0xFF5E1519),
    tertiaryContainer       = Color(0xFF7C2C2D),
    onTertiaryContainer     = Color(0xFFFFEEED),
    error                   = Color(0xFFFFB4AB),
    onError                 = Color(0xFF690005),
    errorContainer          = Color(0xFF7A161A),
    onErrorContainer        = Color(0xFFFFDAD6),
    background              = Color(0xFF0B0B0D),
    onBackground            = Color(0xFFF2F2F4),
    surface                 = Color(0xFF0B0B0D),
    onSurface               = Color(0xFFF2F2F4),
    surfaceVariant          = Color(0xFF232327),
    onSurfaceVariant        = Color(0xFFA8A8B0),
    surfaceTint             = Color(0xFF78DAA6),
    inverseSurface          = Color(0xFFF2F2F4),
    inverseOnSurface        = Color(0xFF18181B),
    outline                 = Color(0xFF6E6E78),
    outlineVariant          = Color(0xFF36363C),
    scrim                   = Color(0xFF000000),
    surfaceBright           = Color(0xFF2E2E33),
    surfaceDim              = Color(0xFF0B0B0D),
    surfaceContainerLowest  = Color(0xFF070708),
    surfaceContainerLow     = Color(0xFF141416),
    surfaceContainer        = Color(0xFF1A1A1D),
    surfaceContainerHigh    = Color(0xFF232327),
    surfaceContainerHighest = Color(0xFF2E2E33),
)

// ── Fixed financial semantics ────────────────────────────────────────────────

/** A colour role with its container, like Material's primary / primaryContainer pairs. */
@Immutable
data class ToneSet(
    val color: Color,
    val onColor: Color,
    val container: Color,
    val onContainer: Color,
)

/**
 * App-specific colours that Material's scheme doesn't have. `income` = owed to you / settled,
 * `expense` = you owe / borrowed, `pending` = unsettled / proportional adjustments.
 * Never colour-only: pair these with a sign, word or icon.
 */
@Immutable
data class FairShareColors(
    val isDark: Boolean,
    val income: ToneSet,
    val expense: ToneSet,
    val pending: ToneSet,
    /** Hairline around cards: visible in light mode (white on near-white), none in dark mode. */
    val cardBorder: Color,
    /** Background of standard list cards. */
    val card: Color,
)

val LightFairShareColors = FairShareColors(
    isDark  = false,
    income  = ToneSet(Color(0xFF00633F), Color(0xFFFFFFFF), Color(0xFFD1F7E5), Color(0xFF002112)),
    expense = ToneSet(Color(0xFFBA1A1A), Color(0xFFFFFFFF), Color(0xFFFDE8E8), Color(0xFF410002)),
    pending = ToneSet(Color(0xFF92400E), Color(0xFFFFFFFF), Color(0xFFFEF3C7), Color(0xFF451A03)),
    cardBorder = Color(0xFFE4E4E7),
    card       = Color(0xFFFFFFFF),
)

val DarkFairShareColors = FairShareColors(
    isDark  = true,
    income  = ToneSet(Color(0xFF4ADE9B), Color(0xFF003822), Color(0xFF0F3D29), Color(0xFFC6FFDB)),
    expense = ToneSet(Color(0xFFFF6B6B), Color(0xFF410002), Color(0xFF4A1618), Color(0xFFFFDAD6)),
    pending = ToneSet(Color(0xFFFBBF24), Color(0xFF331800), Color(0xFF3B2907), Color(0xFFFEF3C7)),
    cardBorder = Color.Transparent,
    card       = Color(0xFF141416),
)

val LocalFairShareColors = staticCompositionLocalOf { DarkFairShareColors }

/** `MaterialTheme.fs.income.color` etc. */
val MaterialTheme.fs: FairShareColors
    @Composable @ReadOnlyComposable get() = LocalFairShareColors.current

/** Pick the tone for a balance: positive → income, negative → expense, ~0 → neutral (null). */
fun FairShareColors.toneFor(amount: Double): ToneSet? = when {
    amount > 0.005 -> income
    amount < -0.005 -> expense
    else -> null
}

// ── Tonal pairs derived from a hue (avatars, category tiles) ─────────────────
// Both are solid colours computed from the stored hue, so any avatarColor in the DB works.
// Ratios checked by TonalPairsTest: avatars ≥ 4.5:1 (text), category icons ≥ 3:1 (graphics).

private val White = Color(0xFFFFFFFF)
private val Black = Color(0xFF000000)
private val DarkTileBase = Color(0xFF1A1A1D)

/** Container + content colour for an avatar of the given hue. */
fun avatarColors(hue: Color, dark: Boolean): Pair<Color, Color> =
    if (dark) lerp(DarkTileBase, hue, 0.35f) to lerp(hue, White, 0.70f)
    else lerp(White, hue, 0.22f) to lerp(hue, Black, 0.60f)

/** Tile + icon colour for a category of the given accent. */
fun categoryTileColors(accent: Color, dark: Boolean): Pair<Color, Color> =
    if (dark) lerp(DarkTileBase, accent, 0.24f) to lerp(accent, White, 0.35f)
    else lerp(White, accent, 0.16f) to lerp(accent, Black, 0.50f)
