package com.nuvio.tv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.ui.theme.FranklinColors
import com.nuvio.tv.ui.theme.FranklinDimens
import com.nuvio.tv.ui.theme.InterFamily

/** Visual weight of an action in a connected group (Paper Home hero: Resume / Details / Watchlist). */
enum class FranklinActionEmphasis { Primary, Secondary, Tertiary }

@Immutable
data class FranklinAction(
    val label: String,
    val icon: ImageVector,
    val emphasis: FranklinActionEmphasis,
    val onClick: () -> Unit,
)

/**
 * M3E connected ButtonGroup for actions.
 *
 * Focus is the only "selected" state: the focused item takes the primary fill, the rest keep their
 * emphasis colours. D-pad LEFT/RIGHT move between items through normal spatial focus. Pressing
 * past an end calls [onLeadingEdge] / [onTrailingEdge]; returning true consumes the key and focus
 * stays where it is, so a host (e.g. a carousel) can page without focus ever jumping.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FranklinConnectedActionGroup(
    actions: List<FranklinAction>,
    modifier: Modifier = Modifier,
    firstItemFocusRequester: FocusRequester? = null,
    height: Dp = FranklinDimens.actionHeight,
    onLeadingEdge: () -> Boolean = { false },
    onTrailingEdge: () -> Boolean = { false },
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(FranklinDimens.connectedGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        actions.forEachIndexed { index, action ->
            val isFirst = index == 0
            val isLast = index == actions.lastIndex
            FranklinConnectedActionButton(
                action = action,
                index = index,
                count = actions.size,
                height = height,
                modifier = Modifier
                    .then(if (isFirst && firstItemFocusRequester != null) Modifier.focusRequester(firstItemFocusRequester) else Modifier)
                    .onPreviewKeyEvent { event ->
                        val handler = when {
                            event.key == Key.DirectionLeft && isFirst -> onLeadingEdge
                            event.key == Key.DirectionRight && isLast -> onTrailingEdge
                            else -> return@onPreviewKeyEvent false
                        }
                        // Decide on KeyDown; swallow the matching KeyUp too so nothing else reacts.
                        if (event.type == KeyEventType.KeyDown) handler() else true
                    }
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FranklinConnectedActionButton(
    action: FranklinAction,
    index: Int,
    count: Int,
    height: Dp,
    modifier: Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val primary = action.emphasis == FranklinActionEmphasis.Primary
    val shape = m3eConnectedButtonShape(index = index, count = count, height = height, isSelected = false)
    val container = when (action.emphasis) {
        FranklinActionEmphasis.Primary -> FranklinColors.primaryContainer
        FranklinActionEmphasis.Secondary,
        FranklinActionEmphasis.Tertiary -> FranklinColors.surfaceContainerHigh
    }
    val content = when (action.emphasis) {
        FranklinActionEmphasis.Primary -> FranklinColors.onPrimaryContainer
        FranklinActionEmphasis.Secondary -> FranklinColors.onSurface
        FranklinActionEmphasis.Tertiary -> FranklinColors.onSurfaceVariant
    }
    val fg = if (focused) FranklinColors.onPrimary else content

    Surface(
        onClick = action.onClick,
        modifier = modifier
            .height(height)
            .onFocusChanged { focused = it.isFocused }
            .pointerInput(action.onClick) { detectTapGestures(onTap = { action.onClick() }) },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = container,
            focusedContainerColor = FranklinColors.primary,
            contentColor = content,
            focusedContentColor = FranklinColors.onPrimary
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(FranklinDimens.hairline, FranklinColors.primary), shape = shape)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(
                    horizontal = if (primary) FranklinDimens.actionPaddingPrimary else FranklinDimens.actionPaddingSecondary
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FranklinDimens.actionIconGap)
        ) {
            Icon(
                imageVector = action.icon,
                contentDescription = null,
                modifier = Modifier.size(FranklinDimens.actionIcon),
                tint = fg
            )
            Text(
                text = action.label,
                fontFamily = InterFamily,
                fontSize = if (primary) FranklinDimens.actionTextPrimary else FranklinDimens.actionTextSecondary,
                fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium,
                color = fg
            )
        }
    }
}
