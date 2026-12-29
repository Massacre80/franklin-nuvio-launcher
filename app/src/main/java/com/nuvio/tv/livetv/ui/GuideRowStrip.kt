package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * One show (or a gap with nothing listed) in a guide row, as [GuideRowStrip] draws it: the same
 * tile, text, tags, icons and progress bar as the highlighted show's [ProgramBlock] has.
 */
internal class StripItem(
    val x: Dp,
    val width: Dp,
    val title: String,
    val subtitle: String?,
    val fill: Color,
    val edge: Color,
    val text: Color,
    val progress: Float? = null,
    val liveTag: Boolean = false,
    val newTag: Boolean = false,
    val episode: String? = null,
    val reminder: Boolean = false,
    val catchup: Boolean = false,
    val recording: Boolean = false,
    /** "No information" in a gap: dim and italic. */
    val italic: Boolean = false,
    /** On now: the title in SemiBold (Paper "Live TV v3 · Guide"), the others Medium. */
    val bold: Boolean = false,
    /** The times under the title (Paper: on-surface-muted). */
    val subtitleColor: Color = text
)

/**
 * Shared drawing resources hoisted once above the guide's `LazyColumn` so scrolling rows never
 * allocate a new 256-entry [TextMeasurer], vector painters, or [StripStyles] per recycled row.
 */
internal class GuideStripResources(
    val measurer: TextMeasurer,
    val bell: VectorPainter,
    val replay: VectorPainter,
    val secondary: Color,
    val onSecondary: Color,
    val styles: StripStyles,
)

