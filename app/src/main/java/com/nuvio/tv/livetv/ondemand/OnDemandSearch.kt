package com.nuvio.tv.livetv.ondemand

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Precision
import com.jio.franklin.ui.components.FranklinPosterAspect
import com.jio.franklin.ui.components.FranklinPosterCard
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.InterFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Your provider's On Demand titles matching a search, for the search screen. */
class OnDemandSearchResults(
    val items: List<VodItem>,
    internal val viewModel: OnDemandViewModel?,
    /** Still looking for the current words (so the search screen doesn't say "no results" yet). */
    val searching: Boolean = false
)

/**
 * The On Demand matches for [query] (your provider's own movies and series, including ones
 * none of your addons have). Nothing is looked up when [enabled] is false.
 */
@Composable
fun rememberOnDemandSearchResults(query: String, enabled: Boolean): OnDemandSearchResults {
    if (!enabled) return remember { OnDemandSearchResults(emptyList(), null) }
    val viewModel: OnDemandViewModel = hiltViewModel()
    val q = query.trim()
    // The results with the words they're for: until they match what's typed, it's still searching.
    val found by produceState(initialValue = "" to emptyList<VodItem>(), q) {
        if (q.length < 2) { value = q to emptyList(); return@produceState }
        delay(300) // typing: only once it pauses
        value = q to runCatching { viewModel.searchEverywhere(q) }.getOrDefault(emptyList())
    }
    val current = found.first == q
    return OnDemandSearchResults(found.second, viewModel, searching = q.length >= 2 && !current)
}

/**
 * Franklin Search v2 On Demand row: 6-column portrait [FranklinPosterCard] row with borderless
 * focus lift, hoisted [LocalContext], downsampled hardware bitmaps, [LazyLayoutCacheWindow],
 * and [focusRestorer].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnDemandSearchRow(
    results: OnDemandSearchResults,
    entryFocusRequester: FocusRequester?,
    upFocusRequester: FocusRequester?,
    onOpenDetail: (itemId: String, itemType: String, addonBaseUrl: String?, onDemandUid: String) -> Unit,
    onPlay: (url: String, title: String, type: String, poster: String?, contentId: String, contentName: String, season: Int?, episode: Int?, episodeName: String?) -> Unit,
    modifier: Modifier = Modifier,
    onSectionFocusChanged: ((Boolean) -> Unit)? = null
) {
    val viewModel = results.viewModel ?: return
    if (results.items.isEmpty()) return
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var providerItem by remember { mutableStateOf<VodItem?>(null) }
    var opening by remember { mutableStateOf(false) }
    var focusedItem by remember(results.items) { mutableStateOf<VodItem?>(null) }
    val rowCacheWindow = remember {
        LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f)
    }
    val typeMovie = stringResource(R.string.type_movie)
    val typeSeries = stringResource(R.string.type_series)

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
                Text(
                    text = stringResource(R.string.search_v2_scope_ondemand),
                    fontFamily = InterFamily,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    style = TextStyle(textMotion = TextMotion.Static),
                    maxLines = 1
                )
                Text(
                    text = stringResource(R.string.search_v2_matches_count, results.items.size),
                    style = typography.monoValue,
                    color = colors.onSurfaceMuted,
                    maxLines = 1
                )
            }
            focusedItem?.let { item ->
                val meta = listOfNotNull(
                    OnDemandDatabase.displayTitle(item.name),
                    item.year?.toString()
                ).joinToString(" · ")
                Text(
                    text = meta,
                    style = typography.caption,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 400.dp)
                )
            }
        }

        // The launcher's shelf rule: the highlighted poster glides to the row's start (the screen
        // margin). Without its own rule the row took the results page's up-and-down one.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides
                com.jio.franklin.ui.motion.rememberFranklinHorizontalShelfSpec(FranklinLayout.ScreenMarginHorizontal)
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
                items = results.items,
                key = { _, it -> it.uid },
                contentType = { _, _ -> "ondemand_tile" }
            ) { index, item ->
                OnDemandSearchCard(
                    item = item,
                    context = context,
                    kindLabel = if (item.kind == VodKind.SERIES) typeSeries else typeMovie,
                    viewModel = viewModel,
                    modifier = Modifier
                        .width(FranklinLayout.PosterTileWidth)
                        .then(
                            if (index == 0 && entryFocusRequester != null) {
                                Modifier.focusRequester(entryFocusRequester)
                            } else {
                                Modifier
                            }
                        )
                        .focusProperties { if (upFocusRequester != null) up = upFocusRequester }
                        .onFocusChanged { if (it.isFocused) focusedItem = item },
                    onClick = {
                        if (!opening) {
                            opening = true
                            scope.launch {
                                try {
                                    when (val t = viewModel.targetFor(item)) {
                                        is OnDemandTarget.Details -> onOpenDetail(t.itemId, t.itemType, t.addonBaseUrl, t.uid)
                                        is OnDemandTarget.Provider -> providerItem = item
                                    }
                                } finally { opening = false }
                            }
                        }
                    }
                )
            }
        }
        }
    }

    var fixMatchItem by remember { mutableStateOf<VodItem?>(null) }
    fixMatchItem?.let { item -> FixMatchFor(item, viewModel) { fixMatchItem = null } }
    providerItem?.let { item ->
        ProviderDetailDialog(
            item = item,
            viewModel = viewModel,
            onDismiss = { providerItem = null },
            onFixMatch = { providerItem = null; fixMatchItem = item },
            onPlay = { url, title, poster, season, episode, episodeName, adult ->
                providerItem = null
                onPlay(
                    url, title, if (item.kind == VodKind.SERIES) "series" else "movie", poster,
                    if (adult) "" else VodHomeIds.metaId(item.uid), OnDemandDatabase.displayTitle(item.name), season, episode, episodeName
                )
            }
        )
    }
}

/** One On Demand result on [FranklinPosterCard] with downsampled hardware-decoded artwork. */
@Composable
private fun OnDemandSearchCard(
    item: VodItem,
    context: android.content.Context,
    kindLabel: String,
    viewModel: OnDemandViewModel,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val poster by produceState<String?>(initialValue = item.icon, item.uid) {
        delay(1_800)
        runCatching { viewModel.posterFor(item) }.getOrNull()?.let { value = it }
    }
    val displayTitle = remember(item.name) { OnDemandDatabase.displayTitle(item.name) }
    val caption = remember(kindLabel, item.year) {
        listOfNotNull(item.year?.toString(), kindLabel).joinToString(" · ")
    }
    val request = remember(poster, context) {
        ImageRequest.Builder(context)
            .data(poster)
            .size(300, 450)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .crossfade(false)
            .build()
    }
    FranklinPosterCard(
        title = displayTitle,
        caption = caption,
        aspectRatio = FranklinPosterAspect.Portrait,
        onClick = onClick,
        modifier = modifier
    ) {
        AsyncImage(
            model = request,
            contentDescription = displayTitle,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}
