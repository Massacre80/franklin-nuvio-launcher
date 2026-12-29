package com.nuvio.tv.screensaver

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import kotlinx.coroutines.delay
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

/** A dissolve: slow at both ends, so neither picture seems to jump in or drop out. */
private val Dissolve = CubicBezierEasing(0.37f, 0f, 0.63f, 1f)
/** Things arriving: quick off the mark, a long soft landing. */
private val Arrive = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * The scene on screen, or two of them while one fades in over the other. The one leaving stays
 * fully drawn underneath until it is covered, so the screen never dips dark between two pictures.
 * On waking, the whole screen fades away to show the app underneath (DreamService makes the dream
 * see-through for that, see ArtDreamService.onWakeUp).
 */
@Composable
internal fun ScreensaverScreen(c: ScreensaverController) {
    val stage by c.stage.collectAsStateNoLifecycle()
    val waking by c.veil.collectAsStateWithLifecycle()
    val shown = animateFloatAsState(if (waking) 0f else 1f, tween(ScreensaverController.WAKE_FADE_MS), label = "wake")
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }.background(Color.Black)) {
        // One call site for both, so a scene keeps its layer (and its settled fade) when it
        // moves from current to leaving instead of being rebuilt for its last second on screen.
        for (scene in listOfNotNull(stage.leaving, stage.current)) {
            key(scene.id) { SceneLayer(c, scene, leaving = scene !== stage.current) }
        }
    }
}

/**
 * One scene, fading in from the moment it appears. While it fades it is drawn once into its own
 * layer and only that layer's alpha and scale change per frame (no redraw of the picture, the
 * clock or the text); it settles from 2 % large as it arrives. Afterwards the layer is dropped.
 */
@Composable
private fun SceneLayer(c: ScreensaverController, scene: Scene, leaving: Boolean) {
    if (scene.kind == SceneKind.BLANK) {
        LaunchedEffect(Unit) { scene.shown.complete(Unit) }
        return
    }
    val t = remember { Animatable(if (scene.fadeMs <= 0) 1f else 0f) }
    LaunchedEffect(Unit) {
        try {
            t.animateTo(1f, tween(scene.fadeMs, easing = Dissolve))
        } finally {
            scene.shown.complete(Unit)
        }
    }
    // A scene on its way out keeps the notes it had: the next scene's notes belong to the layer
    // fading in above it, not to this one for its last second.
    val live by c.ctx.collectAsStateNoLifecycle()
    val held = remember { arrayOf(live) }
    if (!leaving) held[0] = live
    CompositionLocalProvider(LocalSceneContext provides if (leaving) held[0] else live) {
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            val v = t.value
            alpha = v
            if (v < 1f) {
                val s = 1.02f - 0.02f * Arrive.transform(v)
                scaleX = s
                scaleY = s
                compositingStrategy = CompositingStrategy.Offscreen
            } else {
                compositingStrategy = CompositingStrategy.Auto
            }
        },
    ) {
        val l = scene.art
        when {
            scene.kind == SceneKind.SCORE -> ScoreboardLayout(c)
            l != null -> when (l.plan.layout) {
                ArtLayout.DEPTH -> if (l.depth) DepthLayout(c, l) else WindowLayout(c, l)
                ArtLayout.DEPTH_WIDE -> if (l.depth) DepthWideLayout(c, l) else WindowLayout(c, l)
                ArtLayout.GLASS -> GlassLayout(c, l)
                ArtLayout.STACKED -> if (l.depth) StackedLayout(c, l) else WindowLayout(c, l)
                ArtLayout.WINDOW -> WindowLayout(c, l)
                ArtLayout.CLIP -> ClipLayout(c, l, l.plan.pos == 'L')
                ArtLayout.COVER -> CoverLayout(c, l)
                ArtLayout.ANALOG -> AnalogLayout(c, l)
                ArtLayout.EXPRESSIVE -> if (l.depth || l.plan.pos == 'C') ExpressiveLayout(c, l) else WindowLayout(c, l)
                ArtLayout.POSTER -> PosterLayout(c, l)
            }
            else -> ClockOnly(c)
        }
    }
    }
}

/** The notes (score, next up, …) of the scene being composed. */
private val LocalSceneContext = androidx.compose.runtime.compositionLocalOf { ScreensaverContext() }

@Composable
private fun <T> StateFlow<T>.collectAsStateNoLifecycle() = collectAsStateWithLifecycle()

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

private val formatterCache = java.util.concurrent.ConcurrentHashMap<String, DateTimeFormatter>()

private fun cachedFormatter(pattern: String, locale: Locale = Locale.getDefault()): DateTimeFormatter =
    formatterCache.getOrPut("$pattern|${locale.toLanguageTag()}") { DateTimeFormatter.ofPattern(pattern, locale) }

@Composable
private fun clockText(now: Long): String {
    val ctx = LocalContext.current
    val is24h = DateFormat.is24HourFormat(ctx)
    val minuteBucket = now / 60_000L
    return remember(minuteBucket, is24h) {
        val pattern = if (is24h) "HH:mm" else "h:mm"
        Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).format(cachedFormatter(pattern, Locale.US))
    }
}

private fun dateText(now: Long, pattern: String): String =
    Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).format(cachedFormatter(pattern))

/** Burn-in drift: the step is read in the layout phase only, so a step moves, never recomposes. */
@Composable
private fun Modifier.drift(c: ScreensaverController): Modifier {
    val step = c.drift.collectAsStateWithLifecycle()
    return offset {
        val (x, y) = ScreensaverController.driftOffset(step.value)
        IntOffset(x.dp.roundToPx(), y.dp.roundToPx())
    }
}

/**
 * The one small note every layout carries (design "Live score"): the followed game that is on
 * ("● LIVE  IND 245/6 42.3 ov"), its result for a while after, else what is coming up next
 * ("TONIGHT 20:00 · S2 E4  Fallout"). Nothing when there is none.
 */
@Composable
private fun Glance(
    c: ScreensaverController, modifier: Modifier = Modifier, ink: Color = Color.White, size: Int = 15,
    shadow: Boolean = false, drift: Boolean = true,
) {
    val ctx = LocalSceneContext.current
    val note = ctx.left ?: return
    GlanceRow(note, if (drift) modifier.drift(c) else modifier, ink, size, shadow)
}

