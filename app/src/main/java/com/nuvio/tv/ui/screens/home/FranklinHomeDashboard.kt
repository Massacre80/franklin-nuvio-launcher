package com.nuvio.tv.ui.screens.home

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.nuvio.tv.ui.util.localizedContentType
import com.jio.franklin.ui.components.FranklinPosterAspect
import com.jio.franklin.ui.components.FranklinPosterCard
import com.nuvio.tv.R
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.domain.model.ContentType
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.icons.FranklinHugeIcons
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.components.FranklinButtonEmphasis
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinButtonSize
import com.jio.franklin.ui.components.FranklinCarouselDefaults
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinHeroCarousel
import com.jio.franklin.ui.components.FranklinSkeletonBox
import com.jio.franklin.ui.components.FranklinSkeletonHost
import com.jio.franklin.ui.components.onDpadHorizontal
import com.jio.franklin.ui.components.rememberFranklinCarouselState
import com.jio.franklin.ui.theme.FranklinShapes

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.motion.FranklinScroll
import com.jio.franklin.ui.motion.rememberFranklinHorizontalShelfSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.Stable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Brush
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.foundation.layout.Spacer
import com.nuvio.tv.ui.components.bakedScrim
import androidx.compose.ui.graphics.Color
import com.nuvio.tv.core.apps.AppTileVisual
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Precision
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.LocalHomeScrollToTopTrigger
import com.nuvio.tv.LocalTopBarHasFocus
import com.nuvio.tv.core.apps.InstalledAppsViewModel
import com.nuvio.tv.core.launcher.WatchNextProgramItem
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.theme.InterFamily
import java.util.Locale

// Hero 960x367 on a 960x540 screen (68%): short enough that the row after Pinned Apps peeks
// above the bottom edge, the way Android TV launchers hint there is more below.
private const val FRANKLIN_HERO_HEIGHT_FRACTION = 0.62f
private val FRANKLIN_HERO_MIN_HEIGHT = 300.dp
private val FRANKLIN_HERO_MAX_HEIGHT = 400.dp

internal fun franklinHomeBringIntoViewDistance(
    offset: Float,
    size: Float,
    topMargin: Float,
    bottomMargin: Float,
): Float {
    return when {
        offset < topMargin -> offset - topMargin
        offset + size > bottomMargin -> offset - topMargin
        else -> 0f
    }
}

internal fun franklinHomeHeroHeight(screenHeightDp: Int): androidx.compose.ui.unit.Dp =
    (screenHeightDp.dp * FRANKLIN_HERO_HEIGHT_FRACTION).coerceIn(FRANKLIN_HERO_MIN_HEIGHT, FRANKLIN_HERO_MAX_HEIGHT)

/**
 * What the Home page shows out of the big [HomeUiState]. The rest of that state (watched marks, the
 * poster menus' pending flags, loading and error texts) changes often while Home is on screen; built
 * with [rememberFranklinHomeContent] this stays the same object then, so the page is skipped.
 */
data class FranklinHomeContent(
    val heroItems: List<MetaPreview>,
    val catalogRows: List<CatalogRow>,
    val homeRows: List<HomeRow>,
    val continueWatchingEnabled: Boolean,
    val continueWatchingItems: List<ContinueWatchingItem>,
    val catalogTypeSuffixEnabled: Boolean,
    val modernLandscapePostersEnabled: Boolean,
)

@Composable
internal fun rememberFranklinHomeContent(uiState: HomeUiState): FranklinHomeContent = remember(
    uiState.heroItems, uiState.catalogRows, uiState.homeRows, uiState.continueWatchingEnabled,
    uiState.continueWatchingItems, uiState.catalogTypeSuffixEnabled, uiState.modernLandscapePostersEnabled
) {
    FranklinHomeContent(
        heroItems = uiState.heroItems,
        catalogRows = uiState.catalogRows,
        homeRows = uiState.homeRows,
        continueWatchingEnabled = uiState.continueWatchingEnabled,
        continueWatchingItems = uiState.continueWatchingItems,
        catalogTypeSuffixEnabled = uiState.catalogTypeSuffixEnabled,
        modernLandscapePostersEnabled = uiState.modernLandscapePostersEnabled,
    )
}

