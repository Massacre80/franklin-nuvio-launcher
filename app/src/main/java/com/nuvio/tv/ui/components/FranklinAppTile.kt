package com.nuvio.tv.ui.components

import com.jio.franklin.ui.components.LocalFranklinSlideIndicator
import com.jio.franklin.ui.components.franklinSlideItem
import com.jio.franklin.ui.components.tvPointerClick
import com.jio.franklin.ui.motion.franklinFocusLift
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.tv.material3.Icon
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.core.apps.AppTileVisual
import com.nuvio.tv.core.apps.InstalledApp

/**
 * The app tile's size: Home's pinned row and the Apps page grid use the same tile, five across the
 * content width, so a pinned app lines up with its place on the Apps page.
 */
object FranklinAppTileDefaults {
    const val Columns = 5
    val Gap = 12.dp
    val Height = 62.dp
    val Width = (FranklinLayout.ContentWidth - Gap * (Columns - 1)) / Columns
    val Radius = 15.dp
    val IconSize = 26.dp
}

/** Paper's tile edge: a white hairline (8%), so the tile keeps its tint instead of a grey outline. */
private val TileHairline = Color.White.copy(alpha = 0.08f)

@Composable
private fun rememberTint(visual: AppTileVisual?): Brush {
    val base = FranklinTheme.colors.surfaceContainer
    val tint = visual?.tintColor?.let { Color(it) } ?: base
    // 135 degrees: the tint top-left fading to the tile colour bottom-right.
    return remember(tint, base) {
        Brush.linearGradient(listOf(tint, base), start = Offset.Zero, end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY))
    }
}

@Composable
private fun TileLogo(visual: AppTileVisual?, size: androidx.compose.ui.unit.Dp, focused: Boolean) {
    visual?.foreground?.let { bmp ->
        val image = remember(bmp) { bmp.asImageBitmap() }
        // A white or pastel logo would vanish on the focused (white) tile: draw it in the tile's ink there.
        val ink = FranklinTheme.colors.onPrimary
        val filter = if (focused && visual.lightLogo) androidx.compose.ui.graphics.ColorFilter.tint(ink) else null
        Image(bitmap = image, contentDescription = null, contentScale = ContentScale.Fit, colorFilter = filter, modifier = Modifier.size(size))
    }
}

/**
 * An app tile (Paper "Pinned app", Home): the app's logo and name on a faint tint of the logo's
 * colour, with a white hairline edge. Focused, the whole tile fills primary with onPrimary text
 * (Paper "Filled Focused"), no ring. [visual] comes from InstalledAppsViewModel.tileVisual, so the
 * logo (plate removed, trimmed, same size for every app) is the same wherever the tile is shown.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FranklinAppTile(
    app: InstalledApp,
    visual: AppTileVisual?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onFocused: () -> Unit = {},
    /** Being carried by Move: an outline shows it is picked up. */
    moving: Boolean = false,
    /** A small pin in the corner: the app is pinned to Home (the Apps page shows it). */
    showPin: Boolean = false,
) {
    val colors = FranklinTheme.colors
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val shape = remember { RoundedCornerShape(FranklinAppTileDefaults.Radius) }
    val base = colors.surfaceContainer
    val tint = visual?.tintColor?.let { Color(it) } ?: base
    val slideIndicator = LocalFranklinSlideIndicator.current
    val gradient = if (slideIndicator == null) rememberTint(visual) else null
    val slideModifier = if (slideIndicator != null) {
        Modifier.franklinSlideItem(
            state = slideIndicator,
            selected = false,
            focused = focused,
            restingColor = tint,
            restingGradientEnd = base,
            restingBorder = TileHairline,
            focusColor = colors.primary,
            topStart = FranklinAppTileDefaults.Radius,
        )
    } else {
        Modifier
    }
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        interactionSource = interactionSource,
        modifier = modifier
            .then(slideModifier)
            .height(FranklinAppTileDefaults.Height)
            .franklinFocusLift(
                interactionSource = interactionSource,
                shape = shape,
                focusedScale = if (slideIndicator != null) 1.045f else 1.055f,
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            // Mouse / touch: TV Surface only reacts to D-pad and Enter.
            .tvPointerClick(shape = shape, onLongClick = onLongClick, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = if (slideIndicator != null) Color.Transparent else colors.primary,
            contentColor = colors.onSurface,
            focusedContentColor = colors.onPrimary
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (slideIndicator != null) Border.None else Border(BorderStroke(1.dp, TileHairline), shape = shape),
            focusedBorder = if (moving) Border(BorderStroke(2.dp, colors.onSurfaceVariant), inset = 3.dp, shape = shape) else Border.None
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (focused || gradient == null) Modifier else Modifier.background(gradient, shape))
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally)
            ) {
                TileLogo(visual, FranklinAppTileDefaults.IconSize, focused)
                Text(
                    text = app.label,
                    style = FranklinTheme.typography.sidebarLabel.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showPin) {
                Icon(
                    imageVector = Icons.Filled.PushPin,
                    contentDescription = "Pinned to Home",
                    tint = if (focused) colors.onPrimary.copy(alpha = 0.7f) else colors.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 7.dp, end = 9.dp).size(11.dp)
                )
            }
        }
    }
}

