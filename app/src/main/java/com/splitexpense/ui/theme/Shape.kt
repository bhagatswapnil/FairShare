package com.splitexpense.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.EaseOut
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Corner radii. sm: badges/tags · default: nested inputs, item rows · md: cards, icon tiles ·
 *  lg: hero cards · xl: bottom sheets, dialogs · full: pills, chips, search, primary buttons. */
object Radius {
    val sm = 6.dp
    val default = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 28.dp
}

val ShapeSm = RoundedCornerShape(Radius.sm)
val ShapeDefault = RoundedCornerShape(Radius.default)
val ShapeMd = RoundedCornerShape(Radius.md)
val ShapeLg = RoundedCornerShape(Radius.lg)
val ShapeXl = RoundedCornerShape(Radius.xl)
val ShapeFull = RoundedCornerShape(percent = 50)

val AppShapes = Shapes(
    extraSmall = ShapeSm,
    small = ShapeDefault,
    medium = ShapeMd,
    large = ShapeLg,
    extraLarge = ShapeXl,
)

/** Spacing on an 8 dp grid (4 dp micro-step). */
object Space {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp
    /** Horizontal page margin. */
    val page = 16.dp
    /** Bottom list padding when a FAB floats over the list. */
    val fabClearance = 88.dp
}

/** Motion: quick UI feedback (chips, tabs, expanding cards). */
object Motion {
    const val QUICK_MS = 150
    const val SHEET_MS = 250
    val quick: Easing = EaseOut
    val decelerate: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    /** Backdrop behind bottom sheets and the speed-dial. */
    const val SCRIM_ALPHA = 0.6f
}
