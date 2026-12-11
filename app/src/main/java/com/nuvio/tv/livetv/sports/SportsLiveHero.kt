package com.nuvio.tv.livetv.sports

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinLiveDot
import com.jio.franklin.ui.components.onDpadHorizontal
import com.jio.franklin.ui.components.tvPointerClick
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Reusable Jetpack Compose for TV defaults for the My Sports "Live Now" hero card
 * and its beside companion panel, aligned 1:1 with `core-ui` (`FranklinTheme`, `FranklinShapes`,
 * `FranklinLayout`, `FranklinMotion`) on the 960x540dp TV viewport.
 */
internal object SportsLiveHeroDefaults {
    /** Total height of the hero + beside companion pair (fits above Row 1 with bottom safe area). */
    val SectionHeight: Dp = 176.dp

    /** Horizontal gap between the Live Now hero card and its beside companion card. */
    val ColumnGap: Dp = 16.dp

    /** Weight ratio matching Paper `aT9Q` (492dp : 388dp inside 896dp content width). */
    const val HeroWeight: Float = 1.27f
    const val CompanionWeight: Float = 1f

    /** Card padding and inner radii (concentric with `FranklinShapes.CardRadius = 20.dp`). */
    val CardPaddingHorizontal: Dp = 16.dp
    val CardPaddingTop: Dp = 12.dp
    val CardPaddingBottom: Dp = 10.dp
    val BadgeHeight: Dp = 18.dp
    val BadgeRadius: Dp = FranklinShapes.concentric(FranklinShapes.CardRadius, 14.dp) // 6.dp
    val TeamCrestSize: Dp = 24.dp
    val CompanionFooterHeight: Dp = 32.dp

    /** Secondary and muted ink alphas on the focused pure-white primary surface (matches FranklinGridCell). */
    const val FocusedSecondaryAlpha: Float = 0.68f
    const val FocusedMutedAlpha: Float = 0.44f
    const val FocusedDividerAlpha: Float = 0.12f

    /** Dark-on-light semantic inks when the hero surface turns pure white on focus. */
    val FocusedSuccessInk: Color = Color(0xFF166534)
    val FocusedSuccessContainer: Color = Color(0x1A166534)
    val FocusedWarningInk: Color = Color(0xFFB45309)
}

/** Immutable UI state for a single team row inside [SportsLiveHeroCard]. */
@Immutable
internal data class SportsLiveHeroTeam(
    val id: String,
    val team: TeamInfo,
    val displayName: String,
    val scoreMain: String? = null,
    val scoreSub: String? = null,
    val isFollowed: Boolean = false,
)

/** Immutable UI state for [SportsLiveHeroCard]. */
@Immutable
internal data class SportsLiveHeroState(
    val eventId: String,
    val leagueName: String,
    val subtitle: String? = null,
    val teams: List<SportsLiveHeroTeam>,
    val headlineFallback: String,
    val statusText: String,
    val matchedChannelCount: Int = 0,
    val isReminded: Boolean = false,
    val activeIndex: Int = 0,
    val totalCount: Int = 1,
)

/** Immutable UI state for one channel row inside [SportsLiveCompanionCard]. */
@Immutable
internal data class SportsCompanionChannel(
    val key: String,
    val name: String,
    val subtitle: String? = null,
    val isGuideConfirmed: Boolean = false,
    val qualityBadge: String? = null,
)

/** Immutable content state for [SportsLiveCompanionCard]. */
@Immutable
internal sealed interface SportsCompanionContent {
    @Immutable
    data class Channels(
        val totalMatched: Int,
        val visibleChannels: List<SportsCompanionChannel>,
        val extraCount: Int,
    ) : SportsCompanionContent

    @Immutable
    data class Empty(
        val headerMeta: String = "0 MATCHED",
        val title: String,
        val body: String,
    ) : SportsCompanionContent
}

