@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.input

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequesterModifierNode
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.ButtonBorder
import androidx.tv.material3.ButtonColors
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ButtonGlow
import androidx.tv.material3.ButtonScale
import androidx.tv.material3.ButtonShape
import androidx.tv.material3.CardBorder
import androidx.tv.material3.CardColors
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.CardGlow
import androidx.tv.material3.CardScale
import androidx.tv.material3.CardShape
import androidx.tv.material3.ClickableSurfaceBorder
import androidx.tv.material3.ClickableSurfaceColors
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ClickableSurfaceGlow
import androidx.tv.material3.ClickableSurfaceScale
import androidx.tv.material3.ClickableSurfaceShape
import androidx.tv.material3.FilterChipDefaults
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.SelectableChipBorder
import androidx.tv.material3.SelectableChipColors
import androidx.tv.material3.SelectableChipGlow
import androidx.tv.material3.SelectableChipScale
import androidx.tv.material3.SelectableChipShape
import androidx.tv.material3.SelectableSurfaceBorder
import androidx.tv.material3.SelectableSurfaceColors
import androidx.tv.material3.SelectableSurfaceDefaults
import androidx.tv.material3.SelectableSurfaceGlow
import androidx.tv.material3.SelectableSurfaceScale
import androidx.tv.material3.SelectableSurfaceShape
import androidx.tv.material3.SurfaceColors
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Border
import androidx.tv.material3.Glow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/*
 * Mouse support for tv-material clickables.
 *
 * androidx.tv.material3 (1.1.0) clickables only answer D-pad centre / Enter: no pointer click and
 * no hover state (SurfaceClickableUtils.tvClickable). These wrappers have the same names and
 * parameters as tv-material's, so a file switches by changing its import, and add [tvMouse]:
 * - hover shows the component's own focused look (its shape, colours, scale, border, glow) by
 *   sending a focus interaction to its interaction source. Real focus does not move, so a row
 *   doesn't scroll to whatever the pointer passes over;
 * - a click moves focus to the component and selects it; press and hold is its long click
 *   (the options a long OK press opens);
 * - the pointer turns into a hand.
 * One modifier node per component; nothing runs until a pointer event arrives.
 */

/** Mouse (and touch) for a tv-material clickable that uses [interactionSource]. */
fun Modifier.tvMouse(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = if (!enabled) this else this.pointerHoverIcon(PointerIcon.Hand) then TvMouseElement(interactionSource, onClick, onLongClick)

private class TvMouseElement(
    val source: MutableInteractionSource,
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)?,
) : ModifierNodeElement<TvMouseNode>() {
    override fun create() = TvMouseNode(source, onClick, onLongClick)
    override fun update(node: TvMouseNode) {
        if (node.source !== source) node.endHover()
        node.source = source
        node.onClick = onClick
        node.onLongClick = onLongClick
    }
    override fun equals(other: Any?) =
        other is TvMouseElement && other.source === source && other.onClick === onClick && other.onLongClick === onLongClick
    override fun hashCode() = (System.identityHashCode(source) * 31 + System.identityHashCode(onClick)) * 31 + System.identityHashCode(onLongClick)
}

private class TvMouseNode(
    var source: MutableInteractionSource,
    var onClick: () -> Unit,
    var onLongClick: (() -> Unit)?,
) : DelegatingNode(), FocusRequesterModifierNode {
    private var hover: FocusInteraction.Focus? = null

    init {
        // One detector for the node's life; callbacks are read when they fire (no restart when
        // a caller passes a new lambda on recomposition).
        delegate(
            SuspendingPointerInputModifierNode {
                coroutineScope {
                    launch {
                        detectTapGestures(
                            onTap = {
                                runCatching { requestFocus() }
                                onClick()
                            },
                            onLongPress = {
                                val long = onLongClick
                                runCatching { requestFocus() }
                                if (long != null) long() else onClick()
                            },
                        )
                    }
                    launch {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.firstOrNull()?.type != PointerType.Mouse) continue
                                when (event.type) {
                                    PointerEventType.Enter -> startHover()
                                    PointerEventType.Exit -> endHover()
                                }
                            }
                        }
                    }
                }
            },
        )
    }

    private fun startHover() {
        if (hover != null) return
        val f = FocusInteraction.Focus()
        hover = f
        source.tryEmit(f)
    }

    fun endHover() {
        val f = hover ?: return
        hover = null
        source.tryEmit(FocusInteraction.Unfocus(f))
    }

    override fun onDetach() {
        endHover()
    }
}

