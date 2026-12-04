package com.splitexpense.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.model.formatMoney
import com.splitexpense.data.model.formatMoneyCompact
import com.splitexpense.ui.theme.*
import com.splitexpense.util.displayName
import com.splitexpense.util.color

// FairShare "Warm paper" component kit (design_handoff_fairshare_redesign/README.md › Components).
// Colours come from MaterialTheme.palette / MaterialTheme.money only; shapes and spacing from
// Shape.kt. Every tappable element is ≥ 48 dp, and nothing puts a fixed height around text.

private val FieldLabelStyle = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)

// ── Surfaces ─────────────────────────────────────────────────────────────────────────────────

/** Card: `card` background, 20 dp corners, 1 dp `line` border, no shadow, 16 dp padding. */
@Composable
fun FairCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    color: Color = MaterialTheme.palette.card,
    shape: Shape = ShapeCard,
    border: Color? = MaterialTheme.palette.line,
    contentPadding: PaddingValues = PaddingValues(Space.card),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier
            .clip(shape)
            .background(color)
            .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick) else Modifier)
            .padding(contentPadding),
        verticalArrangement = verticalArrangement,
        content = content
    )
}

/** 1 dp `line` divider between rows inside a card. */
@Composable
fun FairDivider(modifier: Modifier = Modifier) =
    HorizontalDivider(modifier, thickness = 1.dp, color = MaterialTheme.palette.line)

/** Section header: 15 sp / 600, 22 dp above and 10 dp below, optional 13 sp ink2 trailing text. */
@Composable
fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    trailingColor: Color = MaterialTheme.palette.ink2,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = Space.sectionTop, bottom = Space.sectionBottom),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).semantics { heading() })
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.bodySmall, color = trailingColor)
    }
}

/** Small grey caption above a group of controls ("Icon", "Members in your groups"). */
@Composable
fun FieldCaption(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.palette.ink2, modifier = modifier)
}

/** A rounded square tile behind an icon (settings rows, dialogs, empty states). */
@Composable
fun IconTile(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 22.dp,
    shape: Shape = ShapeTile,
    container: Color = MaterialTheme.palette.actionContainer,
    tint: Color = MaterialTheme.palette.onActionContainer,
) {
    Box(modifier.size(size).clip(shape).background(container), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** Stat tile (Home strip, group stats): value 16/600 over a 12 sp label, `tile` background. */
@Composable
fun StatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    pending: Boolean = false,
) {
    val money = MaterialTheme.money
    val bg = if (pending) money.pendingContainer else MaterialTheme.palette.tile
    val fg = if (pending) money.pending else MaterialTheme.palette.ink
    Column(
        modifier
            .clip(ShapeTile)
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {}
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium.copy(lineHeight = 24.sp), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
            color = if (pending) money.pending else MaterialTheme.palette.ink2, maxLines = 1)
    }
}

/** Tone for [StatusPill]. */
enum class PillTone { Neutral, Owed, Owe, Pending, Ink }

/**
 * Small rounded status chip: 12 sp / 600, 4×10 padding ("₹31.4K pending", "All settled ✓").
 * [large] = the 36 dp, 13 sp variant ("Added just now" names).
 */
@Composable
fun StatusPill(
    text: String,
    tone: PillTone,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    leadingIcon: ImageVector? = null,
    large: Boolean = false,
) {
    val p = MaterialTheme.palette
    val m = MaterialTheme.money
    val (bg, fg) = when (tone) {
        PillTone.Neutral -> p.field to p.ink2
        PillTone.Owed -> m.owedContainer to m.owed
        PillTone.Owe -> m.oweContainer to m.owe
        PillTone.Pending -> m.pendingContainer to m.pending
        PillTone.Ink -> p.ink to p.onInk
    }
    Row(
        modifier
            .clip(ShapeFull)
            .background(bg)
            .then(if (large) Modifier.heightIn(min = 36.dp) else Modifier)
            .padding(
                start = if (large && leadingIcon != null) 10.dp else if (large) 14.dp else 10.dp,
                end = if (large) 14.dp else 10.dp, top = 4.dp, bottom = 4.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (large) 6.dp else 4.dp)
    ) {
        if (leadingIcon != null) Icon(leadingIcon, contentDescription = null, tint = fg, modifier = Modifier.size(if (large) 16.dp else 14.dp))
        Text(text, style = if (large) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall, color = fg, maxLines = 1)
        if (icon != null) Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
    }
}

