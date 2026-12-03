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
import kotlin.math.abs
import kotlin.math.min

// ── "Warm paper" tokens (design_handoff_fairshare_redesign/README.md › Design tokens) ─────────
// Ink (near-black) = text, actions and selection. Green = owed to you. Red = you owe /
// destructive. Amber = pending only. Accent = brand only (wordmark, cursor, splash tile).
// Category colours appear only in charts and the PDF.

/**
 * The design's named tokens. Screens read these through `MaterialTheme.palette`; the M3
 * [ColorScheme] is derived from the same values (see [schemeFor]) so stock M3 components match.
 *
 * [action] / [onAction] fill primary buttons, the FAB, selected chips and checkboxes. They equal
 * [ink] / [onInk] in the designed themes and become the wallpaper's primary colour only when
 * "Match wallpaper colours" (dynamic colour) is on.
 */
@Immutable
data class FairPalette(
    val isDark: Boolean,
    /** Page background. */
    val bg: Color,
    /** Cards, sheets, dialogs, menus. */
    val card: Color,
    /** Text fields, icon tiles, avatars, segmented track, active nav pill. */
    val field: Color,
    /** Inner tiles (stats, expanded breakdowns). */
    val tile: Color,
    /** 1 dp card borders and row dividers. */
    val line: Color,
    /** Outlined chip / button borders, unchecked checkbox. */
    val chip: Color,
    /** Primary text. */
    val ink: Color,
    /** Secondary text. */
    val ink2: Color,
    /** Text / icons on [ink]. */
    val onInk: Color,
    /** Brand only: "Share" in the wordmark, the text cursor, the splash tile. */
    val accent: Color,
    /** Behind sheets, menus and the FAB menu (alpha included). */
    val scrim: Color,
    val action: Color = ink,
    val onAction: Color = onInk,
)

val LightPalette = FairPalette(
    isDark = false,
    bg    = Color(0xFFF3F2F2),
    card  = Color(0xFFFBFAFA),
    field = Color(0xFFEAE9E9),
    tile  = Color(0xFFEFEEEE),
    line  = Color(0xFFE2E0E0),
    chip  = Color(0xFFC9C6C6),
    ink   = Color(0xFF201E1D),
    ink2  = Color(0xFF605D5D),
    onInk = Color(0xFFF3F2F2),
    accent = Color(0xFFEC3013),
    scrim = Color(0x73201E1D), // rgba(32,30,29,.45)
)

val DarkPalette = FairPalette(
    isDark = true,
    bg    = Color(0xFF161514),
    card  = Color(0xFF1F1D1C),
    field = Color(0xFF2A2827),
    tile  = Color(0xFF262423),
    line  = Color(0xFF353231),
    chip  = Color(0xFF4A4645),
    ink   = Color(0xFFF3F2F2),
    ink2  = Color(0xFFBAB6B6),
    onInk = Color(0xFF201E1D),
    accent = Color(0xFFFF563C),
    scrim = Color(0x99000000), // rgba(0,0,0,.6)
)

/**
 * Money meaning. Fixed in both themes; with dynamic colour on they are only harmonised (hue
 * nudged ≤ 15° towards the wallpaper primary), never replaced. Never colour-only: pair a tone
 * with a sign, word or icon.
 */
@Immutable
data class MoneyColors(
    /** You're owed / settled / ✓ states. */
    val owed: Color,
    val owedContainer: Color,
    /** You owe / destructive. */
    val owe: Color,
    val oweContainer: Color,
    /** Unsettled amounts, warnings. */
    val pending: Color,
    val pendingContainer: Color,
) {
    /** Text colour for a balance: positive → [owed], negative → [owe], ~0 → null (use ink). */
    fun forBalance(amount: Double): Color? = when {
        amount > 0.005 -> owed
        amount < -0.005 -> owe
        else -> null
    }
}

val LightMoney = MoneyColors(
    owed = Color(0xFF1C6E3D), owedContainer = Color(0xFFE4F1E7),
    owe = Color(0xFFAE1800), oweContainer = Color(0xFFFFF2EF),
    pending = Color(0xFF8A5A00), pendingContainer = Color(0xFFF8EDD6),
)

val DarkMoney = MoneyColors(
    owed = Color(0xFF6FCF8A), owedContainer = Color(0xFF15291C),
    owe = Color(0xFFFF8A75), oweContainer = Color(0xFF3A1A14),
    pending = Color(0xFFF0B34A), pendingContainer = Color(0xFF2E2410),
)

val LocalPalette = staticCompositionLocalOf { LightPalette }
val LocalMoneyColors = staticCompositionLocalOf { LightMoney }