@Composable
private fun GlanceRow(note: ContextNote, modifier: Modifier, ink: Color, size: Int, shadow: Boolean) {
    // A wicket or a goal: its word takes the label, in the text colour, for 8 s.
    var flash by remember { mutableStateOf(false) }
    LaunchedEffect(note.eventAt, note.eventTag) {
        val left = 8_000L - (System.currentTimeMillis() - note.eventAt)
        if (note.eventTag != null && left > 0) {
            flash = true
            delay(left)
        }
        flash = false
    }
    val event = note.eventTag.takeIf { flash }
    val liveNow = note.live && !note.stale
    val label = (event ?: note.tag ?: if (note.live) "Live" else note.eyebrow).uppercase()
    val soft = if (shadow) Shadow(Color(0x99000000), Offset(0f, 1f), 6f) else null
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (note.live) {
            Box(
                Modifier.size(7.dp).then(
                    when {
                        event != null -> Modifier.background(ink, CircleShape)
                        liveNow -> Modifier.background(Live, CircleShape)
                        // Not updating (a break, or no fresh score): a hollow dot, no live colour.
                        else -> Modifier.border(1.5.dp, ink.copy(alpha = 0.6f), CircleShape)
                    },
                ),
            )
        }
        if (label.isNotBlank()) BasicText(
            label,
            style = TextStyle(
                color = when { event != null -> ink; liveNow -> Live; else -> ink.copy(alpha = 0.62f) },
                fontFamily = InterDisplay, fontWeight = FontWeight(600), fontSize = (size - 4).dsp(), lineHeight = (size + 1).dsp(),
                letterSpacing = 0.14.em, shadow = soft,
            ),
            maxLines = 1, softWrap = false,
        )
        val line = TextStyle(
            color = ink.copy(alpha = 0.92f), fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = size.dsp(),
            lineHeight = (size + 5).dsp(), fontFeatureSettings = "tnum", shadow = soft,
        )
        val text = note.short ?: note.line
        if (note.live) RollingText(text, line)
        else BasicText(text, Modifier.weight(1f, fill = false), style = line, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val ROLL_TOKENS = Regex("""\d|\D+""")

/**
 * A score that changes in place: each digit is its own piece, so when the score moves only the
 * digits that changed roll up and fade (200 ms); the rest of the line, and the screen, stay put.
 */
@Composable
private fun RollingText(text: String, style: TextStyle) {
    // No-break spaces: a piece that ends in a plain space would be measured without it.
    val tokens = remember(text) { ROLL_TOKENS.findAll(text.replace(' ', '\u00A0')).map { it.value }.toList() }
    Row {
        tokens.forEachIndexed { i, token ->
            key(i) {
                AnimatedContent(
                    targetState = token,
                    transitionSpec = {
                        (slideInVertically(tween(200, easing = Arrive)) { it / 2 } + fadeIn(tween(200)))
                            .togetherWith(slideOutVertically(tween(160)) { -it / 2 } + fadeOut(tween(120)))
                            .using(SizeTransform(clip = false))
                    },
                    label = "score",
                ) { BasicText(it, style = style, maxLines = 1, softWrap = false) }
            }
        }
    }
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

// ---- 02 Clip: hours over minutes down one side, filled with the picture ---------------------

@Composable
private fun ClipLayout(c: ScreensaverController, layers: ArtLayers, onLeft: Boolean) {
    val bg = remember(layers) { layers.background.asImageBitmap() }
    val now by c.now.collectAsStateNoLifecycle()
    val filter = remember(now / 3_600_000) { nightFilter(now) }
    val dim = remember(now / 3_600_000) { dimFilter(now) }
    val ctx = LocalSceneContext.current
    val drift = c.drift.collectAsStateWithLifecycle()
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
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val shade = if (onLeft) {
                    Brush.horizontalGradient(0.45f to Color.Transparent, 1f to Color(0x8C000000))
                } else {
                    Brush.horizontalGradient(0f to Color(0x8C000000), 0.55f to Color.Transparent)
                }
                onDrawBehind {
                    drawFrame(bg, dim)
                    drawRect(shade)
                }
            },
        )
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
    Column(
        Modifier.fillMaxSize().background(Surface).drift(c),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        BasicText(
            clockText(now),
            style = TextStyle(color = OnSurface.copy(alpha = 0.85f), fontFamily = InterDisplay, fontWeight = FontWeight(300), fontSize = 160.dsp(), lineHeight = 150.dsp(), fontFeatureSettings = "tnum"),
        )
        BasicText(
            dateText(now, "EEEE, d MMMM"),
            style = TextStyle(color = Color(0x99F5F6FA), fontFamily = InterDisplay, fontWeight = FontWeight(500), fontSize = 16.dsp(), lineHeight = 20.dsp()),
        )
        Glance(c, Modifier.padding(top = 22.dp).widthIn(max = 520.dp), ink = OnSurface, drift = false)
    }
}

// ---- 08 Scoreboard: a followed game is live -------------------------------------------------

@Composable
private fun ScoreboardLayout(c: ScreensaverController) {
    val ctx = LocalSceneContext.current
    val game = ctx.live ?: return ClockOnly(c)
    val now by c.now.collectAsStateNoLifecycle()
    // The big score rises 12 dp into place once the dark ground has mostly arrived.
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(280)
        rise.animateTo(1f, tween(380, easing = Arrive))
    }
    Box(
        Modifier.fillMaxSize().background(ScoreInk).drawWithCache {
            val glow = Brush.radialGradient(
                0f to Color(0x6B1E4ABE), 0.5f to Color(0x1F1E4ABE), 1f to Color(0x001E4ABE),
                center = Offset.Zero, radius = size.width * 0.8f,
            )
            onDrawBehind { drawRect(glow) }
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
            Row(
                Modifier.padding(start = 52.dp, top = 118.dp).graphicsLayer {
                    alpha = rise.value
                    translationY = (1f - rise.value) * 12.dp.toPx()
                },
                verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(30.dp),
            ) {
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
    val glyphs = remember(text) { text.mapNotNull { DOT_FONT[it] } }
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
private fun pillText(note: ContextNote): String = when {
    note.live || note.tag != null -> listOfNotNull(note.tag?.takeIf { !note.live }, note.short ?: note.line).joinToString("  ")
    note.eyebrow.isBlank() -> note.line
    else -> note.line + "  ·  " + note.eyebrow
}

@Composable
private fun NextPill(note: ContextNote, bg: Color, dot: Color, ink: Color, height: Int) {
    Row(
        Modifier.height(height.dp).background(bg, RoundedCornerShape(999.dp)).padding(start = 12.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(8.dp).background(if (note.live && !note.stale) Live else dot, CircleShape))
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
    val ctx = LocalSceneContext.current
    val drift = c.drift.collectAsStateWithLifecycle()
    val h = layers.hue()
    val k = layers.chroma()
    val ground = tone(h, 0.24f, 0.09f, k)
    val face = tone(h, 1f, 0.92f, k)
    val ink = tone(h, 0.82f, 0.22f, k)
    val minute = tone(h, 0.39f, 0.47f, k)
    val focusX = layers.ana?.optDouble("focusX", 0.5)?.toFloat() ?: 0.5f
    val time = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    Box(Modifier.fillMaxSize().background(ground)) {
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val cardTl = Offset(24.dp.toPx(), 24.dp.toPx())
                val cardSize = androidx.compose.ui.geometry.Size(540.dp.toPx(), 492.dp.toPx())
                val clip = androidx.compose.ui.graphics.Path().apply {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            cardTl.x, cardTl.y, cardTl.x + cardSize.width, cardTl.y + cardSize.height,
                            androidx.compose.ui.geometry.CornerRadius(36.dp.toPx()),
                        ),
                    )
                }
                val s = 320.dp.toPx() / 360f
                // Precompute scalloped face once at origin; translate per draw for burn-in drift.
                val cookieOrigin = cookie(Offset.Zero, 180 * s)
                val baseCx = 601.dp.toPx() + 180 * s
                val baseCy = 56.dp.toPx() + 180 * s
                onDrawBehind {
                    val (dx, dy) = ScreensaverController.driftOffset(drift.value)
                    val srcH = bg.height
                    val srcW = (srcH * cardSize.width / cardSize.height).toInt().coerceAtMost(bg.width)
                    val srcX = (focusX * bg.width - srcW / 2f).toInt().coerceIn(0, bg.width - srcW)
                    clipPath(clip) {
                        drawImage(
                            bg, srcOffset = IntOffset(srcX, 0), srcSize = IntSize(srcW, srcH),
                            dstOffset = IntOffset(cardTl.x.toInt(), cardTl.y.toInt()), dstSize = IntSize(cardSize.width.toInt(), cardSize.height.toInt()),
                            filterQuality = FilterQuality.High, colorFilter = filter,
                        )
                    }
                    val center = Offset(baseCx + dx.dp.toPx(), baseCy + dy.dp.toPx())
                    translate(center.x, center.y) {
                        drawPath(cookieOrigin, face)
                    }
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
            },
        )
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


// ---- the planner's layouts: drawn with the same ClockType pens the planner checked -----------

/** One reusable paint per clock style, rebuilt only when the screen's scale changes. */
private class TypePaint(val type: ClockType) {
    private var k = -1f
    private var p: android.graphics.Paint? = null
    fun at(k: Float): android.graphics.Paint {
        val cur = p
        if (cur != null && k == this.k) return cur
        return type.paint(k).also { p = it; this.k = k }
    }
}

/** Px per layout dp (the layout is 960x540 dp). */
private fun DrawScope.u() = size.width / 960f

private fun DrawScope.drawType(
    tp: TypePaint, text: String, leftDp: Float, baseDp: Float, color: Int,
    shader: android.graphics.Shader? = null, strokeDp: Float = 0f, shadow: Int = 0,
) {
    val k = u()
    val p = tp.at(k)
    p.shader = shader
    p.color = color
    p.style = if (strokeDp > 0f) android.graphics.Paint.Style.STROKE else android.graphics.Paint.Style.FILL
    p.strokeWidth = strokeDp * k
    if (shadow != 0) p.setShadowLayer(5f * k, 0f, 0f, shadow) else p.clearShadowLayer()
    drawIntoCanvas { tp.type.draw(it.nativeCanvas, text, leftDp * k, baseDp * k, k, p) }
}

/**
 * Reusable UI-thread Paint cache keyed by `(typeface identity, axes)` so `fontVariationSettings`
 * is parsed once instead of on every draw call.
 */
private val labelPaintCache = HashMap<String, android.graphics.Paint>()

private fun reusableLabelPaint(face: android.graphics.Typeface?, axes: String): android.graphics.Paint {
    val key = "${System.identityHashCode(face)}|$axes"
    return labelPaintCache.getOrPut(key) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face
            fontVariationSettings = axes
            fontFeatureSettings = "'tnum'"
        }
    }
}

/** A line of text at layout dp: [y] is its top (or its baseline when [atBaseline]). Returns its width in dp. */
private fun DrawScope.label(
    text: String, x: Float, y: Float, sizeDp: Float, color: Int, face: android.graphics.Typeface?, axes: String,
    align: android.graphics.Paint.Align = android.graphics.Paint.Align.LEFT, trackEm: Float = 0f, atBaseline: Boolean = false,
): Float {
    if (text.isBlank()) return 0f
    val k = u()
    val p = reusableLabelPaint(face, axes)
    p.textSize = sizeDp * k
    p.letterSpacing = trackEm
    p.textAlign = align
    p.color = color
    val base = if (atBaseline) y * k else y * k - p.ascent()
    drawIntoCanvas { it.nativeCanvas.drawText(text, x * k, base, p) }
    return p.measureText(text) / k
}

private fun labelWidth(text: String, sizeDp: Float, face: android.graphics.Typeface?, axes: String, trackEm: Float = 0f): Float {
    // Measured the way label() draws it: tabular figures, at screen size (small sizes round widths).
    val p = reusableLabelPaint(face, axes)
    p.textSize = sizeDp * 4f
    p.letterSpacing = trackEm
    return p.measureText(text) / 4f
}

private fun DrawScope.shadeBottom(hDp: Float, alpha: Float, ink: Color = Color.Black) {
    val h = hDp * u()
    drawRect(
        Brush.verticalGradient(0f to ink.copy(alpha = 0f), 1f to ink.copy(alpha = alpha), startY = size.height - h, endY = size.height),
        topLeft = Offset(0f, size.height - h), size = size.copy(height = h),
    )
}

private fun DrawScope.shadeTop(hDp: Float, alpha: Float) {
    val h = hDp * u()
    drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = alpha), 1f to Color.Transparent, startY = 0f, endY = h), size = size.copy(height = h))
}

