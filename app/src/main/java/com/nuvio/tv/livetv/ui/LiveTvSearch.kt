package com.nuvio.tv.livetv.ui

import com.jio.franklin.ui.components.FranklinInitialFocusEffect
import com.jio.franklin.ui.components.isTvSelectKey
import com.jio.franklin.ui.components.tvPointerClick
import com.jio.franklin.ui.motion.franklinFocusLift
import com.jio.franklin.ui.motion.rememberFranklinHorizontalShelfSpec
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.R
import com.nuvio.tv.livetv.data.LiveTvRepository
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Precision
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.ui.theme.InterFamily
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

data class LiveSearchHit(
    val channel: LiveChannel,
    /** The program to show on the card: what's on now, or the upcoming show that matched. */
    val program: EpgProgram?,
    val matchedProgram: Boolean
)

class LiveTvSearchResults(
    val hits: List<LiveSearchHit>,
    val use24h: Boolean,
    val nowMs: Long = System.currentTimeMillis(),
    val open: (LiveSearchHit) -> Unit,
    val posterFor: suspend (LiveSearchHit) -> String?,
    internal val viewModel: LiveTvViewModel? = null,
    /** Playlist id -> name, shown on each card when you have more than one playlist. */
    val playlistNames: Map<String, String> = emptyMap(),
    /** The channel playing behind the search (picked once with OK), or null. */
    val previewKey: String? = null,
    /** Plays [LiveSearchHit] behind the search (TiviMate style); OK again on it goes full screen. */
    val preview: (LiveSearchHit) -> Unit = {},
    /** Total visible channels configured across playlists (for Search entry telemetry). */
    val totalChannelCount: Int = 0
)

private const val MAX_HITS = 200
private const val UPCOMING_WINDOW_MS = 6L * 60 * 60 * 1000

/** Words after a channel's name that only say which copy it is (its quality). */
internal val QUALITY_WORDS = setOf("hd", "fhd", "uhd", "sd", "4k", "hevc", "h265", "backup", "1080p", "720p")

/** The channel's name without its region prefix and quality tags: "US: TNT HD" -> "tnt". */
internal fun cleanChannelName(name: String): String =
    name.substringAfterLast(':').substringAfterLast('|').trim().lowercase()
        .split(' ', '-', '_').filter { it.isNotEmpty() && it !in QUALITY_WORDS }.joinToString(" ")

/** What was typed, the way names are compared: lower case, without quality words ("tnt hd" -> "tnt"). */
internal fun cleanSearchQuery(q: String): String =
    q.lowercase().split(' ').filter { it.isNotEmpty() && it !in QUALITY_WORDS }.joinToString(" ")
        .ifEmpty { q.lowercase() }

/**
 * A channel name's ranking words: its [cleanName] (see [cleanChannelName]), the words in it, and
 * its copy's [rank] (see [qualityRank]). Made only for the channels a search matched, while that
 * search runs. They used to be made for every channel of every playlist as soon as Live TV
 * opened, which is what the first guide waited for on big playlists.
 */
internal class ChannelSearchName(name: String) {
    val cleanWords: List<String> = name.substringAfterLast(':').substringAfterLast('|').trim().lowercase()
        .split(' ', '-', '_').filter { it.isNotEmpty() && it !in QUALITY_WORDS }
    val cleanName: String = cleanWords.joinToString(" ")
    val rank: Int = qualityRank(name)

    /** As [nameMatchTier], for a query already through [cleanSearchQuery]. */
    fun tier(cleanQuery: String): Int = when {
        cleanName == cleanQuery -> 0
        cleanName.startsWith(cleanQuery) -> 1
        cleanWords.any { it.startsWith(cleanQuery) } -> 2
        else -> 3
    }
}

/** How good this copy is, best first: 4K, then FHD, HD, no tag, SD, and backups last. */
internal fun qualityRank(name: String): Int {
    val words = name.lowercase().split(' ', '-', '_', '|', ':', '(', ')', '[', ']').filter { it.isNotEmpty() }.toSet()
    return when {
        "backup" in words -> 5
        words.any { it == "4k" || it == "uhd" || it == "2160p" } -> 0
        words.any { it == "fhd" || it == "1080p" } -> 1
        words.any { it == "hd" || it == "720p" || it == "hevc" || it == "h265" } -> 2
        "sd" in words -> 4
        else -> 3
    }
}

