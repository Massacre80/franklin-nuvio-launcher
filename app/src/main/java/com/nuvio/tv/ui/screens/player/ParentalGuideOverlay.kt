@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.em
import com.jio.franklin.ui.theme.FranklinTheme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.delay


/**
 * Parental guide overlay showing content warnings with animated vertical line + staggered items.
 *
 * Triggered by ViewModel when video first starts playing.
 * Completely independent of player controls.
 * Auto-hides after 5 seconds with reverse animation.
 */
@Composable
fun ParentalGuideOverlay(
    warnings: List<ParentalWarning>,
    isVisible: Boolean,
    onAnimationComplete: () -> Unit,
    modifier: Modifier = Modifier,
    /** The age rating chip (TV-MA); left out when the metadata has none. */
    rating: String? = null
) {
    if (warnings.isEmpty()) return

    val count = remember(warnings) { warnings.map { it.level }.distinct().size }

    val containerAlpha = remember { Animatable(0f) }
    val lineHeightFraction = remember { Animatable(0f) }
    val itemAlphas = remember(count) { List(count) { Animatable(0f) } }
    var animating by remember { mutableStateOf(false) }

    LaunchedEffect(isVisible) {
        if (isVisible && !animating) {
            animating = true

            // FADE IN sequence
            // Container fade in
            containerAlpha.animateTo(1f, tween(300))

            // Rating chip fades in
            lineHeightFraction.animateTo(1f, tween(400, easing = FastOutSlowInEasing))

            // Items fade in one by one (staggered after line)
            for (i in 0 until count) {
                delay(80)
                itemAlphas[i].animateTo(1f, tween(200))
            }

            // Hold visible for 5 seconds
            delay(5000)

            // FADE OUT sequence: items reverse order (bottom to top)
            for (i in (count - 1) downTo 0) {
                delay(60)
                itemAlphas[i].animateTo(0f, tween(150))
            }

            // Rating chip fades out
            delay(100)
            lineHeightFraction.animateTo(0f, tween(300, easing = FastOutSlowInEasing))

            // Container fades out
            delay(200)
            containerAlpha.animateTo(0f, tween(200))

            animating = false
            onAnimationComplete()
        } else if (!isVisible && animating) {
            // Quick hide if something forces it off (e.g. controls shown during animation)
            for (i in (count - 1) downTo 0) {
                itemAlphas[i].snapTo(0f)
            }
            lineHeightFraction.snapTo(0f)
            containerAlpha.snapTo(0f)
            animating = false
            onAnimationComplete()
        }
    }

    val shown by remember { derivedStateOf { containerAlpha.value > 0f } }
    if (!shown) return

    // Paper 12 · 07 groups the warnings by severity: "Nudity, smoking" on one mild row.
    val rows = remember(warnings) {
        warnings.groupBy { it.level }.entries
            .sortedByDescending { it.key }
            .map { (level, items) -> level to items.joinToString(", ") { it.label } }
    }
    val colors = FranklinTheme.colors

    Box(
        modifier = modifier.graphicsLayer { alpha = containerAlpha.value }
    ) {
        // The top-left legibility scrim: an ellipse 60% × 55% of the screen, #121316 at 70% → 0.
        Box(
            modifier = Modifier
                .size(width = 576.dp, height = 297.dp)
                .drawWithCache {
                    val brush = Brush.radialGradient(
                        0f to PlayerScrimBase.copy(alpha = 0.70f * 0.85f),
                        1f to PlayerScrimBase.copy(alpha = 0f),
                        center = Offset.Zero,
                        radius = size.width
                    )
                    val sy = size.height / size.width
                    onDrawBehind {
                        scale(scaleX = 1f, scaleY = sy, pivot = Offset.Zero) {
                            drawRect(brush, size = Size(size.width, size.width))
                        }
                    }
                }
        )
        Column(
            modifier = Modifier.padding(start = 32.dp, top = 30.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!rating.isNullOrBlank()) {
                Row(
                    modifier = Modifier.graphicsLayer { alpha = lineHeightFraction.value },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .background(colors.onSurface.copy(alpha = 0x24 / 255f), RoundedCornerShape(50))
                            .border(1.dp, colors.onSurface.copy(alpha = 0x29 / 255f), RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = rating,
                            style = PlayerType.mono(13.sp, FontWeight.Bold, 16.sp).copy(letterSpacing = 0.03.em),
                            color = colors.onSurface
                        )
                    }
                    ratingMeaning(rating)?.let {
                        Text(
                            text = stringResource(it),
                            style = PlayerType.body(12.sp, lineHeight = 16.sp),
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.padding(start = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rows.forEachIndexed { index, (level, label) ->
                    val itemAlpha = itemAlphas.getOrNull(index)
                    val mild = level <= 1
                    val tone = if (mild) AdvisoryMild else colors.onSurface
                    Row(
                        modifier = Modifier.graphicsLayer { alpha = itemAlpha?.value ?: 0f },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.width(42.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            repeat(3) { dash ->
                                Box(
                                    modifier = Modifier
                                        .size(width = 12.dp, height = 4.dp)
                                        .background(
                                            if (dash < level) tone else colors.onSurface.copy(alpha = 0x2E / 255f),
                                            RoundedCornerShape(50)
                                        )
                                )
                            }
                        }
                        Text(
                            text = label,
                            style = PlayerType.body(14.sp, if (level >= 3) FontWeight.SemiBold else FontWeight.Medium, 18.sp),
                            color = tone,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** Paper's mild tone (#C4C7D0): the dash and its label, a step down from on-surface. */
private val AdvisoryMild = Color(0xFFC4C7D0)

/** What a US TV or film rating means, for the line beside the chip; null for any other system. */
private fun ratingMeaning(rating: String): Int? = when (rating.trim().uppercase().replace(' ', '-')) {
    "TV-Y", "TV-G", "G" -> R.string.player_ui_rating_general
    "TV-Y7", "TV-Y7-FV" -> R.string.player_ui_rating_7
    "TV-PG", "PG" -> R.string.player_ui_rating_guidance
    "PG-13" -> R.string.player_ui_rating_13
    "TV-14" -> R.string.player_ui_rating_14
    "TV-MA" -> R.string.player_ui_rating_mature
    "R" -> R.string.player_ui_rating_restricted
    "NC-17" -> R.string.player_ui_rating_adults
    else -> null
}
