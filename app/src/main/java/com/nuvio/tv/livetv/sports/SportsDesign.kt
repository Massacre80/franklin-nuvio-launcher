package com.nuvio.tv.livetv.sports

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.jio.franklin.ui.theme.FranklinTheme
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import coil3.compose.AsyncImage
import com.nuvio.tv.livetv.ui.ChannelLogo
import com.nuvio.tv.livetv.ui.formatClock
import com.nuvio.tv.livetv.sports.probe.SportsProbeResult
import com.nuvio.tv.livetv.sports.probe.SportsProbeStatusLine
import com.nuvio.tv.livetv.sports.probe.sportsRowQuality
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * The Sports look, shared by every Sports page and pop-up so they all match, drawn from the
 * Franklin design tokens (tv-ui/core-ui): flat grey cards without borders, team colours only in
 * their logos, a status column on the right. The highlight is a fill, never a ring or a scale:
 * white on game cards and buttons (their text turns dark, see [LocalSportsInk]), a lighter grey on
 * other panels. The game playing in the video window is a lighter grey too.
 */

internal object SportsLook {
    private val t = com.jio.franklin.ui.theme.DefaultFranklinColors
    val Card = t.surfaceContainerLow
    val CardRaised = t.surfaceContainer
    /** Cards have no borders; kept for the few outlines that remain (none drawn by default). */
    val Border = Color.Transparent
    val Divider = t.outline
    val Dim = t.onSurfaceVariant
    val Faint = t.onSurfaceMuted
    val Live = t.error
    val Flash = t.warning
    val Ink = t.onPrimary
    val Shape = RoundedCornerShape(com.jio.franklin.ui.theme.FranklinShapes.MediaCardRadius)
    val SmallShape = RoundedCornerShape(com.jio.franklin.ui.theme.FranklinShapes.GroupInnerCorner * 2)

    /** Scores with every digit the same width, so 9 → 10 doesn't shift the row. */
    val ScoreStyle = TextStyle(fontFeatureSettings = "tnum", fontWeight = FontWeight.Black)
}

/**
 * One set of gaps for every Sports page, so the rows at the top and the lists under them are
 * spaced the same way everywhere. Each row of buttons at the top keeps [RowPad] above and below
 * itself, so [RowGap] between two of them shows as an even 12dp.
 */
internal object SportsSpace {
    /** The height of the buttons and tabs in the rows at the top of a page. */
    val Control = 32.dp
    /** Above and below a row of buttons at the top (room for the highlight). */
    val RowPad = 2.dp
    /** Between two rows at the top of a page (12dp once each row's [RowPad] is added). */
    val RowGap = 8.dp
    /** Between cards, across and down. */
    val Card = 10.dp
    /** Above a section's heading in a list ("LIVE NOW", "COMING UP"): 20dp with the card gap. */
    val SectionTop = 10.dp
    /** Kept clear above the hint line at the bottom of a page. */
    val Bottom = 30.dp
}

/** A team colour made dark enough for white text on top of it. */
internal fun bandColor(c: Color): Color = lerp(c, SportsLook.Ink, if (c.luminance() > 0.5f) 0.5f else if (c.luminance() > 0.25f) 0.25f else 0.08f)

/**
 * The ink of text on a Sports card: light on a resting card, dark on a highlighted (white) one.
 * Cards that turn white provide it; primitives inside them ([TeamBand], [StatusColumn]…) read it.
 */
internal val LocalSportsInk = androidx.compose.runtime.compositionLocalOf { com.jio.franklin.ui.theme.DefaultFranklinColors.onSurface }

/** The ink for a card that turns white when [focused]. */
@Composable
internal fun sportsInk(focused: Boolean): Color =
    if (focused) FranklinTheme.colors.onPrimary else FranklinTheme.colors.onSurface

/**
 * The card frame (Paper "Sports · 02"): a flat token fill in [shape], no border. Highlighted: the
 * white focus fill when the card inverts its text ([whiteFocus], with [LocalSportsInk]), else a
 * lighter grey; never a ring, never a scale. Playing in the window (or a big event): lighter grey.
 */
@Composable
internal fun Modifier.sportsFrame(
    focused: Boolean,
    playing: Boolean = false,
    @Suppress("UNUSED_PARAMETER") accent: Color = Color.Unspecified,
    radius: Dp = com.jio.franklin.ui.theme.FranklinShapes.MediaCardRadius,
    background: Color = SportsLook.Card,
    clipContent: Boolean = true,
    whiteFocus: Boolean = false,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(radius)
): Modifier {
    val colors = FranklinTheme.colors
    val fill = when {
        focused && whiteFocus -> colors.primary
        focused -> colors.surfaceContainerHighest
        playing -> colors.surfaceContainerHigh
        else -> background
    }
    // The schedule row insets its children: only its background needs the rounded corners.
    return if (clipContent) clip(shape).background(fill) else background(fill, shape)
}

// ------------------------------------------------------------------ logos and marks

/**
 * The league's logo in the card's left column (from ESPN), or its short name on its colour. Sports
 * found only in the guide (darts, wrestling…) show the sport's symbol.
 */
@Composable
internal fun LeagueMark(league: League?, size: Dp) {
    val logo = league?.let { SportsFeeds.leagueLogos[it.id] }
    when {
        logo != null -> SportsLogoImage(logo, size, league?.name)
        // A wrestling promotion without an approved logo (AEW, TNA): its name in its colour,
        // lettering only (like the NXT tile), rather than the sport's symbol.
        league != null && league.sport == Sport.WRESTLING && league.short.length <= 4 -> Box(
            Modifier.size(size).clip(RoundedCornerShape(size * 0.22f)).background(leagueColor(league))
                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(size * 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            LiveText(league.short.take(4), color = Color.White, size = (size.value * (if (league.short.length > 3) 0.24f else 0.3f)).coerceAtLeast(6f).sp, weight = FontWeight.Black)
        }
        league == null || league.guideOnly -> Box(
            Modifier.size(size).clip(RoundedCornerShape(size * 0.25f)).background(Color.White.copy(alpha = 0.06f)),
            contentAlignment = Alignment.Center
        ) { LiveText((league?.sport ?: Sport.OTHER).icon, size = (size.value * 0.55f).sp) }
        else -> Box(
            Modifier.size(width = size, height = size * 1.1f).clip(RoundedCornerShape(size * 0.2f)).background(leagueColor(league)),
            contentAlignment = Alignment.Center
        ) {
            LiveText(league.short, color = Color.White, size = (size.value * 0.26f).coerceAtLeast(7f).sp, weight = FontWeight.Black, maxLines = 2)
        }
    }
}

/**
 * The mark in a card's league column: the league's logo, except for shows with their own
 * branding inside a league (NXT inside WWE): that show's own logo from TheSportsDB when the
 * schedule file has one, else an "NXT" tile in its gold on black (lettering, not a logo image).
 */
@Composable
internal fun EventMark(ev: SportsEvent, league: League?, size: Dp) {
    if (league == null || league.sport != Sport.WRESTLING) { LeagueMark(league, size); return }
    val brand = remember(ev.title, league.id) { SportsFeeds.brandLogo(league.id, ev.title) }
    if (brand != null) {
        AsyncImage(model = brand, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(size))
        return
    }
    if (SportsCatalog.hasWord(SportsCatalog.norm(ev.title), "nxt")) {
        Box(
            Modifier.size(size).clip(RoundedCornerShape(size * 0.22f)).background(Color(0xFF111111))
                .border(1.dp, Color(0xFFF2D06B).copy(alpha = 0.6f), RoundedCornerShape(size * 0.22f)),
            contentAlignment = Alignment.Center
        ) { LiveText("NXT", color = Color(0xFFF2D06B), size = (size.value * 0.3f).sp, weight = FontWeight.Black) }
        return
    }
    LeagueMark(league, size)
}

/** A team's logo as it is (no disc), on a faint light spot so dark logos still show; its short name when there's no logo. */
@Composable
internal fun TeamLogo(team: TeamInfo?, size: Dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (team?.logo != null) {
            Box(
                Modifier.size(size * 0.86f)
                    .background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent)), CircleShape)
            )
            SportsLogoImage(team.logo, size, null)
        } else {
            val c = teamColor(team)
            Box(
                Modifier.size(size * 0.86f).clip(CircleShape).background(c).border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                LiveText(
                    (team?.abbr?.ifBlank { null } ?: team?.name?.take(3) ?: "?").uppercase().take(4),
                    color = if (c.luminance() > 0.55f) SportsLook.Ink else Color.White,
                    size = (size.value * 0.26f).sp, weight = FontWeight.Black
                )
            }
        }
    }
}