/** The picture scaled by [scale] plus [offset] (0..255), for picture-filled digits; dimmer at night. */
private fun fillFilter(scale: Float, offset: Float, now: Long): ColorFilter {
    val n = if (nightFilter(now) != null) 0.6f else 1f
    val s = scale * n
    val o = offset * n
    return ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(s, 0f, 0f, 0f, o, 0f, s, 0f, 0f, o, 0f, 0f, s, 0f, o, 0f, 0f, 0f, 1f, 0f)))
}

/** The picture as the ground of the picture-filled clocks: [mul] of it, plus [add]. */
private fun groundFilter(mul: Float, now: Long, add: Color = Color.Black): ColorFilter {
    val n = if (nightFilter(now) != null) 0.6f else 1f
    return ColorFilter.lighting(Color(mul * n, mul * n, mul * n), add)
}

private fun DrawScope.drawPicture(bg: ImageBitmap, filter: ColorFilter?, blend: BlendMode = BlendMode.SrcOver) {
    drawImage(bg, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Low, colorFilter = filter, blendMode = blend)
}

/**
 * The title's logo at most [maxW] x [maxH] dp, centred on [cx] or starting at [x], with its top at
 * [top] or its bottom [bottom] dp above the screen's foot. Returns its box (dp: left, top, w, h).
 */