/** Maps a LIVE [SportsEvent] into an immutable [SportsLiveHeroState]. */
internal fun SportsEvent.toLiveHeroState(
    follows: SportsFollows,
    use24h: Boolean,
    hideScores: Boolean,
    matchedCount: Int,
    activeIndex: Int,
    totalCount: Int,
): SportsLiveHeroState {
    val league = SportsCatalog.league(leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val orderedSides = ordered(sport)
    val showScore = hasScore && !hideScores && state != GameState.OFF
    val teamRows = if (orderedSides.size == 2) {
        orderedSides.map { side ->
            val (main, sub) = if (showScore && sport == Sport.CRICKET) {
                parseCricketScore(side.score)
            } else {
                (side.score.orEmpty() to null)
            }
            SportsLiveHeroTeam(
                id = side.team.id,
                team = side.team,
                displayName = side.rankedName(),
                scoreMain = main.takeIf { showScore && it.isNotBlank() },
                scoreSub = sub?.takeIf { showScore && it.isNotBlank() },
                isFollowed = follows.followsTeam(leagueId, side.team.id),
            )
        }
    } else {
        emptyList()
    }
    val look = if (teamRows.isEmpty()) eventLook(this, league) else null
    val statusLine = when {
        !hideScores && !situation.isNullOrBlank() -> situation
        !hideScores && !status.isNullOrBlank() && !status.equals("Live", ignoreCase = true) -> status
        else -> cornerStatus(this, use24h, hideScores).takeIf { it.isNotBlank() } ?: "Live now"
    }
    return SportsLiveHeroState(
        eventId = id,
        leagueName = league?.name.orEmpty(),
        subtitle = subtitle?.takeIf { it.isNotBlank() } ?: note?.takeIf { it.isNotBlank() },
        teams = teamRows,
        headlineFallback = look?.headline ?: title,
        statusText = statusLine,
        matchedChannelCount = matchedCount,
        isReminded = follows.reminders.any { it.eventId == id },
        activeIndex = activeIndex,
        totalCount = totalCount,
    )
}

/**
 * Complete side-by-side Live Now Hero + Beside Companion section for My Sports.
 * Intended to be placed inside a `LazyColumn` item (never pinned sticky above rows).
 */
@Composable
internal fun SportsLiveHeroSection(
    ev: SportsEvent,
    activeIndex: Int,
    totalCount: Int,
    follows: SportsFollows,
    settings: SportsSettings,
    matches: List<ChannelMatch>,
    now: Long,
    use24h: Boolean,
    viewModel: SportsViewModel?,
    heroModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    onStep: (Int) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val heroState = remember(ev, follows, use24h, settings.hideScores, matches.size, activeIndex, totalCount) {
        ev.toLiveHeroState(
            follows = follows,
            use24h = use24h,
            hideScores = settings.hideScores,
            matchedCount = matches.size,
            activeIndex = activeIndex,
            totalCount = totalCount,
        )
    }
    val footerCounter = if (totalCount > 1) "${activeIndex + 1} OF $totalCount" else null

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(SportsLiveHeroDefaults.SectionHeight),
        horizontalArrangement = Arrangement.spacedBy(SportsLiveHeroDefaults.ColumnGap),
    ) {
        SportsLiveHeroCard(
            state = heroState,
            onStep = onStep,
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = heroModifier
                .weight(SportsLiveHeroDefaults.HeroWeight)
                .fillMaxHeight(),
        )
        if (viewModel != null) {
            SportsLiveCompanionHost(
                ev = ev,
                matches = matches,
                settings = settings,
                viewModel = viewModel,
                now = now,
                use24h = use24h,
                footerCounter = footerCounter,
                modifier = Modifier
                    .weight(SportsLiveHeroDefaults.CompanionWeight)
                    .fillMaxHeight(),
            )
        }
    }
}

