package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinShapes.GroupPosition
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.ui.theme.NuvioTheme

/** What the bottom panel is showing. */
internal enum class PanelMode { LIVE, CATCHUP, SHIFT }

/**
 * The bar's controls, in the order the highlight moves through them (left to right). SIZE,
 * SLEEP and SPORTS are kept for the keys that still name them; they live in the More menu.
 */
internal enum class PanelControl { TIMELINE, BACK, PLAY, FORWARD, LIVE, RECORD, GAME, PIN, CC, AUDIO, SIZE, SLEEP, BACKUPS, BELL, SPORTS, MORE }

/** Timeline: everything in wall-clock milliseconds. */
internal data class PanelTimeline(
    val startMs: Long,
    val endMs: Long,
    val positionMs: Long,
    /** Where "live" is on the line (pause and rewind), or null. */
    val liveMs: Long? = null,
    /** The recorded stretch ends here (pause and rewind; in catch-up, how far is saved or loaded), or null. */
    val recordedUntilMs: Long? = null,
    val leftLabel: String,
    val rightLabel: String,
    val status: String,
    val statusLive: Boolean = false,
    /** Commercial breaks found in a recording (start to end, same clock as the rest), marked on the bar. */
    val breaks: List<Pair<Long, Long>> = emptyList()
)

/** The parts of the bar you can switch off (More → Play bar layout). Saved by these names. */
internal object BarPart {
    const val POSTER = "poster"
    const val CHANNEL = "channel"
    const val GROUP = "group"
    const val TAGS = "tags"
    const val DESCRIPTION = "description"
    const val PROGRESS = "progress"
    const val CLOCK = "clock"
    const val NEXT = "next"
    const val RECENT = "recent"
    const val BELL = "bell"

    /** In the order the toggles show, with what each is called there. */
    val ALL: List<Triple<String, String, String?>> = listOf(
        Triple(POSTER, "Poster", "Beside the show, when there is one"),
        Triple(CHANNEL, "Channel name & logo", null),
        Triple(GROUP, "Group name", "On the bar and in the backups lists"),
        Triple(TAGS, "Tags", "Live, quality, sound, catch-up"),
        Triple(DESCRIPTION, "Description", null),
        Triple(PROGRESS, "Progress bar", "Always shown while paused"),
        Triple(CLOCK, "Clock", null),
        Triple(NEXT, "Up next", null),
        Triple(RECENT, "Quick channels", "The row under the bar (▼ opens it)"),
        Triple(BELL, "Bell", "Follow the show, or put the movie on your Calendar")
    )

    fun parse(raw: String): Set<String> = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    /**
     * Parts that start switched off: they're saved as "+name" once switched on (so older saved
     * layouts keep them off). The poster joined these with the new bar, which shows the channel's
     * logo tile instead (switch Poster on to have it back beside the show).
     */
    private val OFF_BY_DEFAULT = setOf(GROUP, POSTER)

    /** The parts that are off for this saved layout (use this, not [parse], for the full-screen bar). */
    fun hiddenOf(raw: String): Set<String> {
        val saved = parse(raw)
        return saved.filterNot { it.startsWith("+") }.toSet() + OFF_BY_DEFAULT.filter { "+$it" !in saved }
    }

    /** The saved layout after switching [part] on or off. */
    fun toggled(raw: String, part: String): String {
        val cur = parse(raw)
        val key = if (part in OFF_BY_DEFAULT) "+$part" else part
        return join(if (key in cur) cur - key else cur + key)
    }
    fun join(set: Set<String>): String = set.sorted().joinToString(",")
}

/**
 * Which controls the bar offers, left to right: the transport (−30 · play/pause · +30 · Go live)
 * where you can skip, Record, the sports Game and Pin buttons, then Subtitles, Audio, Backups,
 * the bell and More.
 */
internal fun panelControls(
    mode: PanelMode,
    paused: Boolean,
    canSkip: Boolean,
    /** "Go live" / "Back to live" is on offer (behind live, or a replay). */
    goLive: Boolean = false,
    record: Boolean = false,
    bell: Boolean = false,
    pin: Boolean = false,
    backups: Boolean = false,
    game: Boolean = false,
): List<PanelControl> = buildList {
    val transport = mode != PanelMode.LIVE || paused
    // The timeline itself can be grabbed (Up from the buttons) and moved with ◀ / ▶.
    if (transport && canSkip) add(PanelControl.TIMELINE)
    if (transport && canSkip) add(PanelControl.BACK)
    add(PanelControl.PLAY)
    if (transport && canSkip) add(PanelControl.FORWARD)
    if (goLive) add(PanelControl.LIVE)
    if (record) add(PanelControl.RECORD)
    // Sports: the game panel over the video and pinning the score, only while a live game is on.
    if (game) add(PanelControl.GAME)
    if (pin) add(PanelControl.PIN)
    add(PanelControl.CC)
    add(PanelControl.AUDIO)
    // Other copies of this channel (same name, any quality or playlist).
    if (backups) add(PanelControl.BACKUPS)
    // The Calendar's bell (only with a listing).
    if (bell) add(PanelControl.BELL)
    add(PanelControl.MORE)
}

/**
 * Where the bar's Record and Backups buttons are, for the menus that open above them. Plain
 * fields, not state: written as the buttons are placed, read once when a menu opens.
 */