/**
 * Paper `Home · 01 Main Dashboard (M3E)` — 100% Monochrome Graphite TV Launcher UI
 * backed directly by Nuvio's live HomeViewModel, InstalledAppsViewModel, and TvProvider WatchNext.
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FranklinHomeDashboard(
    homeContent: FranklinHomeContent,
    watchNextPrograms: List<WatchNextProgramItem>,
    onNavigateToDetail: (id: String, type: String, addonBaseUrl: String) -> Unit,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit,
    onLaunchWatchNext: (WatchNextProgramItem) -> Unit,
    onRetryCatalogs: () -> Unit,
    onNavigateToFolderDetail: (collectionId: String, folderId: String) -> Unit = { _, _ -> },
    onRequestLazyCatalogLoad: (catalogKey: String) -> Unit = {},
    /** Hold-OK menus of the Continue Watching, Watch Next and catalog tiles; null: none. */
    menuActions: FranklinHomeMenuActions? = null,
    appsViewModel: InstalledAppsViewModel = hiltViewModel(),
) {
    // The tile whose hold-OK menu is open (one at a time).
    var menuTileKey by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val heroHeight = franklinHomeHeroHeight(LocalConfiguration.current.screenHeightDp)
    val homeApps by appsViewModel.homeApps.collectAsStateWithLifecycle()
    val allApps by appsViewModel.apps.collectAsStateWithLifecycle()
    val pinnedApps = remember(homeApps, allApps) {
        // Only the apps pinned to Home (long-press on the Apps page: Pin to Home).
        homeApps
    }

    val heroCandidates = remember(homeContent.heroItems, homeContent.catalogRows) {
        val base = if (homeContent.heroItems.isNotEmpty()) {
            homeContent.heroItems
        } else {
            homeContent.catalogRows.flatMap { it.items }
        }
        base.distinctBy { it.id }.take(5)
    }

    // The rows Nuvio's own layouts draw (Settings decide which and in what order); add-on catalogs
    // only while that list is still being built.
    val homeRows = remember(homeContent.homeRows, homeContent.catalogRows) {
        homeContent.homeRows.ifEmpty { homeContent.catalogRows.map { HomeRow.Catalog(it) } }
            .filter { it !is HomeRow.Catalog || it.row.items.isNotEmpty() }
    }

    val heroCarouselState = rememberFranklinCarouselState()
    var heroHasFocus by remember { mutableStateOf(false) }

    // Keep about one catalog row composed beyond each edge of the screen. Rows are composed during
    // idle time between frames instead of as an "urgent" prefetch inside the frame that scrolls them
    // in (measured 6-46 ms per row on the box), and coming back up does not rebuild a row just left.
    val homeCacheWindow = remember { LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f) }
    val listState = rememberLazyListState(cacheWindow = homeCacheWindow)
    val heroAtTop by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset == 0
        }
    }
    val rowEmphasisScope = rememberCoroutineScope()
    val rowEmphasis = remember(rowEmphasisScope) { HomeRowEmphasisState(rowEmphasisScope) }
    val contentFocusRequester = LocalContentFocusRequester.current
    val topBarHasFocus = LocalTopBarHasFocus.current
    val scrollToTopTrigger = LocalHomeScrollToTopTrigger.current
    val screenPadding = com.nuvio.tv.LocalLauncherScreenPadding.current

    LaunchedEffect(Unit) {
        if (!topBarHasFocus) {
            repeat(2) { withFrameNanos {} }
            if (!topBarHasFocus) {
                runCatching { contentFocusRequester.requestFocus() }
            }
        }
        withFrameNanos {}
        listState.scrollToItem(0, 0)
    }

    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > 0) {
            listState.animateScrollToItem(0, 0)
        }
    }

    // Home places the focused row itself, but glides with the theme's scroll curve (core-ui
    // FranklinScroll, provided as LocalBringIntoViewSpec), whatever that currently is.
    val themeBringIntoViewSpec = LocalBringIntoViewSpec.current
    val homeBringIntoViewSpec = remember(listState, themeBringIntoViewSpec) {
        object : BringIntoViewSpec {
            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            override val scrollAnimationSpec: AnimationSpec<Float> = themeBringIntoViewSpec.scrollAnimationSpec

            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float
            ): Float {
                // Any focus inside the hero shows the whole hero: scroll the rest of the way to the
                // top. Done here (not with a separate scroll call) so focus bring-into-view and the
                // return-to-top are one scroll and can't cancel each other.
                if (heroHasFocus && listState.firstVisibleItemIndex == 0) {
                    return -listState.firstVisibleItemScrollOffset.toFloat()
                }
                // Keep the Hero + Pinned Apps rock-solid at scroll (0,0) with zero jumping
                // when navigating between Watch Now / Details / Watchlist or visible top rows.
                if (listState.firstVisibleItemIndex == 0 &&
                    listState.firstVisibleItemScrollOffset == 0 &&
                    offset >= 0f &&
                    offset + size <= containerSize
                ) {
                    return 0f
                }
                // Leave room for the floating navigation and its row header when focused rows
                // are brought upward; otherwise D-pad scrolling can tuck the header under it.
                return franklinHomeBringIntoViewDistance(
                    offset = offset,
                    size = size,
                    topMargin = containerSize * 0.18f,
                    bottomMargin = containerSize * 0.88f,
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FranklinTheme.colors.surface)
    ) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides homeBringIntoViewSpec) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 42.dp),
        // Hero (62% of the screen) + this gap leave the first poster row's top peeking above the edge.
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "paper_hero", contentType = "paper_hero") {
            // Auto-advance only while Home is in front. Its timer is a plain delay, so it kept
            // flipping pages while another app was open; coming back then had to lay out the new
            // page and run its crossfade in the first frames, the close transition's hitch.
            // Read here (the hero item's own scope), so a pause/resume recomposes only the hero.
            val homeResumed by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight)
                    // The return to the top is the bring-into-view spec's job alone
                    // (homeBringIntoViewSpec): it re-reads the target every frame, so once the
                    // hero is the first visible item it carries on to offset 0. A second
                    // animateScrollToItem here only cancelled that scroll mid-glide.
                    .onFocusChanged { state ->
                        heroHasFocus = state.hasFocus
                        if (state.hasFocus) rowEmphasis.onRowFocused(HomeRowEmphasisState.HeroRow)
                    }
            ) {
                val openHero: (MetaPreview) -> Unit = { hero -> onNavigateToDetail(hero.id, hero.apiType, "") }
                val openSettings: () -> Unit = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                PrefetchHeroNeighbours(heroCandidates, heroCarouselState.activePage)
                FranklinHeroCarousel(
                    state = heroCarouselState,
                    pageCount = heroCandidates.size,
                    // Art is full-bleed; text and actions stay inside the launcher safe area.
                    contentPadding = PaddingValues(
                        start = FranklinLayout.ScreenMarginHorizontal,
                        end = FranklinLayout.ScreenMarginHorizontal,
                        top = screenPadding.calculateTopPadding(),
                        bottom = FranklinCarouselDefaults.ContentBottomPadding
                    ),
                    modifier = Modifier.fillMaxSize(),
                    autoAdvanceMillis = if (heroAtTop && homeResumed.isAtLeast(Lifecycle.State.RESUMED)) FranklinCarouselDefaults.AutoAdvanceMillis else null,
                    // Read while the art's layer is updated: scrolling re-positions the picture
                    // without recomposing the hero.
                    scrolledAway = {
                        if (listState.firstVisibleItemIndex > 0) 1f
                        else listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.let { h ->
                            if (h > 0) listState.firstVisibleItemScrollOffset.toFloat() / h else 0f
                        } ?: 0f
                    },
                    background = { page -> FranklinHeroArt(heroCandidates.getOrNull(page)) },
                    content = { page -> FranklinHeroText(heroCandidates.getOrNull(page)) },
                    actions = {
                        val hero = heroCandidates.getOrNull(heroCarouselState.activePage)
                        // Paper Home hero: connected Primary / Secondary / Tertiary actions.
                        // LEFT on the first and RIGHT on the last page the carousel; focus stays put.
                        FranklinButtonGroup {
                            FranklinConnectedButton(
                                text = if (hero != null) "Watch Now" else "Refresh",
                                leadingIcon = FranklinHugeIcons.Play,
                                position = FranklinShapes.GroupPosition.First,
                                emphasis = FranklinButtonEmphasis.High,
                                size = FranklinButtonSize.Compact,
                                onClick = { if (hero != null) openHero(hero) else onRetryCatalogs() },
                                modifier = Modifier
                                    .focusRequester(contentFocusRequester)
                                    .onDpadHorizontal(left = heroCarouselState::previous)
                            )
                            FranklinConnectedButton(
                                text = if (hero != null) "Details" else "Settings",
                                leadingIcon = FranklinHugeIcons.Info,
                                position = FranklinShapes.GroupPosition.Middle,
                                emphasis = FranklinButtonEmphasis.High,
                                size = FranklinButtonSize.Compact,
                                onClick = { if (hero != null) openHero(hero) else openSettings() }
                            )
                            FranklinConnectedButton(
                                text = "Watchlist",
                                leadingIcon = FranklinHugeIcons.Bookmark,
                                position = FranklinShapes.GroupPosition.Last,
                                emphasis = FranklinButtonEmphasis.High,
                                size = FranklinButtonSize.Compact,
                                onClick = { if (hero != null) openHero(hero) else onRetryCatalogs() },
                                modifier = Modifier.onDpadHorizontal(right = heroCarouselState::next)
                            )
                        }
                    }
                )
            }
        }

        // 2. Paper Pinned Apps Row (60.dp full-width rounded-rectangle Graphite tiles)
        if (pinnedApps.isNotEmpty()) {
            item(key = "paper_pinned_apps", contentType = "paper_pinned_apps") {
                HomeRowEmphasis(rowEmphasis, row = 1) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FranklinRowHeader(
                        title = "Pinned Apps",
                        trailing = "${pinnedApps.size} APPS"
                    )
                    FranklinPinnedAppsRow(apps = pinnedApps, viewModel = appsViewModel, upTarget = contentFocusRequester)
                }
                }
            }
        }

        // 3. Continue Watching Row (16:9 cards — merges Nuvio + TvProvider WatchNext)
        // Nuvio's Continue Watching switch (Layout settings) hides Nuvio's own items; the TV's
        // Watch Next programs from other apps stay.
        val continueWatching = if (homeContent.continueWatchingEnabled) homeContent.continueWatchingItems else emptyList()
        if (continueWatching.isNotEmpty() || watchNextPrograms.isNotEmpty()) {
            item(key = "paper_continue_watching", contentType = "paper_continue_watching") {
                HomeRowEmphasis(rowEmphasis, row = 2) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // No source tag: it named the app's sync service (a brand), not anything useful.
                    FranklinRowHeader(
                        title = "Continue Watching",
                        trailing = if (menuActions != null) stringResource(R.string.home_menu_hint) else null
                    )
                    val cwCacheWindow = remember { LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f) }
                    val cwContext = LocalContext.current
                    val cwContainer = FranklinTheme.colors.surfaceContainer
                    val cwPainter = remember(cwContainer) { ColorPainter(cwContainer) }
                    val horizontalPivotSpec = rememberFranklinHorizontalShelfSpec(FranklinLayout.ScreenMarginHorizontal)
                    CompositionLocalProvider(LocalBringIntoViewSpec provides horizontalPivotSpec) {
                    LazyRow(
                        modifier = Modifier.focusRestorer(),
                        cacheWindow = cwCacheWindow,
                        contentPadding = PaddingValues(horizontal = FranklinLayout.ScreenMarginHorizontal, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(
                            continueWatching,
                            key = { item ->
                                when (item) {
                                    is ContinueWatchingItem.InProgress -> "cw_${item.progress.contentId}_${item.progress.videoId}"
                                    is ContinueWatchingItem.NextUp -> "nu_${item.info.contentId}_${item.info.videoId}"
                                }
                            },
                            contentType = { "cw_tile" }
                        ) { item ->
                            val tileKey = when (item) {
                                is ContinueWatchingItem.InProgress -> "cw_${item.progress.contentId}_${item.progress.videoId}"
                                is ContinueWatchingItem.NextUp -> "nu_${item.info.contentId}_${item.info.videoId}"
                            }
                            Box {
                                FranklinContinueWatchingCard(
                                    item = item,
                                    context = cwContext,
                                    containerPainter = cwPainter,
                                    onFocused = {},
                                    onClick = { onContinueWatchingClick(item) },
                                    onLongClick = menuActions?.let { { menuTileKey = tileKey } }
                                )
                                if (menuActions != null && menuTileKey == tileKey) {
                                    ContinueWatchingMenu(item = item, actions = menuActions, onDismiss = { menuTileKey = null })
                                }
                            }
                        }
                        items(
                            watchNextPrograms,
                            key = { "wn_${it.id}" },
                            contentType = { "watch_next_tile" }
                        ) { program ->
                            val tileKey = "wn_${program.id}"
                            Box {
                                FranklinWatchNextCard(
                                    program = program,
                                    context = cwContext,
                                    containerPainter = cwPainter,
                                    onFocused = {},
                                    onClick = { onLaunchWatchNext(program) },
                                    onLongClick = { menuTileKey = tileKey }
                                )
                                if (menuTileKey == tileKey) {
                                    WatchNextMenu(program = program, onOpen = { onLaunchWatchNext(program) }, onDismiss = { menuTileKey = null })
                                }
                            }
                        }
                    }
                    }
                }
                }
            }
        }

        // 3b. Live Now / IPTV Row (auto-hides if no IPTV playlist configured)
        item(key = "paper_live_now", contentType = "paper_live_now") {
            HomeRowEmphasis(rowEmphasis, row = 3) {
            com.nuvio.tv.livetv.home.LiveTvHomeRow(
                hideUnlessFocused = false,
                above = false,
                startPadding = FranklinLayout.ScreenMarginHorizontal,
                titleStyle = TextStyle(
                    fontFamily = InterFamily,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = FranklinTheme.colors.onSurface
                )
            )
            }
        }

        // 4. Nuvio's home rows, exactly as set in Settings: catalogs switched off for Home are left
        // out, in the saved order, with collections and Live TV / On Demand rows where they were put.
        // (homeRows is the list Nuvio's own layouts draw; catalogRows is only the add-on catalogs.)
        itemsIndexed(
            items = homeRows,
            key = { _, row -> row.franklinKey() },
            // Rows of the same kind share a shape: one scrolled off the top is reused for the one
            // coming in at the bottom instead of being composed from scratch.
            contentType = { _, row -> row::class }
        ) { rowIndex, homeRow ->
            HomeRowEmphasis(rowEmphasis, row = HomeRowEmphasisState.FirstCatalogRow + rowIndex) {
            when (homeRow) {
                is HomeRow.Catalog -> FranklinCatalogRowSection(
                row = homeRow.row,
                showTypeInTitle = homeContent.catalogTypeSuffixEnabled,
                useLandscapePosters = homeContent.modernLandscapePostersEnabled,
                onItemFocused = {},
                onItemClick = { meta ->
                    onNavigateToDetail(meta.id, meta.apiType, homeRow.row.addonBaseUrl)
                },
                menuTileKey = menuTileKey,
                posterMenu = menuActions?.posterMenu,
                onItemLongClick = menuActions?.let { actions ->
                    { tileKey, meta ->
                        menuTileKey = tileKey
                        actions.posterLongPress(meta, homeRow.row.addonBaseUrl)
                    }
                },
                onMenuDismiss = {
                    menuTileKey = null
                    menuActions?.dismissPosterMenu?.invoke()
                }
            )
                is HomeRow.CollectionRow -> com.nuvio.tv.ui.components.CollectionRowSection(
                    collection = homeRow.collection,
                    onFolderClick = onNavigateToFolderDetail,
                    onItemFocused = {}
                )
                is HomeRow.LiveRow -> com.nuvio.tv.livetv.home.HomeLiveRowSection(
                    rowKey = homeRow.key,
                    style = com.nuvio.tv.livetv.home.HomeLiveRowStyle.fromPoster(
                        posterWidth = FranklinLayout.PosterTileWidth,
                        posterHeight = FranklinLayout.PosterTileWidth * 1.5f,
                        startPadding = FranklinLayout.ScreenMarginHorizontal,
                        cornerRadius = 16.dp,
                        titleStyle = FranklinRowTitleStyle,
                        cardSpacing = FranklinLayout.TileGap
                    ).copy(landscape = homeContent.modernLandscapePostersEnabled)
                )
                // Not loaded yet: a row-sized skeleton that asks for its catalog once the list
                // composes it (on screen or one row ahead), so rows keep loading as you scroll.
                is HomeRow.PlaceholderCatalog -> FranklinPlaceholderRowSection(
                    row = homeRow,
                    landscape = homeContent.modernLandscapePostersEnabled,
                    onRequestLoad = onRequestLazyCatalogLoad
                )
            }
            }
        }
    }
    }
    }
}

