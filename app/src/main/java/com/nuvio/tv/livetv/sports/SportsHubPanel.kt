package com.nuvio.tv.livetv.sports

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * The Sports page's right side when nothing is playing in the video window: the highlighted game
 * (both teams, the time or score, the channel it's on) and its league's table with the game's two
 * teams marked, instead of an empty black window. As soon as something plays, the window is back.
 *
 * Also the league row under the sports on All Events (Premier League, LaLiga…), and the note when
 * the picked league has nothing on the day ("Showing the next match day").
 */

/** A league's button on All Events' league row: monochrome graphite pill, pure white when focused. */
@Composable
internal fun LeagueChip(league: League?, label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = FranklinTheme.colors
    val shape = RoundedCornerShape(50)
    val bg = when {
        focused -> colors.primary
        selected -> colors.surfaceContainerHighest
        else -> colors.surfaceContainerLow
    }
    val fg = if (focused) colors.onPrimary else colors.onSurface
    Row(
        modifier
            .height(SportsSpace.Control)
            .clip(shape)
            .background(bg)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(start = if (league != null) 5.dp else 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (league != null) {
            LeagueMark(league, 22.dp)
            Spacer(Modifier.width(7.dp))
        }
        Text(label, color = fg, style = FranklinTheme.typography.buttonCompact, maxLines = 1)
    }
}

/** "No Premier League games today · Showing the next match day: Saturday 29 November". */
@Composable
internal fun NextMatchDayNote(text: String, sub: String) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceContainer)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(text, color = colors.onSurface, style = type.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, color = colors.onSurfaceVariant, style = type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Right-hand inspector panel on All Events when no matched game is playing in the video window
 * (Paper "Sports · Upcoming Right Panel (fix)" & "Sports · All Events (Combined)"):
 *  - Connected Preview Group: 96x70 left time/countdown tile + stacked teams (Upcoming/Postponed),
 *    or 2-team scoreboard preview (Live/Finished), plus tour/venue strip.
 *  - Below: EPG-ranked "Your channels" list (Upcoming with channels / non-table sports) or league table.
 */
@Composable
internal fun HubIdlePanel(
    focusedId: State<String?>,
    shown: List<SportsEvent>,
    matches: Map<String, List<ChannelMatch>>,
    settings: SportsSettings,
    hasChannels: Boolean,
    now: Long,
    use24h: Boolean,
    viewModel: SportsViewModel,
    modifier: Modifier = Modifier
) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val id = focusedId.value
    val ev = shown.firstOrNull { it.id == id } ?: shown.firstOrNull()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (ev == null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surfaceContainerLow)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Select a game", color = colors.onSurface, style = type.body.copy(fontWeight = FontWeight.SemiBold))
                Text("Press OK on any game for channels, live stats and reminders.", color = colors.onSurfaceVariant, style = type.caption)
            }
            return@Column
        }
        val ms = matches[ev.id].orEmpty()
        val league = SportsCatalog.league(ev.leagueId)
        val sport = league?.sport ?: Sport.OTHER
        val sides = ev.ordered(sport)
        val isPre = ev.state == GameState.PRE
        val isOff = ev.state == GameState.OFF
        val isPost = ev.state == GameState.POST
        val showScore = ev.hasScore && !settings.hideScores && !isPre && !isOff

        // Connected Preview Group (top summary card + bottom tour/venue strip, 4dp seam).
        val topRadius = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
        val botRadius = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
        val hasMetaStrip = !ev.subtitle.isNullOrBlank() || !league?.name.isNullOrBlank()
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(if (hasMetaStrip) topRadius else RoundedCornerShape(20.dp))
                    .background(colors.surfaceContainerLow)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isPre || isOff) {
                    // 96x70 left time & countdown tile (or amber Postponed tile, identical height).
                    val dateStr = remember(ev.startMs) {
                        SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(ev.startMs)).uppercase(Locale.ROOT)
                    }
                    val timeStr = startLabel(ev, use24h).uppercase(Locale.ROOT)
                    val countdown = if (isPre && ev.hasTime && ev.startMs > now) {
                        untilLabel(ev.startMs, now, Long.MAX_VALUE).uppercase(Locale.ROOT)
                    } else null
                    Column(
                        Modifier
                            .size(width = 96.dp, height = 70.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isOff) colors.warningSurface else colors.surfaceContainer)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        if (isOff) {
                            Text(
                                (ev.status ?: "POSTPONED").uppercase(Locale.ROOT),
                                style = type.monoTag.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                color = colors.warning, maxLines = 1
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(dateStr, style = type.monoTag.copy(fontSize = 9.5.sp), color = colors.onSurfaceVariant, maxLines = 1)
                        } else {
                            Text(dateStr, style = type.monoTag.copy(fontSize = 9.5.sp, lineHeight = 12.sp), color = colors.onSurfaceMuted, maxLines = 1)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                timeStr,
                                style = type.monoValue.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold),
                                color = colors.onSurface, maxLines = 1
                            )
                            if (!countdown.isNullOrBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(countdown, style = type.monoTag.copy(fontSize = 9.sp, lineHeight = 11.sp), color = colors.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
                // Right side (or full width for Live/Finished): 2-team stack or event headline.
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (sides.size == 2) {
                        val winner = if (showScore && isPost) winningSideOf(sides) else null
                        if (!isPre && !isOff) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (ev.state == GameState.LIVE) {
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(colors.error))
                                    Text("Live", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.onSurface)
                                    cornerStatus(ev, use24h, settings.hideScores).takeIf { it.isNotBlank() && !it.equals("Live", true) }?.let {
                                        Text("· ${it.uppercase(Locale.ROOT)}", style = type.monoTag, color = colors.onSurfaceVariant, maxLines = 1)
                                    }
                                } else {
                                    Box(
                                        Modifier.clip(RoundedCornerShape(8.dp)).background(colors.surfaceContainerHigh).padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("Final", style = type.caption.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold), color = colors.onSurface)
                                    }
                                    ev.status?.takeIf { !it.equals("Final", true) && !it.equals("FT", true) }?.let {
                                        Text(it, style = type.caption, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                        sides.forEach { side ->
                            val dim = showScore && isPost && winner != null && side != winner
                            val (scoreMain, oversSub) = if (showScore && sport == Sport.CRICKET) parseCricketScore(side.score) else (side.score.orEmpty() to null)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TeamLogo(side.team, 24.dp)
                                Text(
                                    side.rankedName(),
                                    style = type.body.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = if (dim) FontWeight.Medium else FontWeight.SemiBold),
                                    color = if (dim) colors.onSurfaceVariant else colors.onSurface,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                                )
                                if (showScore && scoreMain.isNotBlank()) {
                                    if (oversSub != null) {
                                        Text(oversSub, style = type.monoTag.copy(fontSize = 9.5.sp), color = colors.onSurfaceMuted, maxLines = 1)
                                    }
                                    Text(
                                        scoreMain,
                                        style = type.monoValue.copy(fontSize = 15.sp, fontWeight = if (dim) FontWeight.SemiBold else FontWeight.Bold),
                                        color = if (dim) colors.onSurfaceVariant else colors.onSurface, maxLines = 1
                                    )
                                } else if (isPre || isOff) {
                                    Text(
                                        if (side.home) "HOME" else "AWAY",
                                        style = type.monoTag.copy(fontSize = 9.5.sp),
                                        color = colors.onSurfaceMuted, maxLines = 1
                                    )
                                }
                            }
                        }
                    } else {
                        Text(ev.title, style = type.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        ev.status?.let { Text(it, style = type.caption, color = colors.onSurfaceVariant, maxLines = 1) }
                    }
                }
            }
            if (hasMetaStrip) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(botRadius)
                        .background(colors.surfaceContainerLow)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val primaryMeta = ev.subtitle?.takeIf { it.isNotBlank() } ?: league?.name.orEmpty()
                    Text(primaryMeta, style = type.caption.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium), color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val secondaryMeta = listOfNotNull(
                        league?.name?.takeIf { it != primaryMeta },
                        ev.note?.takeIf { primaryMeta.contains(it, true).not() }
                    ).joinToString(" · ")
                    if (secondaryMeta.isNotBlank()) {
                        Text(secondaryMeta, style = type.caption.copy(fontSize = 11.sp), color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // Bottom half: EPG-first matched channels for Upcoming (when matched) or non-table sports;
        // otherwise league standings table.
        if (!hasChannels) {
            Text(
                "Add a playlist in Settings › Live TV › Playlists & Guides to see matched channels here.",
                style = type.caption, color = colors.onSurfaceVariant, maxLines = 2,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        } else if (isPre && ms.isNotEmpty()) {
            ChannelsList(ev, ms, viewModel, now, use24h)
        } else {
            GameTablePanel(ev, ms, settings, viewModel, Modifier.fillMaxWidth().weight(1f), now = now, use24h = use24h)
        }
    }
}

/** The game's league table (both teams marked), or its channels when the league has no table. */
@Composable
internal fun GameTablePanel(
    ev: SportsEvent,
    ms: List<ChannelMatch>,
    settings: SportsSettings,
    viewModel: SportsViewModel,
    modifier: Modifier,
    /** The height of one table row (My Sports' top half is shorter than All Events' side). */
    rowH: androidx.compose.ui.unit.Dp = 26.dp,
    /** Hide Scores on: the game's channels instead of nothing (My Sports). */
    channelsWhenHidden: Boolean = false,
    now: Long = 0L,
    use24h: Boolean = false,
    /** True on My Sports Hero companion (Paper aT9Q: 388x188dp Watch live + connected footer). */
    companionMode: Boolean = false,
    footerCounter: String? = null,
) {
    val league = SportsCatalog.league(ev.leagueId)
    val tables by viewModel.repo.standings.collectAsStateWithLifecycle()
    val table = tables[ev.leagueId]
    val canHave = league != null && viewModel.repo.mayHaveTable(league)
    var failed by remember(ev.leagueId) { mutableStateOf(false) }
    // Fetched a moment after the highlight settles (not for every card passed on the way down).
    LaunchedEffect(ev.leagueId, canHave, settings.hideScores) {
        if (!canHave || settings.hideScores || table != null) return@LaunchedEffect
        delay(350)
        failed = viewModel.repo.standings(ev.leagueId) == null
    }
    Column(modifier) {
        when {
            companionMode && ev.state == GameState.LIVE && ms.isNotEmpty() ->
                ChannelsList(ev, ms, viewModel, now, use24h, companionMode = true, footerCounter = footerCounter)
            settings.hideScores -> if (channelsWhenHidden) {
                ChannelsList(ev, ms, viewModel, now, use24h, companionMode = companionMode, footerCounter = footerCounter)
            }
            canHave && table != null -> MiniTable(table, ev.sides.map { it.team.id }.toSet(), league, Modifier.fillMaxWidth().weight(1f), rowH)
            canHave && !failed -> SportsEmptyPanelCard(
                headerTitle = league?.name ?: "Table",
                headerMeta = "LOADING",
                title = "Loading league table…",
                body = "Fetching current standings for ${league?.name ?: "this league"}.",
                footerLeft = if (companionMode) "Press OK on hero for info & sources" else null,
                footerRight = footerCounter,
                modifier = Modifier.fillMaxSize()
            )
            else -> ChannelsList(ev, ms, viewModel, now, use24h, companionMode = companionMode, footerCounter = footerCounter)
        }
    }
}

/**
 * Reusable Franklin empty-state panel for Sports right-side companions & GamePage (Paper aSE3 04 & aT9Q):
 * header ("Watch live" / "Your channels" + "0 MATCHED") + connected surfaceContainerLow R20 card
 * (with optional connected 34dp footer strip).
 */
@Composable
internal fun SportsEmptyPanelCard(
    headerTitle: String,
    headerMeta: String,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    footerLeft: String? = null,
    footerRight: String? = null,
    showHeader: Boolean = true,
) {
    val fc = FranklinTheme.colors
    val ft = FranklinTheme.typography
    val hasFooter = footerLeft != null || footerRight != null
    val cardShape = if (hasFooter) {
        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
    } else {
        RoundedCornerShape(20.dp)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showHeader) {
            Row(
                Modifier.fillMaxWidth().height(16.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(headerTitle, style = ft.body.copy(fontSize = 11.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold), color = fc.onSurface, maxLines = 1)
                Text(headerMeta, style = ft.monoTag.copy(fontSize = 10.sp, lineHeight = 14.sp), color = fc.onSurfaceMuted, maxLines = 1)
            }
        }
        Column(
            Modifier.fillMaxWidth().then(if (hasFooter) Modifier.weight(1f) else Modifier),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (hasFooter) Modifier.weight(1f) else Modifier)
                    .background(fc.surfaceContainerLow, cardShape)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
            ) {
                Text(
                    title,
                    style = ft.body.copy(fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                    color = fc.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    body,
                    style = ft.caption.copy(fontSize = 11.sp, lineHeight = 15.5.sp),
                    color = fc.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (hasFooter) {
                val footerShape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .background(fc.surfaceContainerLow, footerShape)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        footerLeft.orEmpty(),
                        style = ft.caption.copy(fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
                        color = fc.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!footerRight.isNullOrBlank()) {
                        Text(
                            footerRight,
                            style = ft.monoTag.copy(fontSize = 9.5.sp, lineHeight = 12.sp),
                            color = fc.onSurfaceMuted,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Leagues without a table (and My Sports live hero companion): the game's channels, best first,
 * each with what its guide says, in a connected R20 / R6 / R20 stack (Paper aT9Q & aSE3).
 */
@Composable
private fun ChannelsList(
    ev: SportsEvent,
    ms: List<ChannelMatch>,
    viewModel: SportsViewModel,
    now: Long,
    use24h: Boolean,
    companionMode: Boolean = false,
    footerCounter: String? = null,
) {
    val fc = FranklinTheme.colors
    val ft = FranklinTheme.typography
    val headerTitle = if (companionMode && ev.state == GameState.LIVE) "Watch live" else "Your channels"
    if (ms.isEmpty()) {
        val (title, body) = when (ev.state) {
            GameState.POST -> "Match finished" to "Press OK to view the full result, stats, highlights and replays."
            GameState.OFF -> "Match postponed" to "This fixture has been delayed. Kickoff time and channels update once confirmed."
            else -> "Not found on your channels yet" to "We check your guide automatically as the match updates. Press OK to view details or assign a channel manually."
        }
        SportsEmptyPanelCard(
            headerTitle = headerTitle,
            headerMeta = "0 MATCHED",
            title = title,
            body = body,
            footerLeft = if (companionMode) "Press OK on hero for info & sources" else null,
            footerRight = footerCounter,
            modifier = Modifier.fillMaxSize()
        )
        return
    }
    // Rank EPG-confirmed channels first so guide-confirmed listings always lead (Paper aSE3).
    val ranked = remember(ms) { ms.sortedByDescending { if (it.sure || it.program != null) 1 else 0 } }
    val maxShown = if (companionMode) 2 else 3
    val shown = remember(ranked, maxShown) { ranked.take(maxShown) }
    val extraCount = (ranked.size - shown.size).coerceAtLeast(0)
    val clock = if (now > 0L) now else System.currentTimeMillis()
    var guideNow by remember(ev.id) { mutableStateOf<Map<String, com.nuvio.tv.livetv.model.EpgProgram?>>(emptyMap()) }
    val keys = remember(shown) { shown.filter { it.channel.sourceId != SportsAddonSource.SOURCE_ID }.map { it.channel.key }.distinct() }
    LaunchedEffect(ev.id, keys, clock / 60_000L) {
        if (ev.state == GameState.POST || keys.isEmpty()) return@LaunchedEffect
        guideNow = runCatching { viewModel.repo.nowAndNext(keys).mapValues { it.value.first } }.getOrDefault(guideNow)
    }
    val hasFooter = companionMode || extraCount > 0
    val totalRows = shown.size + if (hasFooter) 1 else 0
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().height(16.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(headerTitle, style = ft.body.copy(fontSize = 11.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold), color = fc.onSurface)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(fc.success))
                Text("${ranked.size} MATCHED", style = ft.monoTag.copy(fontSize = 10.sp, lineHeight = 14.sp), color = fc.onSurfaceMuted)
            }
        }
        Column(
            Modifier.fillMaxWidth().then(if (companionMode) Modifier.weight(1f) else Modifier),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            shown.forEachIndexed { i, m ->
                val line = if (ev.state == GameState.POST || m.channel.sourceId == SportsAddonSource.SOURCE_ID) null
                else guideLine(ev, m, guideNow[m.channel.key], clock, use24h)
                val shape = FranklinShapes.groupedRow(FranklinShapes.groupPosition(i, totalRows))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(if (companionMode) Modifier.weight(1f) else Modifier.heightIn(min = 44.dp))
                        .background(fc.surfaceContainerLow, shape)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            m.channel.name, style = ft.body.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
                            color = fc.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        if (line != null) {
                            GuideLineText(line, 10.sp)
                        } else if (m.sure || m.program != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(fc.success))
                                Text("Guide confirmed · ${startLabel(ev, use24h)}", style = ft.caption.copy(fontSize = 10.sp, lineHeight = 14.sp), color = fc.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                    m.quality?.takeIf { it.isNotBlank() }?.let { q ->
                        Box(
                            Modifier
                                .height(16.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(fc.surfaceContainer)
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(q.uppercase(Locale.ROOT), style = ft.monoTag.copy(fontSize = 9.5.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold), color = fc.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
            if (hasFooter) {
                val shape = FranklinShapes.groupedRow(FranklinShapes.groupPosition(totalRows - 1, totalRows))
                val leftText = when {
                    extraCount > 0 -> if (extraCount == 1) "+1 more channel · Press OK for all sources" else "+$extraCount more channels · Press OK for all sources"
                    else -> "Press OK on hero for info & sources"
                }
                val rightText = footerCounter ?: if (extraCount > 0) "OK" else null
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .background(fc.surfaceContainerLow, shape)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        leftText,
                        style = ft.caption.copy(fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
                        color = fc.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!rightText.isNullOrBlank()) {
                        Text(
                            rightText,
                            style = ft.monoTag.copy(fontSize = 9.5.sp, lineHeight = 12.sp),
                            color = fc.onSurfaceMuted, maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** A run of a table's rows, under its group's name when the table has groups. */
private class TableWindow(val title: String?, val rows: List<StandingsRow>)

/**
 * The part of the table that fits: the whole group when it fits, else the rows around the marked
 * teams (both, when they're close; a few rows around each when they're far apart or in different
 * groups). The column headings stay on top.
 */
@Composable
private fun MiniTable(table: Standings, marked: Set<String>, league: League?, modifier: Modifier, rowH: androidx.compose.ui.unit.Dp = 26.dp) {
    BoxWithConstraints(modifier) {
        val gap = if (rowH < 24.dp) 2.dp else 3.dp
        // Room for the heading line, the column headings and the first group's name. (A second
        // group's name is taken off the rows in windowsFor; it used to be left out of the sums,
        // so the second team's division ran off the bottom of the panel.)
        val fit = (((maxHeight - 56.dp) / (rowH + gap)).toInt()).coerceIn(3, 14)
        val windows = remember(table, marked, fit) { windowsFor(table, marked, fit) }
        // The columns that fit beside a readable team name (the first ones go first: games played…).
        val all = remember(table) { table.columns.filter { it.key != "streak" } }
        val columns = remember(all, maxWidth) {
            val room = maxWidth - POS_W - 34.dp - 100.dp
            var cols = all
            while (cols.size > 2 && cols.fold(0.dp) { a, c -> a + cellWidth(c.key) } > room) cols = cols.drop(1)
            cols
        }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)) {
                LiveText(
                    (league?.name ?: "League") + if (table.kind == StandingsKind.RACING) " standings" else " table",
                    color = Color.White, size = 13.sp, weight = FontWeight.Black
                )
            }
            Row(Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(POS_W))
                LiveText(
                    if (table.kind == StandingsKind.RACING) "DRIVER" else "TEAM",
                    color = SportsLook.Dim, size = 9.sp, weight = FontWeight.Black,
                    modifier = Modifier.weight(1f).padding(start = 28.dp)
                )
                columns.forEach { c ->
                    LiveText(c.label, color = SportsLook.Dim, size = 9.sp, weight = FontWeight.Black, align = TextAlign.End, modifier = Modifier.width(cellWidth(c.key)))
                }
                Spacer(Modifier.width(8.dp))
            }
            windows.forEachIndexed { wi, w ->
                if (w.title != null) {
                    LiveText(
                        w.title.uppercase(), color = SportsLook.Dim, size = 9.sp, weight = FontWeight.Black,
                        modifier = Modifier.padding(start = 6.dp, top = if (wi == 0) 2.dp else 6.dp, bottom = 2.dp)
                    )
                } else if (wi > 0) {
                    LiveText("···", color = SportsLook.Faint, size = 10.sp, weight = FontWeight.Black, modifier = Modifier.padding(start = 12.dp))
                }
                w.rows.forEach { r ->
                    StandingsLine(
                        table = table, columns = columns, row = r,
                        mine = false, marked = r.id in marked,
                        showChange = false, showForm = false,
                        modifier = Modifier.padding(bottom = gap),
                        onFocus = {}, onClick = {},
                        selectable = false, height = rowH
                    )
                }
            }
        }
    }
}

/** Which rows of [table] to show, in at most [fit] rows, around the [marked] teams. */
private fun windowsFor(table: Standings, marked: Set<String>, fit: Int): List<TableWindow> {
    val groups = table.groups.filter { it.rows.isNotEmpty() }
    if (groups.isEmpty()) return emptyList()
    val named = groups.size > 1
    fun title(g: StandingsGroup): String? = if (named) (g.short ?: Standings.shortGroupName(g.name)) else null
    // Rows [count] long around the rows at [at] (indexes in [g]).
    fun around(g: StandingsGroup, at: List<Int>, count: Int): List<StandingsRow> {
        val n = count.coerceAtMost(g.rows.size)
        if (at.isEmpty()) return g.rows.take(n)
        val lo = at.min()
        val hi = at.max()
        val mid = (lo + hi) / 2
        val start = (mid - n / 2).coerceIn(0, (g.rows.size - n).coerceAtLeast(0))
        return g.rows.subList(start, start + n)
    }
    val hits = groups.mapNotNull { g ->
        val at = g.rows.withIndex().filter { it.value.id in marked }.map { it.index }
        if (at.isEmpty()) null else g to at
    }
    return when {
        // Neither team found (a driver table, a team not in it): the top of the first group.
        hits.isEmpty() -> listOf(TableWindow(title(groups[0]), groups[0].rows.take(fit)))
        hits.size == 1 -> {
            val (g, at) = hits[0]
            if (g.rows.size <= fit || at.max() - at.min() < fit) listOf(TableWindow(title(g), around(g, at, fit)))
            else {
                // Far apart in one table: a few rows around each.
                val half = (fit - 2) / 2
                listOf(
                    TableWindow(title(g), around(g, listOf(at.min()), half)),
                    TableWindow(null, around(g, listOf(at.max()), half))
                )
            }
        }
        // In different groups (two divisions): each team's group, around it. The second group's
        // name takes about a row; a small group (an NFL division of 4) is shown whole when both fit.
        else -> {
            val two = hits.take(2)
            val room = (fit - 1).coerceAtLeast(2)
            val whole = two.sumOf { it.first.rows.size } <= room
            val half = (room / 2).coerceAtLeast(1)
            two.map { (g, at) -> TableWindow(title(g), if (whole) g.rows else around(g, at, half)) }
        }
    }
}