internal class BarAnchors {
    var record: LayoutCoordinates? = null
    var backups: LayoutCoordinates? = null
    var more: LayoutCoordinates? = null
}

/** The glass behind the guide's panels and dialogs: the theme's background, see-through. */
@Composable
internal fun glassColor(level: String): Color {
    val base = NuvioTheme.colors.Background
    return base.copy(alpha = when (level) { "solid" -> 0.97f; "darker" -> 0.86f; else -> 0.74f })
}

/** The info bar above the guide: "Standard" is exactly as dark as the guide's own tiles. */
@Composable
internal fun guideInfoGlass(level: String): Color {
    return GuideColors.infoGlass(NuvioTheme.colors, level)
}

internal val GLASS_SHAPE = RoundedCornerShape(22.dp)

/** A glass panel: rounded, see-through, with a faint edge (the guide's panels, dialogs). */
internal fun Modifier.glass(
    color: Color,
    shape: androidx.compose.ui.graphics.Shape = GLASS_SHAPE,
    /** false: same look, but things inside may reach past the edge. */
    clipContent: Boolean = true,
): Modifier =
    (if (clipContent) this.clip(shape) else this)
        .background(Brush.verticalGradient(listOf(color.copy(alpha = (color.alpha - 0.06f).coerceAtLeast(0f)), color)), shape)
        .border(1.dp, Color.White.copy(alpha = 0.12f), shape)

/** The bottom scrim's alphas for the bar's darkness setting (Play bar layout › Bar darkness). */
private fun scrimAlpha(a: Float, level: String): Float = when (level) {
    "standard" -> a * 0.8f
    "solid" -> if (a == 0f) 0f else (a * 1.25f + 0.08f).coerceAtMost(1f)
    else -> a
}

/**
 * The full-screen player's bar (Paper 13 · Live TV Player): no card, just the scrim rising from
 * the bottom. The channel line with its tags, the show and what's next, the timeline, then the
 * buttons as connected groups:
 *  - compact ([full] = false): changing channels and channel surfing (no buttons);
 *  - full (OK, or paused): the buttons too, and the channel row under them (Down).
 * Parts in [hidden] are left out and the rest closes up (More → Play bar layout).
 *
 * The clock ticks through [timeline]: only the timeline row reads it, so a tick never
 * recomposes the rest of the bar (the Record button's running time keeps its own second tick).
 */
@Composable
internal fun LiveTvPlayerPanel(
    channel: LiveChannel,
    mode: PanelMode,
    full: Boolean,
    title: String,
    meta: String,
    description: String?,
    poster: String?,
    showPosters: Boolean,
    timeline: () -> PanelTimeline?,
    paused: Boolean,
    controls: List<PanelControl>,
    focused: PanelControl?,
    resolution: String?,
    showNumber: Boolean,
    /** What's on next ("World Tonight") and when ("7:00 PM"), shown on the right. */
    nextTitle: String? = null,
    nextTime: String? = null,
    /** The channel offers catch-up (a tag beside the channel). */
    catchupAvailable: Boolean = false,
    /** The channels in the Channel Row's list that's showing, or null for no row. */
    recent: List<PanelRecent>? = null,
    /** The highlighted card in the Channel Row: 0 TV Guide, 1… the channels, then Clear. */
    recentFocus: Int? = null,
    /** The row's Games list is showing (watching a game): its games, in place of channels. */
    games: List<PanelGame>? = null,
    hideScores: Boolean = false,
    use24h: Boolean = false,
    /** A Clear card at the end of the row (Recently watched only). */
    recentClear: Boolean = true,
    /** The Channel Row's lists that are switched on (empty: no row). */
    rowLists: List<PanelRowTab> = emptyList(),
    /** The list the row is showing. */
    rowSelected: String? = null,
    /** The highlight is on the row's list tabs (Up from the channels). */
    rowPillsFocused: Boolean = false,
    /** The channel playing, marked with a red dot in the row. */
    playingKey: String? = null,
    /** Channel surfing: this is a channel you're looking at, not the one playing. */
    browsing: Boolean = false,
    modifier: Modifier = Modifier,
    /** The sound of what's playing, next to the picture size ("5.1", "DD+ 5.1", "STEREO"). */
    audioBadge: String? = null,
    /** How dark the scrim is: "standard", "darker" or "solid" (Play bar layout › Bar darkness). */
    background: String = "darker",
    /** Parts switched off (see [BarPart]). */
    hidden: Set<String> = emptySet(),
    /** The Calendar's bell is on for what's playing. */
    bellOn: Boolean = false,
    /** The game on this channel is pinned to the corner (the pin button shows filled). */
    pinOn: Boolean = false,
    /** "Go live" or "Back to live" on the transport group. */
    liveLabel: String = "Go live",
    /** This channel is recording since then: Record reads "Recording" and how long it has run. */
    recordingSince: Long? = null,
    anchors: BarAnchors? = null,
) {
    fun on(part: String) = part !in hidden
    // Moving through a recording or a replay needs the bar, whatever the setting.
    val showTrack = on(BarPart.PROGRESS) || mode != PanelMode.LIVE || paused
    val showPoster = on(BarPart.POSTER) && showPosters && !poster.isNullOrBlank()
    val showNext = on(BarPart.NEXT) && nextTitle != null && mode == PanelMode.LIVE
    // The Channel Row: opened with Down from the buttons.
    val withRow = full && recent != null && rowLists.isNotEmpty() && on(BarPart.RECENT)
    val inRow = recentFocus != null || rowPillsFocused
    val rowOpen = withRow && inRow
    val selectedTab = rowLists.firstOrNull { it.id == rowSelected } ?: rowLists.firstOrNull()
    val stops = if (rowOpen) LiveBar.ScrimStopsRow else LiveBar.ScrimStops

    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (rowOpen) 421.dp else 346.dp)
            .drawWithCache {
                // Bottom up in Paper; top down here.
                val pairs = Array(stops.size / 2) { i ->
                    val at = stops.size / 2 - 1 - i
                    (1f - stops[at * 2]) to LiveBar.Scrim.copy(alpha = scrimAlpha(stops[at * 2 + 1], background))
                }
                val brush = Brush.verticalGradient(colorStops = pairs)
                onDrawBehind { drawRect(brush) }
            }
    ) {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom = if (rowOpen) 22.dp else 24.dp)) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = LiveBar.Edge),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showPoster) {
                        // A 2:3 poster beside the channel line and the show (Play bar layout › Poster).
                        Box(Modifier.height(88.dp).width(59.dp).clip(RoundedCornerShape(8.dp)).background(LiveBar.Chip)) {
                            LivePosterImage(poster!!, Modifier.fillMaxSize()) {}
                        }
                        Spacer(Modifier.width(14.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BarChannelLine(
                            channel = channel, mode = mode, paused = paused, title = title,
                            showChannel = on(BarPart.CHANNEL), showGroup = on(BarPart.GROUP), showTags = on(BarPart.TAGS),
                            showNumber = showNumber, resolution = resolution, audioBadge = audioBadge,
                            catchupAvailable = catchupAvailable
                        )
                        BarProgramme(
                            title = title, meta = meta,
                            description = description?.takeIf { on(BarPart.DESCRIPTION) },
                            showLine = on(BarPart.DESCRIPTION), full = full, browsing = browsing,
                            nextTitle = nextTitle.takeIf { showNext }, nextTime = nextTime
                        )
                    }
                }
                BarTimeline(timeline, mode, showTrack, grabbed = focused == PanelControl.TIMELINE && !inRow)
                if (full) {
                    BarButtons(
                        controls = controls, focused = focused.takeIf { !inRow }, paused = paused,
                        liveLabel = liveLabel, recordingSince = recordingSince,
                        bellOn = bellOn, pinOn = pinOn, anchors = anchors
                    )
                }
            }
            if (rowOpen && selectedTab != null) {
                Spacer(Modifier.height(15.dp))
                ChannelRowSection(
                    lists = rowLists, selected = selectedTab, pillsFocused = rowPillsFocused,
                    recent = recent.orEmpty(), games = games, focus = recentFocus, showClear = recentClear,
                    playingKey = playingKey, showNumber = showNumber, hideScores = hideScores, use24h = use24h
                )
            }
        }
    }
}