/**
 * Pure Jetpack Compose for TV Live Now Hero Card built on `androidx.tv.material3.Surface`.
 *
 * Uses exact `FranklinTheme` colors, `FranklinTypographyTokens` (`rowTitleFocused`, `buttonCompact`,
 * `caption`, `monoTag`), `FranklinShapes.Card`, `FranklinMotion.fastEffects()`, `tvPointerClick`,
 * and `onDpadHorizontal` for multi-match stepping.
 */
@Composable
internal fun SportsLiveHeroCard(
    state: SportsLiveHeroState,
    onStep: (Int) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val cardShape = FranklinShapes.Card

    val containerColor by animateColorAsState(
        targetValue = if (focused) colors.primary else colors.surfaceContainerLow,
        animationSpec = FranklinMotion.fastEffects(),
        label = "sportsLiveHeroContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = if (focused) colors.onPrimary else colors.onSurface,
        animationSpec = FranklinMotion.fastEffects(),
        label = "sportsLiveHeroContent",
    )
    val secondaryInk = if (focused) {
        colors.onPrimary.copy(alpha = SportsLiveHeroDefaults.FocusedSecondaryAlpha)
    } else {
        colors.onSurfaceVariant
    }
    val mutedInk = if (focused) {
        colors.onPrimary.copy(alpha = SportsLiveHeroDefaults.FocusedMutedAlpha)
    } else {
        colors.onSurfaceMuted
    }
    val dividerColor = if (focused) {
        colors.onPrimary.copy(alpha = SportsLiveHeroDefaults.FocusedDividerAlpha)
    } else {
        colors.outline
    }

    val scoreStyle = remember(typography) {
        typography.monoValue.copy(
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.02).em,
        )
    }

    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        interactionSource = interactionSource,
        modifier = modifier
            .onDpadHorizontal(
                left = if (state.totalCount > 1) {
                    { onStep(-1); true }
                } else null,
                right = if (state.totalCount > 1) {
                    { onStep(1); true }
                } else null,
            )
            .tvPointerClick(shape = cardShape, onClick = onClick, onLongClick = onLongClick),
        shape = ClickableSurfaceDefaults.shape(shape = cardShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            contentColor = contentColor,
            focusedContainerColor = containerColor,
            focusedContentColor = contentColor,
            pressedContainerColor = containerColor,
            pressedContentColor = contentColor,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border.None,
            focusedBorder = Border.None,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // 1. Header: [● Live] League ··· [● N channels] + Venue/Stage subtitle
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = SportsLiveHeroDefaults.CardPaddingHorizontal,
                        end = SportsLiveHeroDefaults.CardPaddingHorizontal,
                        top = SportsLiveHeroDefaults.CardPaddingTop,
                    ),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LiveStatusPill(focused = focused, ink = contentColor)
                        if (state.leagueName.isNotBlank()) {
                            Text(
                                text = state.leagueName,
                                style = typography.buttonCompact,
                                color = if (focused) colors.onPrimary.copy(alpha = 0.86f) else colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                    }
                    if (state.matchedChannelCount > 0) {
                        ChannelCountPill(count = state.matchedChannelCount, focused = focused)
                    } else if (state.isReminded) {
                        Icon(
                            imageVector = FranklinIcons.Notifications,
                            contentDescription = "Reminder set",
                            tint = secondaryInk,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                if (!state.subtitle.isNullOrBlank()) {
                    Text(
                        text = state.subtitle,
                        style = typography.caption,
                        color = secondaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 2. Scoreboard: 2 team rows using core-ui rowTitleFocused (14sp) + 15sp mono scores
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SportsLiveHeroDefaults.CardPaddingHorizontal),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.teams.size == 2) {
                    state.teams.forEach { side ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(SportsLiveHeroDefaults.TeamCrestSize),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TeamLogo(side.team, SportsLiveHeroDefaults.TeamCrestSize)
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = side.displayName,
                                    style = typography.rowTitleFocused,
                                    color = contentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (side.isFollowed) {
                                    Icon(
                                        imageVector = Icons.Rounded.Star,
                                        contentDescription = "Following",
                                        tint = if (focused) SportsLiveHeroDefaults.FocusedWarningInk else colors.warning,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                            }
                            if (side.scoreMain != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (side.scoreSub != null) {
                                        Text(
                                            text = side.scoreSub.uppercase(Locale.ROOT),
                                            style = typography.monoTag,
                                            color = secondaryInk,
                                            maxLines = 1,
                                        )
                                    }
                                    Text(
                                        text = side.scoreMain,
                                        style = scoreStyle,
                                        color = contentColor,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = state.headlineFallback,
                        style = typography.rowTitleFocused,
                        color = contentColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 3. End-to-end 1dp divider + match status + pagination indicator
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(dividerColor),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = SportsLiveHeroDefaults.CardPaddingHorizontal,
                            end = SportsLiveHeroDefaults.CardPaddingHorizontal,
                            top = 9.dp,
                            bottom = SportsLiveHeroDefaults.CardPaddingBottom,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = state.statusText,
                        style = typography.caption.copy(fontWeight = FontWeight.Medium),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.totalCount > 1) {
                        HeroPaginationDots(
                            activeIndex = state.activeIndex,
                            count = state.totalCount,
                            activeColor = contentColor,
                            inactiveColor = mutedInk,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Stateful bridge for the beside companion card: resolves EPG guide lines & standings
 * and renders [SportsLiveCompanionCard] (or the mini standings table when applicable).
 */
@Composable
private fun SportsLiveCompanionHost(
    ev: SportsEvent,
    matches: List<ChannelMatch>,
    settings: SportsSettings,
    viewModel: SportsViewModel,
    now: Long,
    use24h: Boolean,
    footerCounter: String?,
    modifier: Modifier = Modifier,
) {
    val ranked = remember(matches) {
        matches.sortedByDescending { if (it.sure || it.program != null) 1 else 0 }
    }
    val shown = remember(ranked) { ranked.take(2) }
    val extraCount = (ranked.size - shown.size).coerceAtLeast(0)
    val clock = if (now > 0L) now else System.currentTimeMillis()
    var guideNow by remember(ev.id) { mutableStateOf<Map<String, com.nuvio.tv.livetv.model.EpgProgram?>>(emptyMap()) }
    val keys = remember(shown) {
        shown.filter { it.channel.sourceId != SportsAddonSource.SOURCE_ID }.map { it.channel.key }.distinct()
    }
    LaunchedEffect(ev.id, keys, clock / 60_000L) {
        if (keys.isEmpty()) return@LaunchedEffect
        guideNow = runCatching { viewModel.repo.nowAndNext(keys).mapValues { it.value.first } }.getOrDefault(guideNow)
    }

    // For a LIVE hero, matched "Watch live" channels always take priority over standings.
    if (ranked.isNotEmpty()) {
        val channelItems = remember(shown, guideNow, clock, use24h) {
            shown.map { m ->
                val rawGuide = if (m.channel.sourceId == SportsAddonSource.SOURCE_ID) {
                    null
                } else {
                    guideLine(ev, m, guideNow[m.channel.key], clock, use24h)
                }
                val confirmed = rawGuide?.kind == GuideKind.NOW || (rawGuide == null && (m.sure || m.program != null))
                val subtitle = when {
                    rawGuide != null -> listOfNotNull(rawGuide.text.takeIf { it.isNotBlank() }, rawGuide.detail?.takeIf { it.isNotBlank() }).joinToString(" · ")
                    confirmed -> "Guide confirmed · ${startLabel(ev, use24h)}"
                    else -> null
                }
                SportsCompanionChannel(
                    key = m.channel.key,
                    name = m.channel.name,
                    subtitle = subtitle,
                    isGuideConfirmed = confirmed,
                    qualityBadge = m.quality?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT),
                )
            }
        }
        SportsLiveCompanionCard(
            headerTitle = "Watch live",
            content = SportsCompanionContent.Channels(
                totalMatched = ranked.size,
                visibleChannels = channelItems,
                extraCount = extraCount,
            ),
            footerCounter = footerCounter,
            modifier = modifier,
        )
        return
    }

    // No matched channels yet: if this league has standings and scores aren't hidden, show MiniTable;
    // otherwise show the structured Watch live empty companion card.
    val league = SportsCatalog.league(ev.leagueId)
    val tables by viewModel.repo.standings.collectAsStateWithLifecycle()
    val table = tables[ev.leagueId]
    val canHaveTable = league != null && !settings.hideScores && viewModel.repo.mayHaveTable(league)
    var tableFailed by remember(ev.leagueId) { mutableStateOf(false) }
    LaunchedEffect(ev.leagueId, canHaveTable) {
        if (!canHaveTable || table != null) return@LaunchedEffect
        delay(350)
        tableFailed = viewModel.repo.standings(ev.leagueId) == null
    }

    when {
        canHaveTable && table != null -> {
            GameTablePanel(
                ev = ev,
                ms = matches,
                settings = settings,
                viewModel = viewModel,
                modifier = modifier,
                rowH = 20.dp,
                channelsWhenHidden = true,
                now = now,
                use24h = use24h,
                companionMode = true,
                footerCounter = footerCounter,
            )
        }
        canHaveTable && !tableFailed -> {
            SportsLiveCompanionCard(
                headerTitle = league?.name ?: "Table",
                content = SportsCompanionContent.Empty(
                    headerMeta = "LOADING",
                    title = "Loading league table…",
                    body = "Fetching current standings for ${league?.name ?: "this league"}.",
                ),
                footerCounter = footerCounter,
                modifier = modifier,
            )
        }
        else -> {
            SportsLiveCompanionCard(
                headerTitle = "Watch live",
                content = SportsCompanionContent.Empty(
                    headerMeta = "0 MATCHED",
                    title = "Not found on your channels yet",
                    body = "Checked automatically as the match updates. Press OK on the match to pick a channel.",
                ),
                footerCounter = footerCounter,
                modifier = modifier,
            )
        }
    }
}

/**
 * Pure Jetpack Compose for TV Beside Companion Card (`R20 / R6 / R20` connected group using
 * `FranklinShapes.groupedRow` and `FranklinShapes.GroupGap`, matching [SportsLiveHeroCard] height).
 */
@Composable
internal fun SportsLiveCompanionCard(
    headerTitle: String,
    content: SportsCompanionContent,
    footerCounter: String? = null,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Companion header row: title + matched status
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = headerTitle,
                style = typography.buttonCompact,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            when (content) {
                is SportsCompanionContent.Channels -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colors.success),
                        )
                        Text(
                            text = "${content.totalMatched} MATCHED",
                            style = typography.monoTag,
                            color = colors.onSurfaceMuted,
                            maxLines = 1,
                        )
                    }
                }
                is SportsCompanionContent.Empty -> {
                    Text(
                        text = content.headerMeta,
                        style = typography.monoTag,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                    )
                }
            }
        }

        // Connected vertical stack (`FranklinShapes.GroupGap` = 3dp seams, R20 outer / R6 inner)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
        ) {
            when (content) {
                is SportsCompanionContent.Channels -> {
                    val totalRows = content.visibleChannels.size + 1 // + connected footer strip
                    content.visibleChannels.forEachIndexed { index, channel ->
                        val shape = FranklinShapes.groupedRow(FranklinShapes.groupPosition(index, totalRows))
                        CompanionChannelRow(
                            channel = channel,
                            shape = shape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    }
                    val footerHint = when {
                        content.extraCount == 1 -> "+1 more channel · Press OK for all sources"
                        content.extraCount > 1 -> "+${content.extraCount} more channels · Press OK for all sources"
                        else -> "Press OK on match for info & sources"
                    }
                    CompanionFooterStrip(
                        leftText = footerHint,
                        rightText = footerCounter ?: if (content.extraCount > 0) "OK" else null,
                        shape = FranklinShapes.groupedRow(FranklinShapes.GroupPosition.Last),
                    )
                }

                is SportsCompanionContent.Empty -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(FranklinShapes.groupedRow(FranklinShapes.GroupPosition.First))
                            .background(colors.surfaceContainerLow)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                    ) {
                        Text(
                            text = content.title,
                            style = typography.body.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = content.body,
                            style = typography.caption,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CompanionFooterStrip(
                        leftText = "Press OK on match for info & sources",
                        rightText = footerCounter,
                        shape = FranklinShapes.groupedRow(FranklinShapes.GroupPosition.Last),
                    )
                }
            }
        }
    }
}

@Composable
private fun CompanionChannelRow(
    channel: SportsCompanionChannel,
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    Row(
        modifier = modifier
            .clip(shape)
            .background(colors.surfaceContainerLow)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = channel.name,
                style = typography.body.copy(fontWeight = FontWeight.Medium),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!channel.subtitle.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (channel.isGuideConfirmed) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(colors.success),
                        )
                    }
                    Text(
                        text = channel.subtitle,
                        style = typography.caption,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (!channel.qualityBadge.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .height(18.dp)
                    .clip(RoundedCornerShape(SportsLiveHeroDefaults.BadgeRadius))
                    .background(colors.surfaceContainer)
                    .padding(horizontal = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = channel.qualityBadge,
                    style = typography.monoTag,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CompanionFooterStrip(
    leftText: String,
    rightText: String?,
    shape: androidx.compose.ui.graphics.Shape,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(SportsLiveHeroDefaults.CompanionFooterHeight)
            .clip(shape)
            .background(colors.surfaceContainerLow)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = leftText,
            style = typography.caption,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!rightText.isNullOrBlank()) {
            Text(
                text = rightText,
                style = typography.monoTag,
                color = colors.onSurfaceMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LiveStatusPill(focused: Boolean, ink: Color) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val bg = if (focused) colors.onPrimary.copy(alpha = 0.08f) else colors.errorSurface
    val textColor = if (focused) ink else colors.error
    Row(
        modifier = Modifier
            .height(SportsLiveHeroDefaults.BadgeHeight)
            .clip(RoundedCornerShape(SportsLiveHeroDefaults.BadgeRadius))
            .background(bg)
            .padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        FranklinLiveDot()
        Text(
            text = "Live",
            style = typography.caption.copy(fontSize = 10.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold),
            color = textColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun ChannelCountPill(count: Int, focused: Boolean) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val bg = if (focused) SportsLiveHeroDefaults.FocusedSuccessContainer else colors.successSurface
    val fg = if (focused) SportsLiveHeroDefaults.FocusedSuccessInk else colors.success
    Row(
        modifier = Modifier
            .height(SportsLiveHeroDefaults.BadgeHeight)
            .clip(RoundedCornerShape(SportsLiveHeroDefaults.BadgeRadius))
            .background(bg)
            .padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(fg),
        )
        Text(
            text = if (count == 1) "1 channel" else "$count channels",
            style = typography.caption.copy(fontSize = 10.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold),
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun HeroPaginationDots(
    activeIndex: Int,
    count: Int,
    activeColor: Color,
    inactiveColor: Color,
) {
    val visibleDots = count.coerceAtMost(8)
    val activeDot = activeIndex.coerceIn(0, visibleDots - 1)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(visibleDots) { i ->
            Box(
                modifier = Modifier
                    .width(if (i == activeDot) 14.dp else 4.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(if (i == activeDot) activeColor else inactiveColor),
            )
        }
    }
}
