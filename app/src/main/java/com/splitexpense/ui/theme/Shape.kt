package com.splitexpense.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Corner radii (README › Shape). Cards 20 · sheets / dialogs 28 · text fields 14 · icon and inner
 * tiles 12–14 · menus / snackbar 16 · checkboxes 6 · chips, buttons, segmented, FAB: full pill.
 */
object Radius {
    val checkbox = 6.dp
    val tile = 12.dp
    val field = 14.dp
    val menu = 16.dp
    val card = 20.dp
    val sheet = 28.dp
    val dialog = 28.dp
}

val ShapeCheckbox = RoundedCornerShape(Radius.checkbox)
val ShapeTile = RoundedCornerShape(Radius.tile)
val ShapeField = RoundedCornerShape(Radius.field)
val ShapeMenu = RoundedCornerShape(Radius.menu)
val ShapeCard = RoundedCornerShape(Radius.card)
val ShapeDialog = RoundedCornerShape(Radius.dialog)
val ShapeSheet = RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet)
val ShapeFull = RoundedCornerShape(percent = 50)


/** M3 slots: extraSmall = menus & snackbars, small = fields, medium = cards, large/extraLarge = sheets & dialogs. */
val AppShapes = Shapes(
    extraSmall = ShapeMenu,
    small = ShapeField,
    medium = ShapeCard,
    large = RoundedCornerShape(Radius.sheet),
    extraLarge = RoundedCornerShape(Radius.dialog),
)

/** Spacing on a 4 dp base (README › Spacing). */
object Space {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp
    /** Screen gutter. */
    val page = 16.dp
    /** Card padding. */
    val card = 16.dp
    /** Row padding inside cards: 12 vertical × 14 horizontal. */
    val rowV = 12.dp
    val rowH = 14.dp
    /** Gap between cards. */
    val cardGap = 10.dp
    /** Gap between form fields. */
    val fieldGap = 14.dp
    /** Section header: 22 dp above, 10 dp below. */
    val sectionTop = 22.dp
    val sectionBottom = 10.dp
    /** Bottom list padding when a FAB floats over the list. */
    val fabClearance = 88.dp
}

/** Motion (README › Interactions & motion). */
object Motion {
    /** Chips, donut selection cross-fade. */
    const val QUICK_MS = 150
    /** Expense row expand in place (height + fade). */
    const val EXPAND_MS = 200
    /** Sheets, payment row moving into Settled. */
    const val SHEET_MS = 250
    val quick: Easing = EaseOut
    val decelerate: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}