/** 0 = the channel's name is exactly [q], 1 = starts with it, 2 = a word in it starts with it, 3 = contains it. */
internal fun nameMatchTier(name: String, q: String): Int {
    // "US: CNN HD" / "UK | TNT Sports 1" -> "cnn" / "tnt sports 1": no region prefix, no quality tags.
    val words = name.substringAfterLast(':').substringAfterLast('|').trim().lowercase()
        .split(' ', '-', '_').filter { it.isNotEmpty() && it !in QUALITY_WORDS }
    val clean = words.joinToString(" ")
    // Quality words typed in the search ("tnt hd") are dropped like the ones in channel names.
    val query = q.lowercase().split(' ').filter { it.isNotEmpty() && it !in QUALITY_WORDS }.joinToString(" ")
        .ifEmpty { q.lowercase() }
    return when {
        clean == query -> 0
        clean.startsWith(query) -> 1
        words.any { it.startsWith(query) } -> 2
        else -> 3
    }
}

/**
 * Live TV matches for Nuvio's search screen: channels whose name matches, then channels
 * showing (now or in the next few hours) a program whose title matches.
 * [onOpened] is called after the channel starts playing, to show the full-screen player.
 */
@Composable
fun rememberLiveTvSearchResults(
    query: String,
    onOpened: () -> Unit,
    enabled: Boolean = true
): LiveTvSearchResults {
    // Live TV turned off for search (or hidden from the menu): Nuvio's search stays exactly as
    // it is without the fork — movies and series only. Live TV isn't even loaded here, so it
    // can't slow Nuvio's own search down.
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember {
        dagger.hilt.android.EntryPointAccessors.fromApplication(
            context.applicationContext, com.nuvio.tv.livetv.startup.LiveTvStartupEntryPoint::class.java
        ).liveTvPreferences()
    }
    val liveSettings by prefs.settings.collectAsStateWithLifecycle(initialValue = null)
    // Whose channels come first in the results: the "Channels from" pick in Sports settings, else
    // the TV's own region (its language/region setting). "" = no preference.
    val sportsJson by prefs.sportsSettingsJson.collectAsStateWithLifecycle(initialValue = null)
    val preferredRegion = remember(sportsJson) {
        val st = com.nuvio.tv.livetv.sports.SportsSettings.fromJson(sportsJson)
        st.channelRegion.ifBlank {
            com.nuvio.tv.livetv.sports.SportsCatalog.regionOf(st).takeIf { it != "OTHER" }.orEmpty()
        }
    }
    val s = liveSettings
    // What this search shows (by where it was opened from; see rememberSearchScope).
    if (s == null || !enabled) {
        return remember { LiveTvSearchResults(emptyList(), false, 0L, {}, { null }) }
    }
    return rememberLiveTvSearchResultsEnabled(query, onOpened, preferredRegion)
}

