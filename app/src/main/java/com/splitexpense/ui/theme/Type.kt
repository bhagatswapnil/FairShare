package com.splitexpense.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.splitexpense.R

// Three roles: Plus Jakarta Sans for headings and titles, Instrument Sans for body text and labels,
// Spline Sans Mono for money, percentages and dates (never prose). The bundled files are variable
// fonts; each weight is a variation instance. All text scales with the system font size, so never
// put a fixed height around text (use heightIn(min = …)).

@OptIn(ExperimentalTextApi::class)
private fun variableFamily(res: Int, vararg weights: FontWeight) = FontFamily(
    weights.map { w ->
        Font(res, weight = w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))
    }
)

val JakartaSans: FontFamily = variableFamily(
    R.font.plus_jakarta_sans, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold
)
val InstrumentSans: FontFamily = variableFamily(
    R.font.instrument_sans, FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold
)
val SplineMono: FontFamily = variableFamily(
    R.font.spline_sans_mono, FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold
)

// Spline Sans Mono's digits are all the same width already; "tnum" keeps that explicit in case a
// fallback font (e.g. for ₹, which the font lacks) is used for a glyph.
private const val TABULAR = "tnum"

val AppTypography = Typography(
    // No displayLarge on purpose: hero amounts use MonoHero, and a "display" style smaller than
    // headlineLarge would invert the scale.
    headlineLarge  = TextStyle(fontFamily = JakartaSans, fontWeight = FontWeight.Bold,     fontSize = 32.sp, lineHeight = 40.sp, letterSpacing = (-0.3).sp),
    headlineMedium = TextStyle(fontFamily = JakartaSans, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 32.sp, letterSpacing = (-0.2).sp),
    headlineSmall  = TextStyle(fontFamily = JakartaSans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp, letterSpacing = (-0.1).sp),
    titleLarge     = TextStyle(fontFamily = JakartaSans, fontWeight = FontWeight.Bold,     fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp),
    titleMedium    = TextStyle(fontFamily = JakartaSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.sp),
    titleSmall     = TextStyle(fontFamily = JakartaSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
    bodyLarge      = TextStyle(fontFamily = InstrumentSans, fontWeight = FontWeight.Normal,   fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium     = TextStyle(fontFamily = InstrumentSans, fontWeight = FontWeight.Normal,   fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall      = TextStyle(fontFamily = InstrumentSans, fontWeight = FontWeight.Normal,   fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge     = TextStyle(fontFamily = InstrumentSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium    = TextStyle(fontFamily = InstrumentSans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp),
    labelSmall     = TextStyle(fontFamily = InstrumentSans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.5.sp),
)

/** Hero amounts: balance cards, the amount field. */
val MonoHero = TextStyle(fontFamily = SplineMono, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp, fontFeatureSettings = TABULAR)
/** Amounts in rows and cards. */
val MonoAmount = TextStyle(fontFamily = SplineMono, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.2).sp, fontFeatureSettings = TABULAR)
/** Small numbers: dates, percentages, secondary amounts. */
val MonoCaption = TextStyle(fontFamily = SplineMono, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = TABULAR)
