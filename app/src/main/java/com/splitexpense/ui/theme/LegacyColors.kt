package com.splitexpense.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

// TEMPORARY bridge for the M3 redesign: the old Graphite names now resolve to theme tokens, so
// unconverted screens follow light/dark. Each screen is moved to the real tokens; then this file
// is deleted.

val Bg: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.background
val Surface1: Color @Composable @ReadOnlyComposable get() = MaterialTheme.fs.card
val Surface2: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainer
val Surface3: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerHigh
val Border: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.outlineVariant
val BorderHi: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.outline
val Text1: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurface
val Text2: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant
val Text3: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant
val NeonGreen: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primary
val NeonGreenDim: Color @Composable @ReadOnlyComposable get() = MaterialTheme.fs.income.container
val NeonRed: Color @Composable @ReadOnlyComposable get() = MaterialTheme.fs.expense.color
val NeonRedDim: Color @Composable @ReadOnlyComposable get() = MaterialTheme.fs.expense.container
val AmberAccent: Color @Composable @ReadOnlyComposable get() = MaterialTheme.fs.pending.color
val AmberDim: Color @Composable @ReadOnlyComposable get() = MaterialTheme.fs.pending.container