@Composable
private fun rememberLiveTvSearchResultsEnabled(
    query: String,
    onOpened: () -> Unit,
    preferredRegion: String,
    viewModel: LiveTvViewModel = hiltViewModel()
): LiveTvSearchResults {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val now by viewModel.now.collectAsStateWithLifecycle()
    val playlistNames by viewModel.playlistNames.collectAsStateWithLifecycle()
    val q = query.trim()
    // The channel playing behind the search, if one was picked.
    var previewKey by remember { mutableStateOf<String?>(null) }

    // Search once typing pauses (not on every letter), and off the main thread, so typing
    // stays smooth on slower devices with big playlists. Never keyed on the 30s [now] tick
    // or live EPG map updates so browsing results never jitters or resets pagination mid-scroll.
    val settled by produceState(initialValue = q, q) {
        if (q.length >= 2) delay(250)
        value = q
    }
    val hits by produceState(initialValue = emptyList<LiveSearchHit>(), settled, ui.allVisibleChannels, preferredRegion) {
        val q = settled
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            if (q.length < 2) return@withContext emptyList()
            val searchNow = viewModel.now.value
            val currentPrograms = viewModel.programs.value
            val out = ArrayList<LiveSearchHit>()
            val seen = HashSet<String>()
            // Every channel whose name matches, best match first (the exact name, then names that
            // start with it, then the rest). A search the next letter replaced stops here.
            val matched = ArrayList<LiveChannel>()
            for ((position, c) in ui.allVisibleChannels.withIndex()) {
                if ((position and 1023) == 0) ensureActive()
                if (c.name.contains(q, ignoreCase = true) || c.number.toString() == q) matched += c
            }
            val ranked = if (matched.size < 2) matched else {
                val cleanQuery = cleanSearchQuery(q)
                // The ranking words of the matched names only, made once each (not per comparison).
                val names = HashMap<String, ChannelSearchName>(matched.size)
                val tiers = HashMap<String, Int>(matched.size)
                for (c in matched) {
                    val name = ChannelSearchName(c.name)
                    names[c.key] = name
                    tiers[c.key] = if (c.number.toString() == q) 0 else name.tier(cleanQuery)
                }
                ensureActive()
                // Same match: names A to Z, and each name's copies best quality first.
                matched.sortedWith(
                    compareBy<LiveChannel>(
                        { tiers[it.key] ?: 3 },
                        { names[it.key]?.cleanName ?: cleanChannelName(it.name) },
                        { names[it.key]?.rank ?: qualityRank(it.name) }
                    )
                )
            }
            for (c in ranked) {
                if (out.size >= MAX_HITS) break
                val current = currentPrograms[c.key]?.firstOrNull { searchNow >= it.startMs && searchNow < it.stopMs }
                out += LiveSearchHit(c, current, matchedProgram = false)
                seen += c.key
            }
            if (out.size < MAX_HITS) {
                val matches = viewModel.searchUpcomingGuide(q,
                    ui.allVisibleChannels.asSequence().filter { it.key !in seen }.map { it.key }.toList(), searchNow, UPCOMING_WINDOW_MS)
                for (c in ui.allVisibleChannels) {
                    if (out.size >= MAX_HITS) break
                    if (c.key in seen) continue
                    val match = matches[c.key] ?: continue
                    out += LiveSearchHit(c, match, matchedProgram = true)
                }
            }
            out
        }
    }

    return LiveTvSearchResults(
        hits = hits,
        use24h = settings.use24HourClock,
        nowMs = now,
        open = { hit ->
            viewModel.preview(hit.channel)
            viewModel.markFullscreenOpened()
            onOpened()
        },
        posterFor = { hit ->
            val p = hit.program?.takeIf { !LiveTvRepository.isPlaceholderTitle(it.title) }
            when {
                !viewModel.settings.value.showPosters -> null
                // Sports: the channel's logo, never a guessed poster.
                com.nuvio.tv.livetv.data.LiveTvPosterResolver.isSports(hit.channel, hit.program) -> null
                p != null -> viewModel.posterFor(p.title, p, hit.channel) ?: p.icon
                // A 24/7 channel (no listing, or only the channel's own name all day): the
                // show's poster by the channel's name, as the guide shows it.
                else -> viewModel.channelPoster(hit.channel, hit.program)
            }
        },
        viewModel = viewModel,
        playlistNames = playlistNames,
        previewKey = previewKey,
        preview = { hit ->
            if (viewModel.settings.value.searchPreview) {
                viewModel.preview(hit.channel)
                previewKey = hit.channel.key
            }
        },
        totalChannelCount = ui.allVisibleChannels.size
    )
}