/** A small rounded label: LIVE, PLAYING, FINAL, a start time… */
@Composable
internal fun SportsBadge(text: String, background: Color, color: Color, modifier: Modifier = Modifier) {
    // The design-system badge (Paper: "Live" with its dot, "Final", "Showing it"), in sentence case.
    val plain = text.removePrefix("●").removePrefix("▶").trim()
    val live = plain.equals("LIVE", true) || plain.equals("REC", true) || background == SportsLook.Live || color == SportsLook.Live
    com.jio.franklin.ui.components.FranklinBadge(
        sentenceCase(plain),
        modifier = modifier,
        tone = if (live) com.jio.franklin.ui.components.FranklinBadgeTone.Live else com.jio.franklin.ui.components.FranklinBadgeTone.Neutral
    )
}

/** "LIVE NOW" -> "Live now" (Paper writes headings and badges in sentence case); short codes like "HT" stay. */
internal fun sentenceCase(s: String): String =
    if (s.length <= 3 || s.any { it.isLowerCase() }) s else s.lowercase().replaceFirstChar { it.titlecase() }

/**
 * PLAYING: an outline in the theme's colour, so it never reads as the solid red LIVE pill.
 * Same height as the other badges (the border takes the place of some padding).
 */
@Composable
internal fun PlayingBadge(@Suppress("UNUSED_PARAMETER") color: Color = NuvioTheme.colors.Secondary, text: String = "▶ PLAYING", modifier: Modifier = Modifier) {
    com.jio.franklin.ui.components.FranklinBadge(
        sentenceCase(text.removePrefix("▶").trim()),
        modifier = modifier,
        tone = com.jio.franklin.ui.components.FranklinBadgeTone.Accent
    )
}

/**
 * The game the playing channel is for, out of [events]: the one picked to watch, or (started some
 * other way) the one on that channel that's live, else the nearest in time. One channel often
 * carries several games, and only one of them should say PLAYING.
 */
internal fun playingEventId(
    playingKey: String?,
    events: List<SportsEvent>,
    matches: Map<String, List<ChannelMatch>>,
    now: Long
): String? {
    if (playingKey == null) return null
    SportsLaunch.pickedGame(playingKey)?.let { return it }
    return events.asSequence()
        .filter { e -> matches[e.id]?.any { it.channel.key == playingKey } == true }
        .minWithOrNull(compareBy<SportsEvent>(
            { if (it.state == GameState.LIVE) 0 else if (it.state == GameState.PRE) 1 else 2 },
            { kotlin.math.abs(it.startMs - now) }
        ))?.id
}

/** A team crest with an optional compact amber star badge pinned to the bottom-right corner (Paper FHN-0). */
@Composable
internal fun TeamCrestWithStar(
    team: TeamInfo?,
    size: Dp,
    followed: Boolean,
    cutoutColor: Color = FranklinTheme.colors.surfaceContainerLow,
    modifier: Modifier = Modifier
) {
    val colors = FranklinTheme.colors
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        TeamLogo(team, size)
        if (followed) {
            val badgeSize = (size.value * 0.42f).coerceIn(12f, 18f).dp
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(badgeSize)
                    .clip(CircleShape)
                    .background(colors.warningSurface)
                    .border(1.5.dp, cutoutColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                androidx.tv.material3.Text(
                    "★",
                    color = colors.warning,
                    fontSize = (badgeSize.value * 0.62f).sp,
                    lineHeight = (badgeSize.value * 0.68f).sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

/** Picks the winning side using ESPN's explicit `side.winner` first, then numeric comparison. */
internal fun winningSideOf(sides: List<Side>): Side? {
    if (sides.size != 2) return null
    sides.firstOrNull { it.winner }?.let { return it }
    val a = sides[0].score?.substringBefore("/")?.trim()?.toDoubleOrNull()
    val b = sides[1].score?.substringBefore("/")?.trim()?.toDoubleOrNull()
    return when {
        a != null && b != null && a > b -> sides[0]
        a != null && b != null && b > a -> sides[1]
        else -> null
    }
}

/** Splits a finished result status like "Nepal won by 64 runs" into (highlightPrefix, rest). */
internal fun splitWinnerPhrase(text: String?): Pair<String?, String?> {
    val s = text?.trim()?.takeIf { it.isNotBlank() } ?: return null to null
    val m = Regex("""^(.+?\bwon)\b(.*)$""", RegexOption.IGNORE_CASE).matchEntire(s)
    return if (m != null) m.groupValues[1].trim() to m.groupValues[2] else null to s
}

/** A score that flashes briefly when the same game or team's score changes. */
@Composable
internal fun ScoreLabel(eventId: String, score: String, dim: Boolean, size: TextUnit, teamId: String? = null) {
    var last by remember(eventId, teamId) { mutableStateOf(score) }
    var flash by remember(eventId, teamId) { mutableStateOf(false) }
    LaunchedEffect(eventId, teamId, score) {
        if (score != last) {
            last = score
            flash = true
            delay(2_500)
            flash = false
        }
    }
    val shape = RoundedCornerShape(6.dp)
    val ink = LocalSportsInk.current
    androidx.tv.material3.Text(
        text = score,
        style = FranklinTheme.typography.monoValue.merge(SportsLook.ScoreStyle),
        fontSize = size,
        color = if (dim && !flash) ink.copy(alpha = 0.5f) else ink,
        maxLines = 1,
        modifier = if (flash) Modifier.clip(shape).background(SportsLook.Flash.copy(alpha = 0.28f)).padding(horizontal = 5.dp)
        else Modifier.padding(horizontal = 5.dp)
    )
}

// ------------------------------------------------------------------ team bands and status

/** Identifies the team with possession or at bat. */
@Composable
internal fun OffensiveMarker(sport: Sport?, side: Side, size: TextUnit) {
    val label = when (sport) {
        Sport.AMERICAN_FOOTBALL -> "${side.team.name} has possession"
        Sport.BASEBALL, Sport.CRICKET -> "${side.team.name} batting"
        else -> return
    }
    LiveText(sport.icon, size = size, modifier = Modifier.padding(horizontal = 3.dp)
        .clearAndSetSemantics { contentDescription = label })
}

@Composable
internal fun HeroTeamName(side: Side, sport: Sport, live: Boolean, hideScores: Boolean, align: Alignment.Horizontal, modifier: Modifier = Modifier) {
    val ink = LocalSportsInk.current
    Column(modifier, horizontalAlignment = align) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiveText(side.rankedName(), modifier = Modifier.weight(1f, fill = false), color = ink, size = 19.sp, weight = FontWeight.Black)
            if (side.onOffense && live && !hideScores) OffensiveMarker(sport, side, 19.sp)
        }
        if (sport == Sport.AMERICAN_FOOTBALL && !hideScores) {
            side.record?.let { LiveText(it, color = ink.copy(alpha = 0.75f), size = 11.sp) }
        }
    }
}

/** One team on its own band in its colour: logo, name (★ when followed), record, and the score. */
@Composable
internal fun TeamBand(
    eventId: String,
    side: Side,
    showScore: Boolean,
    dim: Boolean,
    followed: Boolean,
    modifier: Modifier = Modifier,
    logo: Dp = 30.dp,
    name: TextUnit = 13.sp,
    score: TextUnit = 22.sp,
    extra: String? = side.record,
    offenseSport: Sport? = null,
    inlineRecord: Boolean = false,
    /** Before the game: this team's place, form and chances, where the score goes later. */
    trailing: (@Composable () -> Unit)? = null
) {
    // Team colour only in the logo (Paper "Sports · 02"): the card stays one clean fill.
    val ink = LocalSportsInk.current
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TeamLogo(side.team, logo)
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiveText(side.rankedName(), modifier = Modifier.weight(1f, fill = false), color = if (dim) ink.copy(alpha = 0.62f) else ink, size = name, weight = if (dim) FontWeight.Medium else FontWeight.SemiBold)
                if (followed) LiveText(" ★", color = FranklinTheme.colors.warning, size = name * 0.8f)
                if (inlineRecord) side.record?.let { LiveText("  $it", color = ink.copy(alpha = 0.62f), size = name * 0.82f) }
            }
            extra?.takeIf { it.isNotBlank() }?.let { LiveText(it, color = ink.copy(alpha = 0.6f), size = name * 0.68f) }
        }
        if (side.onOffense) OffensiveMarker(offenseSport, side, name)
        if (showScore) ScoreLabel(eventId, side.score.orEmpty(), dim, score, teamId = side.team.id)
        else trailing?.invoke()
    }
}

