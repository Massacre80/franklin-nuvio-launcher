package com.nuvio.tv.ui.screens.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Precision
import com.jio.franklin.ui.components.FranklinDropdownOption
import com.jio.franklin.ui.components.FranklinFilterDropdown
import com.jio.franklin.ui.components.FranklinFilterRow
import com.jio.franklin.ui.components.FranklinIconButton
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.components.FranklinPosterAspect
import com.jio.franklin.ui.components.FranklinPosterCard
import com.jio.franklin.ui.icons.FranklinHugeIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.screens.home.HeroBackdropState

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.components.EmptyScreenState
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.util.RtlKeyUtils
import com.nuvio.tv.ui.util.dpadVerticalFastScroll
import com.nuvio.tv.ui.util.localizedContentType
import com.nuvio.tv.ui.util.localizedGenreLabel

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun DiscoverSection(
    uiState: SearchUiState,
    watchedMovieIds: Set<String> = emptySet(),
    watchedSeriesIds: Set<String> = emptySet(),
    focusResults: Boolean,
    showBuiltInHeader: Boolean = true,
    firstItemFocusRequester: FocusRequester,
    /** Read where it is needed, not passed as a value: it changes on every D-pad step. */
    focusedItemIndex: () -> Int,
    shouldRestoreFocusedItem: Boolean,
    blockFilterFocus: Boolean = false,
    onRestoreFocusedItemHandled: () -> Unit,
    onNavigateToDetail: (String, String, String) -> Unit,
    onDiscoverItemFocused: (Int) -> Unit,
    onSelectType: (String) -> Unit,
    onSelectCatalog: (String) -> Unit,
    onSelectGenre: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onItemLongPress: (MetaPreview, String) -> Unit = { _, _ -> },
    onRefresh: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val selectedCatalog = remember(uiState.discoverCatalogs, uiState.selectedDiscoverCatalogKey) {
        uiState.discoverCatalogs.firstOrNull { it.key == uiState.selectedDiscoverCatalogKey }
    }
    // Addon is a view filter over the catalogs (every catalog carries its addon), so it narrows the
    // Type and Catalog menus without a ViewModel round trip. null = all addons.
    var addonFilter by rememberSaveable { mutableStateOf<String?>(null) }
    val addons = remember(uiState.discoverCatalogs) {
        uiState.discoverCatalogs.distinctBy { it.addonId }.map { it.addonId to it.addonName }
    }
    val scopedCatalogs = remember(uiState.discoverCatalogs, addonFilter) {
        uiState.discoverCatalogs.filter { addonFilter == null || it.addonId == addonFilter }
    }
    val filteredCatalogs = remember(scopedCatalogs, uiState.selectedDiscoverType) {
        scopedCatalogs.filter { it.type == uiState.selectedDiscoverType }
    }
    val genres = selectedCatalog?.genres.orEmpty()
    // Some add-ons stuff a list of years into the Stremio "genre" filter slot instead of real
    // genres. When every option is a 4-digit year, present the filter honestly as "Year" and show
    // the values verbatim (no genre localisation), so it no longer reads as a broken genre list.
    val genresAreYears = remember(genres) {
        genres.isNotEmpty() && genres.all { it.length == 4 && it.all(Char::isDigit) }
    }
    var expandedPicker by remember { mutableStateOf<String?>(null) }
    val filterFocusRequester = remember { FocusRequester() }
    var gridHasFocus by remember { mutableStateOf(false) }

    androidx.activity.compose.BackHandler(enabled = gridHasFocus) {
        try { filterFocusRequester.requestFocus() } catch (_: Exception) {}
    }

    val localContext = LocalContext.current
    fun localizedTypeLabel(type: String): String = localizedContentType(localContext, type)

    val availableTypes = remember(scopedCatalogs) { scopedCatalogs.map { it.type }.distinct() }
    val selectedTypeLabel = localizedTypeLabel(uiState.selectedDiscoverType)
    val selectedCatalogLabel = selectedCatalog?.catalogName ?: stringResource(R.string.discover_select_catalog)
    val genreFilterLabel = stringResource(if (genresAreYears) R.string.discover_filter_year else R.string.discover_filter_genre)
    val defaultGenreLabel = stringResource(if (genresAreYears) R.string.discover_year_default else R.string.discover_genre_default)
    val selectedGenreLabel = uiState.selectedDiscoverGenre?.let { if (genresAreYears) it else localizedGenreLabel(it) } ?: defaultGenreLabel
    val allAddonsLabel = stringResource(R.string.discover_addon_all)
    val addonOptions = remember(addons, uiState.discoverCatalogs, allAddonsLabel) {
        val countsByAddon = uiState.discoverCatalogs.groupingBy { it.addonId }.eachCount()
        buildList(addons.size + 1) {
            add(FranklinDropdownOption(allAddonsLabel, ALL_ADDONS, trailing = uiState.discoverCatalogs.size.toString()))
            addons.forEach { (id, name) ->
                add(FranklinDropdownOption(name, id, trailing = (countsByAddon[id] ?: 0).toString()))
            }
        }
    }
    val typeOptions = remember(availableTypes, localContext) {
        availableTypes.map { FranklinDropdownOption(localizedContentType(localContext, it), it) }
    }
    val catalogOptions = remember(filteredCatalogs, addonFilter, addons.size) {
        filteredCatalogs.map {
            FranklinDropdownOption(it.catalogName, it.key, trailing = it.addonName.takeIf { addonFilter == null && addons.size > 1 })
        }
    }
    val genreOptions = remember(genres, defaultGenreLabel, genresAreYears, localContext) {
        buildList(genres.size + 1) {
            add(FranklinDropdownOption(defaultGenreLabel, DEFAULT_GENRE))
            genres.forEach { add(FranklinDropdownOption(if (genresAreYears) it else localizedGenreLabel(localContext, it), it)) }
        }
    }
    val pillFocus = Modifier.focusProperties { canFocus = !blockFilterFocus }
    fun toggle(name: String): (Boolean) -> Unit = { open -> expandedPicker = if (open) name else null }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = com.jio.franklin.ui.theme.FranklinLayout.ScreenMarginHorizontal),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (showBuiltInHeader) {
            Text(
                text = stringResource(R.string.discover_title),
                style = FranklinTheme.typography.screenTitle,
                color = FranklinTheme.colors.onSurface
            )
        }

        // Paper Discover: one slim row of filter pills with shared spring sliding highlight,
        // source summary at the right end.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FranklinFilterRow {
                if (addons.isNotEmpty()) {
                    FranklinFilterDropdown(
                        label = stringResource(R.string.discover_filter_addon),
                        value = addons.firstOrNull { it.first == addonFilter }?.second ?: allAddonsLabel,
                        options = addonOptions,
                        selectedValue = addonFilter ?: ALL_ADDONS,
                        expanded = expandedPicker == "addon",
                        onExpandedChange = toggle("addon"),
                        onSelect = { option ->
                            val id = option.value.takeUnless { it == ALL_ADDONS }
                            addonFilter = id
                            if (id != null && selectedCatalog?.addonId != id) {
                                val inAddon = uiState.discoverCatalogs.filter { it.addonId == id }
                                (inAddon.firstOrNull { it.type == uiState.selectedDiscoverType } ?: inAddon.firstOrNull())
                                    ?.let { onSelectCatalog(it.key) }
                            }
                        },
                        modifier = pillFocus.focusRequester(filterFocusRequester)
                    )
                }
                FranklinFilterDropdown(
                    label = stringResource(R.string.discover_filter_type),
                    value = selectedTypeLabel,
                    options = typeOptions,
                    selectedValue = uiState.selectedDiscoverType,
                    expanded = expandedPicker == "type",
                    onExpandedChange = toggle("type"),
                    onSelect = { option -> onSelectType(option.value) },
                    modifier = if (addons.isNotEmpty()) pillFocus else pillFocus.focusRequester(filterFocusRequester)
                )
                FranklinFilterDropdown(
                    label = stringResource(R.string.discover_filter_catalog),
                    value = selectedCatalogLabel,
                    options = catalogOptions,
                    selectedValue = uiState.selectedDiscoverCatalogKey,
                    expanded = expandedPicker == "catalog",
                    onExpandedChange = toggle("catalog"),
                    onSelect = { option -> onSelectCatalog(option.value) },
                    modifier = pillFocus
                )
                if (genres.isNotEmpty()) {
                    FranklinFilterDropdown(
                        label = genreFilterLabel,
                        value = selectedGenreLabel,
                        options = genreOptions,
                        selectedValue = uiState.selectedDiscoverGenre ?: DEFAULT_GENRE,
                        expanded = expandedPicker == "genre",
                        onExpandedChange = toggle("genre"),
                        onSelect = { option -> onSelectGenre(option.value.takeUnless { it == DEFAULT_GENRE }) },
                        modifier = pillFocus
                    )
                }
            }
            FranklinIconButton(
                icon = FranklinIcons.Refresh,
                contentDescription = stringResource(R.string.discover_refresh),
                onClick = onRefresh,
                modifier = pillFocus,
            )
            Spacer(modifier = Modifier.weight(1f))
            selectedCatalog?.let { catalog ->
                Text(
                    text = buildAnnotatedString {
                        append(catalog.addonName)
                        if (addons.isNotEmpty()) {
                            withStyle(SpanStyle(color = FranklinTheme.colors.onSurfaceMuted)) {
                                append(" · ")
                                append(pluralStringResource(R.plurals.discover_source_addon_count, addons.size, addons.size))
                            }
                        }
                    },
                    style = FranklinTheme.typography.caption,
                    color = FranklinTheme.colors.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        when {
            uiState.discoverLoading && uiState.discoverResults.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 28.dp, bottom = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    LoadingIndicator()
                }
            }

            uiState.discoverResults.isNotEmpty() -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Paper: catalog name on the left, the focused title's details on the right.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selectedCatalog?.catalogName.orEmpty(),
                        style = FranklinTheme.typography.sidebarLabel.copy(fontWeight = FontWeight.SemiBold),
                        color = FranklinTheme.colors.onSurface,
                        maxLines = 1
                    )
                    DiscoverFocusedMeta(
                        results = uiState.discoverResults,
                        focusedItemIndex = focusedItemIndex,
                        gridHasFocus = gridHasFocus
                    )
                }
                Box(modifier = Modifier.onFocusChanged { gridHasFocus = it.hasFocus }) {
                DiscoverGrid(
                    items = uiState.discoverResults,
                    watchedMovieIds = watchedMovieIds,
                    watchedSeriesIds = watchedSeriesIds,
                    focusResults = focusResults,
                    firstItemFocusRequester = firstItemFocusRequester,
                    focusedItemIndex = focusedItemIndex,
                    shouldRestoreFocusedItem = shouldRestoreFocusedItem,
                    onRestoreFocusedItemHandled = onRestoreFocusedItemHandled,
                    onItemFocused = onDiscoverItemFocused,
                    pendingCount = uiState.pendingDiscoverResults.size,
                    canLoadMore = uiState.discoverHasMore,
                    isLoadingMore = uiState.discoverLoadingMore,
                    onLoadMore = onLoadMore,
                    onItemClick = { _, item ->
                        HeroBackdropState.update(item.backdropUrl)
                        onNavigateToDetail(
                            item.id,
                            item.apiType,
                            selectedCatalog?.addonBaseUrl ?: ""
                        )
                    },
                    onItemLongPress = { item ->
                        onItemLongPress(item, selectedCatalog?.addonBaseUrl ?: "")
                    },
                    filterKey = "${uiState.selectedDiscoverType}|${uiState.selectedDiscoverCatalogKey}|${uiState.selectedDiscoverGenre}"
                )
                }
                }
            }

            uiState.discoverInitialized && selectedCatalog == null -> {
                EmptyScreenState(
                    title = stringResource(R.string.discover_empty_no_catalog_title),
                    subtitle = stringResource(R.string.discover_empty_no_catalog_subtitle),
                    icon = Icons.Default.Search
                )
            }

            uiState.discoverInitialized && !uiState.discoverLoading && selectedCatalog != null -> {
                EmptyScreenState(
                    title = stringResource(R.string.discover_empty_no_content_title),
                    subtitle = stringResource(R.string.discover_empty_no_content_subtitle),
                    icon = Icons.Default.Search
                )
            }
        }
    }
}