/**
 * Franklin Search v2 Live TV results row (Paper `Search v2 · 02 Results`):
 * 4-column 16:9 horizontal row matching `Home · Live Now` with borderless focus-lift cards,
 * live indicator + channel number pill, program title + remaining time + inline progress bar.
 *
 * OK on a channel plays it behind the search (when preview is enabled); OK again opens full screen.
 * Hold OK opens [ChannelQuickMenu].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LiveTvSearchRow(
    results: LiveTvSearchResults,
    modifier: Modifier = Modifier,
    entryFocusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    onSectionFocusChanged: ((Boolean) -> Unit)? = null
) {
    if (results.hits.isEmpty()) return
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val context = LocalContext.current
    var menuFor by remember { mutableStateOf<LiveSearchHit?>(null) }
    var focusedHit by remember(results.hits) { mutableStateOf<LiveSearchHit?>(null) }
    menuFor?.let { hit ->
        results.viewModel?.let { vm ->
            ChannelQuickMenu(hit.channel, vm, program = hit.program, onDismiss = { menuFor = null })
        }
    }
    val settingsNow = results.viewModel?.settings?.collectAsStateWithLifecycle()?.value
    val previewOn = settingsNow?.searchPreview ?: false
    val rowCacheWindow = remember {
        LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f)
    }

    val focusedSummary = remember(focusedHit, results.nowMs, results.playlistNames) {
        val hit = focusedHit ?: return@remember null
        val playlist = results.playlistNames[hit.channel.sourceId]
        val p = hit.program
        val timePart = when {
            p != null && results.nowMs >= p.startMs && results.nowMs < p.stopMs ->
                minutesLeftLabel(p.stopMs, results.nowMs)
            p != null && p.startMs > results.nowMs ->
                startsInLabel(p.startMs - results.nowMs)
            else -> null
        }
        listOfNotNull(hit.channel.name, playlist, timePart).joinToString(" · ")
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { onSectionFocusChanged?.invoke(it.hasFocus) },
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FranklinLayout.ScreenMarginHorizontal),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(colors.error)
                )
                Text(
                    text = stringResource(R.string.search_v2_scope_live),
                    fontFamily = InterFamily,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    style = TextStyle(textMotion = TextMotion.Static),
                    maxLines = 1
                )
                Text(
                    text = stringResource(R.string.search_v2_channels_count, results.hits.size),
                    style = typography.monoValue,
                    color = colors.onSurfaceMuted,
                    maxLines = 1
                )
            }
            if (!focusedSummary.isNullOrBlank()) {
                Text(
                    text = focusedSummary,
                    style = typography.caption,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 420.dp)
                )
            }
        }

        // The launcher's shelf rule: the highlighted card glides to the row's start (the screen
        // margin). Without its own rule the row took the results page's up-and-down one.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides
                rememberFranklinHorizontalShelfSpec(FranklinLayout.ScreenMarginHorizontal)
        ) {
        LazyRow(
            // A lazy row is a focus group already: the restorer goes straight on it.
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            cacheWindow = rowCacheWindow,
            contentPadding = PaddingValues(
                horizontal = FranklinLayout.ScreenMarginHorizontal,
                vertical = 6.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(FranklinLayout.TileGap)
        ) {
            itemsIndexed(
                items = results.hits,
                key = { _, hit -> hit.channel.key },
                contentType = { _, _ -> "live_search_card" }
            ) { index, hit ->
                FranklinLiveSearchCard(
                    hit = hit,
                    context = context,
                    nowMs = results.nowMs,
                    use24h = results.use24h,
                    posterFor = results.posterFor,
                    playing = hit.channel.key == results.previewKey,
                    modifier = Modifier
                        .width(FranklinLayout.LandscapeTileWidth)
                        .then(
                            if (index == 0 && entryFocusRequester != null) {
                                Modifier.focusRequester(entryFocusRequester)
                            } else {
                                Modifier
                            }
                        )
                        .focusProperties {
                            if (upFocusRequester != null) up = upFocusRequester
                        }
                        .onFocusChanged { if (it.isFocused) focusedHit = hit },
                    onClick = {
                        if (previewOn && hit.channel.key != results.previewKey) {
                            results.preview(hit)
                        } else {
                            results.open(hit)
                        }
                    },
                    onLongClick = { menuFor = hit }
                )
            }
        }
        }
    }
}

/**
 * The channel picked in search, playing full size behind the results under a dark veil so the
 * results stay readable. Goes when search closes (unless it was opened full screen).
 */
@Composable
fun LiveTvSearchPreview(results: LiveTvSearchResults, modifier: Modifier = Modifier) {
    val vm = results.viewModel ?: return
    if (results.previewKey == null) return
    androidx.compose.runtime.DisposableEffect(vm) {
        vm.playback.attach()
        onDispose { vm.playback.detach() }
    }
    val playback by vm.playback.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    // Back on search after a details page (the player was let go meanwhile): start it again.
    LaunchedEffect(results.previewKey) {
        val key = results.previewKey ?: return@LaunchedEffect
        if (vm.playback.state.value.channelKey != key) {
            results.hits.firstOrNull { it.channel.key == key }?.let { vm.preview(it.channel) }
        }
    }
    Box(modifier = modifier) {
        LivePlayerSurface(
            player = vm.playback.player,
            subtitleAppearance = settings.subtitleAppearance,
            modifier = Modifier.fillMaxSize(),
            useSurfaceView = false,
            onAttached = { vm.playback.onSurfaceAttached() }
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)))
        playback.error?.let {
            PlayerStatusMessage(
                "Reconnecting…", it,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
                compact = true, loading = true
            )
        }
    }
}

private val LiveCardChipShape = RoundedCornerShape(8.dp)

/**
 * Borderless 16:9 Live TV Search Card matching Paper `Search v2 · 02 Results` & `Home · Live Now`.
 * GPU-only [franklinFocusLift] + cached specular hairline + downsampled Coil requests + draw-phase
 * scrim and progress bar (zero recompositions during focus animations).
 */