/**
 * Which Home row has the focus, for the rows' emphasis (Google TV's browse rows): the focused row
 * at full strength, rows above it at 20 %, rows below it at 60 %. The hero is row 0 and is never
 * dimmed itself.
 *
 * One animated number, the focused row's position, glides from the old row to the new one in
 * [FranklinMotion.Duration.Base] ms; each row derives its alpha from its distance to that
 * position while its layer is drawn ([HomeRowEmphasis]). So a focus move recomposes nothing, only
 * the two rows whose alpha changes re-record their layer, and a key press that arrives mid-fade
 * carries on from where the fade is.
 */
@Stable
private class HomeRowEmphasisState(private val scope: CoroutineScope) {
    private val position = Animatable(HeroRow.toFloat())

    private var seeded = false

    fun onRowFocused(row: Int) {
        if (!seeded) {
            // The first focus after Home is (re)built, e.g. back on the tile that was left:
            // start there instead of sweeping down from the hero.
            seeded = true
            scope.launch { position.snapTo(row.toFloat()) }
            return
        }
        if (position.targetValue == row.toFloat()) return
        scope.launch { position.animateTo(row.toFloat(), FranklinMotion.tween(FranklinMotion.Duration.Base)) }
    }

    /** Read only while drawing (inside `graphicsLayer { }`). */
    fun alphaOf(row: Int): Float {
        val distance = row - position.value
        return when {
            distance <= -1f -> AboveAlpha
            distance < 0f -> FocusedAlpha + (AboveAlpha - FocusedAlpha) * -distance
            distance < 1f -> FocusedAlpha + (BelowAlpha - FocusedAlpha) * distance
            else -> BelowAlpha
        }
    }

