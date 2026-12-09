package com.nuvio.tv.screensaver

import android.text.format.DateFormat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.jio.franklin.ui.theme.JetBrainsMonoFontFamily
import com.nuvio.tv.R
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Design tokens (Paper "TV UI", page 10 · Screensaver; 960x540 dp = 1080p).
private val Surface = Color(0xFF191A1E)
private val OnSurface = Color(0xFFF5F6FA)
private val Live = Color(0xFF4ADE80)
private val ScoreInk = Color(0xFF05070C)
private const val CLOCK_ALPHA = 0.92f // design 09: static white clock <= 92% alpha

/** Inter 4 variable: opsz 32 is Inter Display, opsz 14 is Inter (text). */
private fun inter(weight: Int, opsz: Float) = Font(
    R.font.inter_variable,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.Setting("opsz", opsz)),
)

private val InterDisplay = FontFamily(inter(300, 32f), inter(500, 32f), inter(600, 32f))
private val InterText = FontFamily(inter(400, 14f), inter(500, 14f))
/** The picture-filled clocks: heavy enough that the digits are windows, not strokes. */
private val InterHeavy = FontFamily(inter(760, 32f))
private val InterBold = FontFamily(inter(640, 32f))

/** Sizes in dp, so the screensaver keeps its layout whatever the font-size setting is. */
@Composable
private fun Int.dsp(): TextUnit = with(LocalDensity.current) { this@dsp.dp.toSp() }

@Composable
private fun Float.dsp(): TextUnit = with(LocalDensity.current) { this@dsp.dp.toSp() }

@Composable
internal fun ScreensaverScreen(c: ScreensaverController) {
    val scoreboard by c.scoreboard.collectAsStateNoLifecycle()
    val layers by c.art.collectAsStateNoLifecycle()
    Box(Modifier.fillMaxSize().background(Surface)) {
        when {
            scoreboard -> ScoreboardLayout(c)
            layers != null -> {
                val l = layers!!
                when (l.plan.layout) {
                    ArtLayout.DEPTH -> if (l.depth) DepthLayout(c, l) else CinematicLayout(c, l, onLeft = false)
                    ArtLayout.CINEMATIC -> CinematicLayout(c, l, l.plan.onLeft)
                    ArtLayout.WINDOW -> WindowLayout(c, l)
                    ArtLayout.CLIP -> ClipLayout(c, l, l.plan.onLeft)
                    ArtLayout.COVER -> CoverLayout(c, l, behindSubject = l.plan.cut && l.depth)
                    ArtLayout.ANALOG -> AnalogLayout(c, l)
                    ArtLayout.EXPRESSIVE -> if (l.depth) ExpressiveLayout(c, l, l.plan.onLeft) else WindowLayout(c, l)
                }
            }
            else -> ClockOnly(c)
        }
        Veil(c.veil)
    }
}

@Composable
private fun <T> StateFlow<T>.collectAsStateNoLifecycle() = collectAsState()

/** Black dip between two pieces of art; draws nothing when clear. */
@Composable
private fun Veil(veil: StateFlow<Boolean>) {
    val on by veil.collectAsStateNoLifecycle()
    val alpha by animateFloatAsState(if (on) 1f else 0f, tween(ScreensaverController.FADE_MS), label = "veil")
    Box(Modifier.fillMaxSize().drawBehind { if (alpha > 0.004f) drawRect(Color.Black.copy(alpha = alpha)) })
}

/** Night (22:00-06:00): art dimmed to 60% with a colour filter, no extra layer (design 09). */
private fun nightFilter(now: Long): ColorFilter? {
    val h = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).hour
    return if (h >= 22 || h < 6) ColorFilter.lighting(Color(0xFF999999), Color.Black) else null
}

private fun DrawScope.drawFrame(bg: ImageBitmap, filter: ColorFilter?) {
    drawImage(
        bg, dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        filterQuality = FilterQuality.Low, colorFilter = filter,
    )
}

@Composable
private fun clockText(now: Long): String {
    val ctx = LocalContext.current
    val pattern = if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm"
    return Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern))
}

private fun dateText(now: Long, pattern: String): String =
    Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))

/** Burn-in drift: the step is read in the layout phase only, so a step moves, never recomposes. */
@Composable
private fun Modifier.drift(c: ScreensaverController): Modifier {
    val step = c.drift.collectAsState()
    return offset {
        val (x, y) = ScreensaverController.driftOffset(step.value)
        IntOffset(x.dp.roundToPx(), y.dp.roundToPx())
    }
}

// ---- 01 Depth: background, clock, subject in front of the clock, date and notes on top -----

@Composable
private fun DepthLayout(c: ScreensaverController, layers: ArtLayers) {
    val bg = remember(layers) { layers.background.asImageBitmap() }
    val fg = remember(layers) { layers.foreground!!.asImageBitmap() }
    val now by c.now.collectAsStateNoLifecycle()
    val filter = remember(now / 3_600_000) { nightFilter(now) }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawFrame(bg, filter)
            // A light top shade keeps the white clock and date readable on bright skies.
            // The stops are spread over the strip itself (endY), so it fades out to nothing with an
            // eased curve instead of stopping in a hard line.
            val top = 180.dp.toPx()
            drawRect(
                Brush.verticalGradient(
                    0f to Color(0x47000000), 0.35f to Color(0x2B000000), 0.7f to Color(0x0D000000), 1f to Color.Transparent,
                    startY = 0f, endY = top,
                ),
                size = size.copy(height = top),
            )
        }
        // The clock sits between the two layers.
        BasicText(
            clockText(now),
            Modifier.fillMaxWidth().padding(top = 54.dp).drift(c),
            style = TextStyle(
                color = Color.White.copy(alpha = CLOCK_ALPHA), fontFamily = InterDisplay, fontWeight = FontWeight(300),
                fontSize = 232.dsp(), lineHeight = 200.dsp(), textAlign = TextAlign.Center, fontFeatureSettings = "tnum",
                letterSpacing = (-0.02f).em,
            ),
        )
        Canvas(Modifier.fillMaxSize()) {
            val sx = size.width / ArtLayerStore.FRAME_W
            val sy = size.height / ArtLayerStore.FRAME_H
            drawImage(
                fg, dstOffset = IntOffset((layers.fgX * sx).toInt(), (layers.fgY * sy).toInt()),
                dstSize = IntSize((fg.width * sx).toInt(), (fg.height * sy).toInt()),
                filterQuality = FilterQuality.Low, colorFilter = filter,
            )
            val h = 230.dp.toPx()
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Transparent, 0.35f to Color(0x2E000000), 0.7f to Color(0x8C000000), 1f to Color(0xC7000000),
                    startY = size.height - h, endY = size.height,
                ),
                topLeft = Offset(0f, size.height - h), size = size.copy(height = h),
            )
        }
        BasicText(
            dateText(now, "EEEE, d MMMM"),
            Modifier.fillMaxWidth().padding(top = 30.dp).drift(c),
            style = TextStyle(
                color = Color.White, fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 16.dsp(),
                lineHeight = 20.dsp(), letterSpacing = 0.01.em, textAlign = TextAlign.Center,
            ),
        )
        BottomNotes(c, layers.item)
    }
}

