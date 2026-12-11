package com.nuvio.tv.livetv.sports

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.tv.material3.Icon
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinTheme
import androidx.tv.material3.Text as FText
import com.nuvio.tv.livetv.ui.formatClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/*
 * My Teams as rows, like a TV app's home: the next big game (with the video window beside it),
 * then "Live & Upcoming", a row per team or country you follow, a row per league on your top bar,
 * and a row per whole league or sport you follow. Up and down between rows, left and right
 * through a row's games. OK opens the game info; hold OK plays it.
 */

/** "Today", "Tomorrow", "Yesterday", or "Sat 24 Oct". */
internal fun dayWord(ms: Long, now: Long): String {
    fun day(t: Long) = Calendar.getInstance().apply {
        timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val diff = Math.round((day(ms) - day(now)) / 86_400_000.0).toInt()
    return when (diff) {
        0 -> "Today"
        1 -> "Tomorrow"
        -1 -> "Yesterday"
        else -> SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(ms))
    }
}

/** When a game is, for a card's footer: the clock when it's on, "Today 8:00 PM", "FT · Sat 17 Oct". */
internal fun whenLabel(ev: SportsEvent, now: Long, use24h: Boolean, hideScores: Boolean): String = when (ev.state) {
    GameState.LIVE -> cornerStatus(ev, use24h, hideScores)
    GameState.POST -> (ev.status?.takeIf { it.length <= 6 } ?: "Final") + " · " + dayWord(ev.startMs, now)
    GameState.OFF -> (ev.status ?: "Postponed") + " · " + dayWord(ev.startMs, now)
    GameState.PRE -> dayWord(ev.startMs, now) + if (ev.hasTime) " " + formatClock(ev.startMs, use24h) else ""
}

/** The round or week from a game's subtitle ("Round 12", "Week 8"), and the rest (the ground). */
private fun splitSubtitle(ev: SportsEvent): Pair<String?, String?> {
    val parts = ev.subtitle?.split(" · ").orEmpty()
    val round = parts.firstOrNull { it.startsWith("Round ") || it.startsWith("Week ") || it.startsWith("Matchday ") }
    val rest = parts.filter { it != round }.lastOrNull()
    return round to rest
}

// ------------------------------------------------------------------ the page

/** Where a highlighted row sits in the list: its heading just below the top, so two rows show whole. */
private val ROW_TOP_INSET = 33.dp

/** The top half of My Sports (Paper aT9Q): compact 172dp HeroCard + Companion so Row 1 fits unclipped in 540dp TV viewport. */
private val TOP_HEIGHT = 172.dp
private const val ROW_PREVIEW_DELAY_MS = 450L