private fun DrawScope.drawLogo(
    logo: ImageBitmap, fits: org.json.JSONObject, maxW: Float, maxH: Float,
    cx: Float? = null, x: Float? = null, top: Float? = null, bottom: Float? = null, filter: ColorFilter? = null,
): FloatArray {
    val s = minOf(maxW / logo.width, maxH / logo.height)
    val w = logo.width * s
    val h = logo.height * s
    val l = x ?: ((cx ?: 480f) - w / 2)
    val t = top ?: (540f - (bottom ?: 36f) - h)
    val k = u()
    // A one-colour dark logo would vanish on the dark foot of the picture: drawn light instead.
    val tint = if (fits.optBoolean("logoMono") && fits.optDouble("logoL", 1.0) < 0.2) ColorFilter.tint(Color(0xFFF2F2F2), BlendMode.SrcIn) else filter
    drawImage(
        logo, dstOffset = IntOffset((l * k).toInt(), (t * k).toInt()), dstSize = IntSize((w * k).toInt(), (h * k).toInt()),
        filterQuality = FilterQuality.High, colorFilter = tint,
    )
    return floatArrayOf(l, t, w, h)
}

private fun ArtLayers.voice(): Voice = runCatching { Voice.valueOf(fits.optString("voice")) }.getOrDefault(Voice.CLASSIC)
private fun ArtLayers.year(): String? = item.meta?.split(" · ")?.firstOrNull()?.takeIf { it.any(Char::isDigit) }
private fun ArtLayers.metaUpper(): String = item.meta.orEmpty().uppercase()

private const val INTER_500 = "'wght' 500, 'opsz' 32"
private const val INTER_300 = "'wght' 300, 'opsz' 32"
private const val GSF_500 = "'wght' 500, 'ROND' 100, 'opsz' 24"
private const val GSF_600 = "'wght' 600, 'ROND' 100, 'opsz' 24"

private val ALIGN_C = android.graphics.Paint.Align.CENTER
private val ALIGN_R = android.graphics.Paint.Align.RIGHT

// ---- 01 Depth: the subject's head in front of a light clock ----------------------------------

@Composable
private fun BoxScope.DepthLayout(c: ScreensaverController, l: ArtLayers) {
    val fonts = ClockFonts.get(LocalContext.current)
    val bg = remember(l) { l.background.asImageBitmap() }
    val fg = remember(l) { l.foreground!!.asImageBitmap() }
    val logo = remember(l) { l.logo?.asImageBitmap() }
    val tp = remember { TypePaint(fonts.depth) }
    val now by c.now.collectAsStateNoLifecycle()
    val driftState = c.drift.collectAsStateWithLifecycle()
    val filter = remember(now / 3_600_000) { nightFilter(now) }
    val time = clockText(now)
    val date = dateText(now, "EEEE, d MMMM")
    val colon = l.plan.fit.optInt("colon", 480).toFloat()
    Canvas(Modifier.fillMaxSize()) {
        val (dx, dy) = ScreensaverController.driftOffset(driftState.value)
        drawFrame(bg, filter)
        shadeTop(180f, 0.28f)
        val t = fonts.depth
        drawType(tp, time, t.colonLeft(time, colon) + dx, 65f + t.cap + dy, Color.White.copy(alpha = CLOCK_ALPHA).toArgb())
        drawSubject(fg, l, filter)
        shadeBottom(230f, 0.78f)
        label(date, colon + dx, 30f + dy, 16f, android.graphics.Color.WHITE, fonts.inter, INTER_500, ALIGN_C)
        if (logo != null) {
            drawLogo(logo, l.fits, 150f, 50f, x = 58f + dx, bottom = 36f - dy, filter = filter)
            label(l.metaUpper(), 902f + dx, 502f + dy, 11f, 0xFFDCDCDC.toInt(), fonts.inter, INTER_500, ALIGN_R, 0.1f)
        } else {
            label(l.metaUpper(), 902f + dx, 480f + dy, 11f, 0xFFC8C8C8.toInt(), fonts.inter, INTER_500, ALIGN_R, 0.1f)
            label(l.item.title, 902f + dx, 495f + dy, 20f, android.graphics.Color.WHITE, fonts.inter, INTER_500, ALIGN_R)
        }
    }
    // Between the logo (left) and the title line (right).
    Glance(c, Modifier.align(Alignment.BottomCenter).padding(bottom = 34.dp).widthIn(max = 340.dp))
}

// ---- 01 wide: masthead-wide digits, the head in the colon's gap ------------------------------