/** 6 dp rounded progress bar: `line` track, ink fill. */
@Composable
fun FairProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    val p = MaterialTheme.palette
    Box(modifier.height(6.dp).clip(RoundedCornerShape(3.dp)).background(p.line)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).clip(RoundedCornerShape(3.dp)).background(p.action))
    }
}

// ── Money ──────────────────────────────────────────────────────────────────────────────────────

/**
 * An amount in the app's one format ([formatMoney]; [compact] → [formatMoneyCompact]).
 * [colorByBalance] colours it owed (positive) / owe (negative) — always pair that with a word,
 * so meaning never rests on colour alone.
 */
@Composable
fun MoneyText(
    amount: Double,
    currencySymbol: String,
    modifier: Modifier = Modifier,
    style: TextStyle = NumBody,
    color: Color = Color.Unspecified,
    signed: Boolean = false,
    compact: Boolean = false,
    colorByBalance: Boolean = false,
) {
    val c = when {
        color != Color.Unspecified -> color
        colorByBalance -> MaterialTheme.money.forBalance(amount) ?: MaterialTheme.palette.ink
        else -> MaterialTheme.palette.ink
    }
    Text(
        if (compact) formatMoneyCompact(amount, currencySymbol, signed) else formatMoney(amount, currencySymbol, signed),
        style = style, color = c, modifier = modifier, maxLines = 1
    )
}

// ── Avatars ────────────────────────────────────────────────────────────────────────────────────

/**
 * Initial on a circle: a hued tonal pair from the name (colourful accents) or `field` (Ink); the
 * user's own avatar ("you") is filled with the action colour.
 */
@Composable
fun Avatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    isYou: Boolean = false,
    ring: Color? = null,
    container: Color? = null,
    content: Color? = null,
) {
    val p = MaterialTheme.palette
    val hued = if (p.colourful && !isYou && container == null) {
        avatarColors(Color(com.splitexpense.util.nameToAvatarColor(name)), p.isDark)
    } else null
    val bg = container ?: hued?.first ?: if (isYou) p.action else p.field
    val fg = content ?: hued?.second ?: if (isYou) p.onAction else p.ink
    // The initial is sized from the circle, not the font scale, so it never overflows.
    val fontSize = with(LocalDensity.current) { (size * 0.42f).toSp() }
    Box(
        modifier
            .size(size)
            .then(if (ring != null) Modifier.border(2.dp, ring, CircleShape) else Modifier)
            .padding(if (ring != null) 2.dp else 0.dp)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            name.trim().firstOrNull()?.uppercase() ?: "?",
            color = fg, fontSize = fontSize, fontWeight = FontWeight.SemiBold, fontFamily = Archivo, maxLines = 1
        )
    }
}

/**
 * Overlapping 24 dp avatars (−6 dp, 2 dp `card` ring). Up to four people are shown; more than
 * four shows three and a "+N" bubble.
 */