@Composable
private fun FranklinLiveSearchCard(
    hit: LiveSearchHit,
    context: android.content.Context,
    nowMs: Long,
    use24h: Boolean,
    posterFor: suspend (LiveSearchHit) -> String?,
    playing: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val shape = FranklinShapes.MediaCard
    val interactionSource = remember { MutableInteractionSource() }
    val focused = interactionSource.collectIsFocusedAsState()
    val longClicked = remember { booleanArrayOf(false) }
    // OK went down on this card (not on whatever had the highlight before it): only then does
    // letting go count as a press here. The press is also told to the card's lift, for its dip.
    val pressedDown = remember { booleanArrayOf(false) }
    val press = remember { arrayOfNulls<PressInteraction.Press>(1) }
    fun endPress(cancelled: Boolean) {
        val started = press[0] ?: return
        press[0] = null
        interactionSource.tryEmit(if (cancelled) PressInteraction.Cancel(started) else PressInteraction.Release(started))
    }
    // The highlight left (or the card went away) with OK still down: no press left hanging.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { endPress(cancelled = true) } }

    val p = hit.program
    val live = p != null && nowMs >= p.startMs && nowMs < p.stopMs
    val upcoming = p != null && p.startMs > nowMs
    val sports = remember(hit.channel.key, p?.title) {
        com.nuvio.tv.livetv.data.LiveTvPosterResolver.isSports(hit.channel, p)
    }
    val poster by produceState<String?>(initialValue = if (sports) null else p?.icon, p?.title, hit.channel.key) {
        if (sports) return@produceState
        // Give addon search a head start so poster lookups never compete with live results.
        delay(1_800)
        posterFor(hit)?.let { value = it }
    }
    val programTitle = remember(p?.title, hit.channel.name) {
        p?.title?.takeIf { !LiveTvRepository.isPlaceholderTitle(it) }?.let { titleMarks(it).title }
            ?: hit.channel.name
    }
    val initials = remember(hit.channel.name) { channelInitials(hit.channel.name) }
    val remainingLabel = when {
        playing -> stringResource(R.string.search_v2_playing_tag)
        live -> minutesLeftLabel(p!!.stopMs, nowMs).removeSuffix(" left")
        upcoming -> stringResource(R.string.search_v2_next_tag)
        else -> null
    }
    val topRightLabel = when {
        upcoming && p != null -> formatClock(p.startMs, use24h)
        hit.channel.number > 0 -> hit.channel.number.toString()
        else -> null
    }

    val restingOutline = colors.outline.copy(alpha = 0.55f)
    val specularEdge = Color.White.copy(alpha = 0.24f)
    val focusSheen = Color.White.copy(alpha = 0.05f)
    val surfaceScrim = colors.surface
    val fallbackBgHigh = colors.surfaceContainerHigh
    val fallbackBgLow = colors.surfaceContainerLow

    val posterRequest = remember(poster, context) {
        poster?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(480, 270)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .crossfade(false)
                .build()
        }
    }
    val logoRequest = remember(hit.channel.logo, context) {
        hit.channel.logo?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(220, 120)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .crossfade(false)
                .build()
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(16f / 9f)
            .franklinFocusLift(
                interactionSource = interactionSource,
                shape = shape,
            )
            .onKeyEvent { event ->
                if (!event.key.isTvSelectKey()) return@onKeyEvent false
                when (event.type) {
                    KeyEventType.KeyDown -> when (event.nativeKeyEvent.repeatCount) {
                        0 -> {
                            pressedDown[0] = true
                            // A hold whose release went to the menu it opened isn't still a hold.
                            longClicked[0] = false
                            endPress(cancelled = true)
                            PressInteraction.Press(Offset.Zero).let { press[0] = it; interactionSource.tryEmit(it) }
                        }
                        1 -> if (pressedDown[0]) {
                            longClicked[0] = true
                            // The menu's window may take the release: let the dip go now.
                            endPress(cancelled = true)
                            onLongClick()
                        }
                    }
                    KeyEventType.KeyUp -> {
                        val wasDown = pressedDown[0]
                        pressedDown[0] = false
                        endPress(cancelled = false)
                        if (longClicked[0]) longClicked[0] = false else if (wasDown) onClick()
                    }
                    else -> return@onKeyEvent false
                }
                true
            }
            .onFocusChanged {
                if (!it.isFocused) {
                    pressedDown[0] = false
                    longClicked[0] = false
                    endPress(cancelled = true)
                }
            }
            .focusable(interactionSource = interactionSource)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick { onClick(); true }
                onLongClick { onLongClick(); true }
            }
            .tvPointerClick(shape = shape, onLongClick = onLongClick, onClick = onClick)
            .drawWithCache {
                val hairline = Stroke(width = 0.75.dp.toPx())
                val insetOutline = shape.createOutline(
                    Size(size.width - hairline.width, size.height - hairline.width),
                    layoutDirection,
                    this,
                )
                val fullOutline = shape.createOutline(size, layoutDirection, this)
                onDrawWithContent {
                    drawContent()
                    if (focused.value) {
                        drawOutline(fullOutline, focusSheen)
                        translate(hairline.width / 2, hairline.width / 2) {
                            drawOutline(insetOutline, specularEdge, style = hairline)
                        }
                    } else {
                        translate(hairline.width / 2, hairline.width / 2) {
                            drawOutline(insetOutline, restingOutline, style = hairline)
                        }
                    }
                }
            }
            .clip(shape)
            .background(colors.surfaceContainer),
    ) {
        if (posterRequest != null) {
            AsyncImage(
                model = posterRequest,
                contentDescription = programTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val brush = Brush.radialGradient(
                            colors = listOf(fallbackBgHigh, fallbackBgLow),
                        )
                        onDrawBehind { drawRect(brush) }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (logoRequest != null) {
                    AsyncImage(
                        model = logoRequest,
                        contentDescription = hit.channel.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 34.dp, vertical = 28.dp)
                    )
                } else {
                    Text(
                        text = initials,
                        style = typography.headline,
                        color = colors.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }

        // Bottom scrim over lower 60% of tile, cached per size.
        Spacer(
            modifier = Modifier
                .matchParentSize()
                .drawWithCache {
                    val topY = size.height * 0.40f
                    val brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, surfaceScrim.copy(alpha = 0.92f)),
                        startY = topY,
                        endY = size.height,
                    )
                    onDrawBehind { drawRect(brush) }
                }
        )

        // Top row: channel pill left, live dot + channel number right.
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(LiveCardChipShape)
                    .background(colors.surface.copy(alpha = 0.80f))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = hit.channel.name,
                    style = typography.caption.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 122.dp)
                )
            }
            if (topRightLabel != null || live || playing) {
                Row(
                    modifier = Modifier
                        .clip(LiveCardChipShape)
                        .background(colors.surface.copy(alpha = 0.80f))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (live || playing) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(colors.error)
                        )
                    }
                    if (topRightLabel != null) {
                        Text(
                            text = topRightLabel,
                            style = typography.monoTag,
                            color = colors.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Bottom stack: program title + remaining time + draw-phase progress bar.
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = programTitle,
                    style = if (focused.value) {
                        typography.buttonCompact.copy(fontWeight = FontWeight.SemiBold)
                    } else {
                        typography.buttonCompact
                    },
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                )
                if (!remainingLabel.isNullOrBlank()) {
                    Text(
                        text = remainingLabel,
                        style = typography.monoTag,
                        color = if (playing) colors.primary else colors.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
            if (live) {
                val frac = p!!.progress(nowMs).coerceIn(0.03f, 1f)
                val trackColor = colors.onSurface.copy(alpha = 0.22f)
                val fillColor = colors.primary
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .drawBehind {
                            val r = CornerRadius(size.height / 2f, size.height / 2f)
                            drawRoundRect(color = trackColor, cornerRadius = r)
                            drawRoundRect(
                                color = fillColor,
                                size = Size(size.width * frac, size.height),
                                cornerRadius = r,
                            )
                        }
                )
            }
        }
    }
}