@Composable
private fun rememberSource(given: MutableInteractionSource?) = given ?: remember { MutableInteractionSource() }

// ---- the tv-material clickables the app uses, same signatures ---------------------------------

@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    scale: ButtonScale = ButtonDefaults.scale(),
    glow: ButtonGlow = ButtonDefaults.glow(),
    shape: ButtonShape = ButtonDefaults.shape(),
    colors: ButtonColors = ButtonDefaults.colors(),
    tonalElevation: Dp = 0.dp,
    border: ButtonBorder = ButtonDefaults.border(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val source = rememberSource(interactionSource)
    androidx.tv.material3.Button(
        onClick = onClick,
        modifier = modifier.tvMouse(source, enabled, onLongClick, onClick),
        onLongClick = onLongClick, enabled = enabled, scale = scale, glow = glow, shape = shape, colors = colors,
        tonalElevation = tonalElevation, border = border, contentPadding = contentPadding,
        interactionSource = source, content = content,
    )
}

@Composable
fun IconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    scale: ButtonScale = IconButtonDefaults.scale(),
    glow: ButtonGlow = IconButtonDefaults.glow(),
    shape: ButtonShape = IconButtonDefaults.shape(),
    colors: ButtonColors = IconButtonDefaults.colors(),
    border: ButtonBorder = IconButtonDefaults.border(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val source = rememberSource(interactionSource)
    androidx.tv.material3.IconButton(
        onClick = onClick,
        modifier = modifier.tvMouse(source, enabled, onLongClick, onClick),
        onLongClick = onLongClick, enabled = enabled, scale = scale, glow = glow, shape = shape, colors = colors,
        border = border, interactionSource = source, content = content,
    )
}

/** Non-clickable Surface: passed straight through (no pointer handling). */
@Composable
fun Surface(
    modifier: Modifier = Modifier,
    tonalElevation: Dp = 0.dp,
    shape: Shape = SurfaceDefaults.shape,
    colors: SurfaceColors = SurfaceDefaults.colors(),
    border: Border = Border.None,
    glow: Glow = Glow.None,
    content: @Composable (BoxScope.() -> Unit),
) {
    androidx.tv.material3.Surface(
        modifier = modifier, tonalElevation = tonalElevation, shape = shape, colors = colors,
        border = border, glow = glow, content = content,
    )
}

@Composable
fun Surface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    tonalElevation: Dp = 0.dp,
    shape: ClickableSurfaceShape = ClickableSurfaceDefaults.shape(),
    colors: ClickableSurfaceColors = ClickableSurfaceDefaults.colors(),
    scale: ClickableSurfaceScale = ClickableSurfaceDefaults.scale(),
    border: ClickableSurfaceBorder = ClickableSurfaceDefaults.border(),
    glow: ClickableSurfaceGlow = ClickableSurfaceDefaults.glow(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable (BoxScope.() -> Unit),
) {
    val source = rememberSource(interactionSource)
    androidx.tv.material3.Surface(
        onClick = onClick,
        modifier = modifier.tvMouse(source, enabled, onLongClick, onClick),
        onLongClick = onLongClick, enabled = enabled, tonalElevation = tonalElevation, shape = shape,
        colors = colors, scale = scale, border = border, glow = glow, interactionSource = source, content = content,
    )
}