@Composable
fun AvatarStack(people: List<Pair<String, Boolean>>, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    val p = MaterialTheme.palette
    val shown = if (people.size <= 4) people else people.take(3)
    val extra = people.size - shown.size
    // Negative spacing overlaps the circles; later ones draw on top, like the design.
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = "${people.size} members" },
        horizontalArrangement = Arrangement.spacedBy((-6).dp)
    ) {
        shown.forEach { (name, you) -> Avatar(name, size = size, isYou = you, ring = p.card) }
        if (extra > 0) {
            Box(
                Modifier
                    .size(size)
                    .border(2.dp, p.card, CircleShape)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(p.field),
                contentAlignment = Alignment.Center
            ) {
                val fs = with(LocalDensity.current) { (size * 0.38f).toSp() }
                Text("+$extra", fontSize = fs, fontWeight = FontWeight.SemiBold, fontFamily = Archivo, color = p.ink, maxLines = 1)
            }
        }
    }
}

// ── Text field ─────────────────────────────────────────────────────────────────────────────────

/**
 * Filled text field: `field` background, 14 dp corners, 9×16 padding, 12 sp label above a 16 sp
 * value, a 2 dp ink ring when focused (owe-coloured with [error]), accent cursor, no underline.
 */
@Composable
fun FairTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    error: String? = null,
    supporting: String? = null,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = true,
    prefix: String? = null,
    /** Style of [prefix]; null = 16 sp ink2. */
    prefixStyle: TextStyle? = null,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    interactionSource: MutableInteractionSource? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val p = MaterialTheme.palette
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle.copy(color = p.ink),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 6,
        visualTransformation = visualTransformation,
        interactionSource = source,
        cursorBrush = SolidColor(p.accent),
        decorationBox = { inner ->
            FairFieldFrame(label, focused, error, supporting, enabled, placeholder.takeIf { value.isEmpty() }, prefix, trailing, inner, prefixStyle, textStyle)
        }
    )
}

/** [FairTextField] for a [TextFieldValue] (when the caller controls the cursor). */
@Composable
fun FairTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    error: String? = null,
    supporting: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val p = MaterialTheme.palette
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
        enabled = enabled,
        textStyle = textStyle.copy(color = p.ink),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 6,
        visualTransformation = visualTransformation,
        interactionSource = source,
        cursorBrush = SolidColor(p.accent),
        decorationBox = { inner ->
            FairFieldFrame(label, focused, error, supporting, enabled, placeholder.takeIf { value.text.isEmpty() }, null, trailing, inner)
        }
    )
}

@Composable
private fun FairFieldFrame(
    label: String,
    focused: Boolean,
    error: String?,
    supporting: String?,
    enabled: Boolean,
    placeholder: String?,
    prefix: String?,
    trailing: (@Composable RowScope.() -> Unit)?,
    inner: @Composable () -> Unit,
    prefixStyle: TextStyle? = null,
    valueStyle: TextStyle? = null,
) {
    val p = MaterialTheme.palette
    val ring = when {
        error != null -> MaterialTheme.money.owe
        focused -> p.action
        else -> null
    }
    Column(Modifier.alpha(if (enabled) 1f else 0.45f)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(ShapeField)
                .background(p.field)
                .then(if (ring != null) Modifier.border(2.dp, ring, ShapeField) else Modifier)
                .padding(start = 16.dp, end = if (trailing != null) 4.dp else 16.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(vertical = 5.dp)) {
                Text(label, style = FieldLabelStyle, color = p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(contentAlignment = Alignment.CenterStart) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (prefix != null) {
                            Text(prefix, style = prefixStyle ?: MaterialTheme.typography.bodyLarge,
                                color = if (prefixStyle?.color?.isSpecified == true) prefixStyle.color else p.ink2)
                        }
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (placeholder != null) {
                                Text(placeholder, style = valueStyle ?: MaterialTheme.typography.bodyLarge, color = p.ink2, maxLines = 1)
                            }
                            inner()
                        }
                    }
                }
            }
            trailing?.invoke(this)
        }
        val below = error ?: supporting
        if (below != null) {
            Text(
                below,
                style = FieldLabelStyle,
                color = if (error != null) MaterialTheme.money.owe else p.ink2,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp)
            )
        }
    }
}

/**
 * A read-only field that opens a picker (dropdown, date): same frame as [FairTextField] with the
 * value at 15 sp, an optional leading icon / avatar and a chevron. The whole field is one button.
 */