/** The focused title's details at the right of the catalog header; the only reader of the focused index here. */
@Composable
private fun DiscoverFocusedMeta(
    results: List<MetaPreview>,
    focusedItemIndex: () -> Int,
    gridHasFocus: Boolean
) {
    val focusedItem = results.getOrNull(focusedItemIndex())?.takeIf { gridHasFocus }
    AnimatedContent(
        targetState = focusedItem,
        transitionSpec = {
            (fadeIn(FranklinMotion.tween(FranklinMotion.Duration.Instant, FranklinMotion.Ease.Entrance)) +
                slideInVertically(FranklinMotion.tween(FranklinMotion.Duration.Instant, FranklinMotion.Ease.Entrance)) { 8 })
                .togetherWith(
                    fadeOut(FranklinMotion.tween(100, FranklinMotion.Ease.Standard)) +
                        slideOutVertically(FranklinMotion.tween(100, FranklinMotion.Ease.Standard)) { -6 }
                    // No size animation: titles differ in width, and animating
                    // it re-laid out this header row on every frame of each move.
                ) using null
        },
        label = "discoverFocusedMeta"
    ) { active ->
        if (active != null) {
            val details = listOfNotNull(
                active.name,
                active.releaseInfo?.take(4)?.takeIf { it.isNotBlank() },
                active.imdbRating?.takeIf { it > 0f }?.let { "★ ${String.format(java.util.Locale.ROOT, "%.1f", it)}" },
                active.runtime?.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            Text(
                text = details,
                style = FranklinTheme.typography.caption,
                color = FranklinTheme.colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private const val ALL_ADDONS = "__all__"
private const val DEFAULT_GENRE = "__default__"

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun DiscoverGrid(
    items: List<MetaPreview>,
    watchedMovieIds: Set<String> = emptySet(),
    watchedSeriesIds: Set<String> = emptySet(),
    focusResults: Boolean,
    firstItemFocusRequester: FocusRequester,
    focusedItemIndex: () -> Int,
    shouldRestoreFocusedItem: Boolean,
    onRestoreFocusedItemHandled: () -> Unit,
    onItemFocused: (Int) -> Unit,
    pendingCount: Int,
    canLoadMore: Boolean,
    isLoadingMore: Boolean,
    onLoadMore: () -> Unit,
    onItemClick: (Int, MetaPreview) -> Unit,
    onItemLongPress: (MetaPreview) -> Unit = {},
    filterKey: String = ""
) {
    val context = LocalContext.current
    val restoreFocusRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    var pendingFocusOnNewItemIndex by remember { mutableStateOf<Int?>(null) }

    // Scroll to top only when the filter combination actually changes (not on initial composition / back navigation).
    var previousFilterKey by remember { mutableStateOf(filterKey) }
    LaunchedEffect(filterKey) {
        if (filterKey != previousFilterKey) {
            gridState.scrollToItem(0, 0)
            previousFilterKey = filterKey
        }
    }
    var localRestoreFocusedItemIndex by remember { mutableStateOf(-1) }
    var localShouldRestoreFocusedItem by remember { mutableStateOf(false) }
    val effectiveShouldRestoreFocusedItem = shouldRestoreFocusedItem || localShouldRestoreFocusedItem
    // The grid items read these through State: focusedItemIndex changes on every D-pad step, and a
    // plain Int captured by the item lambda gave the grid a new item lambda each step, which
    // recomposed every visible tile (24+) instead of none.
    // The focused index itself is read only while a restore is pending (derived state), so a
    // D-pad step does not recompose this function at all; -1 = nothing to restore.
    val currentFocusedItemIndex by rememberUpdatedState(focusedItemIndex)
    val currentShouldRestore by rememberUpdatedState(shouldRestoreFocusedItem)
    val restoreTargetState = remember {
        derivedStateOf {
            when {
                localShouldRestoreFocusedItem -> localRestoreFocusedItemIndex
                currentShouldRestore -> currentFocusedItemIndex()
                else -> -1
            }
        }
    }
    val effectiveFocusedItemIndex = restoreTargetState.value
    val currentOnItemFocused by rememberUpdatedState(onItemFocused)
    val currentOnItemClick by rememberUpdatedState(onItemClick)
    val currentOnItemLongPress by rememberUpdatedState(onItemLongPress)
    val actionType = when {
        pendingCount > 0 -> DiscoverGridAction.ShowMore
        isLoadingMore -> DiscoverGridAction.Loading
        canLoadMore -> DiscoverGridAction.LoadMore
        else -> DiscoverGridAction.None
    }
    val totalCells = items.size + if (actionType != DiscoverGridAction.None) 1 else 0
    val hasActionCell = actionType != DiscoverGridAction.None

    // Tile shape follows the catalog (Stremio posterShape) or the landscape-poster setting:
    // portrait 2:3 in six columns (Paper Discover), landscape 16:9 in four, square in six.
    val globalLandscape = com.nuvio.tv.ui.components.LocalLandscapePosterMode.current
    val gridShape = when {
        globalLandscape -> PosterShape.LANDSCAPE
        else -> items.firstOrNull()?.posterShape ?: PosterShape.POSTER
    }
    val tileAspect = when (gridShape) {
        PosterShape.LANDSCAPE -> FranklinPosterAspect.Landscape
        PosterShape.SQUARE -> FranklinPosterAspect.Square
        PosterShape.POSTER -> FranklinPosterAspect.Portrait
    }
    val columns = if (gridShape == PosterShape.LANDSCAPE) 4 else 6

    LaunchedEffect(effectiveShouldRestoreFocusedItem, effectiveFocusedItemIndex, totalCells) {
        if (!effectiveShouldRestoreFocusedItem) return@LaunchedEffect
        if (effectiveFocusedItemIndex !in 0 until totalCells) {
            if (localShouldRestoreFocusedItem) {
                localShouldRestoreFocusedItem = false
                localRestoreFocusedItemIndex = -1
            } else {
                onRestoreFocusedItemHandled()
            }
            return@LaunchedEffect
        }
        try {
            restoreFocusRequester.requestFocus()
        } catch (_: Exception) {
        }
        repeat(2) { withFrameNanos { } }
        try {
            restoreFocusRequester.requestFocus()
        } catch (_: Exception) {
        }
        if (localShouldRestoreFocusedItem) {
            localShouldRestoreFocusedItem = false
            localRestoreFocusedItemIndex = -1
        } else {
            onRestoreFocusedItemHandled()
        }
    }

    LaunchedEffect(items.size, pendingFocusOnNewItemIndex) {
        val targetIndex = pendingFocusOnNewItemIndex ?: return@LaunchedEffect
        if (items.size <= targetIndex) return@LaunchedEffect
        pendingFocusOnNewItemIndex = null
        localRestoreFocusedItemIndex = targetIndex
        localShouldRestoreFocusedItem = true
    }

    // Infinite scroll: auto-load more when the user scrolls near the end.
    val shouldAutoLoad = canLoadMore && !isLoadingMore && items.isNotEmpty()
    // Watched with snapshotFlow, not read in composition: reading firstVisibleItemIndex here
    // recomposed the whole grid on every row scrolled.
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(items.size, shouldAutoLoad) {
        if (!shouldAutoLoad) return@LaunchedEffect
        val threshold = items.size - 6
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { lastVisible ->
                if (lastVisible >= threshold) currentOnLoadMore()
            }
    }

    // Keep focus tracking O(1): only target the restored/landing index instead of allocating an
    // unbounded map of FocusRequesters across every scrolled tile.
    var fastScrollStartColumn by remember { mutableStateOf<Int?>(null) }
    val discoverCacheWindow = remember {
        LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f)
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(columns),
        cacheWindow = discoverCacheWindow,
        modifier = Modifier.fillMaxSize()
            .focusRestorer()
            .dpadVerticalFastScroll(
                scrollableState = gridState,
                onFastScrollingChanged = { active ->
                    if (active) {
                        fastScrollStartColumn = gridState.layoutInfo
                            .visibleItemsInfo
                            .firstOrNull { it.index == currentFocusedItemIndex() }
                            ?.column
                    }
                },
                resolveVerticalLanding = { sign ->
                    val contentVisible = gridState.layoutInfo.visibleItemsInfo
                        .filter { it.index < items.size }
                    if (contentVisible.isEmpty()) {
                        null
                    } else {
                        val col = fastScrollStartColumn
                        val sameColumn = if (col != null) {
                            contentVisible.filter { it.column == col }
                        } else {
                            emptyList()
                        }
                        val target = when {
                            sameColumn.isNotEmpty() && sign > 0 -> sameColumn.last()
                            sameColumn.isNotEmpty() && sign < 0 -> sameColumn.first()
                            sign > 0 -> contentVisible.last()
                            else -> contentVisible.first()
                        }
                        localRestoreFocusedItemIndex = target.index
                        localShouldRestoreFocusedItem = true
                        null
                    }
                }
            ),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 8.dp, bottom = NuvioTheme.spacing.xxl),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(
            items = items,
            key = { index, item -> item.id.ifEmpty { "discover_$index" } },
            contentType = { _, _ -> "content_card" }
        ) { index, item ->
            val focusReq = when {
                index == restoreTargetState.value -> restoreFocusRequester
                index == 0 -> firstItemFocusRequester
                else -> null
            }
            val watched = run {
                val isSeries = item.apiType.equals("series", ignoreCase = true) || item.apiType.equals("tv", ignoreCase = true)
                if (isSeries) item.id in watchedSeriesIds else item.id in watchedMovieIds
            }
            val imageUrl = if (gridShape == PosterShape.LANDSCAPE) {
                item.landscapePoster ?: item.background ?: item.poster
            } else {
                item.poster
            }
            FranklinPosterCard(
                title = item.name,
                // Paper poster tile: "year · type" under the title, maturity and IMDb chips on top.
                caption = listOfNotNull(
                    item.releaseInfo?.takeIf { it.isNotBlank() },
                    localizedContentType(context, item.apiType).takeIf { it.isNotBlank() }
                ).joinToString(" · "),
                tag = item.ageRating?.takeIf { it.isNotBlank() }?.uppercase(java.util.Locale.ROOT),
                rating = item.imdbRating?.takeIf { it > 0f }?.let { String.format(java.util.Locale.ROOT, "%.1f", it) },
                aspectRatio = tileAspect,
                onClick = { currentOnItemClick(index, item) },
                onLongClick = { currentOnItemLongPress(item) },
                // No animateItem(): a new catalog or genre would fade every tile out and in (old
                // and new grids composed and blended together), and the card has its own layer.
                modifier = Modifier
                    .then(if (focusReq != null) Modifier.focusRequester(focusReq) else Modifier)
                    .onFocusChanged { if (it.isFocused) currentOnItemFocused(index) },
                badge = if (watched) {
                    { DiscoverWatchedBadge() }
                } else null
            ) {
                // Hardware bitmap decoded at tile size with crossfade(false) to avoid per-card alpha
                // blending cost on Mali-G31 during fast grid scrolling.
                val request = remember(imageUrl, gridShape) {
                    ImageRequest.Builder(context)
                        .data(imageUrl)
                        .apply {
                            if (gridShape == PosterShape.LANDSCAPE) size(480, 270) else size(300, 450)
                        }
                        .precision(Precision.INEXACT)
                        .allowHardware(true)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        if (hasActionCell) {
            item(
                key = "discover_action",
                contentType = "action_card"
            ) {
                val actionIndex = items.size
                val focusReq = when {
                    effectiveShouldRestoreFocusedItem && actionIndex == effectiveFocusedItemIndex -> restoreFocusRequester
                    focusResults && items.isEmpty() -> firstItemFocusRequester
                    else -> null
                }
                DiscoverActionCard(
                    actionType = actionType,
                    aspectRatio = tileAspect,
                    focusRequester = focusReq,
                    onFocused = { onItemFocused(actionIndex) },
                    onClick = {
                        when (actionType) {
                            DiscoverGridAction.ShowMore -> {
                                pendingFocusOnNewItemIndex = items.size
                                onLoadMore()
                            }
                            DiscoverGridAction.LoadMore -> {
                                pendingFocusOnNewItemIndex = items.size
                                onLoadMore()
                            }
                            DiscoverGridAction.Loading -> Unit
                            DiscoverGridAction.None -> Unit
                        }
                    }
                )
            }
        }
    }
}

private sealed class DiscoverGridAction {
    object None : DiscoverGridAction()
    object ShowMore : DiscoverGridAction()
    object LoadMore : DiscoverGridAction()
    object Loading : DiscoverGridAction()
}

@OptIn(ExperimentalTvMaterial3Api::class)
/** "Watched" mark on a Discover tile. */
@Composable
private fun DiscoverWatchedBadge() {
    Box(
        modifier = Modifier
            .size(20.dp)
            .background(FranklinTheme.colors.primary, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = FranklinHugeIcons.Check,
            contentDescription = null,
            tint = FranklinTheme.colors.onPrimary,
            modifier = Modifier.size(12.dp)
        )
    }
}

/** "Load more" / loading tile at the end of the grid, the same size and focus as a poster. */
@Composable
private fun DiscoverActionCard(
    actionType: DiscoverGridAction,
    aspectRatio: Float,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    onClick: () -> Unit
) {
    val title = when (actionType) {
        DiscoverGridAction.ShowMore -> stringResource(R.string.discover_load_more)
        DiscoverGridAction.LoadMore -> stringResource(R.string.discover_load_more)
        DiscoverGridAction.Loading -> stringResource(R.string.discover_loading)
        DiscoverGridAction.None -> ""
    }
    val endKey = RtlKeyUtils.endDpadKey(
        androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    )
    val colors = FranklinTheme.colors
    androidx.tv.material3.Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .focusProperties { canFocus = actionType != DiscoverGridAction.Loading }
            .onPreviewKeyEvent { event ->
                actionType != DiscoverGridAction.None &&
                    event.nativeKeyEvent.action == AndroidKeyEvent.ACTION_DOWN &&
                    event.nativeKeyEvent.keyCode == endKey
            }
            .onFocusChanged { state -> if (state.isFocused) onFocused() }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(FranklinShapes.MediaCard),
        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainer,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.surfaceContainerHigh,
            focusedContentColor = colors.onSurface,
        ),
        border = androidx.tv.material3.ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.outline)),
            focusedBorder = Border(BorderStroke(2.dp, colors.primary)),
        ),
        scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (actionType == DiscoverGridAction.Loading) {
                LoadingIndicator()
            } else {
                Text(
                    text = title,
                    style = FranklinTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                    textAlign = TextAlign.Center
                )
            }
        }
    }

}