@Composable
private fun BoxScope.DepthWideLayout(c: ScreensaverController, l: ArtLayers) {
    val fonts = ClockFonts.get(LocalContext.current)
    val bg = remember(l) { l.background.asImageBitmap() }
    val fg = remember(l) { l.foreground!!.asImageBitmap() }
    val logo = remember(l) { l.logo?.asImageBitmap() }
    val f = l.plan.fit
    // Thin is for sci-fi and light films; dark and intense ones get the bold cut.
    val bold = l.voice() == Voice.DARK && !l.fits.optBoolean("scifi")
    val type = remember(l) { fonts.wide(f.optInt("size", 156), f.optDouble("track", 0.2).toFloat(), if (bold) 680 else 300) }
    val tp = remember(type) { TypePaint(type) }
    val now by c.now.collectAsStateNoLifecycle()
    val driftState = c.drift.collectAsStateWithLifecycle()
    val filter = remember(now / 3_600_000) { nightFilter(now) }
    val time = clockText(now)
    val date = dateText(now, "EEEE, d MMMM")
    val colon = f.optInt("colon", 480).toFloat()
    val ink = if (f.optString("ink") == "deep") tone(l.hue(), 0.8f, 0.14f) else Color.White
    Canvas(Modifier.fillMaxSize()) {
        val (dx, dy) = ScreensaverController.driftOffset(driftState.value)
        drawFrame(bg, filter)
        drawType(tp, time, type.colonLeft(time, colon) + dx, 70f + type.cap + dy, ink.copy(alpha = 0.94f).toArgb())
        drawSubject(fg, l, filter)
        shadeBottom(260f, 0.85f)
        if (logo != null) drawLogo(logo, l.fits, 260f, 75f, cx = 480f + dx, bottom = 40f - dy, filter = filter)
        label(date, colon + dx, 36f + dy, 15f, ink.toArgb(), fonts.inter, INTER_500, ALIGN_C)
    }
    // The logo holds the centre of the foot; the note takes the left corner.
    Glance(c, Modifier.align(Alignment.BottomStart).padding(start = 58.dp, bottom = 36.dp).widthIn(max = 260.dp))
}

// ---- 06 Glass: a tall condensed glass clock on the free side ---------------------------------

@Composable
private fun GlassLayout(c: ScreensaverController, l: ArtLayers) {
    val fonts = ClockFonts.get(LocalContext.current)
    val bg = remember(l) { l.background.asImageBitmap() }
    val fg = remember(l) { l.foreground?.asImageBitmap() }
    val logo = remember(l) { l.logo?.asImageBitmap() }
    val tp = remember { TypePaint(fonts.glass) }
    val edge = remember { TypePaint(fonts.glass) }
    val now by c.now.collectAsStateNoLifecycle()
    val driftState = c.drift.collectAsStateWithLifecycle()
    val filter = remember(now / 3_600_000) { nightFilter(now) }
    val glass = remember(now / 3_600_000) { fillFilter(0.26f, 189f, now) }
    val time = clockText(now)
    val date = dateText(now, "EEE d MMMM")
    val left = l.plan.pos == 'L'
    val t = fonts.glass
    val w = t.width(time)
    val x0 = if (left) 58f else 960f - 58f - w
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) { drawFrame(bg, filter) }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val (dx, dy) = ScreensaverController.driftOffset(driftState.value)
            drawType(tp, time, x0 + dx, 371f + dy, android.graphics.Color.WHITE)
            drawPicture(bg, glass, BlendMode.SrcIn)
        }
        Canvas(Modifier.fillMaxSize()) {
            val (dx, dy) = ScreensaverController.driftOffset(driftState.value)
            drawType(edge, time, x0 + dx, 371f + dy, 0x99FFFFFF.toInt(), strokeDp = 1f)
            if (fg != null) drawSubject(fg, l, filter)
            shadeBottom(150f, 0.7f)
            val cx = x0 + w / 2 + dx
            label(date, cx, 38f + dy, 18f, android.graphics.Color.WHITE, fonts.gsf, GSF_500, ALIGN_C)
            var yb = 392f + dy
            if (logo != null) {
                val box = drawLogo(logo, l.fits, w, 96f, cx = cx, top = yb, filter = filter)
                yb = box[1] + box[3]
            } else {
                val words = l.item.title.uppercase().split(" ")
                val lines = if (words.size > 1) listOf(words.dropLast(1).joinToString(" "), words.last()) else words
                for (ln in lines) {
                    label(ln, if (left) x0 + dx else x0 + w + dx, yb + 30f, 30f, android.graphics.Color.WHITE, fonts.gsf,
                        "'wght' 560, 'wdth' 151, 'opsz' 144", if (left) android.graphics.Paint.Align.LEFT else ALIGN_R, 0.18f, atBaseline = true)
                    yb += 40f
                }
            }
            label(l.metaUpper(), cx, yb + 14f, 11f, 0xFFD2D2D2.toInt(), fonts.gsf, GSF_500, ALIGN_C, 0.1f)
        }
        // The foot of the side the clock leaves free.
        Glance(
            c,
            Modifier.align(if (left) Alignment.BottomEnd else Alignment.BottomStart)
                .padding(start = 58.dp, end = 58.dp, bottom = 36.dp).widthIn(max = 380.dp),
            shadow = true,
        )
    }
}

// ---- 07c Stacked: heavy picture-filled hours over minutes on the free side --------------------