/** "S1" for Sports 1 HD: the tile shown when a channel has no logo. */
private fun initials(name: String): String {
    val words = name.split(' ', '-', '_', '|', ':').filter { it.isNotBlank() }
    val s = words.take(2).joinToString("") { w -> w.first().uppercase() }
    return s.ifEmpty { "TV" }
}

/** The channel's logo on a tile (white with its initials when it has no logo). */
@Composable
private fun LogoTile(channel: LiveChannel, size: androidx.compose.ui.unit.Dp, focused: Boolean = false) {
    val hasLogo = !channel.logo.isNullOrBlank() || !channel.logoBackup.isNullOrBlank()
    val radius = if (size >= 30.dp) 8.dp else 6.dp
    val bg = when {
        hasLogo -> if (focused) LiveBar.OnFocus.copy(alpha = 0.08f) else LiveBar.Chip
        focused -> LiveBar.OnFocus
        else -> LiveBar.OnSurface
    }
    Box(Modifier.size(size).background(bg, RoundedCornerShape(radius)), contentAlignment = Alignment.Center) {
        if (hasLogo) ChannelLogo(channel.logo, backup = channel.logoBackup, size = size * 0.6f)
        else BarText(
            remember(channel.name) { initials(channel.name) },
            if (size >= 30.dp) LiveBar.Logo else LiveBar.Logo.copy(fontSize = 9.sp),
            if (focused) LiveBar.OnSurface else LiveBar.Scrim
        )
    }
}

