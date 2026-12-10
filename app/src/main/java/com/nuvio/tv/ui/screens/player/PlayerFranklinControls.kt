package com.nuvio.tv.ui.screens.player

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import com.nuvio.tv.ui.input.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.theme.InterFontFamily
import com.jio.franklin.ui.theme.JetBrainsMonoFontFamily

/*
 * Franklin player chrome (Paper "TV UI" · 12 Player, 11 Detail & Sources): the connected 36dp
 * control buttons, the More menu and the small type ramp they share. Colours come from
 * [FranklinTheme]; connected-group corners from [FranklinShapes.connectedButton].
 */

/** Resting fill of a player control over video: surface-container-high at 85% (Paper `#31343DD9`). */
internal val PlayerControlRestingFill = Color(0xD931343D)

/** Trailing value on a focused menu row (Paper `#5B5E68`). */
internal val PlayerMenuFocusedValue = Color(0xFF5B5E68)

/** Darkest scrim tone, Paper `surface-dim` `#121316`. */
internal val PlayerScrimBase = Color(0xFF121316)

/** Error container / on-error container (Paper tokens; not in FranklinExtendedColors). */
internal val PlayerErrorContainer = Color(0xFF7C1D22)
internal val PlayerOnErrorContainer = Color(0xFFFFDAD9)

internal val PlayerControlHeight = 36.dp

internal object PlayerType {
    fun body(size: TextUnit, weight: FontWeight = FontWeight.Normal, lineHeight: TextUnit = TextUnit.Unspecified, tracking: TextUnit = TextUnit.Unspecified) =
        TextStyle(fontFamily = InterFontFamily, fontWeight = weight, fontSize = size, lineHeight = lineHeight, letterSpacing = tracking)

    fun mono(size: TextUnit, weight: FontWeight = FontWeight.Normal, lineHeight: TextUnit = TextUnit.Unspecified) =
        TextStyle(fontFamily = JetBrainsMonoFontFamily, fontWeight = weight, fontSize = size, lineHeight = lineHeight)

    /** Paper title: Inter Display 22/26 SemiBold, -0.015em (Inter is the app's display face). */
    val title = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = (-0.015).em)
}

/** The Paper player icons, 24x24 viewport, drawn as in the artboards (1.7 stroke unless filled). */
internal object PlayerIcons {
    private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float): String =
        "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 -$r ${r}h-${w - 2 * r}a$r $r 0 0 1 -$r -${r}v-${h - 2 * r}a$r $r 0 0 1 $r -${r}z"

    private fun circle(cx: Float, cy: Float, r: Float): String =
        "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 -${2 * r} 0z"

    private class P(val d: String, val fill: Boolean = false, val stroke: Boolean = true, val width: Float = 1.7f)

    private fun icon(name: String, vararg paths: P): ImageVector = ImageVector.Builder(
        name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f
    ).apply {
        paths.forEach { p ->
            addPath(
                pathData = PathParser().parsePathString(p.d).toNodes(),
                fill = if (p.fill) SolidColor(Color.White) else null,
                stroke = if (p.stroke) SolidColor(Color.White) else null,
                strokeLineWidth = p.width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }
    }.build()

    val Pause by lazy { icon("Pause", P(rect(6f, 4f, 4f, 16f, 1.5f), fill = true, stroke = false), P(rect(14f, 4f, 4f, 16f, 1.5f), fill = true, stroke = false)) }
    val Play by lazy { icon("Play", P("M7 4.5v15a1 1 0 0 0 1.5.86l12.5-7.5a1 1 0 0 0 0-1.72L8.5 3.64A1 1 0 0 0 7 4.5z", fill = true, stroke = false)) }
    val Next by lazy { icon("Next", P("M5 5l10 7-10 7V5z", fill = true, width = 1.8f), P("M19 5v14", width = 1.8f)) }
    val Subtitles by lazy { icon("Subtitles", P(rect(3f, 5f, 18f, 14f, 3f)), P("M7 15h4M13 15h4M7 11h2M11 11h6")) }
    val Audio by lazy { icon("Audio", P("M4 10v4M8 7v10M12 4v16M16 8v8M20 11v2")) }
    val Chapters by lazy {
        icon("Chapters", P("M8 6h12M8 12h12M8 18h12"), P(circle(4f, 6f, 0.8f), fill = true), P(circle(4f, 12f, 0.8f), fill = true), P(circle(4f, 18f, 0.8f), fill = true))
    }
    val Episodes by lazy { icon("Episodes", P(rect(3f, 7f, 18f, 13f, 2.5f)), P("M7 4h10")) }
    val Sources by lazy { icon("Sources", P("M12 3l9 5-9 5-9-5 9-5z"), P("M3 13l9 5 9-5")) }
    val More by lazy {
        icon("More", P(circle(6f, 12f, 1.6f), fill = true, stroke = false), P(circle(12f, 12f, 1.6f), fill = true, stroke = false), P(circle(18f, 12f, 1.6f), fill = true, stroke = false))
    }
    val Speed by lazy { icon("Speed", P("M12 13l4-4"), P("M4.2 17a9 9 0 1 1 15.6 0")) }
    val PictureSize by lazy { icon("PictureSize", P(rect(3f, 6f, 18f, 12f, 2.5f)), P("M7 10v4M17 10v4")) }
    val Engine by lazy { icon("Engine", P("M4 7h11M4 17h7"), P(circle(18f, 7f, 2.5f)), P(circle(14f, 17f, 2.5f))) }
    val Info by lazy { icon("Info", P(circle(12f, 12f, 9f)), P("M12 11v5M12 8h.01")) }
    val External by lazy { icon("External", P("M14 4h6v6M20 4l-9 9"), P("M18 14v4a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4")) }
    val Report by lazy { icon("Report", P("M5 21V4h11l-2 4 2 4H5")) }
    val Back by lazy { icon("Back", P("M15 5l-7 7 7 7")) }
    val Check by lazy { icon("Check", P("M5 12.5l4.5 4.5L19 7.5")) }
    val ChevronRight by lazy { icon("ChevronRight", P("M9 6l6 6-6 6")) }
    val Skip by lazy { icon("Skip", P("M4 5l8 7-8 7V5z", fill = true, width = 1.9f), P("M12 5l8 7-8 7V5z", fill = true, width = 1.9f)) }
    val PlaySolid by lazy { icon("PlaySolid", P("M6 4l14 8-14 8V4z", fill = true, stroke = false)) }
}

