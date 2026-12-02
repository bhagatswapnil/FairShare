package com.splitexpense.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Material's minimum touch target. Every tappable thing should be at least this big. */
val MinTouchTarget = 48.dp

/**
 * A tappable area of at least 48×48 dp around a smaller visual (an icon tile, a small pill), with a
 * button role for TalkBack. The [content] keeps its own look; only the touch area grows. Give the
 * icon inside a contentDescription (or pass [onClickLabel]) so the action is announced.
 */
@Composable
fun TapTarget(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role = Role.Button,
    shape: Shape = RoundedCornerShape(12.dp),
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .sizeIn(minWidth = MinTouchTarget, minHeight = MinTouchTarget)
            .clip(shape)
            .clickable(enabled = enabled, onClickLabel = onClickLabel, role = role, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content
    )
}