private fun startsInLabel(ms: Long): String {
    val min = (ms / 60_000L).coerceAtLeast(1)
    return when {
        min < 60 -> "in $min min"
        min < 24 * 60 -> "in ${min / 60}h ${min % 60}m"
        else -> "in ${min / (24 * 60)} days"
    }
}

/**
 * Hands a program title from Live TV to Nuvio's search screen, which picks it up once and
 * runs the search. From there the normal detail page streams it through your addons / debrid.
 */
object LiveTvSearchBridge {
    /**
     * Where search was opened from: the guide ([GUIDE]: its Search button, the Search key or
     * the channel menu), On Demand ([ON_DEMAND]), or anywhere else ([HOME]: everything shows).
     * What the guide and On Demand show is set in Live TV settings. Back to [HOME] when the
     * search screen closes.
     */
    val origin = kotlinx.coroutines.flow.MutableStateFlow(HOME)
    const val HOME = "home"
    const val GUIDE = "guide"
    const val ON_DEMAND = "ondemand"

    /** The title waiting to be searched, or null. The search screen collects this. */
    val pending = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    /** True when Live TV fullscreen was launched directly from Global Search; Back returns to Search. */
    @Volatile var returnToSearchRoute: Boolean = false

    fun takeReturnToSearch(): Boolean = returnToSearchRoute.also { returnToSearchRoute = false }

    fun clearReturnToSearch() { returnToSearchRoute = false }

    fun request(programTitle: String) {
        pending.value = cleanTitle(programTitle).ifBlank { programTitle.trim() }
    }

    fun consume(): String? = pending.value.also { pending.value = null }

    private val leadingTags = Regex("""^\s*(new|live|premiere|repeat|re-?run|encore|movie|film)\s*[:!\-–]\s*""", RegexOption.IGNORE_CASE)
    private val bracketed = Regex("""\s*[\[(][^\])]*[\])]\s*""")
    private val episodeCode = Regex("""\b[Ss]\d{1,2}\s*[Ee]\d{1,3}\b""")
    private val trailingEpisode = Regex("""\s*[-:–]\s*(episode|ep\.?|part)\s*\d+.*$""", RegexOption.IGNORE_CASE)