/** Logo · number · name · group on the left; LIVE / PAUSED and the quality and sound tags on the right. */
@Composable
private fun BarChannelLine(
    channel: LiveChannel,
    mode: PanelMode,
    paused: Boolean,
    title: String,
    showChannel: Boolean,
    showGroup: Boolean,
    showTags: Boolean,
    showNumber: Boolean,
    resolution: String?,
    audioBadge: String?,
    catchupAvailable: Boolean,
) {
    val groupName = channel.group.takeIf { showGroup && it.isNotBlank() }
    if (!showChannel && !showTags && groupName == null) return
    val marks = remember(title) { titleMarks(title) }
    Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (showChannel) {
                LogoTile(channel, 30.dp)
                if (showNumber) BarText("${channel.number}", LiveBar.MonoNumber, LiveBar.OnSurface)
                BarText(channel.name, LiveBar.BodyMedium, LiveBar.OnSurface, Modifier.widthIn(max = 320.dp))
            }
            // The channel's group (e.g. "US | Sports"), muted.
            groupName?.let { BarText(it, LiveBar.Small, LiveBar.OnSurfaceMuted, Modifier.widthIn(max = 220.dp)) }
        }
        if (showTags) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                // The score first, so a long line of tags can't push it off the bar.
                if (mode == PanelMode.LIVE) com.nuvio.tv.livetv.sports.SportsScoreTag(channel.key)
                when {
                    paused -> BarStateTag("PAUSED", live = false, paused = true)
                    mode == PanelMode.LIVE -> BarStateTag("LIVE", live = true, paused = false)
                    mode == PanelMode.SHIFT -> BarStateTag("BEHIND LIVE", live = false, paused = false)
                }
                if (mode == PanelMode.CATCHUP) BarChip("CATCH-UP")
                // A first showing: the guide's NEW mark as a tag, not left in the title.
                if (marks.isNew && mode == PanelMode.LIVE) BarChip("NEW", mono = false)
                resolution?.let { BarChip(it) }
                audioBadge?.let { BarChip(it) }
                if (catchupAvailable && mode == PanelMode.LIVE) BarChip("CATCH-UP")
            }
        }
    }
}

/** The show: its title, the category · year · description line, and what's next on the right. */
@Composable
private fun BarProgramme(
    title: String,
    meta: String,
    description: String?,
    showLine: Boolean,
    full: Boolean,
    browsing: Boolean,
    nextTitle: String?,
    nextTime: String?,
) {
    // The guide's LIVE / NEW marks come off the title (NEW shows as a tag instead).
    val shownTitle = remember(title) { titleMarks(title).title }
    val line = remember(meta, description) {
        listOfNotNull(meta.takeIf { it.isNotBlank() }, description).joinToString(" · ").replace("  ·  ", " · ")
    }
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CompositionLocalProvider(androidx.compose.material3.LocalTextStyle provides LiveBar.Title) {
                LiveText(shownTitle, size = 22.sp, weight = LiveBar.Title.fontWeight!!, maxLines = 1, marquee = true, color = LiveBar.OnSurface)
            }
            if (showLine && (line.isNotEmpty() || browsing)) {
                if (full && line.isNotEmpty()) {
                    // Long ones scroll slowly, a line at a time, so the whole thing can be read.
                    CompositionLocalProvider(androidx.compose.material3.LocalTextStyle provides LiveBar.Body) {
                        ScrollingDescription(line, Modifier.widthIn(max = 560.dp), color = LiveBar.OnSurfaceVariant, size = 12.sp, maxLines = 1)
                    }
                } else BarText(line.ifEmpty { " " }, LiveBar.Body, LiveBar.OnSurfaceVariant, Modifier.widthIn(max = 560.dp))
            }
        }
        if (nextTitle != null) {
            Column(Modifier.widthIn(max = 220.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                BarText("Next" + (nextTime?.let { " · $it" } ?: ""), LiveBar.Small, LiveBar.OnSurfaceMuted)
                BarText(nextTitle, LiveBar.BodyMedium, LiveBar.OnSurface)
            }
        }
    }
}

/** "9:30" from "9:30 PM": the end time beside how long is left. */
private val AM_PM = Regex("\\s*[AaPp]\\.?\\s?[Mm]\\.?$")

/**
 * The timeline: start, the line, then how long is left (live), how far behind live you are
 * (paused) or where you are (catch-up, recordings). Behind live: what you've watched in white,
 * what's saved lighter, and a red mark where live is. Only this reads the ticking clock.
 */
@Composable
private fun BarTimeline(timeline: () -> PanelTimeline?, mode: PanelMode, showTrack: Boolean, grabbed: Boolean) {
    val t = timeline() ?: return
    val left = t.leftLabel.removePrefix("From ")
    val right = if (mode == PanelMode.LIVE) t.status + " · " + t.rightLabel.replace(AM_PM, "")
        else t.status.replace("  ·  ", " · ")
    if (!showTrack) {
        // Progress bar off: the times, as words.
        BarText("$left – ${t.rightLabel} · ${t.status}", LiveBar.Mono, LiveBar.OnSurfaceVariant)
        return
    }
    val breakColor = NuvioTheme.colors.Secondary.copy(alpha = 0.9f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        BarText(left, LiveBar.Mono, LiveBar.OnSurface, Modifier.widthIn(min = 52.dp))
        Spacer(Modifier.width(14.dp))
        Box(
            Modifier.weight(1f).height(14.dp).drawBehind {
                val span = (t.endMs - t.startMs).coerceAtLeast(1L).toFloat()
                fun x(ms: Long) = ((ms - t.startMs) / span).coerceIn(0f, 1f) * size.width
                val h = (if (grabbed) 8.dp else 6.dp).toPx()
                val top = (size.height - h) / 2f
                val r = CornerRadius(h / 2f)
                drawRoundRect(LiveBar.Track, Offset(0f, top), Size(size.width, h), r)
                t.recordedUntilMs?.let { drawRoundRect(LiveBar.Saved, Offset(0f, top), Size(x(it), h), r) }
                drawRoundRect(LiveBar.OnSurface, Offset(0f, top), Size(x(t.positionMs), h), r)
                // Commercial breaks, over the played part too, so you can see what's coming and what you skipped.
                t.breaks.forEach { (from, to) ->
                    val a = x(from)
                    drawRect(breakColor, Offset(a, top), Size((x(to) - a).coerceAtLeast(2.dp.toPx()), h))
                }
                t.liveMs?.let { l ->
                    val w = 3.dp.toPx()
                    drawRoundRect(LiveBar.Error, Offset(x(l) - w / 2f, 0f), Size(w, size.height), CornerRadius(2.dp.toPx()))
                }
                // Grabbed (Up from the buttons): a handle where you are.
                if (grabbed) drawCircle(LiveBar.OnSurface, 7.dp.toPx(), Offset(x(t.positionMs), size.height / 2f))
            }
        ) {
            if (grabbed) {
                // What the remote does with the line once it's grabbed.
                Box(
                    Modifier.align(Alignment.TopStart).offset(y = (-26).dp).wrapContentSize(unbounded = true)
                        .background(LiveBar.Menu, LiveBar.ChipShape).padding(horizontal = 8.dp, vertical = 3.dp)
                ) { BarText("◀ ▶ seek · OK play/pause · ▼ buttons", LiveBar.Small, LiveBar.OnSurface) }
            }
            // Seek thumbnails (recordings, sports replays), or why there are none, while seeking.
            com.nuvio.tv.livetv.thumbs.LiveTvTimelineThumb(
                startMs = t.startMs, endMs = t.endMs, positionMs = t.positionMs, grabbed = grabbed,
                modifier = Modifier.align(Alignment.TopStart)
            )
        }
        Spacer(Modifier.width(14.dp))
        BarText(right, LiveBar.Mono, LiveBar.OnSurfaceVariant, Modifier.widthIn(min = 150.dp).wrapContentSize(Alignment.CenterEnd))
    }
}

