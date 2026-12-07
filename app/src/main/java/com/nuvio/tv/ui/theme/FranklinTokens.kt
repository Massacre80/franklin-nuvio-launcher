package com.nuvio.tv.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Semantic roles of the Franklin "Monochrome Graphite" M3E system.
 * Mirrors the Paper "TV UI" file tokens (--color-*) one to one; components use these roles,
 * never raw hex values, so a token change in Paper maps to exactly one line here.
 */
object FranklinColors {
    val surface = NuvioPrimitives.graphiteSurface                       // --color-surface
    val surfaceContainerLow = NuvioPrimitives.graphiteContainerLow      // --color-surface-container-low
    val surfaceContainer = NuvioPrimitives.graphiteContainer            // --color-surface-container
    val surfaceContainerHigh = NuvioPrimitives.graphiteContainerHigh    // --color-surface-container-high
    val surfaceContainerHighest = NuvioPrimitives.graphiteContainerHighest // --color-surface-container-highest
    val onSurface = NuvioPrimitives.graphitePrimary                     // --color-on-surface
    val onSurfaceVariant = NuvioPrimitives.graphiteVariant              // --color-on-surface-variant
    val onSurfaceMuted = NuvioPrimitives.graphiteMuted                  // --color-on-surface-muted
    val primary = NuvioPrimitives.graphitePrimary                       // --color-primary / --color-focus-surface
    val onPrimary = NuvioPrimitives.graphiteOnPrimary                   // --color-on-primary / --color-on-focus-surface
    val primaryContainer = Color(0xFF2B2D35)                            // --color-primary-container
    val onPrimaryContainer = NuvioPrimitives.graphitePrimary            // --color-on-primary-container

    /** Hairline edge on floating pills over imagery (#FFFFFF14). */
    val outlineHairline = Color(0x14FFFFFF)

    /** Inactive carousel page dot (#F5F6FA57). */
    val indicatorInactive = Color(0x57F5F6FA)
}

/** Geometry of the Franklin M3E components (Paper: Material 3 Expressive kit + Home artboards). */
object FranklinDimens {
    /** Hairline stroke on pills and focused buttons. */
    val hairline = 1.dp

    /** Connected ButtonGroup: 3dp gap, 6dp inner corners, outer corners = height / 2. */
    val connectedGap = 3.dp
    val connectedInnerRadius = 6.dp

    /** Hero action buttons. */
    val actionHeight = 36.dp
    val actionIcon = 13.dp
    val actionIconGap = 6.dp
    val actionPaddingPrimary = 18.dp
    val actionPaddingSecondary = 15.dp
    val actionTextPrimary = 12.sp
    val actionTextSecondary = 11.sp

    /** Carousel page indicator pill. */
    val indicatorPaddingH = 10.dp
    val indicatorPaddingV = 6.dp
    val indicatorGap = 5.dp
    val indicatorDotActiveWidth = 18.dp
    val indicatorDot = 4.dp
}

/** Motion of the Franklin carousel. */
object FranklinMotion {
    const val carouselCrossfadeMillis = 320
    const val carouselAutoAdvanceMillis = 8_000L
}