/** The badge for a game's state: PLAYING (in the window), LIVE, FINAL, postponed or its start time. */
@Composable
internal fun StateBadge(ev: SportsEvent, playing: Boolean, use24h: Boolean) {
    val ink = LocalSportsInk.current
    when {
        playing -> PlayingBadge()
        ev.state == GameState.LIVE -> SportsBadge("● LIVE", SportsLook.Live, Color.White)
        ev.state == GameState.POST -> SportsBadge("FINAL", ink.copy(alpha = 0.12f), ink)
        ev.state == GameState.OFF -> SportsBadge((ev.status ?: "POSTPONED").uppercase(), Color(0x33FF8A80), Color(0xFFFF8A80))
        // Set to record: the start time, and REC under it.
        isRecording(ev) -> Column(horizontalAlignment = Alignment.End) {
            SportsBadge(startLabel(ev, use24h), ink.copy(alpha = 0.10f), ink)
            Spacer(Modifier.height(3.dp))
            RecBadge()
        }
        else -> SportsBadge(startLabel(ev, use24h), ink.copy(alpha = 0.10f), ink)
    }
}

/** A thin red bar: how far through the game is. */
@Composable
internal fun GameProgress(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(LocalSportsInk.current.copy(alpha = 0.14f))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(SportsLook.Live))
    }
}

/** The status column on the right of a game card: badge, clock, the down and distance, the bar. */
@Composable
internal fun StatusColumn(ev: SportsEvent, playing: Boolean, now: Long, use24h: Boolean, hideScores: Boolean, modifier: Modifier = Modifier) {
    val ink = LocalSportsInk.current
    val divider = ink.copy(alpha = 0.12f)
    Column(
        modifier
            .fillMaxHeight()
            .drawBehind { drawRect(divider, size = Size(1.dp.toPx(), size.height)) }
            .padding(start = 11.dp, end = 20.dp),
        verticalArrangement = Arrangement.Center
    ) {
        StateBadge(ev, playing, use24h)
        Spacer(Modifier.height(4.dp))
        val clockText = when (ev.state) {
            GameState.LIVE -> cornerStatus(ev, use24h, hideScores)
            GameState.POST -> ev.status?.takeIf { it != "Final" && it != "FT" } ?: if (ev.hasTime) formatClock(ev.startMs, use24h) else ""
            GameState.PRE -> (if (ev.hasTime && ev.startMs - now < 6 * 3_600_000L) untilLabel(ev.startMs, now, Long.MAX_VALUE) else "").ifBlank { ev.note.orEmpty() }
            GameState.OFF -> ""
        }
        if (clockText.isNotBlank()) LiveText(clockText, color = ink, size = 12.sp, weight = FontWeight.Bold)
        ev.situation?.takeIf { ev.state == GameState.LIVE && !hideScores }?.let {
            LiveText(it.substringAfter(" · ", it), color = ink.copy(alpha = 0.7f), size = 9.sp, maxLines = 1)
        }
        if (ev.state == GameState.LIVE) {
            Spacer(Modifier.height(6.dp))
            GameProgress(progressOf(ev, now))
        }
    }
}

// ------------------------------------------------------------------ the game card

/**
 * A game: the league logo on the left, each team on its own band with its score, the status
 * column on the right. Events without two teams (a race, a fight card, wrestling) get one band
 * with the sport's symbol and the event's name.
 */
/** A game card got the highlight (the Sports page looks for a finished game's replays ahead of time). */
internal object GameFocus {
    @Volatile var onGame: ((SportsEvent) -> Unit)? = null
    @Volatile var onFocusChanged: ((Any, SportsEvent, Boolean) -> Unit)? = null

    fun changed(owner: Any, event: SportsEvent, focused: Boolean) {
        if (focused) onGame?.invoke(event)
        onFocusChanged?.invoke(owner, event, focused)
    }
}

/** A late blur from another card, including another copy of the same event, cannot clear focus. */
internal class GameCardFocus {
    private var owner: Any? = null
    private var eventId: String? = null