/** What a control button shows: always its label (Pause, Next), or only while focused (tools). */
@Immutable
internal enum class PlayerLabelMode { Always, OnFocus, Never }

/**
 * A 36dp button of a connected player group (Paper 12 · Player 03): `#31343D` at 85% at rest,
 * solid primary with on-primary content when focused, `18/6` corners by [position] and 3dp gaps
 * (the caller's Row). Up/Down are routed like the old icon buttons so the seek bar and hiding the
 * controls keep working.
 */
@Composable
internal fun PlayerBarButton(
    position: FranklinShapes.GroupPosition,
    icon: ImageVector?,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    labelMode: PlayerLabelMode = PlayerLabelMode.Never,
    /** Short mono text after the label ("E2"). */
    trailingMono: String? = null,
    iconSize: Dp = 15.dp,
    /** Icon-only width (40 inside a group, 42 at its ends); ignored when a label shows. */
    iconOnlyWidth: Dp = if (position == FranklinShapes.GroupPosition.Middle) 40.dp else 42.dp,
    /** Label 12sp SemiBold (the primary action) instead of Medium. */
    strongLabel: Boolean = false,
    /** Kept open (the More menu): the next step up in tone. */
    selected: Boolean = false,
    tint: Color? = null,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    onDownKey: (() -> Unit)? = null,
    onFocused: (() -> Unit)? = null,
) {
    val colors = FranklinTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = remember(position) { FranklinShapes.connectedButton(position, PlayerControlHeight) }
    val showLabel = label != null && when (labelMode) {
        PlayerLabelMode.Always -> true
        PlayerLabelMode.OnFocus -> focused
        PlayerLabelMode.Never -> false
    }
    val resting = if (selected) colors.surfaceContainerHighest else PlayerControlRestingFill
    val content = when {
        focused -> colors.onPrimary
        !enabled -> colors.onSurfaceMuted
        else -> tint ?: colors.onSurface
    }
    val startPad = if (position == FranklinShapes.GroupPosition.First || position == FranklinShapes.GroupPosition.Single) 16.dp else 14.dp
    val endPad = if (position == FranklinShapes.GroupPosition.Last || position == FranklinShapes.GroupPosition.Single) 18.dp else 16.dp
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier
            .height(PlayerControlHeight)
            .then(if (showLabel) Modifier else Modifier.width(iconOnlyWidth))
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .then(if (upFocusRequester != null) Modifier.focusProperties { up = upFocusRequester } else Modifier)
            .onPreviewKeyEvent { e ->
                val native = e.nativeKeyEvent
                if (native.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                when {
                    upFocusRequester != null && native.keyCode == KeyEvent.KEYCODE_DPAD_UP -> {
                        runCatching { upFocusRequester.requestFocus() }
                        true
                    }
                    onDownKey != null && native.keyCode == KeyEvent.KEYCODE_DPAD_DOWN -> {
                        onDownKey()
                        true
                    }
                    else -> false
                }
            }
            .onFocusChanged { if (it.isFocused) onFocused?.invoke() }
            .semantics { this.contentDescription = contentDescription },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = resting,
            contentColor = content,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
            disabledContainerColor = resting,
            disabledContentColor = colors.onSurfaceMuted,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(border = Border.None, focusedBorder = Border.None),
        glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None),
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxHeight()
                .then(if (showLabel) Modifier.padding(start = startPad, end = endPad) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        ) {
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, tint = content, modifier = Modifier.size(iconSize))
            }
            if (showLabel) {
                Text(
                    text = label!!,
                    style = PlayerType.body(
                        size = if (trailingMono != null) 11.sp else 12.sp,
                        weight = if (strongLabel || focused) FontWeight.SemiBold else FontWeight.Medium,
                        lineHeight = 16.sp
                    ),
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 220.dp)
                )
                if (trailingMono != null) {
                    Text(text = trailingMono, style = PlayerType.mono(10.sp, FontWeight.Medium, 16.sp), color = content, maxLines = 1)
                }
            }
        }
    }
}