@Composable
fun FairSelectField(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val p = MaterialTheme.palette
    Row(
        modifier
            .heightIn(min = 56.dp)
            .clip(ShapeField)
            .background(p.field)
            .clickable(onClickLabel = onClickLabel ?: "Change $label", role = Role.Button, onClick = onClick)
            .padding(start = 14.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = FieldLabelStyle, color = p.ink2, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                leading?.invoke()
                Text(value, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            }
        }
        Icon(Lucide.ChevronDown, contentDescription = null, tint = p.ink, modifier = Modifier.padding(start = 8.dp).size(20.dp))
    }
}

/** Tone banner: 12×14 padding, 14 dp corners, container background, 14 sp / 500 text and an icon. */
@Composable
fun FairBanner(text: String, tone: PillTone, icon: ImageVector, modifier: Modifier = Modifier) {
    val p = MaterialTheme.palette
    val m = MaterialTheme.money
    val (bg, fg) = when (tone) {
        PillTone.Owed -> m.owedContainer to m.owed
        PillTone.Owe -> m.oweContainer to m.owe
        PillTone.Pending -> m.pendingContainer to m.pending
        PillTone.Neutral, PillTone.Ink -> p.tile to p.ink
    }
    Row(
        modifier.fillMaxWidth().clip(ShapeField).background(bg).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = fg)
    }
}

// ── Chips ──────────────────────────────────────────────────────────────────────────────────────

/**
 * Filter / choice chip: 36 dp pill (48 dp touch target), 1 dp `chip` border, 13 sp, optional 16 dp
 * leading icon. Selected = ink fill, onInk text, 600 weight, no border.
 *
 * @param checkWhenSelected shows ✓ as the leading icon while selected (name pickers).
 * @param multiSelect announces as a checkbox (toggle) instead of a radio button (one of many).
 */