/**
 * The buttons: the transport (and Record) as connected groups on the left, the tools on the
 * right. Only the highlighted one is white.
 */
@Composable
private fun BarButtons(
    controls: List<PanelControl>,
    focused: PanelControl?,
    paused: Boolean,
    liveLabel: String,
    recordingSince: Long?,
    bellOn: Boolean,
    pinOn: Boolean,
    anchors: BarAnchors?,
) {
    val transport = remember(controls) {
        controls.filter { it == PanelControl.BACK || it == PanelControl.PLAY || it == PanelControl.FORWARD || it == PanelControl.LIVE }
    }
    val hasRecord = PanelControl.RECORD in controls
    // Pause + Record read as one group; with the full transport, Record stands on its own.
    val leftGroups = remember(controls) {
        buildList {
            if (transport.size > 1) { add(transport); if (hasRecord) add(listOf(PanelControl.RECORD)) }
            else add(transport + if (hasRecord) listOf(PanelControl.RECORD) else emptyList())
            controls.filter { it == PanelControl.GAME || it == PanelControl.PIN }.takeIf { it.isNotEmpty() }?.let { add(it) }
        }
    }
    val tools = remember(controls) {
        controls.filter { it == PanelControl.CC || it == PanelControl.AUDIO || it == PanelControl.BACKUPS || it == PanelControl.BELL || it == PanelControl.MORE }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            leftGroups.forEach { group ->
                Row(horizontalArrangement = Arrangement.spacedBy(LiveBar.Gap)) {
                    group.forEachIndexed { i, c ->
                        BarControl(
                            c, focused == c, FranklinShapes.groupPosition(i, group.size), paused, liveLabel,
                            recordingSince, bellOn, pinOn, anchors
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(LiveBar.Gap)) {
            tools.forEachIndexed { i, c ->
                BarControl(c, focused == c, FranklinShapes.groupPosition(i, tools.size), paused, liveLabel, recordingSince, bellOn, pinOn, anchors)
            }
        }
    }
}

@Composable
private fun BarControl(
    c: PanelControl,
    focused: Boolean,
    position: GroupPosition,
    paused: Boolean,
    liveLabel: String,
    recordingSince: Long?,
    bellOn: Boolean,
    pinOn: Boolean,
    anchors: BarAnchors?,
) {
    val edge = position == GroupPosition.First || position == GroupPosition.Last || position == GroupPosition.Single
    val iconWidth = if (edge) 42.dp else 40.dp
    fun iconButton(icon: ImageVector, modifier: Modifier = Modifier): @Composable () -> Unit = {
        BarButton(focused, position, modifier, width = iconWidth) { fg ->
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
        }
    }
    when (c) {
        PanelControl.BACK, PanelControl.FORWARD -> BarButton(focused, position, width = 44.dp) { fg ->
            BarText(if (c == PanelControl.BACK) "−30" else "+30", LiveBar.MonoTag, fg)
        }
        PanelControl.PLAY -> {
            val first = position == GroupPosition.First || position == GroupPosition.Single
            BarButton(focused, position, startPadding = if (first) 16.dp else 14.dp, endPadding = if (first) 18.dp else 16.dp) { fg ->
                Icon(if (paused) LiveBarIcons.Play else LiveBarIcons.Pause, contentDescription = null, tint = fg, modifier = Modifier.size(if (paused) 12.dp else 13.dp))
                BarText(if (paused) "Play" else "Pause", if (focused) LiveBar.LabelFocused else LiveBar.Label, fg)
            }
        }
        PanelControl.LIVE -> BarButton(focused, position) { fg ->
            Icon(LiveBarIcons.GoLive, contentDescription = null, tint = fg, modifier = Modifier.size(12.dp))
            BarText(liveLabel, if (focused) LiveBar.LabelFocused else LiveBar.Label, fg)
        }
        PanelControl.RECORD -> BarButton(focused, position, Modifier.onPlaced { anchors?.record = it }) { fg ->
            Box(Modifier.size(9.dp).background(LiveBar.Error, CircleShape))
            BarText(if (recordingSince != null) "Recording" else "Record", if (focused) LiveBar.LabelFocused else LiveBar.Label, fg)
            if (recordingSince != null) RecordingElapsed(recordingSince, if (focused) LiveBar.OnFocusDim else LiveBar.OnSurfaceVariant)
        }
        PanelControl.GAME -> BarButton(focused, position) { fg ->
            Icon(Icons.Default.Leaderboard, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
            BarText("Game", if (focused) LiveBar.LabelFocused else LiveBar.Label, fg)
        }
        PanelControl.PIN -> iconButton(if (pinOn) Icons.Default.PushPin else Icons.Outlined.PushPin)()
        PanelControl.CC -> iconButton(LiveBarIcons.Subtitles)()
        PanelControl.AUDIO -> iconButton(LiveBarIcons.Audio)()
        PanelControl.BACKUPS -> iconButton(LiveBarIcons.Backups, Modifier.onPlaced { anchors?.backups = it })()
        PanelControl.BELL -> iconButton(if (bellOn) LiveBarIcons.BellOn else LiveBarIcons.Bell)()
        PanelControl.MORE -> iconButton(LiveBarIcons.More, Modifier.onPlaced { anchors?.more = it })()
        else -> Unit
    }
}

/** "12:04" on the Record button: the only part of the buttons that follows the clock, each second. */
@Composable
private fun RecordingElapsed(since: Long, color: Color) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) {
        while (true) { now = System.currentTimeMillis(); delay(1_000L - now % 1_000L) }
    }
    val total = ((now - since) / 1000L).coerceAtLeast(0L)
    val text = if (total >= 3600) "%d:%02d:%02d".format(total / 3600, total % 3600 / 60, total % 60) else "%d:%02d".format(total / 60, total % 60)
    BarText(text, LiveBar.MonoValue, color)
}

/** The clock top right while the bar is up (mono, like every number on the bar): turns with the minute. */
@Composable
internal fun BarClock(use24h: Boolean, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) { now = System.currentTimeMillis(); delay(60_000L - now % 60_000L + 20L) }
    }
    BarText(formatClock(now, use24h), LiveBar.MonoClock, LiveBar.OnSurface, modifier)
}