    companion object {
        const val HeroRow = 0
        /** Rows 1..3 are Pinned Apps, Continue Watching and Live Now; the catalog rows follow. */
        const val FirstCatalogRow = 4
        private const val FocusedAlpha = 1f
        private const val AboveAlpha = 0.2f
        private const val BelowAlpha = 0.6f
    }
}

/**
 * One Home row (its title and its shelf) under [HomeRowEmphasisState]. The alpha is a layer
 * property read in the draw phase; ModulateAlpha applies it to each draw of the row instead of
 * rendering the row into an offscreen buffer first (too costly per row on the Mali-G31).
 */
@Composable
private fun HomeRowEmphasis(state: HomeRowEmphasisState, row: Int, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.hasFocus) state.onRowFocused(row) }
            .graphicsLayer {
                alpha = state.alphaOf(row)
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            }
    ) {
        content()
    }
}

private fun MetaPreview.heroArtUrl(): String? =
    background?.takeIf { it.isNotBlank() } ?: poster?.takeIf { it.isNotBlank() }

/** One request shape for display and prefetch, so both share a Coil memory-cache entry. */
private fun heroArtRequest(context: android.content.Context, url: String): ImageRequest =
    ImageRequest.Builder(context)
        .data(url)
        // Close to the frame's real size on a 1080p panel, so the art is never upscaled.
        .size(1280, 720)
        .precision(Precision.INEXACT)
        .allowHardware(true)
        .build()