@Composable
fun FairChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    checkWhenSelected: Boolean = false,
    multiSelect: Boolean = false,
    enabled: Boolean = true,
    outlineWhenSelected: Boolean = false,
    iconTint: Color? = null,
) {
    val p = MaterialTheme.palette
    // outlineWhenSelected: selection is a 2 dp action-coloured outline (no fill, no check).
    val filled = selected && !outlineWhenSelected
    val bg by animateColorAsState(if (filled) p.action else Color.Transparent, tween(Motion.QUICK_MS), label = "chip")
    val fg = when {
        filled -> p.onAction
        selected -> p.action
        else -> p.ink
    }
    val lead = if (selected && checkWhenSelected && !outlineWhenSelected) Lucide.Check else icon
    val outline = when {
        !selected -> Modifier.border(1.dp, p.chip, ShapeFull)
        outlineWhenSelected -> Modifier.border(2.dp, p.action, ShapeFull)
        else -> Modifier
    }
    val selection = if (multiSelect) {
        Modifier.toggleable(value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
    } else {
        Modifier.selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    }
    Box(
        modifier.heightIn(min = MinTouchTarget).clip(ShapeFull).then(selection),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier
                .heightIn(min = 36.dp)
                .clip(ShapeFull)
                .background(bg)
                .then(outline)
                .padding(start = if (lead != null) 10.dp else 14.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // A custom icon colour (category chips) applies unless the chip is filled.
            val leadTint = if (iconTint != null && !filled && lead == icon) iconTint else fg
            if (lead != null) Icon(lead, contentDescription = null, tint = leadTint, modifier = Modifier.size(16.dp))
            Text(
                text,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
                color = fg
            )
        }
    }
}

/** Category chip: Lucide icon in the category's colour + the full category name (never truncated). */
@Composable
fun CategoryChip(category: Category, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) =
    FairChip(category.displayName(), selected, onClick, modifier, icon = category.lucideIcon,
        iconTint = com.splitexpense.ui.theme.categoryTileColors(category.color(), MaterialTheme.palette.isDark).second)

// ── Buttons ────────────────────────────────────────────────────────────────────────────────────

enum class PillStyle { Primary, Outlined, Destructive, OutlinedDestructive, Text }

/** Visual heights: Large 52 (sheets, sticky bars) · Medium 48 · Dialog 44 · Compact 40 (row actions) · Small 34 ("Settle"). */
enum class PillSize(val height: Dp, val padding: Dp) {
    Large(52.dp, 22.dp), Medium(48.dp, 20.dp), Dialog(44.dp, 20.dp), Compact(40.dp, 16.dp), Small(34.dp, 14.dp)
}

/**
 * Fully rounded button. Primary = ink fill; Outlined = 1 dp `chip` border; Destructive = `owe`
 * fill with `oweContainer` text; Text = no fill (dialog Cancel). Always ≥ 48 dp to touch.
 */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: PillStyle = PillStyle.Primary,
    size: PillSize = PillSize.Large,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val p = MaterialTheme.palette
    val m = MaterialTheme.money
    val (bg, fg) = when (style) {
        PillStyle.Primary -> p.action to p.onAction
        PillStyle.Outlined -> Color.Transparent to p.ink
        PillStyle.Destructive -> m.owe to m.oweContainer
        PillStyle.OutlinedDestructive -> Color.Transparent to m.owe
        PillStyle.Text -> Color.Transparent to p.ink
    }
    val textStyle = if (size == PillSize.Large || size == PillSize.Medium) MaterialTheme.typography.titleSmall
        else MaterialTheme.typography.labelLarge
    Surface(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.alpha(if (enabled) 1f else 0.45f),
        shape = ShapeFull,
        color = bg,
        contentColor = fg,
        border = if (style == PillStyle.Outlined || style == PillStyle.OutlinedDestructive) BorderStroke(1.dp, p.chip) else null,
    ) {
        Row(
            Modifier.heightIn(min = size.height).padding(horizontal = if (style == PillStyle.Text) 18.dp else size.padding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            if (loading) {
                CircularProgressIndicator(color = fg, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            } else if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(if (size == PillSize.Small || size == PillSize.Compact) 18.dp else 20.dp))
            }
            // Labels may wrap rather than clip at large font sizes.
            Text(text, style = textStyle, color = fg, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f, fill = false))
            if (trailingIcon != null) Icon(trailingIcon, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * Extended FAB: 56 dp ink pill, 18/22 padding, icon + 15 sp / 600 label, no shadow. Shrinks to a
 * 56 dp circle when [expanded] is false (list scrolled).
 */
@Composable
fun FairExtendedFab(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean = true,
) {
    val p = MaterialTheme.palette
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = text },
        shape = ShapeFull,
        color = p.action,
        contentColor = p.onAction,
    ) {
        Row(
            Modifier.heightIn(min = 56.dp).widthIn(min = 56.dp).padding(start = 16.dp, end = if (expanded) 22.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
            AnimatedVisibility(expanded, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 10.dp), maxLines = 1)
            }
        }
    }
}

// ── Segmented control ──────────────────────────────────────────────────────────────────────────

/**
 * One segmented control for every either/or choice (split type, item mode): `field` pill track,
 * 4 dp padding, the selected segment is a `card` pill with a small shadow and 600 weight.
 * [a11yLabel] names a segment for TalkBack when its visible label is a symbol ("=", "%", "×").
 */