/** A channel in the info panel's Recent row: what's on now and how far into it. */
internal data class PanelRecent(
    val channel: LiveChannel,
    val title: String?,
    val progress: Float?
)

/** One of the Channel Row's lists, as its tab shows it. */
internal data class PanelRowTab(val id: String, val title: String, val kind: Kind) {
    enum class Kind { RECENT, FAVORITES, GROUP, GAMES }
}

/** A game in the Channel Row's Games list (only while the channel is showing a game). */
internal data class PanelGame(val event: com.nuvio.tv.livetv.sports.SportsEvent, val watching: Boolean)

/** The channel row (Down from the buttons): its lists as compact connected tabs, then the cards. */
@Composable
private fun ChannelRowSection(
    lists: List<PanelRowTab>,
    selected: PanelRowTab,
    pillsFocused: Boolean,
    recent: List<PanelRecent>,
    games: List<PanelGame>?,
    focus: Int?,
    showClear: Boolean,
    playingKey: String?,
    showNumber: Boolean,
    hideScores: Boolean,
    use24h: Boolean,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RowTabs(lists, selected, pillsFocused)
        if (games != null && selected.kind == PanelRowTab.Kind.GAMES) GamesCards(games, focus, hideScores, use24h)
        else ChannelCards(recent, focus, showClear, playingKey, showNumber)
    }
}

/** Recent / Favourites / … as a compact connected group (◀ ▶ switch once Up has reached them). */
@Composable
private fun RowTabs(lists: List<PanelRowTab>, selected: PanelRowTab, pillsFocused: Boolean) {
    val state = rememberLazyListState()
    val sel = lists.indexOf(selected).coerceAtLeast(0)
    LaunchedEffect(sel) {
        val info = state.layoutInfo
        val visible = info.visibleItemsInfo.filter { it.offset >= info.viewportStartOffset && it.offset + it.size <= info.viewportEndOffset }
        if (visible.none { it.index == sel }) state.animateScrollToItem(sel)
    }
    LazyRow(
        state = state,
        horizontalArrangement = Arrangement.spacedBy(LiveBar.Gap),
        contentPadding = PaddingValues(start = LiveBar.Edge, end = LiveBar.Edge),
        userScrollEnabled = false
    ) {
        items(lists.size, key = { lists[it].id }, contentType = { "tab" }) { i ->
            val t = lists[i]
            val isSel = t.id == selected.id
            val focused = isSel && pillsFocused
            val shape = remember(i, lists.size) { FranklinShapes.connectedButton(FranklinShapes.groupPosition(i, lists.size), 28.dp) }
            Box(
                Modifier.height(28.dp)
                    .background(if (focused) LiveBar.Focus else if (isSel) LiveBar.TabSelected else LiveBar.Button, shape)
                    .then(if (isSel && !focused) Modifier.border(1.dp, LiveBar.TabSelectedOutline, shape) else Modifier)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                BarText(
                    t.title,
                    if (isSel) LiveBar.SmallMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) else LiveBar.SmallMedium,
                    if (focused) LiveBar.OnFocus else if (isSel) LiveBar.OnSurface else LiveBar.OnSurfaceVariant,
                    Modifier.widthIn(max = 200.dp)
                )
            }
        }
    }
}