@Composable
internal fun rememberGuideStripResources(
    titleSize: TextUnit,
    smallSize: TextUnit,
): GuideStripResources {
    val measurer = rememberTextMeasurer(cacheSize = 512)
    val base = androidx.tv.material3.LocalTextStyle.current
    val bell = rememberVectorPainter(Icons.Default.Notifications)
    val replay = rememberVectorPainter(Icons.Default.History)
    val secondary = NuvioTheme.colors.Secondary
    val onSecondary = NuvioTheme.colors.OnSecondary
    val styles = remember(base, titleSize, smallSize) {
        val inter = com.jio.franklin.ui.theme.InterFontFamily
        val mono = com.jio.franklin.ui.theme.JetBrainsMonoFontFamily
        val lh = titleSize * (14f / 11f)
        StripStyles(
            title = base.copy(fontFamily = inter, fontSize = titleSize, lineHeight = lh, fontWeight = FontWeight.Medium),
            bold = base.copy(fontFamily = inter, fontSize = titleSize, lineHeight = lh, fontWeight = FontWeight.SemiBold),
            italic = base.copy(fontFamily = inter, fontSize = titleSize, lineHeight = lh, fontStyle = FontStyle.Italic),
            small = base.copy(fontFamily = mono, fontSize = smallSize, lineHeight = smallSize * (12f / 9f)),
            episode = base.copy(fontFamily = inter, fontSize = smallSize),
            tag = base.copy(fontFamily = inter, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
        )
    }
    return remember(measurer, bell, replay, secondary, onSecondary, styles) {
        GuideStripResources(measurer, bell, replay, secondary, onSecondary, styles)
    }
}

/**
 * A whole guide row's shows painted in one go, instead of each show being its own set of boxes,
 * columns and texts that all had to be measured and laid out whenever the guide moved (the
 * heaviest part of scrolling the guide on slower boxes). Text is measured once and kept in the
 * shared [resources] measurer, and shows off the edge of the row are skipped.
 */
@Composable
internal fun GuideRowStrip(
    items: List<StripItem>,
    resources: GuideStripResources,
    dotSize: Dp,
    iconSize: Dp,
    /** The tiles' corner (Paper: 10dp). */
    corner: Dp,
    /** The inline progress bar: filled part and the rest (Paper: on-surface-variant on 12% white). */
    progressFill: Color,
    progressTrack: Color
) {
    Spacer(Modifier.fillMaxSize().drawBehind {
        // Paper "Live TV v3 · Guide": 4dp between tiles, 10dp inside them, a 1dp edge.
        val outer = 2.dp.toPx()
        val pad = 10.dp.toPx()
        val padY = 7.dp.toPx()
        val gap = 6.dp.toPx()
        val stroke = 1.dp.toPx()
        val r = corner.toPx()
        val h = size.height
        val dotPx = dotSize.toPx()
        val iconPx = iconSize.toPx()
        for (i in items.indices) {
            val item = items[i]
            val left = item.x.toPx() + outer
            val w = item.width.toPx() - outer * 2
            if (w <= 0f || left > size.width || left + w < 0f) continue
            drawTile(item, left, w, h, r, stroke)
            val inner = (w - pad * 2).toInt()
            if (inner > 8) drawContent(
                item, left + pad, inner, h, padY, resources.measurer, resources.styles, gap,
                dotPx, iconPx, resources.bell, resources.replay, resources.secondary, resources.onSecondary, progressFill, progressTrack
            )
        }
    })
}

internal class StripStyles(
    val title: TextStyle, val bold: TextStyle, val italic: TextStyle,
    val small: TextStyle, val episode: TextStyle, val tag: TextStyle
)

private fun DrawScope.drawTile(item: StripItem, left: Float, w: Float, h: Float, r: Float, stroke: Float) {
    drawRoundRect(item.fill, topLeft = Offset(left, 0f), size = Size(w, h), cornerRadius = CornerRadius(r, r))
    drawRoundRect(
        item.edge,
        topLeft = Offset(left + stroke / 2f, stroke / 2f),
        size = Size((w - stroke).coerceAtLeast(1f), (h - stroke).coerceAtLeast(1f)),
        cornerRadius = CornerRadius(r, r),
        style = Stroke(stroke)
    )
}

/** Paper's inline progress: a 4dp pill, the watched part then the rest, [gap] apart. */
internal fun DrawScope.drawInlineProgress(x: Float, cy: Float, w: Float, f: Float, fill: Color, track: Color, gap: Float) {
    if (w < 8.dp.toPx()) return
    val bh = 4.dp.toPx()
    val rr = CornerRadius(bh / 2f, bh / 2f)
    val done = ((w - gap) * f.coerceIn(0f, 1f))
    if (done > 0.5f) drawRoundRect(fill, topLeft = Offset(x, cy - bh / 2f), size = Size(done.coerceAtLeast(bh), bh), cornerRadius = rr)
    val restX = x + (if (done > 0.5f) done.coerceAtLeast(bh) + gap else 0f)
    val restW = x + w - restX
    if (restW > 0.5f) drawRoundRect(track, topLeft = Offset(restX, cy - bh / 2f), size = Size(restW, bh), cornerRadius = rr)
}

private fun DrawScope.drawContent(
    item: StripItem,
    startX: Float,
    innerW: Int,
    h: Float,
    padY: Float,
    measurer: androidx.compose.ui.text.TextMeasurer,
    styles: StripStyles,
    gap: Float,
    dot: Float,
    icon: Float,
    bell: androidx.compose.ui.graphics.vector.VectorPainter,
    replay: androidx.compose.ui.graphics.vector.VectorPainter,
    secondary: Color,
    onSecondary: Color,
    progressFill: Color,
    progressTrack: Color
) {
    val widthDp = item.width // the show's width, as ProgramBlock checks it
    fun measure(text: String, style: TextStyle, maxW: Int): TextLayoutResult =
        measurer.measure(
            text, style, overflow = TextOverflow.Ellipsis, softWrap = false, maxLines = 1,
            constraints = Constraints(maxWidth = maxW.coerceAtLeast(1))
        )

    // What comes before and after the title, only where there's room (the same rules as ProgramBlock).
    val showDot = item.recording && widthDp > 40.dp
    val live = if (item.liveTag && widthDp > 90.dp) measure("LIVE", styles.tag.copy(color = Color.White), innerW) else null
    val wide = widthDp > 150.dp
    val episode = if (wide) item.episode?.let { e -> measure(e, styles.episode.copy(color = item.subtitleColor), innerW) } else null
    val new = if (wide && item.newTag) measure("NEW", styles.tag.copy(color = onSecondary), innerW) else null
    val showBell = item.reminder && widthDp > 60.dp
    val showReplay = item.catchup && widthDp > 60.dp
    val tagPadX = 5.dp.toPx()
    val tagPadY = 1.dp.toPx()
    fun tagW(t: TextLayoutResult) = t.size.width + tagPadX * 2

    var fixed = 0f
    if (showDot) fixed += dot + gap
    live?.let { fixed += tagW(it) + gap }
    episode?.let { fixed += gap + it.size.width }
    new?.let { fixed += gap + tagW(it) }
    if (showBell) fixed += gap + icon
    if (showReplay) fixed += gap + icon
    val titleStyle = (if (item.italic) styles.italic else if (item.bold) styles.bold else styles.title).copy(color = item.text)
    val title = measure(item.title, titleStyle, (innerW - fixed).toInt())
    val sub = item.subtitle?.let { s -> measure(s, styles.small.copy(color = item.subtitleColor), innerW) }

    // Paper: the title at the top, the times (and the progress) at the bottom; just a title is centred.
    val lineH = maxOf(title.size.height.toFloat(), live?.size?.height?.plus(tagPadY * 2) ?: 0f, icon)
    val twoLines = sub != null || item.progress != null
    val mid = if (twoLines) padY + lineH / 2f else h / 2f
    var x = startX

    if (showDot) {
        drawCircle(LIVE_RED, radius = dot / 2f, center = Offset(x + dot / 2f, mid))
        x += dot + gap
    }
    live?.let { t ->
        drawTag(t, x, mid, tagPadX, tagPadY, LIVE_RED)
        x += tagW(t) + gap
    }
    drawText(title, topLeft = Offset(x, mid - title.size.height / 2f))
    x += title.size.width
    episode?.let { t ->
        x += gap
        drawText(t, topLeft = Offset(x, mid - t.size.height / 2f))
        x += t.size.width
    }
    new?.let { t ->
        x += gap
        drawTag(t, x, mid, tagPadX, tagPadY, secondary)
        x += tagW(t)
    }
    if (showBell) {
        x += gap
        translate(x, mid - icon / 2f) { with(bell) { draw(Size(icon, icon), colorFilter = ColorFilter.tint(item.text)) } }
        x += icon
    }
    if (showReplay) {
        x += gap
        translate(x, mid - icon / 2f) { with(replay) { draw(Size(icon, icon), colorFilter = ColorFilter.tint(item.text.copy(alpha = 0.8f))) } }
        x += icon
    }
    if (!twoLines) return
    val bottomH = (sub?.size?.height ?: 12.dp.toPx().toInt()).toFloat()
    val bottomTop = h - padY - bottomH
    val bottomMid = bottomTop + bottomH / 2f
    var subW = 0f
    sub?.let { t ->
        drawText(t, topLeft = Offset(startX, bottomTop))
        subW = t.size.width.toFloat()
    }
    // On now: the progress at the right of the times, up to 56dp wide (Paper).
    item.progress?.let { f ->
        val room = innerW - subW - (if (sub != null) 8.dp.toPx() else 0f)
        val barW = minOf(56.dp.toPx(), room)
        drawInlineProgress(startX + innerW - barW, bottomMid, barW, f, progressFill, progressTrack, 2.dp.toPx())
    }
}

private fun DrawScope.drawTag(t: TextLayoutResult, x: Float, mid: Float, padX: Float, padY: Float, color: Color) {
    val w = t.size.width + padX * 2
    val hh = t.size.height + padY * 2
    val r = 4.dp.toPx()
    drawRoundRect(color, topLeft = Offset(x, mid - hh / 2f), size = Size(w, hh), cornerRadius = CornerRadius(r, r))
    drawText(t, topLeft = Offset(x + padX, mid - t.size.height / 2f))
}