@Composable
private fun StackedLayout(c: ScreensaverController, l: ArtLayers) {
    val fonts = ClockFonts.get(LocalContext.current)
    val bg = remember(l) { l.background.asImageBitmap() }
    val fg = remember(l) { l.foreground!!.asImageBitmap() }
    val logo = remember(l) { l.logo?.asImageBitmap() }
    val voice = l.voice()
    // Square for dark films, a little round for epic ones, round for the rest.
    val type = remember(voice) { fonts.stacked(when (voice) { Voice.DARK -> 0; Voice.EPIC -> 40; else -> 100 }) }
    val tp = remember(type) { TypePaint(type) }
    val rim = remember(type) { TypePaint(type) }
    val now by c.now.collectAsStateNoLifecycle()
    val driftState = c.drift.collectAsStateWithLifecycle()
    val filter = remember(now / 3_600_000) { nightFilter(now) }
    val f = l.plan.fit
    val lift = f.optDouble("lift", 1.0).toFloat()
    val ground = remember(now / 3_600_000) { groundFilter(0.34f, now, Color(4, 7, 8)) }
    val fill = remember(now / 3_600_000, lift) { fillFilter(lift, 18f * lift, now) }
    val parts = clockText(now).split(':')
    val hoursText = parts.getOrElse(0) { "" }
    val minsText = parts.getOrElse(1) { "" }
    val x0 = f.optDouble("x0", 64.0).toFloat()
    val left = f.optBoolean("left")
    val w2 = type.width("00")
    val ink = tone(l.hue(), 0.3f, 0.93f).toArgb()
    fun DrawScope.digits(p: TypePaint, color: Int, stroke: Float) {
        val (dx, dy) = ScreensaverController.driftOffset(driftState.value)
        drawType(p, hoursText, x0 + (w2 - type.width(hoursText)) + dx, 236f + dy, color, strokeDp = stroke)
        drawType(p, minsText, x0 + (w2 - type.width(minsText)) + dx, 456f + dy, color, strokeDp = stroke)
    }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawPicture(bg, ground)
            // A fine light rim gives every digit a crisp edge on flat pictures.
            digits(rim, Color(255, 248, 236).copy(alpha = 0.45f).toArgb(), 2f)
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            digits(tp, android.graphics.Color.WHITE, 0f)
            drawPicture(bg, fill, BlendMode.SrcIn)
        }
        Canvas(Modifier.fillMaxSize()) {
            val (dx, dy) = ScreensaverController.driftOffset(driftState.value)
            drawSubject(fg, l, filter)
            val date = dateText(now, "EEE, MMM d")
            if (logo != null) {
                // In front of the subject, clear of the clock column; the date under the column.
                val cxl = if (left) maxOf(480f, x0 + w2 + 24f + 230f) else minOf(480f, x0 - 24f - 230f)
                drawLogo(logo, l.fits, 220f, 62f, cx = cxl + dx, bottom = 40f - dy, filter = filter)
                label(date, (if (left) x0 else x0 + w2) + dx, 505f + dy, 22f, ink, fonts.gsf, GSF_500,
                    if (left) android.graphics.Paint.Align.LEFT else ALIGN_R, atBaseline = true)
            } else {
                val subjectLeft = x0 > 300f && !left
                val xx = if (subjectLeft) 902f else 58f
                val al = if (subjectLeft) ALIGN_R else android.graphics.Paint.Align.LEFT
                label(date, xx + dx, 475f + dy, 26f, ink, fonts.gsf, GSF_500, al, atBaseline = true)
                label(listOfNotNull(l.item.title, l.year()).joinToString("  ·  "), xx + dx, 505f + dy, 15f, ink, fonts.gsf, GSF_500, al, atBaseline = true)
            }
        }
        // The foot carries the date, the logo or the title: the note takes the top corner away from the clock.
        val clockOnLeft = x0 + w2 / 2 < 480f
        Glance(
            c,
            Modifier.align(if (clockOnLeft) Alignment.TopEnd else Alignment.TopStart)
                .padding(start = 58.dp, end = 58.dp, top = 34.dp).widthIn(max = 380.dp),
            shadow = true,
        )
    }
}

// ---- 02b Window: one big clock in the middle, its digits filled with the picture --------------

@Composable
private fun WindowLayout(c: ScreensaverController, l: ArtLayers) {
    val fonts = ClockFonts.get(LocalContext.current)
    val bg = remember(l) { l.background.asImageBitmap() }
    val logo = remember(l) { l.logo?.asImageBitmap() }
    // A crisp cut-out that leaves the clock readable stands in front of it.
    val fg = remember(l) { l.foreground?.takeIf { l.plan.fit.optBoolean("castFront") }?.asImageBitmap() }
    val type = if (l.voice() == Voice.PLAYFUL) fonts.windowPlayful else fonts.window
    val tp = remember(type) { TypePaint(type) }
    val now by c.now.collectAsStateNoLifecycle()
    val driftState = c.drift.collectAsStateWithLifecycle()
    val dim = remember(now / 3_600_000) { groundFilter(0.36f, now) }
    val fill = remember(now / 3_600_000) { fillFilter(1f, 18f, now) }
    val front = remember(now / 3_600_000) { groundFilter(0.92f, now) }
    val time = clockText(now)
    val date = dateText(now, "EEEE, d MMMM")
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) { drawPicture(bg, dim) }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val (dx, dy) = ScreensaverController.driftOffset(driftState.value)
            drawType(tp, time, (960f - type.width(time)) / 2 + dx, 228f + type.cap / 2 + dy, android.graphics.Color.WHITE)
            drawPicture(bg, fill, BlendMode.SrcIn)
        }
        Canvas(Modifier.fillMaxSize()) {
            val (dx, dy) = ScreensaverController.driftOffset(driftState.value)
            if (fg != null) drawSubject(fg, l, front)
            label(date, 480f + dx, 393f + dy, 18f, android.graphics.Color.WHITE, fonts.inter, INTER_500, ALIGN_C)
            if (logo != null) drawLogo(logo, l.fits, 220f, 52f, cx = 480f + dx, bottom = 28f - dy)
            else label(l.item.title, 480f + dx, 505f + dy, 15f, android.graphics.Color.WHITE, fonts.inter, INTER_500, ALIGN_C)
        }
        // Under the date, above the logo.
        Glance(c, Modifier.align(Alignment.TopCenter).padding(top = 428.dp).widthIn(max = 520.dp))
    }
}

// ---- 03b Cover: the title behind the cast (logo, the art's own emblem, or typeset) ------------