@Composable
private fun BoxScope.BottomNotes(c: ScreensaverController, item: ArtItem) {
    val ctx by c.ctx.collectAsStateNoLifecycle()
    Row(
        Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 58.dp, end = 58.dp, bottom = 36.dp).drift(c),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ctx.left?.let { Note(it, alignEnd = false) }
        }
        Spacer(Modifier.width(32.dp))
        Column(Modifier.widthIn(max = 420.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Note(ContextNote(item.caption().orEmpty(), item.title), alignEnd = true)
        }
    }
}

@Composable
private fun Note(note: ContextNote, alignEnd: Boolean) {
    if (note.eyebrow.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (note.live) Box(Modifier.size(7.dp).background(Live, CircleShape))
        BasicText(
            buildAnnotatedString {
                if (note.live && note.eyebrow.startsWith("Live · ")) {
                    withStyle(SpanStyle(color = Live, fontWeight = FontWeight(600))) { append("LIVE") }
                    append("  " + note.eyebrow.removePrefix("Live · ").uppercase())
                } else append(note.eyebrow.uppercase())
            },
            style = TextStyle(
                color = Color(0xB8FFFFFF), fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 12.dsp(),
                lineHeight = 16.dsp(), letterSpacing = 0.12.em, textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
            ),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
    BasicText(
        note.line,
        style = TextStyle(
            color = Color.White, fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 20.dsp(),
            lineHeight = 24.dsp(), letterSpacing = (-0.01).em, fontFeatureSettings = "tnum",
            textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
        ),
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

// ---- shared ------------------------------------------------------------------------------

/** "TONIGHT 02:30 · S2 E5", "2026 · FILM": what the art is, in one line (null when nothing). */
private fun ArtItem.caption(): String? =
    listOf(eyebrow, meta.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null }

/** The picture dimmed behind the picture-filled clocks (design 02/02b: about a third). */
private fun dimFilter(now: Long): ColorFilter {
    val night = nightFilter(now) != null
    return ColorFilter.lighting(if (night) Color(0xFF3A3A3A) else Color(0xFF5C5C5C), Color.Black)
}

/**
 * Measures [text] at [style]'s size, shrunk (never grown) until it fits [maxW] x [maxH] px.
 * The clock is measured once per minute, so this costs nothing per frame.
 */
private fun fitText(measurer: TextMeasurer, text: String, style: TextStyle, maxW: Float, maxH: Float, density: Density): TextLayoutResult {
    val first = measurer.measure(AnnotatedString(text), style, softWrap = false, density = density)
    val k = minOf(1f, maxW / first.size.width, maxH / first.size.height)
    if (k >= 0.999f) return first
    val small = style.copy(
        fontSize = style.fontSize * k,
        lineHeight = if (style.lineHeight.isSpecified) style.lineHeight * k else style.lineHeight,
    )
    return measurer.measure(AnnotatedString(text), small, softWrap = false, density = density)
}

/**
 * Text whose glyphs show the picture (design 02 / 02b): the text goes into this offscreen layer,
 * then the frame is drawn into it with SrcIn at screen size, so each digit is a window onto the
 * same picture that lies dimmed behind it. A light white wash keeps dark pictures readable.
 */
private fun DrawScope.drawPictureText(layout: TextLayoutResult, topLeft: Offset, bg: ImageBitmap, filter: ColorFilter?) {
    drawText(layout, color = Color.White, topLeft = topLeft)
    drawImage(
        bg, dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        filterQuality = FilterQuality.Low, colorFilter = filter, blendMode = BlendMode.SrcIn,
    )
    drawRect(Color.White.copy(alpha = 0.07f), blendMode = BlendMode.SrcAtop)
}

@Composable
private fun TitleBlock(item: ArtItem, logoW: Int, logoH: Int, titleSize: Int, alignEnd: Boolean = false) {
    Column(
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (item.logoUrl != null) {
            val ctxAndroid = LocalContext.current
            val req = remember(item.logoUrl) {
                ImageRequest.Builder(ctxAndroid).data(item.logoUrl).size(logoW * 2, logoH * 2).build()
            }
            // The box takes the logo's own shape (at most logoW x logoH), so the line under it
            // starts at the logo's edge instead of floating under an empty part of a fixed box.
            AsyncImage(
                req, contentDescription = item.title, modifier = Modifier.sizeIn(maxWidth = logoW.dp, maxHeight = logoH.dp),
                contentScale = ContentScale.Fit, alignment = if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart,
            )
        } else {
            BasicText(
                item.title,
                style = TextStyle(
                    color = OnSurface, fontFamily = InterDisplay, fontWeight = FontWeight(600), fontSize = titleSize.dsp(),
                    lineHeight = (titleSize + 6).dsp(), letterSpacing = (-0.025).em,
                    textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
                ),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        item.caption()?.let {
            BasicText(
                it.uppercase(),
                style = TextStyle(color = Color(0x99FFFFFF), fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 12.dsp(), lineHeight = 16.dsp(), letterSpacing = 0.12.em),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** One context note (live score, next game, planned show) as label + line. */
@Composable
private fun SmallNote(n: ContextNote) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (n.eyebrow.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (n.live) Box(Modifier.size(6.dp).background(Live, CircleShape))
            BasicText(
                buildAnnotatedString {
                    if (n.live) {
                        withStyle(SpanStyle(color = Live, fontWeight = FontWeight(600))) { append("LIVE  ") }
                        append(n.eyebrow.removePrefix("Live · ").uppercase())
                    } else append(n.eyebrow.uppercase())
                },
                style = TextStyle(color = Color(0x8CFFFFFF), fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 11.dsp(), lineHeight = 14.dsp(), letterSpacing = 0.14.em),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        BasicText(
            n.line,
            style = TextStyle(color = OnSurface, fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 15.dsp(), lineHeight = 20.dsp(), fontFeatureSettings = "tnum"),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---- 03 Cinematic: clock and title as text over the quiet side of the picture --------------

@Composable
private fun CinematicLayout(c: ScreensaverController, layers: ArtLayers, onLeft: Boolean) {
    val bg = remember(layers) { layers.background.asImageBitmap() }
    val now by c.now.collectAsStateNoLifecycle()
    val filter = remember(now / 3_600_000) { nightFilter(now) }
    val ctx by c.ctx.collectAsStateNoLifecycle()
    val item = layers.item
    val side = if (onLeft) Alignment.Start else Alignment.End
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawFrame(bg, filter)
            // Shade on the clock's side (ArtAnalyzer picked the quieter one), bottom shade for notes.
            drawRect(
                if (onLeft) Brush.horizontalGradient(0f to Color(0x99000000), 0.55f to Color.Transparent)
                else Brush.horizontalGradient(0.45f to Color.Transparent, 1f to Color(0x99000000)),
            )
            val h = 140.dp.toPx()
            drawRect(
                Brush.verticalGradient(0f to Color.Transparent, 0.55f to Color(0x99000000), 1f to Color(0xD9000000), startY = size.height - h, endY = size.height),
                topLeft = Offset(0f, size.height - h), size = size.copy(height = h),
            )
        }
        val clock = clockText(now).split(':')
        // Clock, date and title are one column on that side: nothing floats on its own.
        Column(
            Modifier.align(if (onLeft) Alignment.TopStart else Alignment.TopEnd)
                .padding(start = 58.dp, end = 58.dp, top = 34.dp).drift(c),
            horizontalAlignment = side,
        ) {
            val style = TextStyle(
                fontFamily = InterDisplay, fontWeight = FontWeight(300), fontSize = 76.dsp(), lineHeight = 66.dsp(),
                letterSpacing = (-0.02).em, fontFeatureSettings = "tnum",
            )
            BasicText(clock.getOrElse(0) { "" }, style = style.copy(color = OnSurface.copy(alpha = CLOCK_ALPHA)))
            BasicText(clock.getOrElse(1) { "" }, style = style.copy(color = Color(0x80F5F6FA)))
            Spacer(Modifier.height(10.dp))
            BasicText(
                dateText(now, "EEE, d MMMM"),
                style = TextStyle(color = Color(0xB3FFFFFF), fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 13.dsp(), lineHeight = 16.dsp(), letterSpacing = 0.04.em),
            )
            Spacer(Modifier.height(40.dp))
            Box(Modifier.width(362.dp), contentAlignment = if (onLeft) Alignment.TopStart else Alignment.TopEnd) {
                TitleBlock(item, logoW = 258, logoH = 100, titleSize = 36, alignEnd = !onLeft)
            }
        }
        val notes = listOfNotNull(ctx.left, ctx.nextLive?.takeIf { ctx.left?.live == true })
        if (notes.isNotEmpty()) {
            Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 58.dp, end = 58.dp, bottom = 30.dp).drift(c)
                    .drawBehind { drawLine(Color(0x24FFFFFF), Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
                    .padding(top = 16.dp),
            ) {
                notes.forEachIndexed { i, n ->
                    Box(Modifier.weight(1f).padding(start = if (i > 0) 24.dp else 0.dp)) { SmallNote(n) }
                }
            }
        }
    }
}

// ---- 02b Window: one big clock in the middle, its digits filled with the picture ------------

@Composable
private fun WindowLayout(c: ScreensaverController, layers: ArtLayers) {
    val bg = remember(layers) { layers.background.asImageBitmap() }
    val now by c.now.collectAsStateNoLifecycle()
    val filter = remember(now / 3_600_000) { nightFilter(now) }
    val dim = remember(now / 3_600_000) { dimFilter(now) }
    val ctx by c.ctx.collectAsStateNoLifecycle()
    val drift = c.drift.collectAsState()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val clock = clockText(now)
    val style = TextStyle(
        fontFamily = InterHeavy, fontWeight = FontWeight(760), fontSize = 300.dsp(),
        letterSpacing = (-0.04).em, fontFeatureSettings = "tnum",
    )
    val layout = remember(clock, density) {
        with(density) { fitText(measurer, clock, style, 760.dp.toPx(), 270.dp.toPx(), density) }
    }
    val centerY = 228.dp
    val clockH = with(density) { layout.size.height.toDp() }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawFrame(bg, dim)
            val h = 150.dp.toPx()
            drawRect(
                Brush.verticalGradient(0f to Color.Transparent, 1f to Color(0xB3000000), startY = size.height - h, endY = size.height),
                topLeft = Offset(0f, size.height - h), size = size.copy(height = h),
            )
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val (dx, dy) = ScreensaverController.driftOffset(drift.value)
            val tl = Offset(
                (size.width - layout.size.width) / 2f + dx.dp.toPx(),
                centerY.toPx() - layout.size.height / 2f + dy.dp.toPx(),
            )
            drawPictureText(layout, tl, bg, filter)
        }
        BasicText(
            dateText(now, "EEEE, d MMMM"),
            Modifier.fillMaxWidth().padding(top = centerY + clockH / 2 - 6.dp).drift(c),
            style = TextStyle(color = Color(0xE6FFFFFF), fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 18.dsp(), lineHeight = 22.dsp(), textAlign = TextAlign.Center),
        )
        val note = ctx.left ?: ContextNote(layers.item.caption().orEmpty(), layers.item.title)
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 34.dp).drift(c),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (note.live) Box(Modifier.size(6.dp).background(Live, CircleShape))
            if (note.eyebrow.isNotBlank()) BasicText(
                note.eyebrow.removePrefix("Live · ").uppercase(),
                style = TextStyle(color = if (note.live) Live else Color(0x8CFFFFFF), fontFamily = InterDisplay, fontWeight = FontWeight(600), fontSize = 11.dsp(), lineHeight = 14.dsp(), letterSpacing = 0.14.em),
                maxLines = 1,
            )
            BasicText(
                note.line,
                Modifier.widthIn(max = 520.dp),
                style = TextStyle(color = OnSurface, fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 15.dsp(), lineHeight = 20.dsp(), fontFeatureSettings = "tnum"),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---- 02 Clip: hours over minutes down one side, filled with the picture ---------------------

@Composable
private fun ClipLayout(c: ScreensaverController, layers: ArtLayers, onLeft: Boolean) {
    val bg = remember(layers) { layers.background.asImageBitmap() }
    val now by c.now.collectAsStateNoLifecycle()
    val filter = remember(now / 3_600_000) { nightFilter(now) }
    val dim = remember(now / 3_600_000) { dimFilter(now) }
    val ctx by c.ctx.collectAsStateNoLifecycle()
    val drift = c.drift.collectAsState()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val clock = clockText(now).replace(':', '\n')
    val style = TextStyle(
        fontFamily = InterBold, fontWeight = FontWeight(640), fontSize = 236.dsp(), lineHeight = 196.dsp(),
        letterSpacing = (-0.03).em, fontFeatureSettings = "tnum",
        textAlign = if (onLeft) TextAlign.Start else TextAlign.End,
    )
    val layout = remember(clock, density, onLeft) {
        with(density) { fitText(measurer, clock, style, 300.dp.toPx(), 392.dp.toPx(), density) }
    }
    val clockH = with(density) { layout.size.height.toDp() }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawFrame(bg, dim)
            // The text column opposite the clock gets its own shade.
            drawRect(
                if (onLeft) Brush.horizontalGradient(0.45f to Color.Transparent, 1f to Color(0x8C000000))
                else Brush.horizontalGradient(0f to Color(0x8C000000), 0.55f to Color.Transparent),
            )
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val (dx, dy) = ScreensaverController.driftOffset(drift.value)
            val margin = 58.dp.toPx()
            val x = if (onLeft) margin else size.width - margin - layout.size.width
            drawPictureText(layout, Offset(x + dx.dp.toPx(), 30.dp.toPx() + dy.dp.toPx()), bg, filter)
        }
        // Date under the clock, on the clock's side.
        Column(
            Modifier.align(if (onLeft) Alignment.TopStart else Alignment.TopEnd)
                .padding(start = 60.dp, end = 60.dp, top = 30.dp + clockH + 14.dp).drift(c),
            horizontalAlignment = if (onLeft) Alignment.Start else Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BasicText(
                dateText(now, "EEEE").uppercase(),
                style = TextStyle(color = Color(0x99FFFFFF), fontFamily = InterDisplay, fontWeight = FontWeight(600), fontSize = 12.dsp(), lineHeight = 16.dsp(), letterSpacing = 0.14.em),
            )
            BasicText(
                dateText(now, "d MMMM"),
                style = TextStyle(color = OnSurface, fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 22.dsp(), lineHeight = 26.dsp()),
            )
        }
        // Title and notes in the column opposite (design 02's right-hand panel).
        Column(
            Modifier.align(if (onLeft) Alignment.TopEnd else Alignment.TopStart)
                .padding(start = 58.dp, end = 58.dp, top = 46.dp).width(360.dp).drift(c),
            verticalArrangement = Arrangement.spacedBy(26.dp),
        ) {
            TitleBlock(layers.item, logoW = 240, logoH = 90, titleSize = 30)
            val notes = listOfNotNull(ctx.left, ctx.nextLive)
            notes.forEach { n ->
                Column(Modifier.fillMaxWidth().drawBehind { drawLine(Color(0x24FFFFFF), Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.padding(top = 16.dp)) {
                    SmallNote(n)
                }
            }
        }
    }
}

/** Before the first art is ready: the clock alone on the surface colour. */
@Composable
private fun ClockOnly(c: ScreensaverController) {
    val now by c.now.collectAsStateNoLifecycle()
    Column(Modifier.fillMaxSize().drift(c), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        BasicText(
            clockText(now),
            style = TextStyle(color = OnSurface.copy(alpha = 0.85f), fontFamily = InterDisplay, fontWeight = FontWeight(300), fontSize = 160.dsp(), lineHeight = 150.dsp(), fontFeatureSettings = "tnum"),
        )
        BasicText(
            dateText(now, "EEEE, d MMMM"),
            style = TextStyle(color = Color(0x99F5F6FA), fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 16.dsp(), lineHeight = 20.dsp()),
        )
    }
}

// ---- 08 Scoreboard: a followed game is live -------------------------------------------------

@Composable
private fun ScoreboardLayout(c: ScreensaverController) {
    val ctx by c.ctx.collectAsStateNoLifecycle()
    val game = ctx.live ?: return ClockOnly(c)
    val now by c.now.collectAsStateNoLifecycle()
    Box(
        Modifier.fillMaxSize().background(ScoreInk).drawBehind {
            drawRect(
                Brush.radialGradient(
                    0f to Color(0x6B1E4ABE), 0.5f to Color(0x1F1E4ABE), 1f to Color(0x001E4ABE),
                    center = Offset.Zero, radius = size.width * 0.8f,
                ),
            )
        },
    ) {
        Box(Modifier.fillMaxSize().drift(c)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 58.dp, end = 58.dp, top = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).background(Live, CircleShape))
                Spacer(Modifier.width(10.dp))
                BasicText("LIVE", style = TextStyle(color = Live, fontFamily = InterDisplay, fontWeight = FontWeight(600), fontSize = 13.dsp(), lineHeight = 16.dsp(), letterSpacing = 0.14.em))
                Spacer(Modifier.width(10.dp))
                BasicText(
                    game.heading.replace(" · ", "  ·  "), Modifier.weight(1f),
                    style = TextStyle(color = Color(0xC7F5F6FA), fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 15.dsp(), lineHeight = 20.dsp()),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                BasicText(clockText(now), style = TextStyle(color = Color(0xDBF5F6FA), fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Medium, fontSize = 24.dsp(), lineHeight = 28.dsp()))
            }
            Row(Modifier.padding(start = 52.dp, top = 118.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(30.dp)) {
                DotMatrix(game.bigScore, maxWidthDp = 560f, maxHeightDp = 146f)
                Column(Modifier.padding(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TeamTag(game.leadName, game.leadColor, 20, game.leadTag)
                    game.leadDetail?.let {
                        BasicText(it, style = TextStyle(color = OnSurface, fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Medium, fontSize = 24.dsp(), lineHeight = 32.dsp()), maxLines = 1)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(start = 58.dp, end = 58.dp, top = 350.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        game.situation.orEmpty(), Modifier.weight(1f),
                        style = TextStyle(color = Color(0x99F5F6FA), fontFamily = InterDisplay, fontWeight = FontWeight(400), fontSize = 34.dsp(), lineHeight = 38.dsp(), letterSpacing = (-0.015).em),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.width(4.dp).height(16.dp).background(teamColor(game.otherColor), RoundedCornerShape(2.dp)))
                        BasicText(game.otherName, style = TextStyle(color = Color(0xD1F5F6FA), fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 17.dsp(), lineHeight = 22.dsp()))
                        game.otherScore?.let { BasicText(it, style = TextStyle(color = OnSurface, fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 17.dsp(), lineHeight = 22.dsp())) }
                        game.otherDetail?.let { BasicText(it, style = TextStyle(color = Color(0x8CF5F6FA), fontFamily = JetBrainsMonoFontFamily, fontSize = 15.dsp(), lineHeight = 22.dsp())) }
                    }
                }
                game.progress?.let { ProgressDots(it) }
            }
            ctx.nextLive?.let { n ->
                Row(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 58.dp, end = 58.dp, bottom = 32.dp)
                        .drawBehind { drawLine(Color(0x1FF5F6FA), Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
                        .padding(top = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BasicText("NEXT LIVE", style = TextStyle(color = Color(0x80F5F6FA), fontFamily = InterDisplay, fontWeight = FontWeight(600), fontSize = 11.dsp(), lineHeight = 14.dsp(), letterSpacing = 0.16.em))
                    BasicText(n.line, style = TextStyle(color = Color(0xE0F5F6FA), fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 15.dsp(), lineHeight = 20.dsp()), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private fun teamColor(argb: Long?): Color = argb?.let { Color(it.toInt()).copy(alpha = 1f) } ?: OnSurface

@Composable
private fun TeamTag(name: String, color: Long?, size: Int, tag: String?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.width(4.dp).height(18.dp).background(teamColor(color), RoundedCornerShape(2.dp)))
        BasicText(name, style = TextStyle(color = OnSurface, fontFamily = InterDisplay, fontWeight = FontWeight(600), fontSize = size.dsp(), lineHeight = (size + 4).dsp(), letterSpacing = 0.02.em), maxLines = 1)
        tag?.let { BasicText(it.uppercase(), style = TextStyle(color = Color(0x80F5F6FA), fontFamily = InterDisplay, fontWeight = FontWeight(600), fontSize = 11.dsp(), lineHeight = 14.dsp(), letterSpacing = 0.14.em), maxLines = 1) }
    }
}

@Composable
private fun ProgressDots(progress: Float) {
    val total = 48
    val filled = (progress.coerceIn(0f, 1f) * total).toInt()
    Canvas(Modifier.fillMaxWidth().height(9.dp)) {
        val d = 9.dp.toPx(); val gap = 5.dp.toPx(); val group = 14.dp.toPx()
        var x = 0f
        for (i in 0 until total) {
            drawCircle(if (i < filled) OnSurface else Color(0x57F5F6FA), d / 2, Offset(x + d / 2, d / 2))
            x += d + if (i % 6 == 5) group else gap
        }
    }
}

/**
 * The big score in round dots (design 08 uses the Doto typeface, which the box doesn't have):
 * a 5x7 dot font drawn once per score change.
 */
@Composable
private fun DotMatrix(text: String, maxWidthDp: Float, maxHeightDp: Float) {
    val glyphs = text.mapNotNull { DOT_FONT[it] }
    if (glyphs.isEmpty()) return
    val cols = glyphs.sumOf { it[0].length + 1 } - 1
    val pitch = minOf(maxWidthDp / cols, maxHeightDp / 7f)
    Canvas(Modifier.width((cols * pitch).dp).height((7 * pitch).dp)) {
        val p = pitch.dp.toPx()
        var gx = 0
        for (g in glyphs) {
            for (r in g.indices) for (col in g[r].indices) {
                if (g[r][col] == '#') drawCircle(OnSurface, p * 0.43f, Offset((gx + col) * p + p / 2, r * p + p / 2))
            }
            gx += g[0].length + 1
        }
    }
}

private val DOT_FONT: Map<Char, List<String>> = mapOf(
    '0' to listOf(" ### ", "#   #", "#   #", "#   #", "#   #", "#   #", " ### "),
    '1' to listOf("  #  ", " ##  ", "  #  ", "  #  ", "  #  ", "  #  ", " ### "),
    '2' to listOf(" ### ", "#   #", "    #", "   # ", "  #  ", " #   ", "#####"),
    '3' to listOf(" ### ", "#   #", "    #", "  ## ", "    #", "#   #", " ### "),
    '4' to listOf("   # ", "  ## ", " # # ", "#  # ", "#####", "   # ", "   # "),
    '5' to listOf("#####", "#    ", "#### ", "    #", "    #", "#   #", " ### "),
    '6' to listOf("  ## ", " #   ", "#    ", "#### ", "#   #", "#   #", " ### "),
    '7' to listOf("#####", "    #", "   # ", "  #  ", "  #  ", "  #  ", "  #  "),
    '8' to listOf(" ### ", "#   #", "#   #", " ### ", "#   #", "#   #", " ### "),
    '9' to listOf(" ### ", "#   #", "#   #", " ####", "    #", "   # ", " ##  "),
    '/' to listOf("    #", "    #", "   # ", "  #  ", " #   ", "#    ", "#    "),
    '-' to listOf("   ", "   ", "   ", "###", "   ", "   ", "   "),
)

// ---- Google Sans Flex (designs 03b, 07, 07b) -----------------------------------------------

/** One instance of the variable font: weight plus any of wdth / opsz / ROND. */
private fun gsf(weight: Int, wdth: Float? = null, opsz: Float? = null, rond: Float? = null): FontFamily {
    val axes = buildList {
        add(FontVariation.weight(weight))
        wdth?.let { add(FontVariation.Setting("wdth", it)) }
        opsz?.let { add(FontVariation.Setting("opsz", it)) }
        rond?.let { add(FontVariation.Setting("ROND", it)) }
    }
    return FontFamily(Font(R.font.google_sans_flex, FontWeight(weight), variationSettings = FontVariation.Settings(*axes.toTypedArray())))
}

private val GsfMasthead = gsf(380, wdth = 151f, opsz = 144f)
private val GsfWideCaps = gsf(520, wdth = 151f)
private val GsfClockLight = gsf(330, opsz = 40f, rond = 100f)
private val GsfExpressive = gsf(720, opsz = 144f, rond = 100f)
private val GsfRound500 = gsf(500, opsz = 32f, rond = 100f)
private val GsfRound600 = gsf(600, opsz = 24f, rond = 100f)

/** A tone of the artwork's own hue; [k] scales the chroma down for greyish pictures. */
private fun tone(hue: Float, sat: Float, light: Float, k: Float = 1f, alpha: Float = 1f) =
    Color.hsl(((hue % 360f) + 360f) % 360f, (sat * k).coerceIn(0f, 1f), light.coerceIn(0f, 1f), alpha)

private fun ArtLayers.hue(): Float = ana?.optDouble("hue", 220.0)?.toFloat() ?: 220f
private fun ArtLayers.chroma(): Float = ((ana?.optDouble("sat", 0.4)?.toFloat() ?: 0.4f) * 2.5f).coerceIn(0.3f, 1f)

/** The text pill of designs 07 / 07b: the next followed game or show, else what is pictured. */
private fun pillText(note: ContextNote): String =
    if (note.eyebrow.isBlank()) note.line else note.line + "  ·  " + note.eyebrow.removePrefix("Live · ")

@Composable
private fun NextPill(note: ContextNote, bg: Color, dot: Color, ink: Color, height: Int) {
    Row(
        Modifier.height(height.dp).background(bg, RoundedCornerShape(999.dp)).padding(start = 12.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(8.dp).background(if (note.live) Live else dot, CircleShape))
        BasicText(
            pillText(note), Modifier.widthIn(max = 420.dp),
            style = TextStyle(color = ink, fontFamily = GsfRound500, fontWeight = FontWeight(500), fontSize = 15.dsp(), lineHeight = 20.dsp(), fontFeatureSettings = "tnum"),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Draws the cut-out subject at its place in the frame. */
private fun DrawScope.drawSubject(fg: ImageBitmap, layers: ArtLayers, filter: ColorFilter?) {
    val sx = size.width / ArtLayerStore.FRAME_W
    val sy = size.height / ArtLayerStore.FRAME_H
    drawImage(
        fg, dstOffset = IntOffset((layers.fgX * sx).toInt(), (layers.fgY * sy).toInt()),
        dstSize = IntSize((fg.width * sx).toInt(), (fg.height * sy).toInt()),
        filterQuality = FilterQuality.Low, colorFilter = filter,
    )
}

// ---- 03b Cover: the title as a masthead, behind the cast (or filled with the picture) --------

@Composable
private fun CoverLayout(c: ScreensaverController, layers: ArtLayers, behindSubject: Boolean) {
    val item = layers.item
    val mast = remember(item.title) { Masthead.layout(item.title) }
    if (mast == null) { WindowLayout(c, layers); return }
    val subtitle = remember(item.title) { Masthead.split(item.title).second }
    val bg = remember(layers) { layers.background.asImageBitmap() }
    val fg = remember(layers) { layers.foreground?.takeIf { behindSubject }?.asImageBitmap() }
    val now by c.now.collectAsStateNoLifecycle()
    val filter = remember(now / 3_600_000) { nightFilter(now) }
    val dim = remember(now / 3_600_000) { dimFilter(now) }
    val drift = c.drift.collectAsState()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val hue = layers.hue()
    val sat = layers.ana?.optDouble("sat", 0.4)?.toFloat() ?: 0.4f
    // Design: a light tint of the picture's own colour (#FFCF99 on Dune's orange); near white on grey art.
    val tint = if (sat < 0.12f) tone(hue, 0.15f, 0.92f) else tone(hue, 1f, 0.80f)
    val warmWhite = tone(hue, 1f, 0.94f, k = if (sat < 0.12f) 0.2f else 1f)
    val layout = remember(mast, density) {
        with(density) {
            measurer.measure(
                AnnotatedString(mast.text),
                TextStyle(fontFamily = GsfMasthead, fontWeight = FontWeight(380), fontSize = mast.sizeDp.dp.toSp(), letterSpacing = Masthead.TRACK.em),
                softWrap = false, density = density,
            )
        }
    }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) { drawFrame(bg, if (fg != null) filter else dim) }
        Canvas(
            Modifier.fillMaxSize().then(if (fg == null) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else Modifier),
        ) {
            val (dx, dy) = ScreensaverController.driftOffset(drift.value)
            // Placed by its cap height, exactly where the analysis checked the letters.
            val capH = Masthead.CAP * mast.sizeDp.dp.toPx()
            val tl = Offset(
                mast.left.dp.toPx() + dx.dp.toPx(),
                Masthead.CAP_TOP.dp.toPx() - (layout.firstBaseline - capH) + dy.dp.toPx(),
            )
            if (fg != null) drawText(layout, color = tint, topLeft = tl) else drawPictureText(layout, tl, bg, filter)
        }
        if (fg != null) Canvas(Modifier.fillMaxSize()) { drawSubject(fg, layers, filter) }
        Canvas(Modifier.fillMaxSize()) {
            val h = 220.dp.toPx()
            val ink = tone(hue, 1f, 0.016f)
            drawRect(
                Brush.verticalGradient(0f to ink.copy(alpha = 0f), 0.4f to ink.copy(alpha = 0.5f), 1f to ink.copy(alpha = 0.88f), startY = size.height - h, endY = size.height),
                topLeft = Offset(0f, size.height - h), size = size.copy(height = h),
            )
        }
        // Coverline: the subtitle in wide caps, then the facts, under the title's own name.
        Column(
            Modifier.align(Alignment.BottomStart).padding(start = 58.dp, bottom = 34.dp).widthIn(max = 520.dp).drift(c),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            subtitle?.let {
                BasicText(
                    it.uppercase(),
                    style = TextStyle(color = warmWhite, fontFamily = GsfWideCaps, fontWeight = FontWeight(520), fontSize = 13.dsp(), lineHeight = 18.dsp(), letterSpacing = 0.42.em),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            item.meta?.takeIf { it.isNotBlank() }?.let {
                BasicText(
                    it.replace(" · ", "   ·   "),
                    style = TextStyle(color = warmWhite.copy(alpha = 0.62f), fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 13.dsp(), lineHeight = 18.dsp(), letterSpacing = 0.02.em),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            Modifier.align(Alignment.BottomEnd).padding(end = 58.dp, bottom = 30.dp).drift(c),
            verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BasicText(
                dateText(now, "EEE d MMM"), Modifier.padding(bottom = 6.dp),
                style = TextStyle(color = Color(0xB3FFFFFF), fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 13.dsp(), lineHeight = 18.dsp(), letterSpacing = 0.02.em),
            )
            BasicText(
                clockText(now),
                style = TextStyle(color = Color(0xEBFFFFFF), fontFamily = GsfClockLight, fontWeight = FontWeight(330), fontSize = 40.dsp(), lineHeight = 40.dsp(), letterSpacing = (-0.01).em, fontFeatureSettings = "tnum"),
            )
        }
    }
}

// ---- 07 Analog: the picture as a rounded card beside a tonal analog clock --------------------

/** The scalloped clock face (12 soft lobes), in a box of [r] radius around [center]. */
private fun cookie(center: Offset, r: Float): androidx.compose.ui.graphics.Path {
    val p = androidx.compose.ui.graphics.Path()
    val steps = 240
    for (i in 0..steps) {
        val a = i * 2.0 * Math.PI / steps
        // Design 07: radius swings 160..177 of 180 around the face.
        val rr = r * (168.5f + 8.5f * kotlin.math.cos(12 * a).toFloat()) / 180f
        val x = center.x + rr * kotlin.math.sin(a).toFloat()
        val y = center.y - rr * kotlin.math.cos(a).toFloat()
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
    return p
}

@Composable
private fun AnalogLayout(c: ScreensaverController, layers: ArtLayers) {
    val bg = remember(layers) { layers.background.asImageBitmap() }
    val now by c.now.collectAsStateNoLifecycle()
    val filter = remember(now / 3_600_000) { nightFilter(now) }
    val ctx by c.ctx.collectAsStateNoLifecycle()
    val drift = c.drift.collectAsState()
    val h = layers.hue()
    val k = layers.chroma()
    val ground = tone(h, 0.24f, 0.09f, k)
    val face = tone(h, 1f, 0.92f, k)
    val ink = tone(h, 0.82f, 0.22f, k)
    val minute = tone(h, 0.39f, 0.47f, k)
    val focusX = layers.ana?.optDouble("focusX", 0.5)?.toFloat() ?: 0.5f
    val time = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    Box(Modifier.fillMaxSize().background(ground)) {
        Canvas(Modifier.fillMaxSize()) {
            // The card: 540x492 at 24,24, radius 36, cropped around the faces / busiest part.
            val (dx, dy) = ScreensaverController.driftOffset(drift.value)
            val cardTl = Offset(24.dp.toPx(), 24.dp.toPx())
            val cardSize = androidx.compose.ui.geometry.Size(540.dp.toPx(), 492.dp.toPx())
            val srcH = bg.height
            val srcW = (srcH * cardSize.width / cardSize.height).toInt().coerceAtMost(bg.width)
            val srcX = (focusX * bg.width - srcW / 2f).toInt().coerceIn(0, bg.width - srcW)
            val clip = androidx.compose.ui.graphics.Path().apply {
                addRoundRect(androidx.compose.ui.geometry.RoundRect(cardTl.x, cardTl.y, cardTl.x + cardSize.width, cardTl.y + cardSize.height, androidx.compose.ui.geometry.CornerRadius(36.dp.toPx())))
            }
            clipPath(clip) {
                drawImage(
                    bg, srcOffset = IntOffset(srcX, 0), srcSize = IntSize(srcW, srcH),
                    dstOffset = IntOffset(cardTl.x.toInt(), cardTl.y.toInt()), dstSize = IntSize(cardSize.width.toInt(), cardSize.height.toInt()),
                    // Scaled (not 1:1 like the full-screen frame): the high-quality filter keeps it sharp.
                    filterQuality = FilterQuality.High, colorFilter = filter,
                )
            }
            // The clock: 320 dp face at 601,56 (drifts a little, like every clock here).
            val s = 320.dp.toPx() / 360f
            val center = Offset(601.dp.toPx() + 180 * s + dx.dp.toPx(), 56.dp.toPx() + 180 * s + dy.dp.toPx())
            drawPath(cookie(center, 180 * s), face)
            for (i in 0 until 12) {
                val a = i * Math.PI / 6
                val major = i % 3 == 0
                drawCircle(
                    ink.copy(alpha = if (major) 0.75f else 0.28f), radius = (if (major) 5f else 3.5f) * s,
                    center = Offset(center.x + 138 * s * kotlin.math.sin(a).toFloat(), center.y - 138 * s * kotlin.math.cos(a).toFloat()),
                )
            }
            val hourDeg = (time.hour % 12 + time.minute / 60f) * 30f
            val minDeg = time.minute * 6f
            fun hand(deg: Float, w: Float, up: Float, down: Float, color: Color) {
                rotate(deg, pivot = center) {
                    drawRoundRect(
                        color, topLeft = Offset(center.x - w * s / 2, center.y - up * s),
                        size = androidx.compose.ui.geometry.Size(w * s, (up + down) * s),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * s / 2),
                    )
                }
            }
            hand(hourDeg, 26f, 88f, 13f, ink)
            hand(minDeg, 16f, 136f, 8f, minute)
            drawCircle(face, radius = 6 * s, center = center)
        }
        Column(
            Modifier.padding(start = 592.dp, top = 400.dp).width(338.dp).drift(c),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            BasicText(
                dateText(now, "EEE, MMM d"),
                style = TextStyle(color = tone(h, 0.13f, 0.90f, k), fontFamily = GsfRound500, fontWeight = FontWeight(500), fontSize = 28.dsp(), lineHeight = 32.dsp(), letterSpacing = (-0.01).em),
            )
            NextPill(ctx.left ?: ContextNote("", layers.item.title), tone(h, 0.16f, 0.17f, k), tone(h, 1f, 0.83f, k), tone(h, 0.10f, 0.79f, k), height = 36)
        }
    }
}

// ---- 07b Expressive depth: a big rounded tonal clock behind the cast, in a top corner --------

@Composable
private fun ExpressiveLayout(c: ScreensaverController, layers: ArtLayers, onLeft: Boolean) {
    val bg = remember(layers) { layers.background.asImageBitmap() }
    val fg = remember(layers) { layers.foreground!!.asImageBitmap() }
    val now by c.now.collectAsStateNoLifecycle()
    val filter = remember(now / 3_600_000) { nightFilter(now) }
    val ctx by c.ctx.collectAsStateNoLifecycle()
    val drift = c.drift.collectAsState()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    // The colours come from the part of the picture the clock sits on (design: navy on Fallout's sky).
    val zone = layers.ana?.optJSONObject(if (onLeft) "exL" else "exR")
    val h = zone?.optDouble("hue")?.toFloat() ?: layers.hue()
    val k = ((zone?.optDouble("sat", 0.4)?.toFloat() ?: 0.4f) * 2.5f).coerceIn(0.3f, 1f)
    val light = (zone?.optDouble("lum", 0.6)?.toFloat() ?: 0.6f) >= 0.5f
    val g0 = if (light) tone(h, 0.82f, 0.22f, k) else tone(h, 1f, 0.93f, k)
    val g1 = if (light) tone(h, 0.53f, 0.32f, k) else tone(h, 0.9f, 0.86f, k)
    val g2 = if (light) tone(h, 0.41f, 0.42f, k) else tone(h, 0.75f, 0.78f, k)
    val clock = clockText(now)
    val layout = remember(clock, density, light, h) {
        with(density) {
            measurer.measure(
                AnnotatedString(clock),
                TextStyle(
                    brush = Brush.verticalGradient(0f to g0, 0.6f to g1, 1f to g2),
                    fontFamily = GsfExpressive, fontWeight = FontWeight(720), fontSize = ExpressiveClock.SIZE_DP.dp.toSp(),
                    letterSpacing = ExpressiveClock.TRACK.em, fontFeatureSettings = "tnum",
                ),
                softWrap = false, density = density,
            )
        }
    }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawFrame(bg, filter)
            val (dx, dy) = ScreensaverController.driftOffset(drift.value)
            val capH = 0.716f * ExpressiveClock.SIZE_DP.dp.toPx()
            val x = if (onLeft) ExpressiveClock.MARGIN.dp.toPx() else size.width - ExpressiveClock.MARGIN.dp.toPx() - layout.size.width
            drawText(layout, topLeft = Offset(x + dx.dp.toPx(), ExpressiveClock.CAP_TOP.dp.toPx() - (layout.firstBaseline - capH) + dy.dp.toPx()))
            drawSubject(fg, layers, filter)
        }
        Row(
            Modifier.align(if (onLeft) Alignment.TopStart else Alignment.TopEnd)
                .padding(top = 36.dp, start = if (onLeft) 62.dp else 0.dp, end = if (onLeft) 0.dp else 62.dp).drift(c),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            BasicText(
                dateText(now, "EEE, MMM d"),
                style = TextStyle(color = g0, fontFamily = GsfRound600, fontWeight = FontWeight(600), fontSize = 24.dsp(), lineHeight = 28.dsp(), letterSpacing = (-0.01).em),
            )
            ctx.left?.let { NextPill(it, if (light) g0 else tone(h, 0.45f, 0.18f, k, 0.85f), tone(h, 1f, 0.83f, k), if (light) tone(h, 1f, 0.92f, k) else g0, height = 34) }
        }
    }
}