@Composable
fun Surface(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    tonalElevation: Dp = 0.dp,
    shape: SelectableSurfaceShape = SelectableSurfaceDefaults.shape(),
    colors: SelectableSurfaceColors = SelectableSurfaceDefaults.colors(),
    scale: SelectableSurfaceScale = SelectableSurfaceDefaults.scale(),
    border: SelectableSurfaceBorder = SelectableSurfaceDefaults.border(),
    glow: SelectableSurfaceGlow = SelectableSurfaceDefaults.glow(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable (BoxScope.() -> Unit),
) {
    val source = rememberSource(interactionSource)
    androidx.tv.material3.Surface(
        selected = selected, onClick = onClick,
        modifier = modifier.tvMouse(source, enabled, onLongClick, onClick),
        enabled = enabled, onLongClick = onLongClick, tonalElevation = tonalElevation, shape = shape,
        colors = colors, scale = scale, border = border, glow = glow, interactionSource = source, content = content,
    )
}

@Composable
fun Card(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    shape: CardShape = CardDefaults.shape(),
    colors: CardColors = CardDefaults.colors(),
    scale: CardScale = CardDefaults.scale(),
    border: CardBorder = CardDefaults.border(),
    glow: CardGlow = CardDefaults.glow(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val source = rememberSource(interactionSource)
    androidx.tv.material3.Card(
        onClick = onClick,
        modifier = modifier.tvMouse(source, true, onLongClick, onClick),
        onLongClick = onLongClick, shape = shape, colors = colors, scale = scale, border = border, glow = glow,
        interactionSource = source, content = content,
    )
}

@Composable
fun FilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    shape: SelectableChipShape = FilterChipDefaults.shape(),
    colors: SelectableChipColors = FilterChipDefaults.colors(),
    scale: SelectableChipScale = FilterChipDefaults.scale(),
    border: SelectableChipBorder = FilterChipDefaults.border(),
    glow: SelectableChipGlow = FilterChipDefaults.glow(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    val source = rememberSource(interactionSource)
    androidx.tv.material3.FilterChip(
        selected = selected, onClick = onClick,
        modifier = modifier.tvMouse(source, enabled, onLongClick, onClick),
        enabled = enabled, onLongClick = onLongClick, leadingIcon = leadingIcon, trailingIcon = trailingIcon,
        shape = shape, colors = colors, scale = scale, border = border, glow = glow,
        interactionSource = source, content = content,
    )
}

/**
 * Calls [onActivity] when a mouse moves or clicks over this area (at most every 250 ms), without
 * taking the events from what's inside it. For screens that hide their controls (the players):
 * the controls come back when the mouse is used, as they do for a remote press.
 */
fun Modifier.onMouseActivity(onActivity: () -> Unit): Modifier = this then MouseActivityElement(onActivity)

/** How far (px) the pointer must move to count as the mouse being used. */
private const val MIN_MOVE_PX = 12f

private class MouseActivityElement(val onActivity: () -> Unit) : ModifierNodeElement<MouseActivityNode>() {
    override fun create() = MouseActivityNode(onActivity)
    override fun update(node: MouseActivityNode) { node.onActivity = onActivity }
    override fun equals(other: Any?) = other is MouseActivityElement && other.onActivity === onActivity
    override fun hashCode() = System.identityHashCode(onActivity)
}

private class MouseActivityNode(var onActivity: () -> Unit) : DelegatingNode() {
    private var last = 0L
    private var lastPos: androidx.compose.ui.geometry.Offset? = null

    init {
        delegate(
            SuspendingPointerInputModifierNode {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val change = event.changes.firstOrNull() ?: continue
                        if (change.type != PointerType.Mouse) continue
                        if (event.type != PointerEventType.Move && event.type != PointerEventType.Press && event.type != PointerEventType.Scroll) continue
                        // Compose re-sends a "move" at the same spot whenever what's under a resting
                        // pointer changes (a clock, a progress bar), and an air mouse left on the
                        // table drifts by a pixel: only a real movement, a click or a scroll counts.
                        // Otherwise the banner it brings up keeps itself up forever.
                        val pos = change.position
                        if (event.type == PointerEventType.Move) {
                            val p0 = lastPos
                            if (p0 != null && (pos - p0).getDistance() < MIN_MOVE_PX) continue
                        }
                        lastPos = pos
                        val now = change.uptimeMillis
                        if (now - last < 250) continue
                        last = now
                        onActivity()
                    }
                }
            },
        )
    }
}