/** Warm the art of the pages either side of [page] so carousel crossfades never wait on the network. */
@Composable
private fun PrefetchHeroNeighbours(heroes: List<MetaPreview>, page: Int) {
    val context = LocalContext.current
    LaunchedEffect(heroes, page) {
        if (heroes.size < 2) return@LaunchedEffect
        val loader = coil3.SingletonImageLoader.get(context)
        listOf(page + 1, page - 1).distinct().forEach { i ->
            val url = heroes[Math.floorMod(i, heroes.size)].heroArtUrl() ?: return@forEach
            loader.enqueue(heroArtRequest(context, url))
        }
    }
}

@Composable
private fun FranklinHeroArt(hero: MetaPreview?) {
    val context = LocalContext.current
    Box(modifier = Modifier.fillMaxSize()) {
        // Google TV / Android TV immersive hero: the 16:9 backdrop is drawn at the screen's own
        // 16:9 size (full width, full height), anchored to the top, so the whole frame is shown
        // and nothing is cropped. It is taller than the hero, so it runs on behind the first row,
        // which sits over its faded lower part (the next row "peeks" over the art). Scrims are
        // part of the same frame: left for the text column, bottom into the page surface.
        val artUrl = hero?.heroArtUrl()
        // The frame appears once its picture is ready: a page whose art is still loading draws
        // nothing (not a flat dark frame over the page it replaces, which flashed), then the
        // picture and its scrims fade in together. Art already in memory shows at once.
        val shown = remember(artUrl) { androidx.compose.animation.core.Animatable(if (artUrl == null) 1f else 0f) }
        val composedAt = remember(artUrl) { android.os.SystemClock.uptimeMillis() }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .wrapContentHeight(align = Alignment.Top, unbounded = true)
                .aspectRatio(16f / 9f)
                .graphicsLayer {
                    alpha = shown.value
                    // Once the picture is fully in, the picture and its scrim are kept as one
                    // texture: one full-screen draw per frame while the page scrolls instead of
                    // two (picture, then the scrim blended over it). While fading in, the alpha is
                    // applied per draw, so no buffer is re-rendered on those frames.
                    compositingStrategy =
                        if (shown.value >= 1f) androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                        else androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                }
                .then(if (artUrl == null) Modifier.background(FranklinTheme.colors.surface) else Modifier)
        ) {
            if (artUrl != null) {
                val heroRequest = remember(context, artUrl) { heroArtRequest(context, artUrl) }
                AsyncImage(
                    model = heroRequest,
                    contentDescription = hero?.name,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    onSuccess = {
                        scope.launch {
                            if (android.os.SystemClock.uptimeMillis() - composedAt < 48L) shown.snapTo(1f)
                            else shown.animateTo(
                                1f,
                                androidx.compose.animation.core.tween(
                                    com.jio.franklin.ui.motion.FranklinMotion.Duration.Slow,
                                    easing = com.jio.franklin.ui.motion.FranklinMotion.Ease.Standard
                                )
                            )
                        }
                    },
                    // A picture that can't load still lets the text column's scrim show.
                    onError = { scope.launch { shown.snapTo(1f) } },
                    modifier = Modifier.fillMaxSize()
                )
            }
            // Both scrims (left fade for the text column, eased fade into the page) as ONE draw of a
            // small pre-rendered bitmap. Two full-screen multi-stop gradients were evaluated per
            // pixel by the GPU every frame (the box's Mali-G31 is ALU-bound on them); a bilinear
            // texture lookup of the same, smooth ramps looks identical and costs a fraction.
            // Drawn horizontal-then-vertical, the order the two gradient layers were drawn in, so
            // the result over the art is the same (source-over is associative).
            val surface = FranklinTheme.colors.surface
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .bakedScrim(key = "homeHeroScrim" to surface, width = 480, height = 270) {
                        // Dark only under the text column, the art's right side stays bright.
                        drawRect(
                            Brush.horizontalGradient(
                                0.0f to surface.copy(alpha = 0.94f),
                                0.22f to surface.copy(alpha = 0.80f),
                                0.40f to surface.copy(alpha = 0.42f),
                                0.55f to surface.copy(alpha = 0.12f),
                                0.70f to Color.Transparent,
                                1.0f to Color.Transparent
                            )
                        )
                        // Eased fade into the page: clear over the hero's upper part, mostly page
                        // colour by the hero's bottom edge (~62% of the frame).
                        drawRect(
                            Brush.verticalGradient(
                                0.34f to Color.Transparent,
                                0.44f to surface.copy(alpha = 0.22f),
                                0.53f to surface.copy(alpha = 0.56f),
                                0.62f to surface.copy(alpha = 0.82f),
                                0.72f to surface.copy(alpha = 0.95f),
                                0.84f to surface,
                                1.0f to surface
                            )
                        )
                    }
            )
        }
    }
}