    /** "24/7", "24-7", "24/7:", "24x7", "(24/7)"… (marks a channel, never part of a show's name). */
    private val twentyFourSeven = Regex("""(?i)[\[(]?\b24\s*[/\\|\-x]?\s*7\b[\])]?\s*[:|\-–]?""")

    /** "(2012)" or "[2018]" at the end of a title: its release year, not part of the name. */
    private val trailingYear = Regex("""\s*[(\[]\s*((?:19|20)\d{2})\s*[)\]]\s*$""")

    /** The release year a title ends with ("American Pie: Reunion (2012)" -> 2012), if any. */
    internal fun yearInTitle(raw: String): Int? = trailingYear.find(raw.trim())?.groupValues?.get(1)?.toIntOrNull()

    /**
     * Small raised letters some providers put in titles and names ("ᴸᴵⱽᴱ", "ᴺᴱᵂ", "ᴴᴰ", "ʟɪᴠᴇ"):
     * superscript and small-capital letters, as one string of ordinary letters per run.
     */
    private const val SMALL = "ᴬᴮᴰᴱᴳᴴᴵᴶᴷᴸᴹᴺᴼᴾᴿᵀᵁⱽᵂᵃᵇᶜᵈᵉᶠᵍʰⁱʲᵏˡᵐⁿᵒᵖʳˢᵗᵘᵛʷˣʸᶻᶦᶫᶰᶸᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘʀꜱᴛᴜᴠᴡʏᴢ⁰¹²³⁴⁵⁶⁷⁸⁹⁺"
    private const val PLAIN = "abdeghijklmnoprtuvwabcdefghijklmnoprstuvwxyzilnuabcdefghijklmnoprstuvwyz0123456789+"
    private val smallRun = Regex("[$SMALL]+(?:\\s*[$SMALL]+)*")

    private fun plainOf(run: String): String = buildString {
        run.forEach { ch -> val i = SMALL.indexOf(ch); if (i >= 0) append(PLAIN[i]) }
    }

    /** The small raised words in [raw], as plain lower-case words ("ᴸᴵⱽᴱ" -> "live"). */
    internal fun smallWords(raw: String): List<String> = smallRun.findAll(raw).map { plainOf(it.value) }.toList()

    /** [raw] without the small raised words in [words] ("ᴸᴵⱽᴱ" when [words] has "live"). */
    internal fun withoutSmallWords(raw: String, words: Set<String>): String =
        if (raw.none { it in SMALL }) raw
        else raw.replace(smallRun) { m -> if (plainOf(m.value) in words) " " else m.value }.replace(Regex("\\s+"), " ").trim()

    /** [raw] without its small raised letters ("Monday Night Football ᴸᴵⱽᴱ" -> "Monday Night Football"). */
    internal fun withoutSmallMarks(raw: String): String =
        if (raw.none { it in SMALL }) raw else raw.replace(smallRun, " ").replace(Regex("\\s+"), " ").trim()

    internal fun cleanTitle(raw: String): String {
        // Small raised "ᴸᴵⱽᴱ" / "ᴺᴱᵂ" / "ᴴᴰ" marks aren't part of the name: searching with them
        // in found nothing, so those shows got no poster.
        var t = withoutSmallMarks(raw).trim().replace(trailingYear, "").replace(twentyFourSeven, " ")
        repeat(2) { t = t.replace(leadingTags, "") }
        t = t.replace(bracketed, " ")
            .replace(episodeCode, " ")
            .replace(trailingEpisode, "")
        return t.replace(Regex("""\s+"""), " ").trim().trimEnd(':', '-', '–').trim()
    }
}

/**
 * Long-press menu for a Live TV search result: favorites, groups, rename, renumber, hide.
 */