/** A connected group of [PlayerBarButton]s: 3dp gaps. */
@Composable
internal fun PlayerButtonGroup(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/** Small mono stream tag (Paper "Stream badges": 20dp, radius 6, `#F5F6FA` at 10%). */
@Composable
internal fun PlayerTagChip(text: String, modifier: Modifier = Modifier, strong: Boolean = false) {
    val colors = FranklinTheme.colors
    Box(
        modifier = modifier
            .height(20.dp)
            .background(colors.onSurface.copy(alpha = if (strong) 0.14f else 0.10f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, style = PlayerType.mono(10.sp, if (strong) FontWeight.Bold else FontWeight.SemiBold, 12.sp), color = colors.onSurface, maxLines = 1)
    }
}

/**
 * The Paper menu surface ("More menu (Discover menu style)"): surface-container, 20dp corners,
 * 1dp outline, 8dp padding, rows 2dp apart. No shadow: it sits over video on a Mali-G31.
 */
@Composable
internal fun PlayerMenuSurface(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = FranklinTheme.colors
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .background(colors.surfaceContainer, shape)
            .border(BorderStroke(1.dp, colors.outline), shape)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content
    )
}

/** An edge-to-edge 1dp divider inside [PlayerMenuSurface] (cancels its 8dp padding). */
@Composable
internal fun PlayerMenuDivider() {
    val colors = FranklinTheme.colors
    Box(
        Modifier
            .padding(vertical = 4.dp)
            .fillMaxWidth()
            .layoutWiden(8.dp)
            .height(1.dp)
            .background(colors.outline)
    )
}

/** Lets a child reach [by] past both horizontal edges of its parent's padding. */
private fun Modifier.layoutWiden(by: Dp): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val extra = by.roundToPx() * 2
        val widened = constraints.copy(
            minWidth = (constraints.minWidth + extra).coerceAtLeast(0),
            maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth
        )
        val placeable = measurable.measure(widened)
        layout(constraints.constrainWidth(placeable.width - extra), placeable.height) {
            placeable.place(-by.roundToPx(), 0)
        }
    }
)

/**
 * A 40dp menu row (concentric R12 inside R20 + P8 panel, 12dp side padding, 10dp gaps):
 * 16dp icon centered in a fixed 20dp optical slot, Inter Medium (SemiBold focused) label,
 * and an optional trailing value, check, or chevron.
 */
@Composable
internal fun PlayerMenuRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    value: String? = null,
    valueMono: Boolean = false,
    enabled: Boolean = true,
    trailingChevron: Boolean = false,
    checked: Boolean = false,
    focusRequester: FocusRequester? = null,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = remember { RoundedCornerShape(12.dp) }
    val iconTint = when {
        focused -> colors.onPrimary
        !enabled -> colors.onSurfaceMuted
        else -> colors.onSurfaceVariant
    }
    val text = when {
        focused -> colors.onPrimary
        !enabled -> colors.onSurfaceMuted
        else -> colors.onSurface
    }
    val valueTint = if (focused) colors.onPrimary.copy(alpha = 0.68f) else colors.onSurfaceVariant
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = text,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = colors.onSurfaceMuted,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(border = Border.None, focusedBorder = Border.None),
        glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 40.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (icon != null) {
                Box(
                    modifier = Modifier.size(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Text(
                text = label,
                style = typography.sidebarLabel.copy(
                    fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (value != null) {
                Text(
                    text = value,
                    style = if (valueMono) typography.monoValue else typography.caption,
                    color = valueTint,
                    maxLines = 1
                )
            }
            if (checked) {
                Box(modifier = Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                    Icon(imageVector = PlayerIcons.Check, contentDescription = null, tint = text, modifier = Modifier.size(14.dp))
                }
            }
            if (trailingChevron) {
                Box(modifier = Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                    Icon(imageVector = PlayerIcons.ChevronRight, contentDescription = null, tint = iconTint, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

/** Space that keeps the More menu clear of the button row (Paper: menu bottom 76dp). */
internal val PlayerMenuBottom = 76.dp