/** IMDb brand colours (brand mark, not theme colours). */
private val ImdbYellow = Color(0xFFF5C518)
private val ImdbInk = Color(0xFF121212)

/** One chip style for every hero metadata chip: 18dp tall, 4dp radius, 6dp side padding. */
@Composable
private fun HeroChip(
    text: String,
    style: TextStyle,
    container: Color = FranklinTheme.colors.primaryContainer.copy(alpha = 0.8f),
    content: Color = FranklinTheme.colors.onSurface,
    bordered: Boolean = true,
) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .height(18.dp)
            .clip(shape)
            .background(container)
            .then(if (bordered) Modifier.border(1.dp, FranklinTheme.colors.outlineStrong, shape) else Modifier)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, style = style, color = content, maxLines = 1)
    }
}

/** "sci-fi & fantasy" -> "Sci-Fi & Fantasy". */
private fun String.toTitleCase(): String =
    split(' ').joinToString(" ") { word ->
        word.split('-').joinToString("-") { part -> part.replaceFirstChar { it.titlecase(Locale.US) } }
    }

/**
 * Hero "year · runtime · genres" line, all in the body face (Inter): "2026 · 59 min · Drama".
 * Tight 4dp gaps around muted dots.
 */
@Composable
private fun HeroMetaLine(hero: MetaPreview?) {
    val typography = FranklinTheme.typography
    val colors = FranklinTheme.colors
    val numeric = listOfNotNull(
        hero?.releaseInfo?.takeIf { it.isNotBlank() }?.take(4),
        hero?.runtime?.takeIf { it.isNotBlank() }?.trim()?.lowercase(Locale.US)
    )
    val genres = hero?.genres.orEmpty().filter { it.isNotBlank() }.take(2).map { it.trim().toTitleCase() }
    // Nothing known about the title yet: no line (it used to show a brand and device name).
    if (numeric.isEmpty() && genres.isEmpty()) return
    val parts: List<String> = numeric + genres
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        parts.forEachIndexed { index, text ->
            if (index > 0) {
                Text(text = "·", style = typography.caption, color = colors.onSurfaceMuted)
            }
            Text(
                text = text,
                style = typography.caption,
                color = colors.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun FranklinHeroText(hero: MetaPreview?) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Metadata row: [Series] [PG-13]  2026 · 59 MIN · Drama  [IMDb] 8.1
        // All metadata is the body face (Inter), numbers included.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val typeLabel = when {
                hero == null -> "AOSP 17 TV"
                hero.apiType.equals("series", ignoreCase = true) -> "Series"
                else -> "Movie"
            }
            HeroChip(
                text = typeLabel,
                style = FranklinTheme.typography.caption.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            )
            hero?.ageRating?.takeIf { it.isNotBlank() }?.let { cert ->
                HeroChip(
                    text = cert.uppercase(Locale.US),
                    style = FranklinTheme.typography.caption.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                )
            }
            HeroMetaLine(hero)
            hero?.imdbRating?.takeIf { it > 0f }?.let { score ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HeroChip(
                        text = "IMDb",
                        style = FranklinTheme.typography.caption.copy(fontSize = 10.sp, fontWeight = FontWeight.ExtraBold),
                        container = ImdbYellow,
                        content = ImdbInk,
                        bordered = false
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f", score),
                        style = FranklinTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = FranklinTheme.colors.onSurface
                    )
                }
            }
        }

        // Clearlogo OR crisp Inter Display Title
        val logoUrl = hero?.logo?.takeIf { it.isNotBlank() }
        if (logoUrl != null) {
            val logoRequest = remember(logoUrl) {
                ImageRequest.Builder(context)
                    .data(logoUrl)
                    .size(480, 120)
                    .precision(Precision.INEXACT)
                    .allowHardware(true)
                    .build()
            }
            AsyncImage(
                model = logoRequest,
                contentDescription = hero.name,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                modifier = Modifier
                    .heightIn(max = 52.dp)
                    .widthIn(max = 320.dp)
            )
        } else {
            Text(
                text = hero?.name ?: "Your TV, unified.",
                fontFamily = InterFamily,
                fontSize = 30.sp,
                fontWeight = FontWeight.SemiBold,
                color = FranklinTheme.colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 460.dp)
            )
        }

        // 2-line description
        Text(
            text = hero?.description?.takeIf { it.isNotBlank() }
                ?: "Launch your streaming apps below, watch Live TV, or configure Stremio addons in Settings.",
            fontFamily = InterFamily,
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            color = Color(0xFFC4C7D4),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 430.dp)
        )
    }
}