@Composable
private fun BoxScope.CoverLayout(c: ScreensaverController, l: ArtLayers) {
    val fonts = ClockFonts.get(LocalContext.current)
    val f = l.plan.fit
    val kind = f.optString("kind", if (l.plan.pos == 'F') "fill" else "type")
    if (kind == "logo" && l.logo == null) { WindowLayout(c, l); return }
    val bg = remember(l) { l.background.asImageBitmap() }
    val fg = remember(l) { l.foreground?.takeIf { kind == "logo" || kind == "type" }?.asImageBitmap() }
    val logo = remember(l) { l.logo?.asImageBitmap() }
    val now by c.now.collectAsStateNoLifecycle()
    val driftState = c.drift.collectAsStateWithLifecycle()
    val filter = remember(now / 3_600_000) { nightFilter(now) }
    val hue = l.hue()
    val sat = l.ana?.optDouble("sat", 0.4)?.toFloat() ?: 0.4f
    val time = clockText(now)
    if (kind == "logo" || kind == "emblem") {
        // The big wide clock across the foot of the picture: heavy Inter for dark films, wide letterforms otherwise.
        val wide = if (l.voice() == Voice.DARK) fonts.coverDark else fonts.coverWide
        val tp = remember(wide) { TypePaint(wide) }
        val clockInk = if (kind == "emblem" || sat < 0.12f) Color(0xF2F5F5F5) else tone(hue, 0.9f, 0.9f).copy(alpha = 0.95f)
        val date = dateText(now, "EEEE, d MMMM")
        Canvas(Modifier.fillMaxSize()) {
            val (dx, dy) = ScreensaverController.driftOffset(driftState.value)
            drawFrame(bg, filter)
            if (kind == "logo" && logo != null) {
                val box = ArtPlanner.logoBox(l.logo!!, f.optDouble("lc", 0.5).toFloat())
                if (f.optBoolean("light")) shadeTop(box[1] + box[3] + 80f, 0.55f)
                val k = u()
                drawImage(
                    logo, dstOffset = IntOffset((box[0] * k).toInt(), (box[1] * k).toInt()),
                    dstSize = IntSize((box[2] * k).toInt(), (box[3] * k).toInt()), filterQuality = FilterQuality.High, colorFilter = filter,
                )
                if (fg != null) drawSubject(fg, l, filter)
            }
            shadeBottom(220f, 0.88f)
            val base = 482f + dy
            val clockLeft = wide.colonLeft(time, 480f)
            drawType(tp, time, clockLeft + dx, base, clockInk.toArgb())
            label(date, 480f + dx, base - wide.cap - 26f, 15f, 0xFFFFF1E2.toInt(), fonts.inter, INTER_500, ALIGN_C)
            if (kind == "emblem") {
                // The art's emblem is the masthead; the title's own logo signs it in the corner.
                // Sized for the widest hour, so it doesn't change size as the time does.
                val widest = minOf(wide.colonLeft("10:00", 480f), wide.colonLeft("00:00", 480f))
                val room = minOf(200f, widest - 58f - 28f)
                if (logo != null && room >= 90f) drawLogo(logo, l.fits, room, 56f, x = 58f + dx, bottom = 36f - dy, filter = filter)
                label(l.metaUpper(), 902f + dx, 504f + dy, 11f, 0xFFDCDCDC.toInt(), fonts.inter, INTER_500, ALIGN_R, trackEm = 0.08f, atBaseline = true)
            }
        }
        // Under the clock, between the corner logo and the meta line.
        Glance(c, Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp).widthIn(max = 360.dp), size = 14)
        return
    }
    // Typeset: the title's main part as a masthead, chunky and round for playful films.
    val text = remember(l) { Masthead.split(l.item.title).first }
    val playful = l.voice() == Voice.PLAYFUL
    val size = minOf(164f, 880f / (fonts.masthead(playful, 100).width(text) / 100f)).toInt()
    if (text.isBlank() || size < 60) { WindowLayout(c, l); return }
    val mast = remember(l, size) { fonts.masthead(playful, size) }
    val tp = remember(mast) { TypePaint(mast) }
    val light = if (sat < 0.12f) tone(hue, 0.15f, 0.92f) else tone(hue, 1f, 0.80f)
    val tint = if (f.optString("tint") == "deep") tone(hue, 0.75f, 0.13f) else light
    val subtitle = remember(l) { Masthead.split(l.item.title).second }
    val dim = remember(now / 3_600_000) { groundFilter(0.36f, now) }
    val pictureFill = remember(now / 3_600_000) { fillFilter(1f, 18f, now) }
    val left = (960f - mast.width(text)) / 2
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) { drawPicture(bg, if (fg != null) filter else dim) }
        Canvas(Modifier.fillMaxSize().then(if (fg == null) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else Modifier)) {
            val (dx, dy) = ScreensaverController.driftOffset(driftState.value)
            if (fg != null) {
                drawType(tp, text, left + dx, 58f + mast.cap + dy, tint.toArgb())
                drawSubject(fg, l, filter)
            } else {
                drawType(tp, text, left + dx, 58f + mast.cap + dy, android.graphics.Color.WHITE)
                drawPicture(bg, pictureFill, BlendMode.SrcIn)
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val (dx, dy) = ScreensaverController.driftOffset(driftState.value)
            shadeBottom(220f, 0.88f)
            val warm = tone(hue, 1f, 0.94f, k = if (sat < 0.12f) 0.2f else 1f).toArgb()
            subtitle?.let { label(it.uppercase().toList().joinToString(" "), 58f + dx, 475f + dy, 13f, warm, fonts.gsf, "'wght' 520, 'wdth' 151, 'opsz' 144") }
            label(l.item.meta.orEmpty(), 58f + dx, 495f + dy, 13f, 0xFFD2C8BE.toInt(), fonts.inter, INTER_500)
            label(time, 902f + dx, 510f + dy, 40f, android.graphics.Color.WHITE, fonts.gsf, "'wght' 400, 'opsz' 40", ALIGN_R, atBaseline = true)
        }
        // Between the coverline (left) and the small clock (right).
        Glance(c, Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp).widthIn(max = 360.dp))
    }
}

// ---- 07b Expressive: a heavy rounded tonal clock, the cast in front ---------------------------

