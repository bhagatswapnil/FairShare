package com.splitexpense.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.splitexpense.data.db.entity.Category
import com.splitexpense.ui.theme.*
import com.splitexpense.util.color
import com.splitexpense.util.formatCurrency
import com.splitexpense.util.icon

// FairShare Material 3 kit: the building blocks every screen uses, so surfaces, pills and money
// look the same everywhere. Colours come from MaterialTheme.colorScheme and MaterialTheme.fs only.

// ── Surfaces ─────────────────────────────────────────────────────────────────

/** Standard list card: tonal surface, hairline border in light mode only, 16 dp corners. */
@Composable
fun FsCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = ShapeMd,
    color: Color = MaterialTheme.fs.card,
    border: Boolean = true,
    content: @Composable () -> Unit
) {
    val stroke = MaterialTheme.fs.cardBorder
        .takeIf { border && it != Color.Transparent }
        ?.let { BorderStroke(1.dp, it) }
    if (onClick != null) {
        Surface(onClick = onClick, modifier = modifier, shape = shape, color = color, border = stroke, content = content)
    } else {
        Surface(modifier = modifier, shape = shape, color = color, border = stroke, content = content)
    }
}

/** Hero summary card (YOUR BALANCE etc.): one step up in tone, 20 dp corners. */
@Composable
fun HeroCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    FsCard(modifier = modifier, shape = ShapeLg, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(Space.md + Space.xxs), content = content)
    }
}

/** Small uppercase section header, announced as a heading. */
@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        trailing?.invoke()
    }
}

// ── Avatars & category tiles ─────────────────────────────────────────────────

/** Initial on a solid tonal circle derived from the member's stored colour (≥ 4.5:1). */
@Composable
fun MemberAvatar(name: String, avatarColor: Long, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val (bg, fg) = avatarColors(Color(avatarColor), MaterialTheme.fs.isDark)
    // Size the initial from the circle, not the font scale, so it never overflows.
    val fontSize = with(LocalDensity.current) { (size * 0.42f).toSp() }
    Box(
        modifier.size(size).clip(CircleShape).background(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            name.trim().firstOrNull()?.uppercase() ?: "?",
            color = fg,
            fontFamily = JakartaSans,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
            maxLines = 1
        )
    }
}

/** Category icon on its tinted tile. */
@Composable
fun CategoryTile(category: Category, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val (tile, icon) = categoryTileColors(category.color(), MaterialTheme.fs.isDark)
    Box(
        modifier.size(size).clip(ShapeDefault).background(tile),
        contentAlignment = Alignment.Center
    ) {
        Icon(category.icon(), contentDescription = null, tint = icon, modifier = Modifier.size(size * 0.5f))
    }
}

// ── Pills & money ────────────────────────────────────────────────────────────

/** A small container pill. [tone] null = neutral. */
@Composable
fun TonePill(
    text: String,
    tone: ToneSet?,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    textStyle: TextStyle = MaterialTheme.typography.labelMedium,
    shape: Shape = ShapeFull,
) {
    val bg = tone?.container ?: MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = tone?.onContainer ?: MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.clip(shape).background(bg).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
        Text(text, style = textStyle, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Balance as a pill with both a sign and a word (never colour alone):
 * "Owed +₹120.00" / "Owes −₹80.00" / "Settled".
 */
@Composable
fun BalancePill(balance: Double, currencySymbol: String, modifier: Modifier = Modifier) {
    val tone = MaterialTheme.fs.toneFor(balance)
    val text = when {
        balance > 0.005 -> "Owed ${formatCurrency(balance, currencySymbol, signed = true)}"
        balance < -0.005 -> "Owes ${formatCurrency(balance, currencySymbol)}"
        else -> "Settled"
    }
    TonePill(text, tone, modifier, textStyle = MonoCaption.copy(fontWeight = FontWeight.SemiBold))
}

/** An amount in the mono figure style. */
@Composable
fun MoneyText(
    amount: Double,
    currencySymbol: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MonoAmount,
    color: Color = MaterialTheme.colorScheme.onSurface,
    signed: Boolean = false,
) {
    Text(formatCurrency(amount, currencySymbol, signed), style = style, color = color, modifier = modifier, maxLines = 1)
}

/** Count pill, e.g. "5 members". */
@Composable
fun CountPill(text: String, modifier: Modifier = Modifier) =
    TonePill(text, null, modifier, textStyle = MaterialTheme.typography.labelSmall, shape = ShapeSm)

// ── Buttons ──────────────────────────────────────────────────────────────────

@Composable
fun PrimaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = ShapeFull,
        modifier = modifier.heightIn(min = 52.dp),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
    ) {
        if (loading) {
            CircularProgressIndicator(
                Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary
            )
        } else {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun TonalPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shape = ShapeFull,
        modifier = modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun OutlinedPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = ShapeFull,
        modifier = modifier.heightIn(min = 48.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

// ── Segmented choice ─────────────────────────────────────────────────────────

/**
 * M3 single-choice segmented row (≥ 48 dp). [label] is the visible text; [description] what
 * TalkBack reads when the label is a symbol ("=" → "Split equally").
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> FsSegmented(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    description: ((T) -> String)? = null,
) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { i, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                icon = {},
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    activeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    activeBorderColor = MaterialTheme.colorScheme.outline,
                    inactiveContainerColor = Color.Transparent,
                    inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    inactiveBorderColor = MaterialTheme.colorScheme.outline,
                ),
                modifier = Modifier
                    .heightIn(min = MinTouchTarget)
                    .then(
                        if (description != null) Modifier.clearAndSetSemantics {
                            contentDescription = description(option)
                        } else Modifier
                    ),
                label = {
                    Text(label(option), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            )
        }
    }
}

// ── Fields ───────────────────────────────────────────────────────────────────

/** Text field colours: filled tonal container, outline only when focused or in error. */
@Composable
fun fsFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    errorContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = Color.Transparent,
    disabledBorderColor = Color.Transparent,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedPrefixColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedPrefixColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedSuffixColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedSuffixColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** Small field label above an input ("Description *", "Paid by"). */
@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(bottom = 6.dp)
    )
}

// ── Banners & empty states ───────────────────────────────────────────────────

/** Inline message on a tone container (error = expense, warning = pending, info = neutral). */
@Composable
fun MessageBanner(
    text: String,
    tone: ToneSet?,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    val bg = tone?.container ?: MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = tone?.onContainer ?: MaterialTheme.colorScheme.onSurface
    Row(
        modifier.fillMaxWidth().clip(ShapeDefault).background(bg).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleSmall, color = fg)
            Text(text, style = MaterialTheme.typography.bodySmall, color = fg)
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier.size(64.dp).clip(ShapeMd).background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            body, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.height(8.dp))
            action()
        }
    }
}

/** A thin divider in outlineVariant (for metric strips and expanded rows only). */
@Composable
fun Hairline(modifier: Modifier = Modifier) =
    HorizontalDivider(modifier, thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