@Composable
private fun ChannelQuickMenu(channel: LiveChannel, viewModel: LiveTvViewModel, program: EpgProgram? = null, onDismiss: () -> Unit) {
    var step by remember { mutableStateOf("menu") }
    val first = remember { FocusRequester() }
    when (step) {
        "rename" -> TextInputDialog(
            title = "Rename channel",
            initial = channel.name,
            hint = "Leave empty to use the playlist name",
            confirmLabel = "Save",
            onDismiss = onDismiss,
            onConfirm = { viewModel.renameChannel(channel, it); onDismiss() }
        )
        "number" -> TextInputDialog(
            title = "Channel number",
            initial = channel.number.toString(),
            hint = "Leave empty to use the playlist number",
            confirmLabel = "Save",
            numeric = true,
            onDismiss = onDismiss,
            onConfirm = { viewModel.setChannelNumber(channel, it.trim().toIntOrNull()); onDismiss() }
        )
        "newgroup" -> TextInputDialog(
            title = "New group",
            initial = "",
            hint = "Group name",
            confirmLabel = "Save",
            onDismiss = onDismiss,
            onConfirm = { name -> viewModel.createGroupWith(name, channel); onDismiss() }
        )
        "group" -> GroupPickerDialog(
            channel = channel,
            groups = viewModel.copyTargets(channel),
            title = "Copy \"${channel.name}\" to…",
            onDismiss = onDismiss,
            onPick = { g -> viewModel.copyToGroup(g.id, channel); onDismiss() },
            onNewGroup = { step = "newgroup" }
        )
        else -> {
            val isFavorite = channel.key in viewModel.userState.value.favorites
            // The Calendar's bell for the show in this result (follow the show / put the movie on the Calendar).
            val bell = com.nuvio.tv.livetv.calendar.rememberLiveBell(program, channel)
            LiveDialog(onDismiss = onDismiss, width = 440.dp) {
                LiveText("${channel.number}  ${channel.name}", size = 20.sp, weight = FontWeight.Bold)
                LiveText(channel.group, color = NuvioTheme.colors.TextSecondary, size = 13.sp)
                Spacer(Modifier.height(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MenuItem(if (isFavorite) "Remove from favorites" else "Add to favorites", Modifier.focusRequester(first)) {
                        viewModel.toggleFavorite(channel)
                        onDismiss()
                    }
                    if (bell != null) MenuItem(bell.label) {
                        bell.toggle()
                        onDismiss()
                    }
                    MenuItem("Copy to group…") { step = "group" }
                    MenuItem("Rename channel…") { step = "rename" }
                    MenuItem("Change channel number…") { step = "number" }
                    MenuItem("Hide channel") {
                        viewModel.hideChannel(channel)
                        onDismiss()
                    }
                }
            }
            FranklinInitialFocusEffect(first)
        }
    }
}


/** What a search shows: Live TV, Nuvio's movies and series, your provider's On Demand. */
data class SearchScope(
    val live: Boolean,
    val catalog: Boolean,
    val onDemand: Boolean,
    /** The order the result sections appear in: "live", "ondemand" and "catalog". */
    val order: List<String> = SEARCH_SECTIONS
)

/** Nuvio's search sections, in their default order. */
val SEARCH_SECTIONS = listOf("live", "ondemand", "catalog")

/** A saved search order, with anything missing put back at the end (in the default order). */
fun parseSearchOrder(raw: String?): List<String> {
    val saved = raw.orEmpty().split(',').map { it.trim() }.filter { it in SEARCH_SECTIONS }.distinct()
    return saved + SEARCH_SECTIONS.filter { it !in saved }
}

/**
 * What this search shows, by where it was opened from: from the guide or On Demand, what's set
 * for it in Live TV settings (by default the guide shows Live TV, On Demand shows On Demand);
 * from anywhere else (Home, the side menu), everything.
 */
@Composable
fun rememberSearchScope(): SearchScope {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember {
        dagger.hilt.android.EntryPointAccessors.fromApplication(
            context.applicationContext, com.nuvio.tv.livetv.startup.LiveTvStartupEntryPoint::class.java
        ).liveTvPreferences()
    }
    val settings by prefs.settings.collectAsStateWithLifecycle(initialValue = null)
    val origin by LiveTvSearchBridge.origin.collectAsStateWithLifecycle()
    val s = settings ?: com.nuvio.tv.livetv.model.LiveTvSettings()
    return when (origin) {
        LiveTvSearchBridge.GUIDE -> SearchScope(s.guideSearchLive, s.guideSearchCatalog, s.guideSearchOnDemand)
        LiveTvSearchBridge.ON_DEMAND -> SearchScope(s.onDemandSearchLive, s.onDemandSearchCatalog, s.onDemandSearchOnDemand)
        else -> SearchScope(live = true, catalog = true, onDemand = true)
    }.let { if (!it.live && !it.catalog && !it.onDemand) SearchScope(true, true, true) else it }
        // Live TV or On Demand switched off (Settings → Menu & Features): none of their results.
        .let { it.copy(live = it.live && s.showInSidebar, onDemand = it.onDemand && s.onDemandEnabled) }
        .let { if (!it.live && !it.catalog && !it.onDemand) it.copy(catalog = true) else it }
        .copy(order = parseSearchOrder(s.searchOrder))
}