private fun HomeRow.franklinKey(): String = when (this) {
    is HomeRow.Catalog -> "${row.addonId}_${row.apiType}_${row.catalogId}"
    is HomeRow.CollectionRow -> "collection_${collection.id}"
    is HomeRow.LiveRow -> key
    is HomeRow.PlaceholderCatalog -> stableCatalogKey
}

private val FranklinRowTitleStyle = TextStyle(
    fontFamily = InterFamily,
    fontSize = 13.5.sp,
    fontWeight = FontWeight.SemiBold,
)

@Composable
private fun FranklinRowHeader(
    title: String,
    trailing: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = FranklinLayout.ScreenMarginHorizontal),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontFamily = InterFamily,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = FranklinTheme.colors.onSurface,
            // Static label: hinted, pixel-aligned glyphs (Animated renders it unhinted and soft).
            style = TextStyle(textMotion = TextMotion.Static)
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                style = FranklinTheme.typography.caption,
                color = FranklinTheme.colors.onSurfaceMuted
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FranklinContinueWatchingCard(
    item: ContinueWatchingItem,
    context: android.content.Context,
    containerPainter: ColorPainter,
    onFocused: (String?) -> Unit,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val title = when (item) {
        is ContinueWatchingItem.InProgress -> item.progress.name
        is ContinueWatchingItem.NextUp -> item.info.name
    }
    val subtitle = when (item) {
        is ContinueWatchingItem.InProgress -> {
            val s = item.progress.season
            val e = item.progress.episode
            if (s != null && e != null) "S$s · E$e" else stringResource(R.string.type_movie)
        }
        is ContinueWatchingItem.NextUp -> "S${item.info.season} · E${item.info.episode}"
    }
    val art = when (item) {
        is ContinueWatchingItem.InProgress -> item.customLandscapePoster ?: item.episodeThumbnail ?: item.progress.backdrop ?: item.progress.poster
        is ContinueWatchingItem.NextUp -> item.customLandscapePoster ?: item.info.thumbnail ?: item.info.backdrop ?: item.info.poster
    }
    val progressFrac = when (item) {
        is ContinueWatchingItem.InProgress -> {
            if (item.progress.duration > 0L) (item.progress.position.toFloat() / item.progress.duration.toFloat()).coerceIn(0.05f, 1f)
            else 0.15f
        }
        is ContinueWatchingItem.NextUp -> 0.04f
    }
    FranklinHomeTile(
        title = title,
        caption = subtitle,
        imageModel = art,
        landscape = true,
        context = context,
        containerPainter = containerPainter,
        progress = progressFrac,
        onFocused = { onFocused(art) },
        onClick = onClick,
        onLongClick = onLongClick
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FranklinWatchNextCard(
    program: WatchNextProgramItem,
    context: android.content.Context,
    containerPainter: ColorPainter,
    onFocused: (String?) -> Unit,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val frac = if (program.durationMs > 0L) {
        (program.playbackPositionMs.toFloat() / program.durationMs.toFloat()).coerceIn(0.05f, 1f)
    } else 0.1f
    FranklinHomeTile(
        title = program.title,
        caption = program.subtitle ?: program.appLabel,
        tag = program.appLabel,
        imageModel = program.thumbnailUri ?: program.posterArtUri,
        landscape = true,
        context = context,
        containerPainter = containerPainter,
        progress = frac,
        onFocused = { onFocused(program.thumbnailUri ?: program.posterArtUri) },
        onClick = onClick,
        onLongClick = onLongClick
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FranklinCatalogRowSection(
    row: CatalogRow,
    /** Nuvio's "catalog type suffix" setting: "Popular" -> "Popular Movies". */
    showTypeInTitle: Boolean,
    useLandscapePosters: Boolean = true,
    onItemFocused: (MetaPreview) -> Unit,
    onItemClick: (MetaPreview) -> Unit,
    /** The tile whose hold-OK menu is open, and that menu once it is built. */
    menuTileKey: String? = null,
    posterMenu: FranklinHomeMenuModel? = null,
    onItemLongClick: ((tileKey: String, MetaPreview) -> Unit)? = null,
    onMenuDismiss: () -> Unit = {},
) {
    val typePlural = when (row.type) {
        ContentType.MOVIE -> stringResource(R.string.type_movies)
        ContentType.SERIES -> stringResource(R.string.type_series_plural)
        else -> ""
    }
    // One clean title per row: "Popular Movies", "Popular Series". No separate type label, and no
    // doubling when the catalog is already named for its type ("Trending Movies").
    val cleanTitle = remember(row.catalogName, row.addonName, typePlural, showTypeInTitle) {
        val name = row.catalogName.ifBlank { row.addonName }.trim().replaceFirstChar { it.titlecase(Locale.US) }
        if (!showTypeInTitle || typePlural.isEmpty() || name.contains(typePlural, ignoreCase = true)) name
        else "$name $typePlural"
    }
    val rowContext = LocalContext.current
    val rowContainer = FranklinTheme.colors.surfaceContainer
    val rowPainter = remember(rowContainer) { ColorPainter(rowContainer) }
    val rowCacheWindow = remember { LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f) }
    val visibleItems = remember(row.items) { row.items.take(18) }
    val horizontalPivotSpec = rememberFranklinHorizontalShelfSpec(FranklinLayout.ScreenMarginHorizontal)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FranklinRowHeader(title = cleanTitle)
        CompositionLocalProvider(LocalBringIntoViewSpec provides horizontalPivotSpec) {
        LazyRow(
            modifier = Modifier.focusRestorer(),
            cacheWindow = rowCacheWindow,
            contentPadding = PaddingValues(horizontal = FranklinLayout.ScreenMarginHorizontal, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(FranklinLayout.TileGap)
        ) {
            itemsIndexed(
                visibleItems,
                key = { idx, item -> "${row.catalogId}_${item.id}_$idx" },
                contentType = { _, _ -> "home_tile" }
            ) { idx, item ->
                val tileKey = "${row.catalogId}_${item.id}_$idx"
                val artwork = if (useLandscapePosters) {
                    item.background?.takeIf { it.isNotBlank() } ?: item.poster
                } else {
                    item.poster?.takeIf { it.isNotBlank() } ?: item.background
                }
                // Same tile as Discover (Paper): maturity chip left, IMDb chip right, "year · type".
                Box {
                FranklinHomeTile(
                    title = item.name,
                    caption = listOfNotNull(
                        item.releaseInfo?.take(4)?.takeIf { it.isNotBlank() },
                        localizedContentType(rowContext, item.apiType).takeIf { it.isNotBlank() }
                    ).joinToString(" · "),
                    tag = item.ageRating?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT),
                    rating = item.imdbRating?.takeIf { it > 0f }?.let { String.format(Locale.ROOT, "%.1f", it) },
                    imageModel = artwork,
                    landscape = useLandscapePosters,
                    context = rowContext,
                    containerPainter = rowPainter,
                    onFocused = { onItemFocused(item) },
                    onClick = { onItemClick(item) },
                    onLongClick = onItemLongClick?.let { { it(tileKey, item) } }
                )
                if (posterMenu != null && menuTileKey == tileKey) PosterMenu(posterMenu, onDismiss = onMenuDismiss)
                }
            }
        }
        }
    }
}


/**
 * A home catalog that hasn't been fetched yet: its title and a row of empty tiles at the real
 * row's size (so the list doesn't jump when it fills), not focusable. Composing it requests the
 * catalog; once loaded the row is replaced by the real one, or dropped if the catalog is empty.
 */
@Composable
private fun FranklinPlaceholderRowSection(
    row: HomeRow.PlaceholderCatalog,
    landscape: Boolean,
    onRequestLoad: (String) -> Unit,
) {
    LaunchedEffect(row.catalogKey) { onRequestLoad(row.catalogKey) }
    val tileWidth = if (landscape) FranklinLayout.LandscapeTileWidth else FranklinLayout.PosterTileWidth
    val aspect = if (landscape) FranklinPosterAspect.Landscape else FranklinPosterAspect.Portrait
    FranklinSkeletonHost {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FranklinRowHeader(title = row.displayTitle)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = FranklinLayout.ScreenMarginHorizontal),
                horizontalArrangement = Arrangement.spacedBy(FranklinLayout.TileGap)
            ) {
                repeat(if (landscape) 4 else 6) {
                    FranklinSkeletonBox(
                        modifier = Modifier
                            .width(tileWidth)
                            .aspectRatio(aspect),
                        shape = FranklinShapes.MediaCard,
                    )
                }
            }
        }
    }
}