@Composable
fun <T> FairSegmented(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    a11yLabel: (T) -> String = label,
    /** Dense variant for bill-item editors: 3 dp track padding, 32 dp segments, 13 sp. */
    compact: Boolean = false,
) {
    val p = MaterialTheme.palette
    Row(
        modifier.fillMaxWidth().clip(ShapeFull).background(p.field).padding(if (compact) 3.dp else 4.dp).selectableGroup()
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = if (compact) 32.dp else 40.dp)
                    .then(
                        if (isSelected) Modifier.shadow(1.dp, ShapeFull, ambientColor = SegmentShadow, spotColor = SegmentShadow)
                            .background(p.card, ShapeFull)
                        else Modifier
                    )
                    .clip(ShapeFull)
                    .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(option) }
                    .semantics { contentDescription = a11yLabel(option) }
                    .padding(horizontal = 6.dp, vertical = if (compact) 5.dp else 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label(option),
                    style = (if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium)
                        .copy(fontWeight = if (isSelected) (if (compact) FontWeight.Bold else FontWeight.SemiBold) else FontWeight.Normal),
                    color = if (isSelected) p.action else p.ink2,
                    maxLines = 1
                )
            }
        }
    }
}

private val SegmentShadow = Color(0x242D2B2B) // rgba(45,43,43,.14)

// ── Bottom sheet ───────────────────────────────────────────────────────────────────────────────

/**
 * Modal bottom sheet: `card` background, 28 dp top corners, 32×4 `chip` handle, 12/16/16 padding,
 * 14 dp between children. The body scrolls; [actions] stay pinned below it (and above the
 * keyboard). Keep the caller's visibility flag in `rememberSaveable`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FairBottomSheet(
    onDismissRequest: () -> Unit,
    title: String?,
    modifier: Modifier = Modifier,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = MaterialTheme.palette
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = ShapeSheet,
        containerColor = p.card,
        contentColor = p.ink,
        tonalElevation = 0.dp,
        scrimColor = p.scrim,
        dragHandle = {
            Box(Modifier.padding(top = 12.dp).size(width = 32.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(p.chip))
        },
    ) {
        Column(Modifier.fillMaxWidth()) {
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (title != null) {
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                }
                content()
                if (actions == null) Spacer(Modifier.height(2.dp))
            }
            if (actions != null) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions
                )
            }
        }
    }
}

/** The standard sheet action row: outlined Cancel + primary confirm filling the rest. */
@Composable
fun RowScope.SheetActions(
    confirmText: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    confirmEnabled: Boolean = true,
    loading: Boolean = false,
    cancelText: String = "Cancel",
    confirmIcon: ImageVector? = null,
) {
    PillButton(cancelText, onCancel, style = PillStyle.Outlined)
    PillButton(confirmText, onConfirm, Modifier.weight(1f), icon = confirmIcon, enabled = confirmEnabled, loading = loading)
}

// ── Confirmation dialog ────────────────────────────────────────────────────────────────────────

enum class DialogTone { Neutral, Destructive, Warning }

/**
 * Confirmation dialog: `card`, 28 dp corners, 24 dp padding, optional 44 dp icon tile, 22 sp / 700
 * title, 14 sp ink2 body, right-aligned text Cancel + pill confirm (owe fill when [destructive]).
 * [dismissText] = null shows only the confirm button (acknowledgements).
 */
@Composable
fun ConfirmDialog(
    title: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    body: String? = null,
    icon: ImageVector? = null,
    iconTone: DialogTone = DialogTone.Neutral,
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
    dismissText: String? = "Cancel",
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val p = MaterialTheme.palette
    val m = MaterialTheme.money
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier
                .padding(horizontal = 32.dp)
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .clip(ShapeDialog)
                .background(p.card)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (icon != null) {
                val (bg, fg) = when (iconTone) {
                    DialogTone.Neutral -> p.actionContainer to p.onActionContainer
                    DialogTone.Destructive -> m.oweContainer to m.owe
                    DialogTone.Warning -> m.pendingContainer to m.pending
                }
                IconTile(icon, size = 44.dp, shape = RoundedCornerShape(14.dp), container = bg, tint = fg)
            }
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            if (body != null) {
                Text(body, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp), color = p.ink2)
            }
            content?.invoke(this)
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (dismissText != null) PillButton(dismissText, onDismiss, style = PillStyle.Text, size = PillSize.Dialog)
                PillButton(
                    confirmText, onConfirm,
                    style = if (destructive) PillStyle.Destructive else PillStyle.Primary,
                    size = PillSize.Dialog, enabled = confirmEnabled
                )
            }
        }
    }
}