/** Keeps the highlighted card in view as ◀ ▶ move along the row. */
@Composable
private fun rememberRowScroll(focus: Int?, size: Int): androidx.compose.foundation.lazy.LazyListState {
    val state = rememberLazyListState()
    LaunchedEffect(focus, size) {
        val f = focus ?: return@LaunchedEffect
        val info = state.layoutInfo
        val fully = info.visibleItemsInfo.filter { it.offset >= info.viewportStartOffset && it.offset + it.size <= info.viewportEndOffset }
        val first = fully.firstOrNull()?.index ?: 0
        val last = fully.lastOrNull()?.index ?: 0
        when {
            fully.isEmpty() -> state.scrollToItem(f)
            f < first -> state.animateScrollToItem(f)
            f > last -> state.animateScrollToItem((f - (fully.size - 1).coerceAtLeast(0)).coerceAtLeast(0))
        }
    }
    return state
}

private val CARD_H = 83.dp

/** A card in the row: dark at 90%, white when highlighted. */
@Composable
private fun RowCard(
    focused: Boolean,
    width: androidx.compose.ui.unit.Dp,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Column(
        Modifier.width(width).height(CARD_H)
            .background(if (focused) LiveBar.Focus else LiveBar.Card, LiveBar.CardShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

/** A thin progress line (how far into the show), dark on the white card. */
@Composable
private fun CardProgress(progress: Float?, focused: Boolean) {
    val track = if (focused) LiveBar.OnFocus.copy(alpha = 0.12f) else LiveBar.Track
    val fill = if (focused) LiveBar.OnFocus else LiveBar.OnSurface
    val p = progress?.coerceIn(0f, 1f) ?: 0f
    Box(
        Modifier.fillMaxWidth().height(3.dp).drawBehind {
            val r = CornerRadius(size.height / 2f)
            drawRoundRect(track, cornerRadius = r)
            if (p > 0f) drawRoundRect(fill, size = Size(size.width * p, size.height), cornerRadius = r)
        }
    )
}

/** TV Guide · the channels · Clear, scrolling to keep the highlight on screen. */
@Composable
private fun ChannelCards(recent: List<PanelRecent>, focus: Int?, showClear: Boolean, playingKey: String?, showNumber: Boolean) {
    val state = rememberRowScroll(focus, recent.size)
    LazyRow(
        state = state,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(start = LiveBar.Edge, end = LiveBar.Edge),
        userScrollEnabled = false
    ) {
        item(key = "guide", contentType = "action") {
            val f = focus == 0
            ActionCard(LiveBarIcons.Guide, "TV Guide", f)
        }
        if (recent.isEmpty()) item(key = "empty", contentType = "empty") {
            Box(Modifier.height(CARD_H).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                BarText("No channels here yet", LiveBar.Small, LiveBar.OnSurfaceVariant)
            }
        }
        items(recent.size, key = { "ch:" + recent[it].channel.key }, contentType = { "channel" }) { i ->
            val r = recent[i]
            val f = focus == i + 1
            val watching = r.channel.key == playingKey
            RowCard(f, 184.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LogoTile(r.channel, 24.dp, focused = f)
                    if (showNumber) BarText("${r.channel.number}", LiveBar.MonoTag, if (f) LiveBar.OnFocus else LiveBar.OnSurface)
                    BarText(r.channel.name, LiveBar.Small, if (f) LiveBar.OnFocusDim else LiveBar.OnSurfaceVariant, Modifier.weight(1f))
                    if (watching) Box(Modifier.size(6.dp).background(LiveBar.Error, CircleShape))
                }
                val title = remember(r.title) { r.title?.let { titleMarks(it).title } }
                CompositionLocalProvider(androidx.compose.material3.LocalTextStyle provides LiveBar.BodyMedium) {
                    LiveText(
                        title ?: r.channel.name, size = 12.sp,
                        weight = if (f) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Medium,
                        color = if (f) LiveBar.OnFocus else LiveBar.OnSurface, marquee = f
                    )
                }
                CardProgress(r.progress, f)
            }
        }
        if (showClear) item(key = "clear", contentType = "action") {
            ActionCard(LiveBarIcons.Clear, "Clear", focus == recent.size + 1)
        }
    }
}

/** TV Guide and Clear: an icon and a word, as tall as the channel cards. */
@Composable
private fun ActionCard(icon: ImageVector, label: String, focused: Boolean) {
    val fg = if (focused) LiveBar.OnFocus else LiveBar.OnSurface
    RowCard(focused, 104.dp) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
        Spacer(Modifier.weight(1f))
        BarText(label, if (focused) LiveBar.LabelFocused else LiveBar.Label, fg)
    }
}

/**
 * The Games list: TV Guide, then the games (the one you're watching first, marked), each with
 * both teams, the score (unless scores are hidden) and the clock or start time.
 */
@Composable
private fun GamesCards(games: List<PanelGame>, focus: Int?, hideScores: Boolean, use24h: Boolean) {
    val state = rememberRowScroll(focus, games.size)
    LazyRow(
        state = state,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(start = LiveBar.Edge, end = LiveBar.Edge),
        userScrollEnabled = false
    ) {
        item(key = "guide", contentType = "action") { ActionCard(LiveBarIcons.Guide, "TV Guide", focus == 0) }
        items(games.size, key = { "game:" + games[it].event.id }, contentType = { "game" }) { i ->
            val g = games[i]
            val f = focus == i + 1
            val fg = if (f) LiveBar.OnFocus else LiveBar.OnSurface
            val fgDim = if (f) LiveBar.OnFocusDim else LiveBar.OnSurfaceVariant
            val ev = g.event
            val league = com.nuvio.tv.livetv.sports.SportsCatalog.league(ev.leagueId)
            val sides = ev.ordered(league?.sport ?: com.nuvio.tv.livetv.sports.Sport.OTHER)
            val live = ev.state == com.nuvio.tv.livetv.sports.GameState.LIVE
            val showScore = ev.hasScore && !hideScores && ev.state != com.nuvio.tv.livetv.sports.GameState.PRE
            RowCard(f, 184.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (live) Box(Modifier.size(6.dp).background(LiveBar.Error, CircleShape))
                    BarText(com.nuvio.tv.livetv.sports.cornerStatus(ev, use24h, hideScores), LiveBar.MonoTag, if (live && !f) LiveBar.Error else fgDim, Modifier.weight(1f))
                    if (g.watching) BarText("Watching", LiveBar.Small, fgDim)
                }
                if (sides.size == 2) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        com.nuvio.tv.livetv.sports.TeamLogo(sides[0].team, 18.dp)
                        BarText(sides[0].team.abbr.ifBlank { sides[0].team.name }, LiveBar.LabelFocused, fg)
                        BarText(
                            if (showScore) "${sides[0].score.orEmpty()}–${sides[1].score.orEmpty()}" else "v",
                            if (showScore) LiveBar.MonoNumber else LiveBar.Small, if (showScore) fg else fgDim
                        )
                        BarText(sides[1].team.abbr.ifBlank { sides[1].team.name }, LiveBar.LabelFocused, fg)
                        com.nuvio.tv.livetv.sports.TeamLogo(sides[1].team, 18.dp)
                    }
                } else BarText(ev.title, LiveBar.LabelFocused, fg)
            }
        }
    }
}