/**
 * Home media tile: the design system's [FranklinPosterCard] at the shared tile width, with a
 * decode-sized image request (posters ~220x330, stills ~320x180) to keep rows light on the box.
 */
@Composable
private fun FranklinHomeTile(
    title: String,
    caption: String?,
    imageModel: Any?,
    landscape: Boolean,
    context: android.content.Context,
    containerPainter: ColorPainter,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    tag: String? = null,
    rating: String? = null,
    progress: Float? = null,
) {
    val request = remember(imageModel, landscape, context) {
        imageModel?.let {
            ImageRequest.Builder(context)
                .data(it)
                .size(if (landscape) 320 else 220, if (landscape) 180 else 330)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .crossfade(false)
                .build()
        }
    }
    FranklinPosterCard(
        title = title,
        caption = caption,
        tag = tag,
        rating = rating,
        progress = progress,
        aspectRatio = if (landscape) FranklinPosterAspect.Landscape else FranklinPosterAspect.Portrait,
        onClick = onClick,
        onLongClick = onLongClick,
        // The tile's container colour is painted by the image's placeholder/error/fallback
        // instead, so it is only drawn while there is no artwork (not under every poster).
        drawContainer = false,
        modifier = Modifier
            .width(if (landscape) FranklinLayout.LandscapeTileWidth else FranklinLayout.PosterTileWidth)
            .onFocusChanged { if (it.isFocused) onFocused() },
    ) {
        AsyncImage(
            model = request,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            placeholder = containerPainter,
            error = containerPainter,
            fallback = containerPainter,
            modifier = Modifier.fillMaxSize()
        )
    }
}