@Composable
private fun ExpressiveLayout(c: ScreensaverController, l: ArtLayers) {
    val fonts = ClockFonts.get(LocalContext.current)
    val bg = remember(l) { l.background.asImageBitmap() }
    val pos = l.plan.pos
    val front = pos == 'C' || l.plan.fit.optBoolean("front")
    val fg = remember(l) { l.foreground?.takeIf { !front }?.asImageBitmap() }
    val logo = remember(l) { l.logo?.asImageBitmap() }
    val tp = remember { TypePaint(fonts.expressive) }
    val now by c.now.collectAsStateNoLifecycle()
    val driftState = c.drift.collectAsStateWithLifecycle()
    val ctx = LocalSceneContext.current
    val filter = remember(now / 3_600_000) { nightFilter(now) }
    val f = l.plan.fit
    val h = f.optDouble("hue", l.hue().toDouble()).toFloat()
    val deep = f.optBoolean("deep", true)
    val playful = l.voice() == Voice.PLAYFUL
    val (c0, c1) = when {
        playful && deep -> tone(h, 0.95f, 0.30f) to tone(h, 0.85f, 0.46f)
        playful -> tone(h, 0.9f, 0.93f) to tone(h, 0.8f, 0.8f)
        deep -> tone(h, 0.8f, 0.21f) to tone(h, 0.45f, 0.42f)
        else -> tone(h, 0.6f, 0.94f) to tone(h, 0.5f, 0.78f)
    }
    val type = fonts.expressive
    val time = clockText(now)
    val w = type.width(time)
    val base = f.optDouble("base", (104f + type.cap).toDouble()).toFloat()
    val x0 = when (pos) {
        'H' -> (f.optDouble("cx", 480.0).toFloat() - w / 2).coerceIn(58f, 960f - 58f - w)
        'C' -> (960f - w) / 2
        'L' -> 58f
        else -> 960f - 58f - w
    }
    val note = ctx.left ?: ContextNote(l.year().orEmpty(), l.item.title)
    val pill = pillText(note)
    val date = dateText(now, "EEE, MMM d")
    val pw = remember(pill) { labelWidth(pill, 15f, fonts.gsf, GSF_500) + 40f }
    val dw = remember(date) { labelWidth(date, 24f, fonts.gsf, GSF_600) }
    Canvas(Modifier.fillMaxSize()) {
        val (dx, dy) = ScreensaverController.driftOffset(driftState.value)
        val k = u()
        drawFrame(bg, filter)
        if (pos == 'C') shadeBottom(260f, 0.55f)
        val y0 = (base - type.cap + dy) * k
        val y1 = (base + dy) * k
        val shader = android.graphics.LinearGradient(0f, y0, 0f, y1, c0.toArgb(), c1.toArgb(), android.graphics.Shader.TileMode.CLAMP)
        // In front of the cast (bottom centre) a faint shadow lifts the digits off busy ground.
        drawType(tp, time, x0 + dx, base + dy, android.graphics.Color.WHITE, shader, shadow = if (pos == 'C') 0x73000000 else 0)
        if (fg != null) drawSubject(fg, l, filter)
        // The title's logo in the calmest free corner, a soft halo when its ground is as light as it is.
        val lb = f.optJSONArray("logo")
        if (logo != null && lb != null) {
            val lx = lb.optDouble(0).toFloat() + dx; val ly = lb.optDouble(1).toFloat() + dy
            val lw = lb.optDouble(2).toFloat(); val lh = lb.optDouble(3).toFloat()
            val halo = lb.optInt(4)
            if (halo != 0) {
                val ink = if (halo < 0) Color.Black.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.5f)
                val ctr = Offset((lx + lw / 2) * k, (ly + lh / 2) * k)
                drawOval(
                    Brush.radialGradient(0f to ink, 1f to ink.copy(alpha = 0f), center = ctr, radius = (lw * 0.62f) * k),
                    topLeft = Offset((lx - lw * 0.12f) * k, (ly - lh * 0.5f) * k),
                    size = androidx.compose.ui.geometry.Size(lw * 1.24f * k, lh * 2f * k),
                )
            }
            drawLogo(logo, l.fits, lw, lh, x = lx, top = ly, filter = filter)
        }
        // The date and the pill: over the clock (centre and gaze spots) or along the top edge.
        val tot = dw + 14f + pw
        val right: Float
        val py: Float
        when (pos) {
            'H', 'C' -> { right = x0 + w / 2 + tot / 2; py = base - type.cap - 48f }
            'L' -> { right = 58f + tot; py = 36f }
            else -> { right = 960f - 62f; py = 36f }
        }
        val px0 = right - pw
        val r = 17f * k
        drawRoundRect(c0, Offset((px0 + dx) * k, (py + dy) * k), androidx.compose.ui.geometry.Size(pw * k, 34f * k), androidx.compose.ui.geometry.CornerRadius(r))
        drawCircle(if (note.live && !note.stale) Live else if (deep) tone(h, 0.8f, 0.8f) else tone(h, 0.8f, 0.3f), 4f * k, Offset((px0 + 16f + dx) * k, (py + 17f + dy) * k))
        val pillInk = (if (deep) tone(h, 0.8f, 0.9f) else tone(h, 0.8f, 0.15f)).toArgb()
        label(pill, px0 + 26f + dx, py + 22f + dy, 15f, pillInk, fonts.gsf, GSF_500, atBaseline = true)
        label(date, px0 - 14f + dx, py + 26f + dy, 24f, c0.toArgb(), fonts.gsf, GSF_600, ALIGN_R, atBaseline = true)
    }
}

// ---- Poster: the title is painted into the art; a small clock in its quiet corner --------------

@Composable
private fun BoxScope.PosterLayout(c: ScreensaverController, l: ArtLayers) {
    val fonts = ClockFonts.get(LocalContext.current)
    val bg = remember(l) { l.background.asImageBitmap() }
    val tp = remember { TypePaint(fonts.poster) }
    val now by c.now.collectAsStateNoLifecycle()
    val driftState = c.drift.collectAsStateWithLifecycle()
    val filter = remember(now / 3_600_000) { nightFilter(now) }
    val tr = l.plan.pos == 'R'
    val parts = clockText(now).split(':')
    val hoursText = parts.getOrElse(0) { "" }
    val minsText = parts.getOrElse(1) { "" }
    val date = dateText(now, "EEE, d MMMM")
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val k = size.width / 960f
            val corner = Offset(if (tr) size.width else 0f, 0f)
            val cornerShade = Brush.radialGradient(
                0f to Color.Black.copy(alpha = 0.45f), 1f to Color.Transparent,
                center = corner, radius = 432f * k,
            )
            onDrawBehind {
                val (dx, dy) = ScreensaverController.driftOffset(driftState.value)
                drawFrame(bg, filter)
                scale(1f, (0.55f * 540f) / (0.45f * 960f), pivot = corner) {
                    drawCircle(cornerShade, radius = 432f * k, center = corner)
                }
                val t = fonts.poster
                val hx = if (tr) 960f - 58f - t.width(hoursText) else 58f
                val mx = if (tr) 960f - 58f - t.width(minsText) else 58f
                drawType(tp, hoursText, hx + dx, 94f + dy, Color(0xFFF5F6FA).copy(alpha = 0.92f).toArgb())
                drawType(tp, minsText, mx + dx, 160f + dy, Color(0xFFF5F6FA).copy(alpha = 0.55f).toArgb())
                label(date, (if (tr) 902f else 58f) + dx, 180f + dy, 13f, 0xFFE6E6E6.toInt(), fonts.inter, INTER_500, if (tr) ALIGN_R else android.graphics.Paint.Align.LEFT)
                label(l.metaUpper(), 902f + dx, 510f + dy, 11f, 0xFFE6E6E6.toInt(), fonts.inter, INTER_500, ALIGN_R, 0.1f, atBaseline = true)
            }
        },
    )
    Glance(c, Modifier.align(Alignment.BottomStart).padding(start = 58.dp, bottom = 30.dp).widthIn(max = 420.dp), shadow = true)
}