    fun update(card: Any, id: String, focused: Boolean): String? {
        if (focused) { owner = card; eventId = id }
        else if (owner === card) { owner = null; eventId = null }
        return eventId
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GameCard(
    ev: SportsEvent,
    follows: SportsFollows,
    now: Long,
    use24h: Boolean,
    hideScores: Boolean,
    playing: Boolean,
    modifier: Modifier = Modifier,
    /** Its place in a group of cards (outer corners 20dp, inner 6dp). */
    shape: androidx.compose.ui.graphics.Shape = SportsLook.Shape,
    channelCount: Int = 0,
    dateTag: String? = null,
    resultBadge: Char? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val focusOwner = remember(ev.id) { Any() }
    androidx.compose.runtime.DisposableEffect(focusOwner) {
        onDispose { GameFocus.changed(focusOwner, ev, false) }
    }
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val league = SportsCatalog.league(ev.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val sides = ev.ordered(sport)
    val ink = sportsInk(focused)
    val dim = if (focused) ink.copy(alpha = 0.72f) else colors.onSurfaceVariant
    val muted = if (focused) ink.copy(alpha = 0.52f) else colors.onSurfaceMuted
    val isLive = ev.state == GameState.LIVE
    val isPost = ev.state == GameState.POST
    val isOff = ev.state == GameState.OFF
    val showScore = ev.hasScore && !hideScores && !isOff
    val winner = if (showScore && isPost) winningSideOf(sides) else null

    androidx.compose.runtime.CompositionLocalProvider(LocalSportsInk provides ink) {
        Column(
            modifier
                .fillMaxWidth()
                .sportsFrame(focused, playing, whiteFocus = true, shape = shape)
                .onFocusChanged { focused = it.isFocused; GameFocus.changed(focusOwner, ev, it.isFocused) }
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                    onLongClick = onLongClick
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Top meta row (16dp): state badge + league on left, format/date/channels on right.
                Row(
                    Modifier.fillMaxWidth().height(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        when {
                            playing -> Box(
                                Modifier.height(16.dp).clip(RoundedCornerShape(8.dp))
                                    .background(if (focused) Color(0xFF191A1E).copy(alpha = 0.14f) else colors.surfaceContainerHigh)
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                androidx.tv.material3.Text(
                                    "Playing",
                                    style = type.caption.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold),
                                    color = ink, maxLines = 1
                                )
                            }
                            isLive -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(colors.error))
                                androidx.tv.material3.Text(
                                    "Live",
                                    style = type.caption.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold),
                                    color = ink, maxLines = 1
                                )
                                cornerStatus(ev, use24h, hideScores).takeIf { it.isNotBlank() && !it.equals("Live", true) }?.let { clk ->
                                    androidx.tv.material3.Text("·", color = muted, fontSize = 10.sp, maxLines = 1)
                                    androidx.tv.material3.Text(
                                        clk.uppercase(),
                                        style = type.monoTag.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold),
                                        color = dim, maxLines = 1
                                    )
                                }
                            }
                            isOff -> Box(
                                Modifier.height(16.dp).clip(RoundedCornerShape(8.dp))
                                    .background(if (focused) colors.warning.copy(alpha = 0.22f) else colors.warningSurface)
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                androidx.tv.material3.Text(
                                    sentenceCase(ev.status ?: "Postponed"),
                                    style = type.caption.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold),
                                    color = if (focused) Color(0xFF78350F) else colors.warning, maxLines = 1
                                )
                            }
                            else -> Box(
                                Modifier.height(16.dp).clip(RoundedCornerShape(8.dp))
                                    .background(if (focused) Color(0xFF191A1E).copy(alpha = 0.14f) else colors.surfaceContainerHigh)
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                androidx.tv.material3.Text(
                                    "Final",
                                    style = type.caption.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold),
                                    color = ink, maxLines = 1
                                )
                            }
                        }
                        androidx.tv.material3.Text(
                            league?.name ?: "",
                            style = type.caption.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
                            color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isLive && channelCount > 0) {
                            Row(
                                Modifier
                                    .height(16.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (focused) Color(0x2216A34A) else Color.Transparent)
                                    .padding(horizontal = if (focused) 8.dp else 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(if (focused) Color(0xFF15803D) else colors.success))
                                androidx.tv.material3.Text(
                                    if (channelCount == 1) "1 channel" else "$channelCount channels",
                                    style = type.caption.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold),
                                    color = if (focused) Color(0xFF14532D) else dim, maxLines = 1
                                )
                            }
                        } else if (dateTag != null) {
                            androidx.tv.material3.Text(
                                dateTag.uppercase(),
                                style = type.monoTag.copy(fontSize = 10.sp, lineHeight = 12.sp),
                                color = muted, maxLines = 1
                            )
                        } else if (isPost && !ev.note.isNullOrBlank()) {
                            androidx.tv.material3.Text(
                                ev.note,
                                style = type.caption.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium),
                                color = dim, maxLines = 1
                            )
                        }
                        if (resultBadge != null) {
                            val (bg, fg) = when (resultBadge) {
                                'W' -> Color(0x2222C55E) to (if (focused) Color(0xFF15803D) else colors.success)
                                'L' -> Color(0x22E04848) to (if (focused) Color(0xFFB91C1C) else colors.error)
                                else -> colors.surfaceContainerHigh to dim
                            }
                            Box(
                                Modifier.size(16.dp).clip(RoundedCornerShape(4.dp)).background(bg),
                                contentAlignment = Alignment.Center
                            ) {
                                androidx.tv.material3.Text(
                                    resultBadge.toString(),
                                    style = type.monoTag.copy(fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold),
                                    color = fg, maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Team rows (6dp gap between teams; cricket overs parsed beside score; side.winner bright).
                if (sides.size == 2) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        sides.forEach { side ->
                            val isLoser = isPost && showScore && winner != null && side != winner
                            val rowInk = if (isLoser) dim else ink
                            val followed = follows.followsTeam(ev.leagueId, side.team.id)
                            val (scoreMain, oversSub) = if (showScore && sport == Sport.CRICKET) {
                                parseCricketScore(side.score)
                            } else (side.score.orEmpty() to null)
                            Row(
                                Modifier.fillMaxWidth().height(20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TeamLogo(side.team, 20.dp)
                                Row(
                                    Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    androidx.tv.material3.Text(
                                        side.rankedName(),
                                        style = type.body.copy(
                                            fontSize = 14.sp, lineHeight = 18.sp,
                                            fontWeight = if (isLoser) FontWeight.Medium else FontWeight.SemiBold
                                        ),
                                        color = rowInk, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (followed) {
                                        androidx.tv.material3.Text(
                                            "★", color = if (focused) Color(0xFFB45309) else colors.warning,
                                            fontSize = 10.sp, maxLines = 1
                                        )
                                    }
                                    if (side.onOffense && isLive && !hideScores && sport == Sport.CRICKET) {
                                        Box(Modifier.size(5.dp).clip(CircleShape).background(colors.error))
                                    }
                                }
                                if (showScore && scoreMain.isNotBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (oversSub != null) {
                                            androidx.tv.material3.Text(
                                                oversSub,
                                                style = type.monoTag.copy(fontSize = 9.5.sp, lineHeight = 12.sp),
                                                color = muted, maxLines = 1
                                            )
                                        }
                                        androidx.tv.material3.Text(
                                            scoreMain,
                                            style = type.monoValue.copy(
                                                fontSize = 14.sp, lineHeight = 18.sp,
                                                fontWeight = if (isLoser) FontWeight.SemiBold else FontWeight.Bold
                                            ),
                                            color = rowInk, maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val look = eventLook(ev, league)
                    androidx.tv.material3.Text(
                        look.headline,
                        style = type.body.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                        color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Footer line: white winner highlight on Finished, live progress or subtitle on Live.
            val footerStatus = when {
                isPost && !hideScores -> ev.status?.takeIf { !it.equals("Final", true) && !it.equals("FT", true) }
                isLive && !hideScores -> ev.situation ?: ev.status?.takeIf { it.length > 10 }
                else -> null
            }
            val footerText = listOfNotNull(footerStatus, ev.subtitle).distinct().joinToString(" · ")
            if (footerText.isNotBlank()) {
                val (winPrefix, rest) = if (isPost && !hideScores) splitWinnerPhrase(footerText) else (null to footerText)
                if (winPrefix != null) {
                    androidx.tv.material3.Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = ink, fontWeight = FontWeight.Medium))
                            append(winPrefix)
                            pop()
                            append(rest.orEmpty())
                        },
                        style = type.caption.copy(fontSize = 11.sp, lineHeight = 14.sp),
                        color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                } else {
                    androidx.tv.material3.Text(
                        footerText,
                        style = type.caption.copy(fontSize = 11.sp, lineHeight = 14.sp),
                        color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            } else if (isLive) {
                GameProgress(progressOf(ev, now))
            }
        }
    }
}

/** How an event without two teams is shown: its headline, colour, label and whether it's a big event. */
internal class EventLook(val headline: String, val color: Color, val text: Color, val label: String?, val premium: Boolean)



/**
 * Wrestling shows in their own colours (just colours, no logos): Raw red, SmackDown blue, NXT
 * gold on black, AEW gold, TNA blue. Big events (WrestleMania, All In…) get the gold Premium Live
 * Event label. Other sports' events (a race, a fight card) use the league's colour and name.
 */
internal fun eventLook(ev: SportsEvent, league: League?): EventLook {
    val sport = league?.sport ?: Sport.OTHER
    val t = SportsCatalog.norm(ev.title)
    fun has(w: String) = SportsCatalog.hasWord(t, w)
    if (sport == Sport.WRESTLING) {
        // "WWE Friday Night SmackDown" -> "Friday Night SmackDown": the promotion is in the logo column.
        val headline = wrestlingHeadline(ev.title)
        // Not for looks back ("Greatest Moments - WrestleMania in the 80s").
        val premium = SportsCatalog.PREMIUM_EVENTS.any { has(SportsCatalog.norm(it).trim()) } &&
            SportsCatalog.WRESTLING_NOT_LIVE.none { has(SportsCatalog.norm(it).trim()) }
        val (color, text) = when {
            premium -> Color(0xFF5A1478) to Color.White
            has("smackdown") -> Color(0xFF0052CC) to Color.White
            has("raw") -> Color(0xFFC8102E) to Color.White
            has("nxt") -> Color(0xFF282828) to Color(0xFFF2D06B)
            has("dynamite") || has("aew") || league?.id == "guide/aew" -> Color(0xFF96732B) to Color.White
            has("collision") -> Color(0xFF6B2D8F) to Color.White
            has("tna") || has("impact") -> Color(0xFF1E5AC8) to Color.White
            else -> leagueColor(league) to Color.White
        }
        return EventLook(headline, color, text, if (premium) "★ PREMIUM LIVE EVENT" else "WEEKLY SHOW", premium)
    }
    return EventLook(ev.title, leagueColor(league), Color.White, league?.name?.uppercase(), false)
}

/**
 * The band of an event without two teams: a small label (WEEKLY SHOW, ★ PREMIUM LIVE EVENT, the
 * league), the event's name big in its colour, and where it is. The same height as a game's two
 * team bands, so cards always line up.
 */
@Composable
internal fun EventBand(ev: SportsEvent, league: League?, sport: Sport, modifier: Modifier = Modifier, big: Boolean = false, scroll: Boolean = big) {
    val look = eventLook(ev, league)
    // One clean fill (the card's); the event's colour stays in its mark and label.
    val ink = LocalSportsInk.current
    val onWhite = ink.luminance() < 0.5f
    Row(
        modifier.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (sport != Sport.WRESTLING) {
            Box(
                Modifier.size(if (big) 44.dp else 30.dp).clip(RoundedCornerShape(9.dp)).background(bandColor(look.color)),
                contentAlignment = Alignment.Center
            ) { LiveText(sport.icon, size = if (big) 22.sp else 15.sp) }
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            look.label?.let {
                SportsBadge(
                    it,
                    if (look.premium) FranklinTheme.colors.warning else ink.copy(alpha = 0.12f),
                    if (look.premium) SportsLook.Ink else ink
                )
                Spacer(Modifier.height(2.dp))
            }
            // A long name scrolls (on the highlighted card, and on the game page) so all of it can be read.
            // Paper type scale: headline (18) on the game page, two lines instead of a scrolling line;
            // body SemiBold on cards (scrolls when highlighted).
            if (big) LiveText(look.headline, color = if (onWhite) ink else look.text, size = 18.sp, weight = FontWeight.SemiBold, maxLines = 2, lineHeight = 24.sp)
            else LiveText(look.headline, color = if (onWhite) ink else look.text, size = 15.sp, weight = FontWeight.SemiBold, maxLines = 1, marquee = scroll)
            (ev.note ?: ev.word?.let { "Mentions $it" } ?: ev.subtitle)?.let {
                OneLine(it, ink.copy(alpha = 0.72f), if (big) 13.sp else 10.sp)
            }
        }
    }
}

/** Grey card shapes while the games load, so the page doesn't jump when they arrive. */
@Composable
internal fun PlaceholderCard(modifier: Modifier = Modifier, height: Dp = 86.dp) {
    Box(
        modifier.fillMaxWidth().height(height).clip(SportsLook.Shape)
            .background(SportsLook.Card)
    )
}

// ------------------------------------------------------------------ coming up

/**
 * A game still to come (Paper "Sports · Coming Up Card" & "All Events" & "Team Detail"):
 * R20 outer cap / R6 inner seam, P12, mono time + league, bell & channel count pill,
 * inline 20dp team crests + sans team names, and tour/matchday/venue footer line.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun UpcomingRow(
    ev: SportsEvent,
    channel: String?,
    follows: SportsFollows,
    reminded: Boolean,
    use24h: Boolean,
    playing: Boolean,
    modifier: Modifier = Modifier,
    /** Its place in a group of rows (outer corners 20dp, inner 6dp). */
    shape: androidx.compose.ui.graphics.Shape = SportsLook.Shape,
    channelCount: Int = if (channel != null) 1 else 0,
    showDate: Boolean = false,
    showFollowStar: Boolean = true,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val focusOwner = remember(ev.id) { Any() }
    androidx.compose.runtime.DisposableEffect(focusOwner) {
        onDispose { GameFocus.changed(focusOwner, ev, false) }
    }
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val league = SportsCatalog.league(ev.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val sides = ev.ordered(sport)
    val ink = sportsInk(focused)
    val dim = if (focused) ink.copy(alpha = 0.85f) else colors.onSurfaceVariant
    val muted = if (focused) ink.copy(alpha = 0.45f) else colors.onSurfaceMuted
    val isOff = ev.state == GameState.OFF

    val timeLabel = remember(ev.startMs, ev.hasTime, use24h, showDate) {
        val t = startLabel(ev, use24h).uppercase()
        if (showDate) {
            val d = java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.getDefault())
                .format(java.util.Date(ev.startMs)).uppercase()
            if (ev.hasTime) "$d · $t" else d
        } else t
    }

    androidx.compose.runtime.CompositionLocalProvider(LocalSportsInk provides ink) {
        Column(
            modifier
                .fillMaxWidth()
                .sportsFrame(focused, playing, whiteFocus = true, shape = shape)
                .onFocusChanged { focused = it.isFocused; GameFocus.changed(focusOwner, ev, it.isFocused) }
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                    onLongClick = onLongClick
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Top meta line (16dp): uppercase mono time · league on left; bell + channel pill on right.
                Row(
                    Modifier.fillMaxWidth().height(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isOff) {
                            Box(
                                Modifier.height(16.dp).clip(RoundedCornerShape(8.dp))
                                    .background(if (focused) colors.warning.copy(alpha = 0.22f) else colors.warningSurface)
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                androidx.tv.material3.Text(
                                    sentenceCase(ev.status ?: "Postponed"),
                                    style = type.caption.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold),
                                    color = if (focused) Color(0xFF78350F) else colors.warning, maxLines = 1
                                )
                            }
                        } else {
                            androidx.tv.material3.Text(
                                timeLabel,
                                style = type.monoTag.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold),
                                color = ink, maxLines = 1
                            )
                        }
                        if (!league?.name.isNullOrBlank()) {
                            androidx.tv.material3.Text("·", color = muted, fontSize = 10.sp, maxLines = 1)
                            androidx.tv.material3.Text(
                                league!!.name,
                                style = type.caption.copy(
                                    fontSize = 11.sp, lineHeight = 14.sp,
                                    fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (reminded) {
                            Box(
                                Modifier.size(width = 20.dp, height = 16.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (focused) Color(0x1F191A1E) else colors.surfaceContainerHigh),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    com.jio.franklin.ui.icons.FranklinIcons.Notifications,
                                    contentDescription = "Reminder set",
                                    tint = ink,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                        }
                        if (channelCount > 0 && !isOff) {
                            Row(
                                Modifier
                                    .height(16.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (focused) Color(0x2216A34A) else Color.Transparent)
                                    .padding(horizontal = if (focused) 8.dp else 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(if (focused) Color(0xFF15803D) else colors.success))
                                androidx.tv.material3.Text(
                                    if (channelCount == 1) (channel ?: "1 channel") else "$channelCount channels",
                                    style = type.caption.copy(
                                        fontSize = 10.sp, lineHeight = 12.sp,
                                        fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (focused) Color(0xFF14532D) else dim,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 120.dp)
                                )
                            }
                        }
                    }
                }

                // Inline Teams row (20dp crests + sans 14sp SemiBold).
                Row(
                    Modifier.fillMaxWidth().height(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (sides.size == 2) {
                        TeamLogo(sides[0].team, 20.dp)
                        Row(
                            Modifier.weight(1f, fill = false),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            androidx.tv.material3.Text(
                                sides[0].rankedName(),
                                style = type.body.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                                color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (showFollowStar && follows.followsTeam(ev.leagueId, sides[0].team.id)) {
                                androidx.tv.material3.Text(
                                    "★", color = if (focused) Color(0xFFB45309) else colors.warning,
                                    fontSize = 10.sp, maxLines = 1
                                )
                            }
                        }
                        androidx.tv.material3.Text(
                            if (sport.homeFirst) "v" else "@",
                            style = type.caption.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
                            color = muted, maxLines = 1
                        )
                        TeamLogo(sides[1].team, 20.dp)
                        Row(
                            Modifier.weight(1f, fill = false),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            androidx.tv.material3.Text(
                                sides[1].rankedName(),
                                style = type.body.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                                color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (showFollowStar && follows.followsTeam(ev.leagueId, sides[1].team.id)) {
                                androidx.tv.material3.Text(
                                    "★", color = if (focused) Color(0xFFB45309) else colors.warning,
                                    fontSize = 10.sp, maxLines = 1
                                )
                            }
                        }
                    } else {
                        EventMark(ev, league, 20.dp)
                        androidx.tv.material3.Text(
                            ev.title,
                            style = type.body.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                            color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Subtitle / Tour / Matchday / Venue footer line (1 line ellipsis, never wraps/breaks).
            val sub = listOfNotNull(ev.subtitle, ev.note?.takeIf { ev.subtitle?.contains(it, true) != true }).joinToString(" · ")
            if (sub.isNotBlank()) {
                androidx.tv.material3.Text(
                    sub,
                    style = type.caption.copy(
                        fontSize = 11.sp, lineHeight = 14.sp,
                        fontWeight = if (focused) FontWeight.Medium else FontWeight.Normal
                    ),
                    color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ------------------------------------------------------------------ the top of the page

/** A tab in a row of tabs (Tables' groups): selected lighter with an outline, white with focus. */
@Composable
internal fun DayTab(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    com.jio.franklin.ui.components.FranklinConnectedButton(
        text = text,
        position = com.jio.franklin.ui.theme.FranklinShapes.GroupPosition.Single,
        selected = selected,
        size = com.jio.franklin.ui.components.FranklinButtonSize.Compact,
        onClick = onClick,
        modifier = modifier
    )
}

/** A section's heading: "● LIVE NOW", "COMING UP", with the count on the right. */
@Composable
internal fun SectionHeader(
    title: String,
    live: Boolean = false,
    count: Int? = null,
    modifier: Modifier = Modifier,
    /** In a list that already spaces its items: 0, so the heading sits one card gap above its cards. */
    bottom: Dp = 6.dp,
    /** Beside buttons that set the row's own spacing: 0. */
    top: Dp = SportsSpace.SectionTop,
    unit: String = "GAME"
) {
    Row(modifier.fillMaxWidth().padding(top = top, bottom = bottom), verticalAlignment = Alignment.CenterVertically) {
        // Paper "Sports · 02": a 6dp live dot, the heading in sentence case, the count in mono.
        if (live) {
            com.jio.franklin.ui.components.FranklinLiveDot()
            Spacer(Modifier.width(6.dp))
        }
        androidx.tv.material3.Text(
            sentenceCase(title), style = FranklinTheme.typography.body.copy(fontWeight = FontWeight.Medium),
            color = FranklinTheme.colors.onSurface, maxLines = 1
        )
        Spacer(Modifier.weight(1f))
        count?.let {
            androidx.tv.material3.Text(
                (if (it == 1) "1 $unit" else "$it ${unit}S"), style = FranklinTheme.typography.monoTag,
                color = FranklinTheme.colors.onSurfaceMuted, maxLines = 1
            )
        }
    }
}

// ------------------------------------------------------------------ buttons, rows and pop-ups

/**
 * A button (actions on the game page, in pop-ups): a core-ui compact pill. Grey at rest, lighter
 * with an outline when on ([selected]), white with focus. [dot]: a coloured dot before the text
 * (Record's red one).
 */
@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
@Composable
internal fun SportsAction(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    dot: Color? = null,
    @Suppress("UNUSED_PARAMETER") tint: Color? = null,
    enabled: Boolean = true,
    /** Its place in a connected button group (the game page's actions); Single on its own. */
    position: com.jio.franklin.ui.theme.FranklinShapes.GroupPosition = com.jio.franklin.ui.theme.FranklinShapes.GroupPosition.Single,
    onClick: () -> Unit
) {
    if (dot == null) {
        com.jio.franklin.ui.components.FranklinConnectedButton(
            text = text,
            position = position,
            selected = selected,
            enabled = enabled,
            size = com.jio.franklin.ui.components.FranklinButtonSize.Compact,
            onClick = onClick,
            modifier = modifier
        )
        return
    }
    val colors = FranklinTheme.colors
    var focused by remember { mutableStateOf(false) }
    androidx.tv.material3.Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .height(com.jio.franklin.ui.components.FranklinButtonSize.Compact.height)
            .onFocusChanged { focused = it.isFocused },
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(
            com.jio.franklin.ui.theme.FranklinShapes.connectedButton(position, com.jio.franklin.ui.components.FranklinButtonSize.Compact.height)
        ),
        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
            containerColor = if (selected) colors.surfaceContainerHighest else colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary
        ),
        border = androidx.tv.material3.ClickableSurfaceDefaults.border(
            border = if (selected) androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(1.dp, colors.outlineStrong)) else androidx.tv.material3.Border.None,
            focusedBorder = androidx.tv.material3.Border.None
        ),
        scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Row(Modifier.fillMaxHeight().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(7.dp))
            androidx.tv.material3.Text(text, style = FranklinTheme.typography.buttonCompact, maxLines = 1)
        }
    }
}

/** A line in a Sports pop-up: white when highlighted, like the cards. */
@Composable
internal fun SportsMenuRow(
    label: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    /** A small button at the end of the line, reached with Right (for example "Turn all off"). */
    action: String? = null,
    onAction: () -> Unit = {},
    onClick: () -> Unit
) {
    if (action == null) {
        SportsMenuLine(label, modifier.fillMaxWidth(), detail, onClick)
        return
    }
    // The line and its button are two separate things to highlight (Right goes from one to the other).
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SportsMenuLine(label, modifier.weight(1f), detail, onClick)
        Spacer(Modifier.width(10.dp))
        SportsAction(action, onClick = onAction)
    }
}

@Composable
private fun SportsMenuLine(label: String, modifier: Modifier, detail: String?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .clip(SportsLook.SmallShape)
            .background(if (focused) FranklinTheme.colors.primary else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val ink = sportsInk(focused)
        LiveText(label, color = ink, size = 14.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
        detail?.let { LiveText(it, color = if (focused) ink.copy(alpha = 0.7f) else SportsLook.Dim, size = 12.sp) }
    }
}

/**
 * A Sports pop-up: the same dark card and border as the game cards, with an optional band at
 * the top (the game, in its teams' colours). A long press that opened it can't also press the
 * first item (the rest of that press is swallowed), like Live TV's pop-ups.
 */
@Composable
internal fun SportsDialog(
    onDismiss: () -> Unit,
    width: Dp = 520.dp,
    header: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    var sawKeyDown by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .onPreviewKeyEvent { e ->
                    when (e.type) {
                        KeyEventType.KeyDown -> if (!sawKeyDown && e.nativeKeyEvent.repeatCount > 0) true else { sawKeyDown = true; false }
                        KeyEventType.KeyUp -> !sawKeyDown
                        else -> false
                    }
                }
                .widthIn(min = 320.dp, max = width)
                .heightIn(max = 620.dp)
                .clip(com.jio.franklin.ui.theme.FranklinShapes.Dialog)
                .background(FranklinTheme.colors.surfaceContainer)
        ) {
            header?.invoke()
            Column(Modifier.padding(18.dp)) { content() }
        }
    }
}

/** The top of a pop-up about a game: the two teams on their bands, or the event's band. */
@Composable
internal fun GameHeaderBands(ev: SportsEvent, hideScores: Boolean) {
    val league = SportsCatalog.league(ev.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val sides = ev.ordered(sport)
    if (sides.size == 2) {
        val showScore = ev.hasScore && !hideScores
        val lead = if (showScore) sides.maxByOrNull { it.score?.toDoubleOrNull() ?: 0.0 } else null
        val tied = showScore && sides[0].score == sides[1].score
        Column(Modifier.fillMaxWidth()) {
            sides.forEach { s ->
                TeamBand(ev.id, s, showScore, showScore && !tied && s != lead, followed = false, modifier = Modifier.height(46.dp), logo = 32.dp, name = 15.sp, score = 22.sp,
                    offenseSport = sport.takeIf { ev.state == GameState.LIVE && !hideScores })
            }
        }
    } else {
        EventBand(ev, league, sport, Modifier.fillMaxWidth().height(64.dp))
    }
}

/**
 * A channel on the game page, in one compact row: logo; the channel's name (tags like "UK:" taken
 * off) with PLAYING / MAYBE / BEST beside it; what its guide says (or, when the stream check found
 * a problem, that). On the right the picture quality as small badges (4K / FHD / HD / SD, plus the
 * frame rate when it's 50 or 60: solid when measured, dashed when only guessed) and, under them in
 * small text, the name's tags and the playlist it comes from. The show's progress runs along the bottom.
 */
@Composable
internal fun SportsChannelRow(
    m: ChannelMatch,
    finished: Boolean,
    playing: Boolean,
    now: Long,
    modifier: Modifier = Modifier,
    /** The event's start: a channel airing it at another time shows its own time. */
    eventStartMs: Long? = null,
    use24h: Boolean = false,
    /** The same channel's other copies folded into this row (ESPN HD, ESPN SD): kept as backups. */
    copies: List<ChannelMatch> = emptyList(),
    /** What the channel's guide says (on now, later, something else on): a coloured line of its own. */
    guide: GuideLine? = null,
    /** Observed stream health for this exact source; copies never inherit the leading result. */
    probe: SportsProbeResult? = null,
    showProbe: Boolean = false,
    /** A reordered, keyed row keeps its focus and scrolls with its channel rather than its old slot. */
    probePosition: Int? = null,
    /** The best picture of this game's channels: a small BEST beside the name. */
    best: Boolean = false,
    /** Picked, waiting for the channel check to let go of the provider: shows STARTING. */
    starting: Boolean = false,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(showProbe, probePosition, focused) {
        if (showProbe && probePosition != null && focused) {
            androidx.compose.runtime.withFrameNanos { }
            bringIntoView.bringIntoView()
        }
    }
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val ink = sportsInk(focused)
    val sub = if (focused) ink.copy(alpha = 0.72f) else colors.onSurfaceVariant
    val withGuide = guide != null && !finished
    val (tags, name) = remember(m.channel.name) { ChannelNameTags.split(m.channel.name) }
    val check = probe.takeIf { showProbe }
    // Problems and account holds replace the guide line. Working checks need no extra line.
    val problem = check != null && check.status in PROBLEMS
    val down = check?.status == com.nuvio.tv.livetv.sports.probe.SportsProbeStatus.UNAVAILABLE
    androidx.compose.runtime.CompositionLocalProvider(LocalSportsInk provides ink) {
    Box(
        modifier
            .bringIntoViewRequester(bringIntoView)
            .fillMaxWidth()
            .height(54.dp)
            .sportsFrame(focused, playing, radius = 14.dp, whiteFocus = true)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 12.dp).graphicsLayer { alpha = if (down && !focused) 0.58f else 1f },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(width = 44.dp, height = 30.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (focused) Color(0x14191A1E) else colors.surfaceContainer),
                contentAlignment = Alignment.Center
            ) { ChannelLogo(m.channel.logo, backup = m.channel.logoBackup, size = 24.dp) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    androidx.tv.material3.Text(
                        name,
                        modifier = Modifier.weight(1f, fill = false),
                        color = ink, style = type.body.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    when {
                        starting && !playing -> Box(
                            Modifier.clip(RoundedCornerShape(6.dp))
                                .background(if (focused) Color(0x1F191A1E) else colors.surfaceContainerHigh)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            androidx.tv.material3.Text("Starting…", color = ink, style = type.caption.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
                        }
                        playing -> Box(
                            Modifier.clip(RoundedCornerShape(6.dp))
                                .background(if (focused) Color(0x2216A34A) else Color(0x2222C55E))
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            androidx.tv.material3.Text("Playing", color = if (focused) Color(0xFF14532D) else colors.success, style = type.caption.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
                        }
                        !m.sure -> Box(
                            Modifier.clip(RoundedCornerShape(6.dp))
                                .background(if (focused) Color(0x14191A1E) else colors.surfaceContainerHigh)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            androidx.tv.material3.Text("Maybe", color = sub, style = type.caption.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                        }
                        else -> Unit
                    }
                    if (best && !down) {
                        Box(
                            Modifier.clip(RoundedCornerShape(6.dp))
                                .background(if (focused) Color(0x22B45309) else colors.warningSurface)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            androidx.tv.material3.Text(
                                "BEST",
                                color = if (focused) Color(0xFF78350F) else colors.warning,
                                style = type.monoTag.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                maxLines = 1
                            )
                        }
                    }
                }
                val line = when {
                    focused && !m.sure -> "Guess: ${m.how}"
                    finished -> if (m.catchup) "Replay from the start" else "No replay on this channel"
                    else -> m.program?.title?.takeIf { it != m.channel.name } ?: m.channel.group
                }.let { base ->
                    val p = m.program
                    if (p != null && eventStartMs != null && kotlin.math.abs(p.startMs - eventStartMs) > 20 * 60_000L)
                        "Airs ${com.nuvio.tv.livetv.ui.formatClock(p.startMs, use24h)} · $base" else base
                }
                when {
                    problem || check?.waitingForAccount == true -> SportsProbeStatusLine(check, now)
                    withGuide && guide != null -> {
                        val detail = if (focused && !m.sure) line else guide.detail ?: line
                        val text = if (guide.kind == GuideKind.NOW) detail else "${guide.text} · $detail"
                        GuideLineText(GuideLine(guide.kind, text, guide.detail), textColor = sub)
                    }
                    else -> androidx.tv.material3.Text(line, color = sub, style = type.caption.copy(fontSize = 10.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(8.dp))
            val quality = remember(m.channel.name, m.channel.sourceId, m.quality, showProbe, probe) {
                sportsRowQuality(m, check)
            }
            val qualityPill = remember(quality, copies) {
                listOfNotNull(
                    quality?.tier?.uppercase(),
                    quality?.rateBadge?.uppercase(),
                    copies.takeIf { it.isNotEmpty() }?.let { "+${it.size}" }
                ).joinToString(" · ")
            }
            val from = listOfNotNull(
                tags.takeIf { it.isNotEmpty() }?.joinToString(" · "),
                m.channel.sourceName.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            Column(Modifier.widthIn(max = 136.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (qualityPill.isNotEmpty()) {
                    Box(
                        Modifier.clip(RoundedCornerShape(6.dp))
                            .background(if (focused) Color(0x16191A1E) else colors.surfaceContainerHigh)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        androidx.tv.material3.Text(
                            qualityPill,
                            style = type.monoTag.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
                            color = if (focused) ink else colors.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                if (from.isNotEmpty()) {
                    androidx.tv.material3.Text(
                        from, color = sub, style = type.caption.copy(fontSize = 9.5.sp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        m.program?.takeIf { !finished && !down && now in it.startMs until it.stopMs }?.let { p ->
            val f = ((now - p.startMs).toFloat() / (p.stopMs - p.startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(f).height(2.dp).background(if (focused) ink.copy(alpha = 0.45f) else colors.onSurfaceVariant))
        }
    }
    }
}

private val PROBLEMS = setOf(
    com.nuvio.tv.livetv.sports.probe.SportsProbeStatus.UNAVAILABLE,
    com.nuvio.tv.livetv.sports.probe.SportsProbeStatus.UNVERIFIED,
    com.nuvio.tv.livetv.sports.probe.SportsProbeStatus.PROTECTED,
)

/**
 * A picture-quality badge on a channel row: 4K in the theme's colour, FHD white, HD grey, SD and
 * frame rates outlined. Measured on the stream: solid. Only guessed (from the channel's name or a
 * saved value): a dashed outline instead of a fill.
 */
@Composable
internal fun QualityBadge(text: String, measured: Boolean, accent: Color) {
    val shape = RoundedCornerShape(5.dp)
    // fill: the solid badge's colour; ink: its text; line: the dashed outline and text when guessed.
    val (fill, ink, line) = when (text) {
        "4K" -> Triple(accent, NuvioTheme.colors.OnSecondary, accent)
        "FHD" -> Triple(Color(0xFFE6E9F0), Color(0xFF141821), Color(0xFFE6E9F0))
        "HD" -> Triple(Color.White.copy(alpha = 0.24f), Color.White, Color.White.copy(alpha = 0.7f))
        else -> Triple(null, Color(0xFFC9CCD6), Color.White.copy(alpha = 0.45f))
    }
    val base = Modifier.clip(shape)
    val look = when {
        measured && fill != null -> base.background(fill)
        measured -> base.border(1.dp, Color.White.copy(alpha = 0.35f), shape)
        else -> base.drawBehind {
            val w = 1.dp.toPx()
            drawRoundRect(
                color = line,
                topLeft = Offset(w / 2, w / 2),
                size = Size(size.width - w, size.height - w),
                cornerRadius = CornerRadius(5.dp.toPx()),
                style = Stroke(width = w, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())))
            )
        }
    }
    LiveText(
        text,
        modifier = look.padding(horizontal = 5.dp, vertical = 1.dp),
        color = if (measured || fill == null) ink else line.copy(alpha = 1f),
        size = 10.sp, weight = FontWeight.Black, maxLines = 1
    )
}

/**
 * Tags providers put in front of channel names ("UK: ", "VIP: ", "CA: NOW: ", "[HD] ", "US | "),
 * split off for display: the name shows without them and the tags go in the small line under the
 * quality badges. Only short codes count (three letters or fewer, or a quality like FHD/UHD), and
 * a name is never left empty or a single letter. Picture-quality words anywhere in the name
 * ("4K", "UHD", "3840P", "1080p", "50fps", "HEVC", also in raised letters like ᵁᴴᴰ) are dropped
 * too, since the badges beside the name already show them.
 */
internal object ChannelNameTags {
    private val QUALITY = setOf("4K", "UHD", "FHD", "HD", "SD", "HEVC")

    fun split(name: String): Pair<List<String>, String> {
        val tags = mutableListOf<String>()
        var s = name.trim()
        while (true) {
            val bracket = when (s.firstOrNull()) { '[' -> ']'; '(' -> ')'; '|' -> '|'; else -> null }
            val (tag, rest) = if (bracket != null) {
                val end = s.indexOf(bracket, 1)
                if (end !in 2..6) break
                s.substring(1, end).trim() to s.substring(end + 1)
            } else {
                val word = s.takeWhile { it.isLetterOrDigit() || it == '+' }
                val after = s.substring(word.length).trimStart(' ')
                val code = word.length in 1..3 || word.uppercase() in QUALITY
                if (!code || after.isEmpty() || after[0] !in ":|") break
                word to after.substring(1)
            }
            val left = rest.trimStart(' ', '-', '–', ':', '|')
            if (tag.isBlank() || left.length < 2) break
            tags += tag.uppercase()
            s = left
        }
        return tags to withoutQualityWords(s)
    }

    private val QUALITY_WORD = Regex(
        "(?:8k|4k|uhd|qhd|fhd|hd|sd|hevc|h\\.?26[45]|x26[45]|hdr10\\+?|hdr|" +
            "[0-9]{3,4}[pi](?:[0-9]{2,3}(?:fps)?)?|[0-9]{3,4}[x×][0-9]{3,4}|[0-9]{2,3}(?:[.][0-9]{1,3})?fps)",
        RegexOption.IGNORE_CASE
    )
    private const val EDGE = "[](){}|/•·,:;*-–— "

    /** The name without its picture-quality words; unchanged when that would leave under 2 letters. */
    fun withoutQualityWords(name: String): String {
        // Raised or small letters glued to the name ("SPORTSᵁᴴᴰ") become their own word first.
        val spaced = StringBuilder()
        var wasRaised: Boolean? = null
        name.forEach { c ->
            val raised = c.isRaised()
            if (wasRaised != null && raised != wasRaised && !c.isWhitespace() && spaced.lastOrNull()?.isWhitespace() == false) spaced.append(' ')
            spaced.append(c)
            wasRaised = if (c.isWhitespace()) null else raised
        }
        val words = spaced.split(' ').filter { it.isNotEmpty() }
        val kept = mutableListOf<String>()
        var i = 0
        while (i < words.size) {
            val plain = com.nuvio.tv.livetv.ui.ChannelNameSort.foldFancy(words[i]).trim { it in EDGE }
            val next = words.getOrNull(i + 1)?.let { com.nuvio.tv.livetv.ui.ChannelNameSort.foldFancy(it).trim { c -> c in EDGE } }
            when {
                // "Ultra HD", "Full HD"
                (plain.equals("ultra", true) || plain.equals("full", true)) && next.equals("hd", true) -> i += 2
                plain.isNotEmpty() && plain.split('/', '-').all { QUALITY_WORD.matches(it) } -> i++
                else -> { kept += words[i]; i++ }
            }
        }
        val out = kept.joinToString(" ")
            .replace(Regex("[(\\[{]\\s*[)\\]}]"), " ")      // brackets left empty
            .replace(Regex("\\s+"), " ")
            .trim { it in EDGE }
        return if (out.count { it.isLetterOrDigit() } >= 2) out else name.trim()
    }

    private fun Char.isRaised(): Boolean = code == 0x00B2 || code == 0x00B3 || code == 0x00B9 ||
        code in 0x02B0..0x02E4 || code in 0x1D2C..0x1D6A || code in 0x1D9C..0x1DBF || code in 0x2070..0x209F
}

/** A text that fits on one line, cut with "…" (for the narrow info strip under the video). */
@Composable
internal fun OneLine(text: String, color: Color, size: TextUnit, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier) {
    androidx.tv.material3.Text(text, color = color, fontSize = size, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

/**
 * Holding ◀ or ▶ in a sideways list: one item at a time, and never out of the list (to the side
 * menu, or the list on the left) while the next item is still off screen.
 */
@Composable
internal fun Modifier.steadyRowKeys(
    state: androidx.compose.foundation.lazy.LazyListState,
    index: Int,
    count: Int,
    requesterAt: (Int) -> androidx.compose.ui.focus.FocusRequester
): Modifier {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    return onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val target = when (e.key) {
            androidx.compose.ui.input.key.Key.DirectionLeft -> index - 1
            androidx.compose.ui.input.key.Key.DirectionRight -> index + 1
            else -> return@onPreviewKeyEvent false
        }
        // At the end: a held button stops there (a single press still moves on, as usual).
        if (target !in 0 until count) return@onPreviewKeyEvent e.nativeKeyEvent.repeatCount > 0
        if (state.layoutInfo.visibleItemsInfo.any { it.index == target }) {
            runCatching { requesterAt(target).requestFocus() }.isSuccess
        } else {
            scope.launch {
                state.scrollToItem(target)
                runCatching { requesterAt(target).requestFocus() }
            }
            true
        }
    }
}

/**
 * Holding a direction on the remote stays inside this list or row: a held ◀ ▶ (or ▲ ▼) stops at
 * the end instead of carrying on into another part of the screen (the side menu, the filters).
 * A single press still moves out, as usual. [horizontal] / [vertical]: which directions it holds.
 */
@Composable
internal fun Modifier.keepFocusWhileHeld(horizontal: Boolean = true, vertical: Boolean = true, neverRight: Boolean = false): Modifier {
    val held = remember { BooleanArray(1) }
    return this
        .onPreviewKeyEvent { e ->
            when (e.type) {
                KeyEventType.KeyDown -> held[0] = e.nativeKeyEvent.repeatCount > 0
                KeyEventType.KeyUp -> held[0] = false
            }
            false
        }
        .focusProperties {
            onExit = {
                val d = requestedFocusDirection
                val sideways = d == androidx.compose.ui.focus.FocusDirection.Left || d == androidx.compose.ui.focus.FocusDirection.Right
                val upDown = d == androidx.compose.ui.focus.FocusDirection.Up || d == androidx.compose.ui.focus.FocusDirection.Down
                // [neverRight]: nothing belongs to the right (a list beside the video window).
                if (neverRight && d == androidx.compose.ui.focus.FocusDirection.Right) cancelFocusChange()
                else if (held[0] && ((horizontal && sideways) || (vertical && upDown))) cancelFocusChange()
            }
        }
        .focusGroup()
}