/** The glass "Now watching" pill (channel surfing): the channel that's still playing. */
@Composable
internal fun NowWatchingPill(channel: LiveChannel, showNumber: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier
            .background(LiveBar.Scrim.copy(alpha = 0.6f), LiveBar.Pill)
            .border(1.dp, LiveBar.OnSurface.copy(alpha = 0.16f), LiveBar.Pill)
            .padding(start = 10.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(6.dp).background(LiveBar.Error, CircleShape))
        BarText("Now watching", LiveBar.Small, LiveBar.OnSurfaceVariant)
        if (showNumber) BarText("${channel.number}", LiveBar.MonoTag.copy(lineHeight = 14.sp), LiveBar.OnSurface)
        BarText(channel.name, LiveBar.SmallMedium, LiveBar.OnSurface, Modifier.widthIn(max = 280.dp))
    }
}

/** The REC mark: this channel is being recorded. */
@Composable
internal fun RecMark(modifier: Modifier = Modifier) {
    Row(
        modifier.height(22.dp).background(LiveBar.ErrorContainer, LiveBar.ChipShape).padding(start = 8.dp, end = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.size(7.dp).background(LiveBar.Error, CircleShape))
        BarText("REC", LiveBar.Tag.copy(letterSpacing = 0.06.em), LiveBar.OnErrorContainer)
    }
}

/** The top of the screen while the bar is up: a light scrim for the clock (and the marks top left). */
internal fun Modifier.topScrim(): Modifier = drawWithCache {
    val brush = Brush.verticalGradient(listOf(LiveBar.Scrim.copy(alpha = 0.5f), LiveBar.Scrim.copy(alpha = 0f)))
    onDrawBehind { drawRect(brush) }
}

/**
 * The Skip commercials pop-up over a recording (like YouTube's Skip ad): bottom right for the whole
 * break, white when highlighted (as the bar's buttons are) so OK skips straight away.
 */
@Composable
internal fun SkipCommercialsPopup(visible: Boolean, highlighted: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInHorizontally { it / 3 },
        exit = androidx.compose.animation.fadeOut()
    ) {
        val fg = if (highlighted) LiveBar.OnFocus else LiveBar.OnSurface
        Row(
            modifier = Modifier
                .height(44.dp)
                .background(if (highlighted) LiveBar.Focus else LiveBar.Button, LiveBar.Pill)
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BarText(
                androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.iptv_skip_commercials),
                LiveBar.LabelFocused.copy(fontSize = 15.sp, lineHeight = 20.sp), fg
            )
            Icon(Icons.Default.SkipNext, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
        }
    }
}

/** "38 min left", "1 h 8 min left": live shows. */
internal fun minutesLeftWords(stopMs: Long, now: Long): String {
    val min = ((stopMs - now) / 60_000L).coerceAtLeast(0)
    return if (min >= 60) "${min / 60} h ${min % 60} min left" else "$min min left"
}