/** `MaterialTheme.palette.field` etc. */
val MaterialTheme.palette: FairPalette
    @Composable @ReadOnlyComposable get() = LocalPalette.current

/** `MaterialTheme.money.owed` etc. */
val MaterialTheme.money: MoneyColors
    @Composable @ReadOnlyComposable get() = LocalMoneyColors.current

// ── M3 scheme mapping (README › M3 scheme mapping) ──────────────────────────────────────────

/** The M3 scheme for a palette: primary = ink, secondary = accent, error = owe, surfaces = paper. */
fun schemeFor(p: FairPalette, m: MoneyColors): ColorScheme {
    val base = if (p.isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = p.ink,
        onPrimary = p.onInk,
        primaryContainer = p.field,
        onPrimaryContainer = p.ink,
        inversePrimary = p.card,
        secondary = p.accent,
        onSecondary = if (p.isDark) p.onInk else Color.White,
        secondaryContainer = p.field,
        onSecondaryContainer = p.ink,
        tertiary = p.ink2,
        onTertiary = p.card,
        tertiaryContainer = p.tile,
        onTertiaryContainer = p.ink,
        error = m.owe,
        onError = m.oweContainer,
        errorContainer = m.oweContainer,
        onErrorContainer = m.owe,
        background = p.bg,
        onBackground = p.ink,
        surface = p.bg,
        onSurface = p.ink,
        surfaceVariant = p.field,
        onSurfaceVariant = p.ink2,
        // Flat design: no tonal-elevation tint.
        surfaceTint = Color.Transparent,
        inverseSurface = p.ink,
        inverseOnSurface = p.onInk,
        outline = p.chip,
        outlineVariant = p.line,
        scrim = p.scrim.copy(alpha = 1f),
        surfaceBright = p.card,
        surfaceDim = p.field,
        surfaceContainerLowest = p.card,
        surfaceContainerLow = p.card,
        surfaceContainer = p.field,
        surfaceContainerHigh = p.tile,
        surfaceContainerHighest = p.field,
    )
}

/**
 * The palette for a Material You scheme ("Match wallpaper colours"): paper roles come from the
 * dynamic surfaces, actions from its primary. Text stays onSurface so it never turns coloured.
 */
fun paletteFromDynamic(s: ColorScheme, dark: Boolean): FairPalette = FairPalette(
    isDark = dark,
    bg = s.surface,
    card = if (dark) s.surfaceContainerLow else s.surfaceContainerLowest,
    field = s.surfaceContainerHighest,
    tile = s.surfaceContainerHigh,
    line = s.outlineVariant,
    chip = s.outline,
    ink = s.onSurface,
    ink2 = s.onSurfaceVariant,
    onInk = s.surface,
    accent = (if (dark) DarkPalette else LightPalette).accent,
    scrim = (if (dark) DarkPalette else LightPalette).scrim,
    action = s.primary,
    onAction = s.onPrimary,
)

/** Money colours nudged towards [source] (the dynamic primary), like MaterialColors.harmonize. */
fun MoneyColors.harmonizedWith(source: Color): MoneyColors = MoneyColors(
    owed = harmonize(owed, source), owedContainer = harmonize(owedContainer, source),
    owe = harmonize(owe, source), oweContainer = harmonize(oweContainer, source),
    pending = harmonize(pending, source), pendingContainer = harmonize(pendingContainer, source),
)

/**
 * Rotates [design]'s hue towards [source] by half the difference, at most 15° (the rule used by
 * Material's Blend.harmonize), keeping saturation and lightness so contrast stays as designed.
 */
internal fun harmonize(design: Color, source: Color): Color {
    val d = design.toHsl()
    val s = source.toHsl()
    if (s[1] < 0.05f) return design // greyish wallpaper: nothing to harmonise with
    var diff = s[0] - d[0]
    if (diff > 180f) diff -= 360f
    if (diff < -180f) diff += 360f
    val rotation = min(abs(diff) * 0.5f, 15f) * if (diff < 0) -1f else 1f
    val hue = ((d[0] + rotation) % 360f + 360f) % 360f
    return Color.hsl(hue, d[1], d[2], design.alpha)
}

/** [hue 0–360, saturation 0–1, lightness 0–1] (pure Kotlin, so it runs in JVM tests). */
internal fun Color.toHsl(): FloatArray {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val l = (max + min) / 2f
    val delta = max - min
    if (delta == 0f) return floatArrayOf(0f, 0f, l)
    val sat = delta / (1f - abs(2f * l - 1f))
    val h = when (max) {
        red -> ((green - blue) / delta).mod(6f)
        green -> (blue - red) / delta + 2f
        else -> (red - green) / delta + 4f
    } * 60f
    return floatArrayOf(h, sat.coerceIn(0f, 1f), l)
}
