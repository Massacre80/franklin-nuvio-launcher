package com.nuvio.tv.livetv.sports

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text as FText
import com.jio.franklin.ui.components.FranklinLiveDot
import com.jio.franklin.ui.components.FranklinSpinner
import com.jio.franklin.ui.components.tvPointerClick
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.theme.JetBrainsMonoFontFamily
import com.nuvio.tv.livetv.ui.formatClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/*
 * My Sports as a standard Jetpack Compose for TV screen (matching Home):
 * - Header stays at the top;
 * - Live Now Hero + Beside Companion live INSIDE the LazyColumn (never sticky above rows);
 * - Horizontal rows use FranklinTvTheme's FranklinScroll (never pinning focused cards hard left).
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

/** Unified top-left timing label across RowCard and All Events. */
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
    /** For the companion beside the big card. */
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
    onPick: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val playingId = playingKey?.let { key ->
        val games = remember(page) { page.heroes + page.rows.flatMap { it.events } }
        playingEventId(key, games, matches, now)
    }
    fun playing(ev: SportsEvent) = ev.id == playingId
    fun channelOf(ev: SportsEvent) = matches[ev.id]?.firstOrNull()?.channel?.name ?: ev.broadcasts.firstOrNull()

    // Live Now hero ONLY shows currently LIVE games (never upcoming/finished).
    val liveHeroes = remember(page.heroes) { page.heroes.filter { it.state == GameState.LIVE } }
    var heroIndex by remember { mutableStateOf(0) }
    val heroAt = heroIndex.coerceIn(0, (liveHeroes.size - 1).coerceAtLeast(0))
    val hero = liveHeroes.getOrNull(heroAt)
    val heroReq = requesterFor("hero")

    // Only show the preview video window when the active stream actually matches a LIVE sports game here,
    // never for an unrelated Live TV channel playing in the background.
    val showVideo = videoOn && windowInUse && playingId != null &&
        (page.heroes + page.rows.flatMap { it.events }).any { it.id == playingId && it.state == GameState.LIVE }
    val activeVideoEv = remember(page, playingId, hero) {
        playingId?.let { id ->
            (page.heroes + page.rows.flatMap { it.events }).firstOrNull { it.id == id && it.state == GameState.LIVE }
        } ?: hero
    }
    val hasTopHero = loading || showVideo || hero != null || (follows.isEmpty && page.rows.isEmpty())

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
        scope.launch { columnState.animateScrollToItem(0, 0) }
        focusTop(null)
    }

    Column(Modifier.fillMaxSize().padding(top = SPORTS_TOP)) {
        Box(Modifier.fillMaxWidth().padding(horizontal = SPORTS_MARGIN)) { header() }

        // Standard Compose for TV LazyColumn using FranklinTvTheme's FranklinScroll (no sticky Hero, no left-snap hacks).
        LazyColumn(
            state = columnState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .keepFocusWhileHeld(horizontal = false),
            contentPadding = PaddingValues(top = 14.dp, bottom = FranklinLayout.ScreenMarginBottom + 12.dp),
            verticalArrangement = Arrangement.spacedBy(FranklinLayout.SectionGap),
        ) {
            if (hasTopHero) {
                item(key = "my_sports_hero", contentType = "sports_hero") {
                    when {
                        loading -> {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = SPORTS_MARGIN)
                                    .height(SportsLiveHeroDefaults.SectionHeight),
                                contentAlignment = Alignment.Center,
                            ) {
                                FranklinSpinner()
                            }
                        }

                        showVideo -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = SPORTS_MARGIN)
                                    .height(SportsLiveHeroDefaults.SectionHeight),
                                horizontalArrangement = Arrangement.spacedBy(SportsLiveHeroDefaults.ColumnGap),
                            ) {
                                videoSlot(Modifier.fillMaxHeight().aspectRatio(16f / 9f))
                                activeVideoEv?.let { ev ->
                                    Column(Modifier.weight(1f).fillMaxHeight()) {
                                        FText(
                                            text = listOfNotNull(
                                                gameName(ev),
                                                whenLabel(ev, now, use24h, settings.hideScores),
                                            ).joinToString(" · "),
                                            style = FranklinTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
                                            color = FranklinTheme.colors.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 6.dp),
                                        )
                                        viewModel?.let { vm ->
                                            GameTablePanel(
                                                ev = ev,
                                                ms = matches[ev.id].orEmpty(),
                                                settings = settings,
                                                viewModel = vm,
                                                modifier = Modifier.fillMaxWidth().weight(1f),
                                                rowH = 20.dp,
                                                channelsWhenHidden = true,
                                                now = now,
                                                use24h = use24h,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        hero != null -> {
                            val heroMatches = matches[hero.id].orEmpty()
                            SportsLiveHeroSection(
                                ev = hero,
                                activeIndex = heroAt,
                                totalCount = liveHeroes.size,
                                follows = follows,
                                settings = settings,
                                matches = heroMatches,
                                now = now,
                                use24h = use24h,
                                viewModel = viewModel,
                                modifier = Modifier.padding(horizontal = SPORTS_MARGIN),
                                heroModifier = Modifier
                                    .focusRequester(heroReq)
                                    .onFocusChanged { state ->
                                        val entering = !heroFocused && state.isFocused
                                        heroFocused = state.isFocused
                                        if (state.isFocused) {
                                            onFocusKey("hero")
                                            if (entering && (columnState.firstVisibleItemIndex > 0 || columnState.firstVisibleItemScrollOffset > 0)) {
                                                scope.launch { columnState.animateScrollToItem(0, 0) }
                                            }
                                        }
                                    },
                                onStep = { d -> heroIndex = Math.floorMod(heroAt + d, liveHeroes.size) },
                                onClick = { onOpen(hero) },
                                onLongClick = { onQuickWatch(hero) },
                            )
                        }

                        else -> {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = SPORTS_MARGIN)
                                    .height(SportsLiveHeroDefaults.SectionHeight),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                FText(
                                    text = when {
                                        follows.isEmpty -> "Follow your teams"
                                        sport != null -> "Nothing coming up in ${sport.label}"
                                        else -> "Nothing coming up yet"
                                    },
                                    style = FranklinTheme.typography.headline,
                                    color = FranklinTheme.colors.onSurface,
                                )
                                Spacer(Modifier.height(6.dp))
                                FText(
                                    text = "Follow teams or leagues and this page fills with their games, live scores and reminders.",
                                    style = FranklinTheme.typography.body,
                                    color = FranklinTheme.colors.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.widthIn(max = 360.dp),
                                )
                                Spacer(Modifier.height(14.dp))
                                SportsAction("Set up in Settings", modifier = Modifier.focusRequester(heroReq), onClick = onPick)
                            }
                        }
                    }
                }
            }

            items(page.rows, key = { it.key }, contentType = { "sports_row_section" }) { row ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RowHeader(
                        row = row,
                        place = row.team?.let { places[it.key] },
                        modifier = Modifier.padding(horizontal = SPORTS_MARGIN),
                    )
                    if (row.events.isEmpty()) {
                        FText(
                            text = "No games found for ${row.title} yet. They show here as soon as the schedule has them.",
                            style = FranklinTheme.typography.caption,
                            color = FranklinTheme.colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = SPORTS_MARGIN + 4.dp, bottom = 4.dp),
                        )
                    } else {
                        val state = rowState(row.key, row.startIndex)
                        val keyAt: (Int) -> String = { i -> "${row.key}|${row.events[i].id}" }
                        val lastOnRow = remember(row.key) { arrayOfNulls<String>(1) }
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
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(horizontal = SPORTS_MARGIN, vertical = 2.dp),
                        ) {
                            itemsIndexed(row.events, key = { _, ev -> ev.id }, contentType = { _, _ -> "sports_row_card" }) { i, ev ->
                                val key = keyAt(i)
                                val focusOwner = remember(ev.id) { Any() }
                                DisposableEffect(focusOwner) {
                                    onDispose { GameFocus.changed(focusOwner, ev, false) }
                                }
                                val evMatches = matches[ev.id].orEmpty()
                                RowCard(
                                    ev = ev,
                                    now = now,
                                    use24h = use24h,
                                    hideScores = settings.hideScores,
                                    channel = channelOf(ev),
                                    extraChannels = (evMatches.size - 1).coerceAtLeast(0),
                                    reminded = follows.reminders.any { it.eventId == ev.id },
                                    playing = playing(ev),
                                    modifier = Modifier
                                        .focusRequester(requesterFor(key))
                                        .onFocusChanged {
                                            if (it.isFocused) {
                                                lastOnRow[0] = ev.id
                                                onFocusKey(key)
                                            }
                                            GameFocus.changed(focusOwner, ev, it.isFocused)
                                        },
                                    onClick = { onOpen(ev) },
                                    onLongClick = { onQuickWatch(ev) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A row's heading: badge, title, optional standing, and game count. */
@Composable
private fun RowHeader(row: SportsRow, place: String? = null, modifier: Modifier = Modifier) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    Row(
        modifier = modifier.fillMaxWidth().height(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (row.kind) {
            SportsRow.Kind.UPCOMING -> FranklinLiveDot()
            SportsRow.Kind.TEAM -> row.team?.let { t ->
                TeamLogo(TeamInfo(t.leagueId, t.teamId, t.name, t.name, t.abbr, null, t.color, null, t.logo), 18.dp)
            }
            SportsRow.Kind.LEAGUE -> LeagueMark(row.league, 18.dp)
            SportsRow.Kind.WORD -> Unit
        }
        if (row.kind != SportsRow.Kind.WORD) Spacer(Modifier.width(8.dp))
        FText(
            text = row.title,
            style = type.body.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onSurface,
            maxLines = 1,
        )
        place?.let {
            FText("  ·  $it", style = type.caption, color = colors.onSurfaceVariant, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        val ahead = row.events.count { it.state != GameState.POST }
        FText(
            text = when (row.kind) {
                SportsRow.Kind.UPCOMING -> "SOONEST FIRST"
                else -> if (ahead == 1) "1 GAME AHEAD" else "$ahead GAMES AHEAD"
            },
            style = type.monoTag,
            color = colors.onSurfaceMuted,
            maxLines = 1,
        )
    }
}

// ------------------------------------------------------------------ RowCard (Jetpack Compose for TV)

private val ROW_CARD_W = 324.dp
private val ROW_CARD_H = 166.dp

/**
 * My Sports horizontal rail card built on `androidx.tv.material3.Surface` and `FranklinTheme.typography`.
 */
@Composable
internal fun RowCard(
    ev: SportsEvent,
    now: Long,
    use24h: Boolean,
    hideScores: Boolean,
    channel: String?,
    extraChannels: Int = 0,
    reminded: Boolean = false,
    playing: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val cardShape = FranklinShapes.Card

    val containerColor by animateColorAsState(
        targetValue = if (focused) colors.primary else colors.surfaceContainerLow,
        animationSpec = FranklinMotion.fastEffects(),
        label = "sportsRowCardContainer",
    )
    val ink by animateColorAsState(
        targetValue = if (focused) colors.onPrimary else colors.onSurface,
        animationSpec = FranklinMotion.fastEffects(),
        label = "sportsRowCardContent",
    )
    val dim = if (focused) colors.onPrimary.copy(alpha = SportsLiveHeroDefaults.FocusedSecondaryAlpha) else colors.onSurfaceVariant
    val muted = if (focused) colors.onPrimary.copy(alpha = SportsLiveHeroDefaults.FocusedMutedAlpha) else colors.onSurfaceMuted
    val dividerColor = if (focused) colors.onPrimary.copy(alpha = SportsLiveHeroDefaults.FocusedDividerAlpha) else colors.outline

    val league = SportsCatalog.league(ev.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val sides = ev.ordered(sport)
    val look = if (sides.size != 2) eventLook(ev, league) else null
    val isLive = ev.state == GameState.LIVE
    val isPost = ev.state == GameState.POST
    val isOff = ev.state == GameState.OFF
    val showScore = ev.hasScore && !hideScores && !isOff
    val winner = if (showScore && isPost) winningSideOf(sides) else null

    val teamNameStyle = remember(type) {
        type.sidebarLabel.copy(fontWeight = FontWeight.SemiBold)
    }
    val loserNameStyle = remember(type) {
        type.sidebarLabel.copy(fontWeight = FontWeight.Medium)
    }
    val scoreStyle = remember(type) {
        type.monoValue.copy(
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.02).em,
        )
    }

    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        interactionSource = interactionSource,
        modifier = modifier
            .width(ROW_CARD_W)
            .height(ROW_CARD_H)
            .tvPointerClick(shape = cardShape, onClick = onClick, onLongClick = onLongClick),
        shape = ClickableSurfaceDefaults.shape(shape = cardShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            contentColor = ink,
            focusedContainerColor = containerColor,
            focusedContentColor = ink,
            pressedContainerColor = containerColor,
            pressedContentColor = ink,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border.None,
            focusedBorder = Border.None,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Column(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // 1. Header: timing/state + League · Location
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        Modifier.fillMaxWidth().height(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            when {
                                playing -> {
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(if (focused) colors.onPrimary else colors.success))
                                    FText("Playing", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = ink, maxLines = 1)
                                }
                                isLive -> {
                                    FranklinLiveDot()
                                    FText("Live", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = ink, maxLines = 1)
                                }
                                isPost -> Box(
                                    Modifier
                                        .clip(RoundedCornerShape(SportsLiveHeroDefaults.BadgeRadius))
                                        .background(if (focused) colors.onPrimary.copy(alpha = 0.10f) else colors.surfaceContainerHigh)
                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                ) {
                                    FText("Final", style = type.monoTag.copy(fontWeight = FontWeight.SemiBold), color = if (focused) ink else dim, maxLines = 1)
                                }
                                isOff -> FText(
                                    text = sentenceCase(ev.status ?: "Postponed"),
                                    style = type.caption.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (focused) SportsLiveHeroDefaults.FocusedWarningInk else colors.warning,
                                    maxLines = 1,
                                )
                                else -> FText(
                                    text = mySportsTiming(ev, now, use24h),
                                    style = type.monoValue.copy(fontWeight = FontWeight.SemiBold),
                                    color = ink,
                                    maxLines = 1,
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (isLive && !playing) {
                                val shortStage = cornerStatus(ev, use24h, hideScores)
                                    .takeIf { it.isNotBlank() && it.length <= 12 && !it.equals("Live", true) }
                                if (shortStage != null) {
                                    FText(shortStage, style = type.caption, color = dim, maxLines = 1)
                                }
                            }
                            if (isRecording(ev)) {
                                FranklinLiveDot()
                            }
                            if (reminded) {
                                Icon(FranklinIcons.Notifications, contentDescription = "Reminder set", tint = dim, modifier = Modifier.size(13.dp))
                            }
                        }
                    }

                    val leagueLoc = listOfNotNull(league?.name, ev.subtitle).distinct().joinToString(" · ")
                    if (leagueLoc.isNotBlank()) {
                        FText(
                            text = leagueLoc,
                            style = type.caption,
                            color = dim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // 2. Teams block (22dp crests, 13.5sp sidebarLabel names, 14sp mono scores)
                if (sides.size == 2) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        sides.forEach { side ->
                            val isLoser = isPost && showScore && winner != null && side != winner
                            val rowInk = if (isLoser) dim else ink
                            val (scoreMain, oversSub) = if (showScore && sport == Sport.CRICKET) parseCricketScore(side.score) else (side.score.orEmpty() to null)
                            Row(
                                Modifier.fillMaxWidth().height(22.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TeamLogo(side.team, 22.dp)
                                FText(
                                    text = side.rankedName(),
                                    style = if (isLoser) loserNameStyle else teamNameStyle,
                                    color = rowInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (showScore && scoreMain.isNotBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        if (oversSub != null) {
                                            FText(oversSub.uppercase(Locale.ROOT), style = type.monoTag, color = dim, maxLines = 1)
                                        }
                                        FText(scoreMain, style = scoreStyle, color = rowInk, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    FText(
                        text = look?.headline ?: ev.title,
                        style = teamNameStyle,
                        color = ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // 3. Status / tour context line
                val statusLine = when {
                    isLive && !hideScores -> ev.situation ?: ev.status?.takeIf { !it.equals("Live", true) }
                    isPost && !hideScores -> ev.status?.takeIf { !it.equals("Final", true) && !it.equals("FT", true) }
                    else -> ev.note
                }
                if (!statusLine.isNullOrBlank()) {
                    val (winPrefix, rest) = if (isPost && !hideScores) splitWinnerPhrase(statusLine) else (null to statusLine)
                    if (winPrefix != null) {
                        FText(
                            text = buildAnnotatedString {
                                pushStyle(SpanStyle(color = ink, fontWeight = FontWeight.Medium))
                                append(winPrefix)
                                pop()
                                append(rest.orEmpty())
                            },
                            style = type.caption,
                            color = dim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        FText(
                            text = statusLine,
                            style = type.caption,
                            color = if (isLive && !focused) colors.onSurface.copy(alpha = 0.82f) else dim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // 4. End-to-end 1dp divider + 1-line watch bar
            Box(Modifier.fillMaxWidth().height(1.dp).background(dividerColor))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!channel.isNullOrBlank() && !isPost) {
                    Row(
                        Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(if (focused) SportsLiveHeroDefaults.FocusedSuccessInk else colors.success),
                        )
                        FText(
                            text = channel,
                            style = type.caption.copy(fontWeight = FontWeight.Medium),
                            color = if (focused) SportsLiveHeroDefaults.FocusedSuccessInk else ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (extraChannels > 0) {
                        FText("+$extraChannels", style = type.monoTag, color = dim, maxLines = 1)
                    }
                } else {
                    FText(
                        text = if (isPost) "Highlights & replay" else "No channels yet",
                        style = type.caption,
                        color = if (isPost) dim else muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ top bar helpers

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
                },
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(start = 5.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LeagueMark(league, 18.dp)
        Spacer(Modifier.width(6.dp))
        FText(
            league.short.takeIf { it.length <= 8 } ?: league.name,
            color = if (focused) colors.onPrimary else colors.onSurface,
            style = FranklinTheme.typography.buttonCompact,
            maxLines = 1,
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
