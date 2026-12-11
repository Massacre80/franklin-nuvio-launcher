package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.InterFontFamily
import com.jio.franklin.ui.theme.JetBrainsMonoFontFamily

/**
 * The full-screen Live TV player's look (Paper "TV UI" › 13 · Live TV Player). One Paper px is
 * one dp on the box (1920x1080 at 320 dpi). Colours are the Franklin tokens; only the focused
 * thing is solid white, everything else sits on the video at 85%.
 */
internal object LiveBar {
    val OnSurface = Color(0xFFF5F6FA)
    val OnSurfaceVariant = Color(0xFF9A9DA8)
    val OnSurfaceMuted = Color(0xFF656875)
    val Focus = Color(0xFFF5F6FA)
    val OnFocus = Color(0xFF191A1E)
    /** Secondary text on a focused (white) surface. */
    val OnFocusDim = Color(0xFF5B5E68)
    /** An unfocused button over the video: surface-container-high at 85%. */
    val Button = Color(0xD931343D)
    val Chip = Color(0x1AF5F6FA)
    val Track = Color(0x1FF5F6FA)
    val Saved = Color(0x47F5F6FA)
    val Error = Color(0xFFF87171)
    val ErrorContainer = Color(0xFF7C1D22)
    val OnErrorContainer = Color(0xFFFFDAD9)
    val Scrim = Color(0xFF121316)
    /** Menus: surface-container, with the outline round them. */
    val Menu = Color(0xFF272930)
    val MenuOutline = Color(0xFF2D2F38)
    /** Channel row: cards and its compact tabs. */
    val Card = Color(0xE6202127)
    val TabSelected = Color(0xFF3B3F4A)
    val TabSelectedOutline = Color(0xFF454854)

    val ButtonHeight: Dp = 36.dp
    val Gap: Dp = FranklinShapes.GroupGap
    val Edge: Dp = 32.dp

    val Pill = RoundedCornerShape(999.dp)
    val ChipShape = RoundedCornerShape(6.dp)
    val MenuShape = RoundedCornerShape(20.dp)
    val MenuRowShape = RoundedCornerShape(12.dp)
    val CardShape = RoundedCornerShape(14.dp)

    private fun inter(size: Float, weight: FontWeight, line: Float, tracking: Float = 0f) = TextStyle(
        fontFamily = InterFontFamily, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp,
        letterSpacing = tracking.em
    )
    private fun mono(size: Float, weight: FontWeight, line: Float) = TextStyle(
        fontFamily = JetBrainsMonoFontFamily, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp
    )

    val Title = inter(22f, FontWeight.SemiBold, 26f, -0.015f)
    val Body = inter(12f, FontWeight.Normal, 16f)
    val BodyMedium = inter(12f, FontWeight.Medium, 16f)
    val Small = inter(11f, FontWeight.Normal, 14f)
    val SmallMedium = inter(11f, FontWeight.Medium, 14f)
    val Label = inter(12f, FontWeight.Medium, 16f)
    val LabelFocused = inter(12f, FontWeight.SemiBold, 16f)
    val Tag = inter(10f, FontWeight.Bold, 12f, 0.04f)
    val MenuRow = inter(12.5f, FontWeight.Medium, 18f, -0.01f)
    val MenuRowFocused = inter(12.5f, FontWeight.SemiBold, 18f, -0.01f)
    val MenuTitle = inter(13f, FontWeight.SemiBold, 16f)
    val MenuValue = inter(11f, FontWeight.Normal, 15f)
    val MenuHint = inter(10f, FontWeight.Normal, 13f)
    val Mono = mono(11f, FontWeight.Normal, 14f)
    val MonoNumber = mono(12f, FontWeight.SemiBold, 16f)
    val MonoTag = mono(10f, FontWeight.SemiBold, 12f)
    val MonoClock = mono(13f, FontWeight.Medium, 16f)
    val MonoValue = mono(11f, FontWeight.Normal, 15f)
    val Logo = inter(11f, FontWeight.Bold, 12f, -0.02f)

    /** The scrim under the bar, bottom up (Paper "Scrim · bottom"), as (fraction, alpha). */
    val ScrimStops = floatArrayOf(0f, 0.97f, 0.375f, 0.85f, 0.719f, 0.45f, 1f, 0f)
    /** With the channel row open: darker, and higher up (to 78% of the screen). */
    val ScrimStopsRow = floatArrayOf(0f, 1f, 0.385f, 0.95f, 0.667f, 0.70f, 1f, 0f)
}

/** A one-line (by default) label in the bar's type: no theme lookups, the colour merged once. */
@Composable
internal fun BarText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    val merged = remember(style, color) { style.copy(color = color) }
    BasicText(text, modifier, merged, overflow = TextOverflow.Ellipsis, softWrap = maxLines > 1, maxLines = maxLines)
}

/** A small tag on the channel line (quality, sound, catch-up): mono on 10% white. */
@Composable
internal fun BarChip(text: String, mono: Boolean = true) {
    Box(
        Modifier.height(20.dp).background(LiveBar.Chip, LiveBar.ChipShape).padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center
    ) { BarText(text, if (mono) LiveBar.MonoTag else LiveBar.Tag, LiveBar.OnSurface) }
}