/** Unified top-left timing label across HeroCard, RowCard, and All Events (Paper aT9Q). */
private fun mySportsTiming(ev: SportsEvent, now: Long, use24h: Boolean): String = when (ev.state) {
    GameState.LIVE -> "Live"
    GameState.POST -> "Final"
    GameState.OFF -> sentenceCase(ev.status ?: "Postponed")
    GameState.PRE -> {
        val day = dayWord(ev.startMs, now)
        val t = startLabel(ev, use24h).uppercase(Locale.ROOT)
        when {
            day == "Today" -> t
            ev.hasTime -> "${day.uppercase(Locale.ROOT)} · $t"
            else -> day.uppercase(Locale.ROOT)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun MyTeamsRows(
    page: MyTeamsPage,
    loading: Boolean = false,
    /** Team key -> where it stands ("2nd in Premier League"), shown by its row's name. */
    places: Map<String, String> = emptyMap(),
    /** The sport picked on the top bar (null: everything you follow). */
    sport: Sport?,
    follows: SportsFollows,
    settings: SportsSettings,
    matches: Map<String, List<ChannelMatch>>,
    now: Long,
    use24h: Boolean,
    playingKey: String?,
    videoOn: Boolean,
    videoSlot: @Composable (Modifier) -> Unit,
    /** Something is playing in the video window: it takes the top left, the table stays beside it. */
    windowInUse: Boolean = false,
    /** For the table beside the big card (the highlighted game's league). */
    viewModel: SportsViewModel? = null,
    header: @Composable () -> Unit,
    columnState: LazyListState,
    rowState: (String, Int) -> LazyListState,
    requesterFor: (String) -> FocusRequester,
    lastFocus: String?,
    onFocusKey: (String) -> Unit,
    /** Put the highlight on the page (first visit, or back from a game); not when switching filters. */
    autoFocus: Boolean,
    returning: Boolean,
    onReturned: () -> Unit,
    /** Goes up each time My Sports (or a sport) is picked on the top bar: the highlight goes to the big card. */
    jumpToHero: Int = 0,
    onOpen: (SportsEvent) -> Unit,
    onQuickWatch: (SportsEvent) -> Unit,
    onPick: () -> Unit
) {
    val playingId = playingKey?.let { key ->
        val games = remember(page) { page.heroes + page.rows.flatMap { it.events } }
        playingEventId(key, games, matches, now)
    }
    fun playing(ev: SportsEvent) = ev.id == playingId
    fun channelOf(ev: SportsEvent) = matches[ev.id]?.firstOrNull()?.channel?.name ?: ev.broadcasts.firstOrNull()
    // Hero card ONLY shows currently LIVE games (never upcoming/finished).
    val liveHeroes = remember(page.heroes) { page.heroes.filter { it.state == GameState.LIVE } }
    var heroIndex by remember { mutableStateOf(0) }
    val heroAt = heroIndex.coerceIn(0, (liveHeroes.size - 1).coerceAtLeast(0))
    val hero = liveHeroes.getOrNull(heroAt)
    val heroReq = requesterFor("hero")
    // Preview updates the top card only when a LIVE row game is focused; otherwise keep the live hero.
    var previewId by remember { mutableStateOf<String?>(null) }
    val preview = remember(page, previewId) {
        previewId?.let { id ->
            page.rows.firstNotNullOfOrNull { row -> row.events.firstOrNull { it.id == id && it.state == GameState.LIVE } }
        }
    }
    val shownEv: SportsEvent? = preview ?: hero
    // Only show the preview video window when the active stream actually matches a LIVE sports game here,
    // never for an unrelated Live TV channel playing in the background.
    val showVideo = videoOn && windowInUse && playingId != null &&
        (page.heroes + page.rows.flatMap { it.events }).any { it.id == playingId && it.state == GameState.LIVE }
    val hasTopHero = loading || showVideo || (hero != null && shownEv != null) || (follows.isEmpty && page.rows.isEmpty())
    // No big card while the window is in use or when no live games exist: highlight starts on the first row.
    val firstRowReq: () -> FocusRequester? = {
        page.rows.firstOrNull { it.events.isNotEmpty() }?.let { r ->
            requesterFor("${r.key}|${r.events[r.startIndex.coerceIn(0, r.events.size - 1)].id}")
        }
    }
    fun focusTop(back: FocusRequester?) {
        val first = if (showVideo || hero == null) firstRowReq() else null
        runCatching { (back ?: first ?: heroReq).requestFocus() }
            .onFailure { runCatching { (first ?: heroReq).requestFocus() }.onFailure { runCatching { firstRowReq()?.requestFocus() } } }
    }
    // Holding OK on the big card plays it in the window, which takes the big card's place: the
    // highlight moves down to the first row instead of being lost.
    var heroFocused by remember { mutableStateOf(false) }
    LaunchedEffect(showVideo) {
        if (!showVideo || !heroFocused) return@LaunchedEffect
        delay(80)
        heroFocused = false
        runCatching { firstRowReq()?.requestFocus() }
    }
    var focusedOnce by remember { mutableStateOf(false) }
    LaunchedEffect(loading, hero != null, page.rows.isNotEmpty()) {
        if (loading) return@LaunchedEffect
        delay(140)
        if (focusedOnce || !autoFocus) return@LaunchedEffect
        // Still loading your teams' games: wait for them (the highlight would be lost otherwise).
        if (hero == null && page.rows.isEmpty() && !follows.isEmpty) return@LaunchedEffect
        focusedOnce = true
        val back = if (returning) lastFocus?.let { requesterFor(it) } else null
        onReturned()
        focusTop(back)
    }

    LaunchedEffect(jumpToHero, loading) {
        if (jumpToHero == 0 || loading) return@LaunchedEffect
        delay(160)
        focusedOnce = true
        focusTop(null)
    }

    // Scrolling like Home's rows: the highlighted row's heading stays near the top (two rows show
    // whole), and in a row the highlighted game sits at the left edge (earlier games off screen).
    val density = androidx.compose.ui.platform.LocalDensity.current
    val defaultSpec = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
    val verticalSpec = remember(density, defaultSpec, columnState) {
        val inset = with(density) { ROW_TOP_INSET.toPx() }
        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float> = defaultSpec.scrollAnimationSpec
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val distance = offset - inset
                if (kotlin.math.abs(distance) < 1f) return 0f
                if (distance < 0f && !columnState.canScrollBackward) return 0f
                return distance
            }
        }
    }
    val rowSpec = remember(density, defaultSpec) {
        val start = 0f
        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float> = defaultSpec.scrollAnimationSpec
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val child = kotlin.math.abs(size)
                val leading = if (child <= containerSize && containerSize - start < child) containerSize - child else start
                return offset - leading
            }
        }
    }

    // Full-bleed LazyRows with internal SPORTS_MARGIN horizontal padding (Paper aT9Q: cards never clip at right margin).
    Column(Modifier.fillMaxSize().padding(top = SPORTS_TOP, bottom = 8.dp)) {
        Box(Modifier.fillMaxWidth().padding(horizontal = SPORTS_MARGIN)) { header() }
        if (hasTopHero) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = SPORTS_MARGIN).height(TOP_HEIGHT),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (loading) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        com.jio.franklin.ui.components.FranklinSpinner()
                    }
                } else if (showVideo) {
                    videoSlot(Modifier.fillMaxHeight().aspectRatio(16f / 9f))
                    shownEv?.let { ev ->
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            FText(
                                listOfNotNull(gameName(ev), whenLabel(ev, now, use24h, settings.hideScores)).joinToString(" · "),
                                style = FranklinTheme.typography.body.copy(fontWeight = FontWeight.SemiBold), color = FranklinTheme.colors.onSurface,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 6.dp)
                            )
                            viewModel?.let { vm ->
                                GameTablePanel(
                                    ev, matches[ev.id].orEmpty(), settings, vm, Modifier.fillMaxWidth().weight(1f),
                                    rowH = 20.dp, channelsWhenHidden = true, now = now, use24h = use24h
                                )
                            }
                        }
                    }
                } else if (hero != null && shownEv != null) {
                    val previewing = preview != null
                    val shownMatches = matches[shownEv.id].orEmpty()
                    val activeCount = if (previewing) 1 else liveHeroes.size
                    val activeIdx = if (previewing) 0 else heroAt
                    HeroCard(
                        ev = shownEv,
                        index = activeIdx,
                        count = activeCount,
                        follows = follows,
                        now = now,
                        use24h = use24h,
                        hideScores = settings.hideScores,
                        matchedCount = shownMatches.size,
                        reminded = follows.reminders.any { it.eventId == shownEv.id },
                        modifier = Modifier.weight(1.27f).fillMaxHeight().focusRequester(heroReq)
                            .onFocusChanged { heroFocused = it.isFocused; if (it.isFocused) { previewId = null; onFocusKey("hero") } },
                        onStep = { d -> heroIndex = Math.floorMod(heroAt + d, liveHeroes.size) },
                        onClick = { onOpen(shownEv) },
                        onLongClick = { onQuickWatch(shownEv) }
                    )
                    viewModel?.let { vm ->
                        GameTablePanel(
                            ev = shownEv,
                            ms = shownMatches,
                            settings = settings,
                            viewModel = vm,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            rowH = 20.dp,
                            channelsWhenHidden = true,
                            now = now,
                            use24h = use24h,
                            companionMode = true,
                            footerCounter = if (activeCount > 1) "${activeIdx + 1} OF $activeCount" else null
                        )
                    }
                } else {
                    Column(
                        Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        FText(
                            when {
                                follows.isEmpty -> "Follow your teams"
                                sport != null -> "Nothing coming up in ${sport.label}"
                                else -> "Nothing coming up yet"
                            },
                            style = FranklinTheme.typography.headline, color = FranklinTheme.colors.onSurface
                        )
                        Spacer(Modifier.height(8.dp))
                        FText(
                            "Follow teams or leagues and this page fills with their games, live scores and reminders.",
                            style = FranklinTheme.typography.body, color = FranklinTheme.colors.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.widthIn(max = 320.dp)
                        )
                        Spacer(Modifier.height(16.dp))
                        SportsAction("Set up in Settings", modifier = Modifier.focusRequester(heroReq), onClick = onPick)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        } else {
            Spacer(Modifier.height(10.dp))
        }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides verticalSpec) {
            LazyColumn(
                state = columnState,
                modifier = Modifier.weight(1f).keepFocusWhileHeld(horizontal = false),
                contentPadding = PaddingValues(bottom = 120.dp)
            ) {
                items(page.rows, key = { it.key }, contentType = { "sports_row_section" }) { row ->
                    Column(Modifier.fillMaxWidth()) {
                        RowHeader(
                            row, follows, row.team?.let { places[it.key] },
                            modifier = Modifier.padding(horizontal = SPORTS_MARGIN)
                        )
                        if (row.events.isEmpty()) {
                            FText(
                                "No games found for ${row.title} yet. They show here as soon as the schedule has them.",
                                style = FranklinTheme.typography.caption, color = FranklinTheme.colors.onSurfaceVariant,
                                modifier = Modifier.padding(start = SPORTS_MARGIN + 4.dp, bottom = 8.dp)
                            )
                        } else {
                            val state = rowState(row.key, row.startIndex)
                            val keyAt: (Int) -> String = { i -> "${row.key}|${row.events[i].id}" }
                            val lastOnRow = remember(row.key) { arrayOfNulls<String>(1) }
                            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides rowSpec) {
                                LazyRow(
                                    state = state,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRestorer {
                                            val visible = state.layoutInfo.visibleItemsInfo.map { it.index }
                                            val back = lastOnRow[0]?.let { id -> row.events.indexOfFirst { it.id == id } }?.takeIf { it >= 0 && it in visible }
                                            val idx = back ?: row.startIndex.takeIf { it in visible } ?: visible.firstOrNull()
                                            idx?.let { requesterFor(keyAt(it)) } ?: FocusRequester.Default
                                        }
                                        .focusGroup(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    contentPadding = PaddingValues(start = SPORTS_MARGIN, end = 160.dp, top = 4.dp, bottom = 8.dp)
                                ) {
                                    itemsIndexed(row.events, key = { _, ev -> ev.id }, contentType = { _, _ -> "sports_row_card" }) { i, ev ->
                                        val key = keyAt(i)
                                        val focusOwner = remember(ev.id) { Any() }
                                        androidx.compose.runtime.DisposableEffect(focusOwner) {
                                            onDispose { GameFocus.changed(focusOwner, ev, false) }
                                        }
                                        val evMatches = matches[ev.id].orEmpty()
                                        RowCard(
                                            ev = ev,
                                            follows = follows,
                                            now = now,
                                            use24h = use24h,
                                            hideScores = settings.hideScores,
                                            channel = channelOf(ev),
                                            extraChannels = (evMatches.size - 1).coerceAtLeast(0),
                                            reminded = follows.reminders.any { it.eventId == ev.id },
                                            playing = playing(ev),
                                            columnState = columnState,
                                            rowState = state,
                                            onPreview = { previewId = ev.id },
                                            modifier = Modifier
                                                .focusRequester(requesterFor(key))
                                                .onFocusChanged {
                                                    if (it.isFocused) { lastOnRow[0] = ev.id; onFocusKey(key) }
                                                    GameFocus.changed(focusOwner, ev, it.isFocused)
                                                }
                                                .steadyRowKeys(state, i, row.events.size) { j -> requesterFor(keyAt(j)) },
                                            onClick = { onOpen(ev) },
                                            onLongClick = { onQuickWatch(ev) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A row's heading: the team's badge (or the league's mark), its name, and how many games. */
@Composable
private fun RowHeader(row: SportsRow, follows: SportsFollows, place: String? = null, modifier: Modifier = Modifier) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    Row(modifier.fillMaxWidth().height(28.dp).padding(top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        when (row.kind) {
            SportsRow.Kind.UPCOMING -> com.jio.franklin.ui.components.FranklinLiveDot()
            SportsRow.Kind.TEAM -> row.team?.let { t ->
                TeamLogo(TeamInfo(t.leagueId, t.teamId, t.name, t.name, t.abbr, null, t.color, null, t.logo), 20.dp)
            }
            SportsRow.Kind.LEAGUE -> LeagueMark(row.league, 20.dp)
            SportsRow.Kind.WORD -> Unit
        }
        if (row.kind != SportsRow.Kind.WORD) Spacer(Modifier.width(8.dp))
        FText(row.title, style = type.body.copy(fontWeight = FontWeight.SemiBold), color = colors.onSurface, maxLines = 1)
        place?.let { FText("  ·  $it", style = type.caption, color = colors.onSurfaceVariant, maxLines = 1) }
        Spacer(Modifier.weight(1f))
        val ahead = row.events.count { it.state != GameState.POST }
        FText(
            when (row.kind) {
                SportsRow.Kind.UPCOMING -> "SOONEST FIRST"
                else -> if (ahead == 1) "1 GAME AHEAD" else "$ahead GAMES AHEAD"
            },
            style = type.monoTag, color = colors.onSurfaceMuted, maxLines = 1
        )
    }
}

// ------------------------------------------------------------------ cards (Paper aT9Q)

/** Spacious 2.5-up My Sports rail card (Paper aT9Q): 348 x 176dp, R20, pure white focus fill (fits unclipped below Hero). */
private val ROW_CARD_W = 348.dp
private val ROW_CARD_H = 176.dp
private val CARD_RADIUS = RoundedCornerShape(20.dp)

@Composable
private fun Modifier.mySportsCardFill(focused: Boolean, shape: androidx.compose.ui.graphics.Shape = CARD_RADIUS): Modifier {
    val colors = FranklinTheme.colors
    return this.clip(shape).background(if (focused) colors.primary else colors.surfaceContainerLow)
}

/**
 * Spacious 5-line My Sports RowCard (Paper aT9Q):
 *  1. Unified top-left timing/state (● Live / 9:30 PM / SAT 12 DEC · 8:00 PM / Final) + bare bell
 *  2. League · Location
 *  3. Two team rows (24dp crests, 16sp sans names, 16sp mono scores with cricket overs)
 *  4. Match status inside the card
 *  5. End-to-end 1dp divider + 1-line watch bar (green dot + flex channel name + pinned +N)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RowCard(
    ev: SportsEvent,
    follows: SportsFollows,
    now: Long,
    use24h: Boolean,
    hideScores: Boolean,
    channel: String?,
    extraChannels: Int = 0,
    reminded: Boolean = false,
    playing: Boolean,
    columnState: LazyListState,
    rowState: LazyListState,
    onPreview: () -> Unit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    if (focused) {
        LaunchedEffect(ev.id, columnState, rowState) {
            delay(ROW_PREVIEW_DELAY_MS)
            snapshotFlow { !columnState.isScrollInProgress && !rowState.isScrollInProgress }.first { it }
            if (focused) onPreview()
        }
    }
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val league = SportsCatalog.league(ev.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val sides = ev.ordered(sport)
    val look = if (sides.size != 2) eventLook(ev, league) else null
    val ink = if (focused) colors.onPrimary else colors.onSurface
    val dim = if (focused) colors.onPrimary.copy(alpha = 0.72f) else colors.onSurfaceVariant
    val muted = if (focused) colors.onPrimary.copy(alpha = 0.48f) else colors.onSurfaceMuted
    val dividerColor = if (focused) colors.onPrimary.copy(alpha = 0.14f) else colors.outline
    val isLive = ev.state == GameState.LIVE
    val isPost = ev.state == GameState.POST
    val isOff = ev.state == GameState.OFF
    val showScore = ev.hasScore && !hideScores && !isOff
    val winner = if (showScore && isPost) winningSideOf(sides) else null

    Column(
        modifier
            .width(ROW_CARD_W)
            .height(ROW_CARD_H)
            .mySportsCardFill(focused)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header block: timing/state + League · Location (Paper aT9Q aU4S).
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    Modifier.fillMaxWidth().height(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        when {
                            playing -> {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(if (focused) colors.onPrimary else colors.success))
                                FText("Playing", style = type.body.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold), color = ink, maxLines = 1)
                            }
                            isLive -> {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(colors.error))
                                FText("Live", style = type.body.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold), color = ink, maxLines = 1)
                            }
                            isPost -> Box(
                                Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (focused) colors.onPrimary.copy(alpha = 0.12f) else colors.surfaceContainerHigh)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                FText("Final", style = type.caption.copy(fontSize = 10.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold), color = if (focused) ink else dim, maxLines = 1)
                            }
                            isOff -> FText(sentenceCase(ev.status ?: "Postponed"), style = type.body.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold), color = if (focused) Color(0xFF78350F) else colors.warning, maxLines = 1)
                            else -> FText(mySportsTiming(ev, now, use24h), style = type.monoValue.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold), color = ink, maxLines = 1)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Short stage/clock on top-right for Live only (e.g. "Day 2", "64'", "Q3"); never duplicate long status lines.
                        if (isLive && !playing) {
                            val shortStage = cornerStatus(ev, use24h, hideScores)
                                .takeIf { it.isNotBlank() && it.length <= 12 && !it.equals("Live", true) }
                            if (shortStage != null) {
                                FText(shortStage, style = type.caption.copy(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium), color = dim, maxLines = 1)
                            }
                        }
                        if (isRecording(ev)) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(colors.error))
                        }
                        if (reminded) {
                            Icon(FranklinIcons.Notifications, contentDescription = "Reminder set", tint = dim, modifier = Modifier.size(14.dp))
                        }
                    }
                }

                val leagueLoc = listOfNotNull(league?.name, ev.subtitle).distinct().joinToString(" · ")
                if (leagueLoc.isNotBlank()) {
                    FText(leagueLoc, style = type.body.copy(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium), color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            // Teams block (Paper aT9Q aU4Z: 24dp crests, 16sp sans names, 16sp mono scores, 8dp gap).
            if (sides.size == 2) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sides.forEach { side ->
                        val isLoser = isPost && showScore && winner != null && side != winner
                        val rowInk = if (isLoser) dim else ink
                        val (scoreMain, oversSub) = if (showScore && sport == Sport.CRICKET) parseCricketScore(side.score) else (side.score.orEmpty() to null)
                        Row(
                            Modifier.fillMaxWidth().height(24.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TeamLogo(side.team, 24.dp)
                            FText(
                                side.rankedName(),
                                style = type.body.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = if (isLoser) FontWeight.Medium else FontWeight.SemiBold),
                                color = rowInk, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                            )
                            if (showScore && scoreMain.isNotBlank()) {
                                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (oversSub != null) {
                                        FText(oversSub, style = type.monoTag.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium), color = dim, maxLines = 1)
                                    }
                                    FText(
                                        scoreMain,
                                        style = type.monoValue.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = if (isLoser) FontWeight.SemiBold else FontWeight.Bold),
                                        color = rowInk, maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                FText(
                    look?.headline ?: ev.title,
                    style = type.body.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
                    color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }

            // Status / tour context line inside card (Paper aT9Q aU5E).
            val statusLine = when {
                isLive && !hideScores -> ev.situation ?: ev.status?.takeIf { !it.equals("Live", true) }
                isPost && !hideScores -> ev.status?.takeIf { !it.equals("Final", true) && !it.equals("FT", true) }
                else -> ev.note
            }
            if (!statusLine.isNullOrBlank()) {
                val (winPrefix, rest) = if (isPost && !hideScores) splitWinnerPhrase(statusLine) else (null to statusLine)
                if (winPrefix != null) {
                    FText(
                        buildAnnotatedString {
                            pushStyle(SpanStyle(color = ink, fontWeight = FontWeight.Medium))
                            append(winPrefix)
                            pop()
                            append(rest.orEmpty())
                        },
                        style = type.body.copy(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
                        color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                } else {
                    FText(
                        statusLine,
                        style = type.body.copy(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
                        color = if (isLive && !focused) Color(0xFFD5D7E0) else dim,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // End-to-end 1dp divider + 1-line watch bar (Paper aT9Q aU5F).
        Box(Modifier.fillMaxWidth().height(1.dp).background(dividerColor))
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!channel.isNullOrBlank() && !isPost) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(if (focused) Color(0xFF15803D) else colors.success))
                    FText(
                        channel,
                        style = type.body.copy(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
                        color = if (focused) Color(0xFF14532D) else ink,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                if (extraChannels > 0) {
                    FText(
                        "+$extraChannels",
                        style = type.monoTag.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold),
                        color = dim, maxLines = 1
                    )
                }
            } else {
                FText(
                    if (isPost) "Highlights & replay" else "No channels yet",
                    style = type.body.copy(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Normal),
                    color = if (isPost) dim else muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Borderless white-focus LIVE HeroCard (Paper aT9Q: 492x188dp, R20, 2-row vertical scoreboard,
 * end-to-end divider, minimal 4dp pagination dots).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HeroCard(
    ev: SportsEvent,
    index: Int,
    count: Int,
    follows: SportsFollows,
    now: Long,
    use24h: Boolean,
    hideScores: Boolean,
    matchedCount: Int,
    reminded: Boolean,
    modifier: Modifier,
    onStep: (Int) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val league = SportsCatalog.league(ev.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val sides = ev.ordered(sport)
    val look = if (sides.size != 2) eventLook(ev, league) else null
    val ink = if (focused) colors.onPrimary else colors.onSurface
    val dim = if (focused) colors.onPrimary.copy(alpha = 0.72f) else colors.onSurfaceVariant
    val muted = if (focused) colors.onPrimary.copy(alpha = 0.45f) else colors.onSurfaceMuted
    val dividerColor = if (focused) colors.onPrimary.copy(alpha = 0.12f) else colors.outline
    val showScore = ev.hasScore && !hideScores && ev.state != GameState.OFF

    Column(
        modifier
            .mySportsCardFill(focused)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    androidx.compose.ui.input.key.Key.DirectionLeft -> if (count > 1) { onStep(-1); true } else false
                    androidx.compose.ui.input.key.Key.DirectionRight -> if (count > 1) { onStep(1); true } else false
                    else -> false
                }
            }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top header block (Paper aT9Q aTQI): [● Live] League ··· [● N channels] + Venue · Stage.
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        Modifier
                            .height(20.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (focused) colors.onPrimary.copy(alpha = 0.08f) else colors.surfaceContainerHigh)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFD93838)))
                        FText(
                            "Live",
                            style = type.caption.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold),
                            color = ink, maxLines = 1
                        )
                    }
                    FText(
                        league?.name.orEmpty(),
                        style = type.body.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                        color = if (focused) colors.onPrimary.copy(alpha = 0.85f) else colors.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (matchedCount > 0) {
                    Row(
                        Modifier
                            .height(20.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0x1A2E8B57))
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(Modifier.size(5.dp).clip(CircleShape).background(Color(0xFF2E8B57)))
                        FText(
                            if (matchedCount == 1) "1 channel" else "$matchedCount channels",
                            style = type.caption.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold),
                            color = if (focused) Color(0xFF1F6E43) else colors.success,
                            maxLines = 1
                        )
                    }
                } else if (reminded) {
                    Icon(FranklinIcons.Notifications, contentDescription = "Reminder set", tint = dim, modifier = Modifier.size(13.dp))
                }
            }
            val subLine = ev.subtitle?.takeIf { it.isNotBlank() } ?: ev.note?.takeIf { it.isNotBlank() }
            if (subLine != null) {
                FText(
                    subLine,
                    style = type.caption.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
                    color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Middle 2-row vertical scoreboard (Paper aT9Q aTCR: 28dp crests, 17sp sans, 20sp mono scores).
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (sides.size == 2) {
                sides.forEach { side ->
                    val followed = follows.followsTeam(ev.leagueId, side.team.id)
                    val (scoreMain, oversSub) = if (showScore && sport == Sport.CRICKET) parseCricketScore(side.score) else (side.score.orEmpty() to null)
                    Row(
                        Modifier.fillMaxWidth().height(28.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TeamLogo(side.team, 28.dp)
                        Row(
                            Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FText(
                                side.rankedName(),
                                style = type.body.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
                                color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (followed) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = "Following",
                                    tint = if (focused) Color(0xFFB45309) else Color(0xFFF59E0B),
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                        if (showScore && scoreMain.isNotBlank()) {
                            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (oversSub != null) {
                                    FText(
                                        oversSub.uppercase(Locale.ROOT),
                                        style = type.monoTag.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold),
                                        color = if (focused) colors.onPrimary.copy(alpha = 0.65f) else colors.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                                FText(
                                    scoreMain,
                                    style = type.monoValue.copy(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
                                    color = ink, maxLines = 1
                                )
                            }
                        }
                    }
                }
            } else {
                FText(
                    look?.headline ?: ev.title,
                    style = type.headline, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Bottom divider + match status + minimal 4dp pagination dots (Paper aT9Q aTD7).
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(dividerColor))
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val statusText = when {
                    !hideScores && !ev.situation.isNullOrBlank() -> ev.situation
                    !hideScores && !ev.status.isNullOrBlank() && !ev.status.equals("Live", true) -> ev.status
                    else -> cornerStatus(ev, use24h, hideScores).takeIf { it.isNotBlank() } ?: "Live now"
                }
                FText(
                    statusText,
                    style = type.caption.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold),
                    color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (count > 1) {
                    val visibleDots = count.coerceAtMost(8)
                    val activeDot = index.coerceIn(0, visibleDots - 1)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(visibleDots) { i ->
                            Box(
                                Modifier
                                    .width(if (i == activeDot) 14.dp else 4.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(if (i == activeDot) ink else muted)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** One team on the HeroCard: 36dp crest (with amber star badge when followed) over name. */
@Composable
private fun HeroSide(side: Side, followed: Boolean, ink: Color, cutout: Color, modifier: Modifier) {
    val type = FranklinTheme.typography
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TeamCrestWithStar(side.team, 38.dp, followed = followed, cutoutColor = cutout)
        FText(
            side.rankedName(),
            style = type.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
            color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

// ------------------------------------------------------------------ the top bar

/** A league's own button on the top bar: monochrome graphite pill, pure white on focus. */
@Composable
internal fun LeagueChip(league: League, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = FranklinTheme.colors
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .height(32.dp)
            .clip(shape)
            .background(
                when {
                    focused -> colors.primary
                    selected -> colors.surfaceContainerHighest
                    else -> colors.surfaceContainerLow
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(start = 5.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LeagueMark(league, 18.dp)
        Spacer(Modifier.width(6.dp))
        FText(
            league.short.takeIf { it.length <= 8 } ?: league.name,
            color = if (focused) colors.onPrimary else colors.onSurface,
            style = FranklinTheme.typography.buttonCompact, maxLines = 1
        )
    }
}

/** The thin line between groups of buttons on the top bar. */
@Composable
internal fun ChipGap(width: Dp = 2.dp) {
    Box(Modifier.padding(horizontal = width).width(1.dp).height(20.dp).background(SportsLook.Divider))
}

/** "Chelsea v Leeds United" (in the sport's order), or the event's own title (a race, a fight card). */
private fun gameName(ev: SportsEvent): String {
    val sport = SportsCatalog.league(ev.leagueId)?.sport ?: Sport.OTHER
    val sides = ev.ordered(sport)
    return if (sides.size == 2) sides.joinToString(if (sport.homeFirst) " v " else " at ") { it.team.name } else ev.title
}
