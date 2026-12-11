package com.nuvio.tv.livetv.sports

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * Text on the Sports pages, held to the Franklin type system (Paper "Sports" artboards): nothing
 * heavier than SemiBold (Paper uses 400 / 500 / 600 only) and nothing under the 10sp floor of the
 * smallest token (monoTag). Same parameters as the Live TV [com.nuvio.tv.livetv.ui.LiveText], so
 * every Sports call site keeps its layout; the Live TV guide keeps its own look.
 */
@Composable
internal fun LiveText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = NuvioTheme.colors.TextPrimary,
    size: TextUnit = 16.sp,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = 1,
    align: TextAlign? = null,
    marquee: Boolean = false,
    shadow: Boolean = false,
    lineHeight: TextUnit = TextUnit.Unspecified
) {
    com.nuvio.tv.livetv.ui.LiveText(
        text = text,
        modifier = modifier,
        color = color,
        size = if (size.isSpecified && size.value < MIN_SP) MIN_SP.sp else size,
        weight = if (weight.weight > FontWeight.SemiBold.weight) FontWeight.SemiBold else weight,
        maxLines = maxLines,
        align = align,
        marquee = marquee,
        shadow = shadow,
        lineHeight = lineHeight
    )
}

private const val MIN_SP = 10f