// ── Group bottom navigation ────────────────────────────────────────────────────────────────────

data class NavItem(val label: String, val icon: ImageVector)

/** The four group tabs, in pager order. */
@Composable
fun groupNavItems(): List<NavItem> = listOf(
    NavItem("Expenses", Lucide.Receipt),
    NavItem("Members", Lucide.Users),
    NavItem("Balances", Lucide.Scale),
    NavItem("Charts", Lucide.ChartPie),
)

/**
 * Group bottom navigation: 78 dp, `card` background, 1 dp top `line`; the active item gets a 60×32
 * `field` pill behind its icon and an ink 600 label, inactive items are ink2 500.
 */
@Composable
fun GroupBottomNav(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, items: List<NavItem> = groupNavItems()) {
    val p = MaterialTheme.palette
    Row(
        modifier
            .fillMaxWidth()
            .background(p.card)
            .drawBehind { drawLine(p.line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
            .navigationBarsPadding()
            .heightIn(min = 78.dp)
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { i, item ->
            val active = i == selected
            val pill by animateColorAsState(if (active) p.actionContainer else Color.Transparent, tween(Motion.QUICK_MS), label = "nav")
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 64.dp)
                    .selectable(selected = active, role = Role.Tab) { onSelect(i) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
            ) {
                Box(Modifier.size(width = 60.dp, height = 32.dp).clip(ShapeFull).background(pill), contentAlignment = Alignment.Center) {
                    Icon(item.icon, contentDescription = null, tint = if (active) p.onActionContainer else p.ink2, modifier = Modifier.size(22.dp))
                }
                Text(
                    item.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium),
                    color = if (active) p.ink else p.ink2,
                    maxLines = 1
                )
            }
        }
    }
}

// ── Menus ──────────────────────────────────────────────────────────────────────────────────────

/** Dropdown in the design's style: `card`, 16 dp corners, soft shadow, 6 dp vertical padding. */
@Composable
fun FairDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier.widthIn(min = 220.dp),
        shape = ShapeMenu,
        containerColor = MaterialTheme.palette.card,
        tonalElevation = 0.dp,
        shadowElevation = 12.dp,
        content = content
    )
}

/** 48 dp menu row: 22 dp icon, 15 sp label; [destructive] paints both in `owe`. */
@Composable
fun FairMenuItem(text: String, icon: ImageVector, onClick: () -> Unit, destructive: Boolean = false) {
    val c = if (destructive) MaterialTheme.money.owe else MaterialTheme.palette.ink
    DropdownMenuItem(
        text = { Text(text, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), color = c) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = c, modifier = Modifier.size(22.dp)) },
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier.heightIn(min = 48.dp)
    )
}

// ── Settings-style rows ────────────────────────────────────────────────────────────────────────

/**
 * Row inside a settings card: 40 dp icon tile, 16 sp / 500 title, 13 sp subtitle, optional chevron
 * or trailing control. 14×16 padding. [icon] = null leaves the tile's space empty (aligned rows).
 */
@Composable
fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitleColor: Color = MaterialTheme.palette.ink2,
    icon: ImageVector? = null,
    chevron: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = MinTouchTarget)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (icon != null) IconTile(icon) else Spacer(Modifier.width(40.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium))
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = subtitleColor)
            }
        }
        trailing?.invoke()
        if (chevron) Icon(Lucide.ChevronRight, contentDescription = null, tint = MaterialTheme.palette.ink, modifier = Modifier.size(22.dp))
    }
}

