package com.splitexpense.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.splitexpense.R

// One family: Archivo (bundled, SIL OFL), weights 400–800. Every style carries "tnum" so digits
// are tabular wherever they appear — amounts line up in columns and don't jiggle while typing.
// Text scales with the system font size: never put a fixed height around text.

val Archivo: FontFamily = FontFamily(
    Font(R.font.archivo_regular, FontWeight.Normal),
    Font(R.font.archivo_medium, FontWeight.Medium),
    Font(R.font.archivo_semibold, FontWeight.SemiBold),
    Font(R.font.archivo_bold, FontWeight.Bold),
    Font(R.font.archivo_extrabold, FontWeight.ExtraBold),
)

/** Tabular figures. */
const val TNUM = "tnum"

private fun style(size: Int, weight: FontWeight, lineHeight: Int, tracking: TextUnit = 0.sp) = TextStyle(
    fontFamily = Archivo,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking,
    fontFeatureSettings = TNUM,
)

// README › Typography:
// Display 40/800 −0.03em · Headline 32/800 · Title XL 28/800 −0.02em · Title L 20/700 (dialogs 22)
// Title M 16/600 · Body L 16/400 · Body 14–15/400–500 · Body S 12–13/400–500 · Label 13–15/600 (nav 12)
val AppTypography = Typography(
    displayLarge   = style(40, FontWeight.ExtraBold, 46, (-0.03).em),  // Home net figure, amount field
    displayMedium  = style(32, FontWeight.ExtraBold, 38, (-0.02).em),  // balance figure on group
    displaySmall   = style(28, FontWeight.ExtraBold, 34, (-0.02).em),  // large group title (Title XL)
    headlineLarge  = style(26, FontWeight.ExtraBold, 32, (-0.02).em),  // scan capture title
    headlineMedium = style(22, FontWeight.ExtraBold, 28, (-0.02).em),  // wordmark in the app bar
    headlineSmall  = style(22, FontWeight.Bold, 28),                   // dialog titles
    titleLarge     = style(20, FontWeight.Bold, 26),                   // screen / sheet titles
    titleMedium    = style(16, FontWeight.SemiBold, 22),               // row headline, card name, row amounts
    titleSmall     = style(15, FontWeight.SemiBold, 20),               // two-line row headline, section header
    bodyLarge      = style(16, FontWeight.Normal, 22),                 // field input
    bodyMedium     = style(14, FontWeight.Normal, 20),                 // supporting text
    bodySmall      = style(13, FontWeight.Normal, 18),                 // captions, secondary lines
    labelLarge     = style(14, FontWeight.SemiBold, 20),               // buttons
    labelMedium    = style(13, FontWeight.SemiBold, 18),               // chips
    labelSmall     = style(12, FontWeight.SemiBold, 16),               // nav labels, field labels
)

// Number styles (all tabular). Names describe the role, not a font.
/** 40/800 — Home net figure, amount field. */
val NumDisplay = AppTypography.displayLarge
/** 32/800 — balance figure on a group. */
val NumHeadline = AppTypography.displayMedium
/** 16/600 — amounts in card rows. */
val NumTitle = AppTypography.titleMedium
/** 15/600 — amounts in two-line expense rows. */
val NumBody = style(15, FontWeight.SemiBold, 22)
/** 12/500 — small figures: dates, percentages, secondary amounts. */
val NumCaption = style(12, FontWeight.Medium, 16)