/** The red LIVE tag, or PAUSED (with its icon) on 10% white. */
@Composable
internal fun BarStateTag(text: String, live: Boolean, paused: Boolean) {
    Row(
        Modifier.height(20.dp)
            .background(if (live) LiveBar.ErrorContainer else LiveBar.Chip, LiveBar.ChipShape)
            .padding(start = 7.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        when {
            live -> Box(Modifier.size(6.dp).background(LiveBar.Error, CircleShape))
            paused -> Icon(LiveBarIcons.PauseSmall, contentDescription = null, tint = LiveBar.OnSurface, modifier = Modifier.size(8.dp))
        }
        BarText(text, LiveBar.Tag, if (live) LiveBar.OnErrorContainer else LiveBar.OnSurface)
    }
}

/**
 * One button of a connected group on the bar (36 dp; 18 dp outer corners, 6 dp inner, 3 dp
 * apart). Drawn, not focusable: the screen moves the highlight with the remote's keys.
 */
@Composable
internal fun BarButton(
    focused: Boolean,
    position: FranklinShapes.GroupPosition,
    modifier: Modifier = Modifier,
    /** Icon-only buttons have a fixed width; labelled ones wrap their content. */
    width: Dp? = null,
    startPadding: Dp = 14.dp,
    endPadding: Dp = 16.dp,
    content: @Composable RowScope.(fg: Color) -> Unit
) {
    val shape = remember(position) { FranklinShapes.connectedButton(position, LiveBar.ButtonHeight) }
    val fg = if (focused) LiveBar.OnFocus else LiveBar.OnSurface
    Row(
        modifier
            .height(LiveBar.ButtonHeight)
            .then(if (width != null) Modifier.width(width) else Modifier)
            // The fill first, then the label's padding inside it: padded first, the padding sat
            // outside the pill (labels touching its edges, a see-through gap beside each button).
            .background(if (focused) LiveBar.Focus else LiveBar.Button, shape)
            .then(if (width != null) Modifier else Modifier.padding(start = startPadding, end = endPadding)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)
    ) { content(fg) }
}

/**
 * The bar's and menus' icons, path for path from the Paper frames (24 viewport; strokes 1.7 as
 * drawn there at 15 px).
 */
internal object LiveBarIcons {
    private fun icon(name: String, stroke: List<String> = emptyList(), fill: List<String> = emptyList(), strokeWidth: Float = 1.7f): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            fill.forEach { d ->
                addPath(PathParser().parsePathString(d).toNodes(), fill = SolidColor(Color.White), pathFillType = PathFillType.NonZero)
            }
            stroke.forEach { d ->
                addPath(
                    PathParser().parsePathString(d).toNodes(), fill = null, stroke = SolidColor(Color.White),
                    strokeLineWidth = strokeWidth, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
                )
            }
        }.build()

    val Pause by lazy { icon("Pause", fill = listOf("M7.5 4h1a1.5 1.5 0 0 1 1.5 1.5v13a1.5 1.5 0 0 1-1.5 1.5h-1A1.5 1.5 0 0 1 6 18.5v-13A1.5 1.5 0 0 1 7.5 4z", "M15.5 4h1a1.5 1.5 0 0 1 1.5 1.5v13a1.5 1.5 0 0 1-1.5 1.5h-1a1.5 1.5 0 0 1-1.5-1.5v-13A1.5 1.5 0 0 1 15.5 4z")) }
    val PauseSmall by lazy { icon("PauseSmall", fill = listOf("M6.5 3h2a1.5 1.5 0 0 1 1.5 1.5v15a1.5 1.5 0 0 1-1.5 1.5h-2A1.5 1.5 0 0 1 5 19.5v-15A1.5 1.5 0 0 1 6.5 3z", "M15.5 3h2a1.5 1.5 0 0 1 1.5 1.5v15a1.5 1.5 0 0 1-1.5 1.5h-2a1.5 1.5 0 0 1-1.5-1.5v-15A1.5 1.5 0 0 1 15.5 3z")) }
    val Play by lazy { icon("Play", fill = listOf("M7 4.5v15a1 1 0 0 0 1.5.86l12.5-7.5a1 1 0 0 0 0-1.72L8.5 3.64A1 1 0 0 0 7 4.5z")) }
    val GoLive by lazy { icon("GoLive", fill = listOf("M4 5.5v13a1 1 0 0 0 1.6.8L13 13.5v5a1 1 0 0 0 1.6.8l8-6.5a1 1 0 0 0 0-1.6l-8-6.5A1 1 0 0 0 13 5.5v5L5.6 4.7A1 1 0 0 0 4 5.5z")) }
    val Subtitles by lazy { icon("Subtitles", stroke = listOf("M6 5h12a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3z", "M7 15h4M13 15h4M7 11h2M11 11h6")) }
    val Audio by lazy { icon("Audio", stroke = listOf("M4 10v4M8 7v10M12 4v16M16 8v8M20 11v2")) }
    val Backups by lazy { icon("Backups", stroke = listOf("M12 3l9 5-9 5-9-5 9-5z", "M3 13l9 5 9-5")) }
    val Bell by lazy { icon("Bell", stroke = listOf("M6 16V11a6 6 0 1 1 12 0v5l1.5 2h-15L6 16z", "M10 20.5a2 2 0 0 0 4 0")) }
    val BellOn by lazy { icon("BellOn", fill = listOf("M6 16V11a6 6 0 1 1 12 0v5l1.5 2h-15L6 16z"), stroke = listOf("M6 16V11a6 6 0 1 1 12 0v5l1.5 2h-15L6 16z", "M10 20.5a2 2 0 0 0 4 0")) }
    val More by lazy { icon("More", fill = listOf("M6 10.4a1.6 1.6 0 1 1 0 3.2 1.6 1.6 0 0 1 0-3.2z", "M12 10.4a1.6 1.6 0 1 1 0 3.2 1.6 1.6 0 0 1 0-3.2z", "M18 10.4a1.6 1.6 0 1 1 0 3.2 1.6 1.6 0 0 1 0-3.2z")) }
    val Star by lazy { icon("Star", stroke = listOf("M12 3.5l2.6 5.3 5.9.9-4.25 4.1 1 5.8L12 16.9l-5.25 2.7 1-5.8L3.5 9.7l5.9-.9L12 3.5z")) }
    val StarOn by lazy { icon("StarOn", fill = listOf("M12 3.5l2.6 5.3 5.9.9-4.25 4.1 1 5.8L12 16.9l-5.25 2.7 1-5.8L3.5 9.7l5.9-.9L12 3.5z"), stroke = listOf("M12 3.5l2.6 5.3 5.9.9-4.25 4.1 1 5.8L12 16.9l-5.25 2.7 1-5.8L3.5 9.7l5.9-.9L12 3.5z")) }
    val ScreenSize by lazy { icon("ScreenSize", stroke = listOf("M5.5 6h13A2.5 2.5 0 0 1 21 8.5v7a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 15.5v-7A2.5 2.5 0 0 1 5.5 6z", "M7 10v4M17 10v4")) }
    val Sleep by lazy { icon("Sleep", stroke = listOf("M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z")) }
    val Multiview by lazy { icon("Multiview", stroke = listOf("M5 5h4a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", "M15 5h4a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2h-4a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z")) }
    val Info by lazy { icon("Info", stroke = listOf("M12 3a9 9 0 1 1 0 18 9 9 0 0 1 0-18z", "M12 11v5M12 8h.01")) }
    val Reload by lazy { icon("Reload", stroke = listOf("M20 12a8 8 0 1 1-2.3-5.7", "M20 4v5h-5")) }
    val Hide by lazy { icon("Hide", stroke = listOf("M3 3l18 18", "M10.6 6.1A9.8 9.8 0 0 1 12 6c5 0 9 6 9 6a16 16 0 0 1-2.6 3.2M6.6 6.6C4.4 8.2 3 12 3 12s4 6 9 6a9 9 0 0 0 4.4-1.1")) }
    val Layout by lazy { icon("Layout", stroke = listOf("M6 4h12a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3z", "M3 15h18M7 18h4")) }
    val Settings by lazy { icon("Settings", stroke = listOf("M12 9a3 3 0 1 1 0 6 3 3 0 0 1 0-6z", "M12 2.5v2.5M12 19v2.5M4.6 4.6l1.8 1.8M17.6 17.6l1.8 1.8M2.5 12H5M19 12h2.5M4.6 19.4l1.8-1.8M17.6 6.4l1.8-1.8")) }
    val Chevron by lazy { icon("Chevron", stroke = listOf("M9 6l6 6-6 6"), strokeWidth = 2f) }
    val Back by lazy { icon("Back", stroke = listOf("M15 6l-6 6 6 6"), strokeWidth = 2f) }
    val Check by lazy { icon("Check", stroke = listOf("M5 13l4 4L19 7"), strokeWidth = 2f) }
    /** Rows the frames don't draw (they keep the same stroke style). */
    val Restart by lazy { icon("Restart", stroke = listOf("M4 12a8 8 0 1 0 2.3-5.7", "M4 4v5h5", "M10 9.5v5l4-2.5-4-2.5z")) }
    val Previous by lazy { icon("Previous", stroke = listOf("M9 14L4 9l5-5", "M4 9h10.5a5.5 5.5 0 0 1 0 11H11")) }
    val Search by lazy { icon("Search", stroke = listOf("M11 4a7 7 0 1 1 0 14 7 7 0 0 1 0-14z", "M20 20l-3.5-3.5")) }
    val Calendar by lazy { icon("Calendar", stroke = listOf("M6 5h12a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", "M4 10h16M8 3v4M16 3v4")) }
    val Guide by lazy { icon("Guide", stroke = listOf("M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z", "M3 9h18M9 9v11")) }
    val Clear by lazy { icon("Clear", stroke = listOf("M4 7h16M10 11v6M14 11v6", "M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-12M9 7V4h6v3")) }
}