/** Radio row for pickers (currency, theme): 52 dp, `field` background when selected. */
@Composable
fun RadioRow(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    leading: String? = null,
    trailing: String? = null,
) {
    val p = MaterialTheme.palette
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(ShapeField)
            .background(if (selected) p.field else Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            Modifier.size(22.dp).border(2.dp, if (selected) p.action else p.chip, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(p.action))
        }
        if (leading != null) {
            Text(leading, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.widthIn(min = 28.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.bodySmall, color = p.ink2)
    }
}

/** 22 dp checkbox visual (6 dp corners): ink fill + ✓ when checked, 2 dp `chip` outline when not. Put the toggle on the row. */
@Composable
fun FairCheckbox(
    checked: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.palette.action,
    checkColor: Color = MaterialTheme.palette.onAction,
    size: Dp = 22.dp,
) {
    val p = MaterialTheme.palette
    Box(
        modifier
            .size(size)
            .clip(ShapeCheckbox)
            .background(if (checked) color else Color.Transparent)
            .then(if (!checked) Modifier.border(2.dp, p.chip, ShapeCheckbox) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (checked) Icon(Lucide.Check, contentDescription = null, tint = checkColor, modifier = Modifier.size(size * 0.72f))
    }
}

/** Switch in the design's colours: ink track when on, `chip` outline and thumb when off. */
@Composable
fun FairSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val p = MaterialTheme.palette
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = p.onAction,
            checkedTrackColor = p.action,
            checkedBorderColor = p.action,
            uncheckedThumbColor = p.chip,
            uncheckedTrackColor = Color.Transparent,
            uncheckedBorderColor = p.chip,
        )
    )
}

// ── Snackbar ───────────────────────────────────────────────────────────────────────────────────

/** Snackbar content that can show a spinner ("Preparing PDF…", "Backing up…"). */
class FairSnackbarVisuals(
    override val message: String,
    override val actionLabel: String? = null,
    val loading: Boolean = false,
    override val duration: SnackbarDuration = if (loading) SnackbarDuration.Indefinite else SnackbarDuration.Short,
    override val withDismissAction: Boolean = false,
) : SnackbarVisuals

/** Snackbar host in the design's style: ink background, 16 dp corners, bold action. */
@Composable
fun FairSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(hostState, modifier) { data ->
        val p = MaterialTheme.palette
        val loading = (data.visuals as? FairSnackbarVisuals)?.loading == true
        Row(
            Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .fillMaxWidth()
                .clip(ShapeMenu)
                .background(p.ink)
                .padding(start = 18.dp, end = 6.dp)
                .heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (loading) CircularProgressIndicator(color = p.onInk, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            Text(data.visuals.message, style = MaterialTheme.typography.bodyMedium, color = p.onInk,
                modifier = Modifier.weight(1f).padding(vertical = 14.dp))
            val action = data.visuals.actionLabel
            if (action != null) {
                TextButton(onClick = { data.performAction() }) {
                    Text(action, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = p.onInk)
                }
            } else {
                Spacer(Modifier.width(12.dp))
            }
        }
    }
}

// ── Empty state ────────────────────────────────────────────────────────────────────────────────

/** Centred 72 dp icon tile, title and body, optional action. */
@Composable
fun FairEmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconTile(icon, size = 72.dp, iconSize = 32.dp, shape = RoundedCornerShape(20.dp))
        Spacer(Modifier.height(6.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.palette.ink2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(8.dp)); action() }
    }
}

/** [text] with every case-insensitive match of [query] on a `pendingContainer` highlight. */
@Composable
fun highlighted(text: String, query: String) = buildAnnotatedString {
    val q = query.trim()
    if (q.isEmpty()) { append(text); return@buildAnnotatedString }
    val bg = MaterialTheme.money.pendingContainer
    var start = 0
    while (true) {
        val i = text.indexOf(q, start, ignoreCase = true)
        if (i < 0) { append(text.substring(start)); break }
        append(text.substring(start, i))
        withStyle(SpanStyle(background = bg)) { append(text.substring(i, i + q.length)) }
        start = i + q.length
    }
}
