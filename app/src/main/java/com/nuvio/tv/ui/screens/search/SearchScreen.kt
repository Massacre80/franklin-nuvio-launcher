package com.nuvio.tv.ui.screens.search

import com.jio.franklin.ui.motion.rememberFranklinHorizontalShelfSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Precision
import com.jio.franklin.ui.components.FranklinButtonEmphasis
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinButtonSize
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinEmptyState
import com.jio.franklin.ui.components.FranklinErrorState
import com.jio.franklin.ui.components.FranklinIconButton
import com.jio.franklin.ui.components.FranklinPosterAspect
import com.jio.franklin.ui.components.FranklinPosterCard
import com.jio.franklin.ui.components.FranklinSkeletonBox
import com.jio.franklin.ui.components.FranklinSkeletonHost
import com.jio.franklin.ui.components.FranklinSkeletonTextLine
import com.jio.franklin.ui.components.FranklinTextField
import com.jio.franklin.ui.components.isTvSelectKey
import com.jio.franklin.ui.components.tvPointerClick
import com.jio.franklin.ui.icons.FranklinHugeIcons
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.util.FocusNeighborAfterRemoval
import com.nuvio.tv.ui.util.PendingRemovalFocus
import com.nuvio.tv.LocalTopBarHasFocus
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.stableKey
import com.nuvio.tv.livetv.ondemand.OnDemandSearchRow
import com.nuvio.tv.livetv.ondemand.rememberOnDemandSearchResults
import com.nuvio.tv.livetv.ui.HideKeyboardOn
import com.nuvio.tv.livetv.ui.LiveTvSearchBridge
import com.nuvio.tv.livetv.ui.LiveTvSearchPreview
import com.nuvio.tv.livetv.ui.LiveTvSearchRow
import com.nuvio.tv.livetv.ui.rememberLiveTvSearchResults
import com.nuvio.tv.livetv.ui.rememberSearchScope
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsHost
import com.nuvio.tv.ui.screens.home.HeroBackdropState
import com.nuvio.tv.ui.theme.InterFamily
import com.nuvio.tv.ui.util.dpadRepeatThrottle
import com.nuvio.tv.ui.util.localizedContentType
import com.nuvio.tv.ui.util.recompositionHighlighter
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

private const val SEARCH_SKELETON_ROW_COUNT = 2
private const val SEARCH_PILL_HEIGHT_DP = 40

private enum class SearchFilterTab { All, LiveTv, Catalog, OnDemand }

private val NAVIGATION_COMPOSE_KEYS = setOf(
    Key.DirectionUp,
    Key.DirectionDown,
    Key.DirectionLeft,
    Key.DirectionRight,
    Key.DirectionCenter,
    Key.Enter,
    Key.NumPadEnter,
)

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel = hiltViewModel(),
    onNavigateToDetail: (String, String, String) -> Unit,
    onNavigateToSeeAll: (catalogId: String, addonId: String, type: String) -> Unit = { _, _, _ -> },
    onOpenDiscover: () -> Unit = {},
    onOpenLiveTv: () -> Unit = {},
    onOpenOnDemand: (itemId: String, itemType: String, addonBaseUrl: String?, onDemandUid: String) -> Unit = { _, _, _, _ -> },
    onPlayOnDemand: (url: String, title: String, type: String, poster: String?, contentId: String, contentName: String, season: Int?, episode: Int?, episodeName: String?) -> Unit = { _, _, _, _, _, _, _, _, _ -> }
) {
    val uiState by viewModel.uiState.collectAsState()
    val watchedMovieIds by viewModel.watchedMovieIds.collectAsState()
    val watchedSeriesIds by viewModel.watchedSeriesIds.collectAsState()
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val context = LocalContext.current
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    // Leaving Search (details or player): dismiss IME cleanly.
    HideKeyboardOn(onClose = true)

    val strVoiceNoSpeech = stringResource(R.string.search_voice_no_speech)
    val strVoiceMicPermission = stringResource(R.string.search_voice_mic_permission)
    val strVoiceFailed = stringResource(R.string.search_voice_failed)
    val strVoiceUnavailable = stringResource(R.string.search_voice_unavailable)

    val searchFocusRequester = remember { FocusRequester() }
    val voiceFocusRequester = remember { FocusRequester() }
    val liveTvRowFocusRequester = remember { FocusRequester() }
    val onDemandRowFocusRequester = remember { FocusRequester() }
    val firstCatalogEntryFocusRequester = remember { FocusRequester() }
    val contentFocusRequester = LocalContentFocusRequester.current
    val latestTopBarHasFocus by rememberUpdatedState(LocalTopBarHasFocus.current)

    var inputRowHasFocus by remember { mutableStateOf(false) }
    var isEditingField by remember { mutableStateOf(false) }
    var lowerContentHasFocus by remember { mutableStateOf(false) }
    var focusResults by remember { mutableStateOf(false) }
    var pendingFocusMoveToResultsQuery by remember { mutableStateOf<String?>(null) }
    var pendingFocusMoveSawSearching by remember { mutableStateOf(false) }
    var pendingFocusMoveHadExistingRows by remember { mutableStateOf(false) }
    var isVoiceListening by remember { mutableStateOf(false) }
    var voiceRmsLevel by remember { mutableStateOf(0f) }
    var backToFieldLatched by remember { mutableStateOf(false) }
    var isScreenActive by remember { mutableStateOf(true) }
    var posterOptionsRowKey by remember { mutableStateOf<String?>(null) }

    val restoringSearchFocus = remember { mutableStateOf(viewModel.hasSavedSearchFocus) }
    val didRestoreSearchFocus = remember { mutableStateOf(false) }

    // Stable per-row state maps so scroll & focus survive returning from Detail.
    val searchRowStates = remember { mutableMapOf<String, LazyListState>() }
    val searchRowFocusedItemIndex = remember { mutableMapOf<String, Int>() }
    val saveSearchFocusForDetail: (String) -> Unit = { rowKey ->
        viewModel.savedFocusRowKey = rowKey
        viewModel.savedFocusItemIndex = searchRowFocusedItemIndex[rowKey] ?: 0
        viewModel.savedRowScrollPositions = searchRowStates.mapValues {
            it.value.firstVisibleItemIndex to it.value.firstVisibleItemScrollOffset
        }
        viewModel.hasSavedSearchFocus = true
    }

    val trimmedQuery = remember(uiState.query) { uiState.query.trim() }
    val trimmedSubmittedQuery = remember(uiState.submittedQuery) { uiState.submittedQuery.trim() }
    val hasActiveQuery = trimmedQuery.length >= MIN_SEARCH_QUERY_LENGTH ||
        trimmedSubmittedQuery.length >= MIN_SEARCH_QUERY_LENGTH
    val hasPendingUnsubmittedQuery = trimmedQuery.length >= MIN_SEARCH_QUERY_LENGTH &&
        trimmedQuery != trimmedSubmittedQuery

    // Search scope from Live TV settings + origin (Home / Guide / On Demand).
    val searchScope = rememberSearchScope()
    val availableTabs = remember(searchScope.live, searchScope.catalog, searchScope.onDemand) {
        buildList {
            add(SearchFilterTab.All)
            if (searchScope.live) add(SearchFilterTab.LiveTv)
            if (searchScope.catalog) add(SearchFilterTab.Catalog)
            if (searchScope.onDemand) add(SearchFilterTab.OnDemand)
        }
    }
    var selectedTab by rememberSaveable { mutableStateOf(SearchFilterTab.All) }
    LaunchedEffect(availableTabs) {
        if (selectedTab !in availableTabs) selectedTab = SearchFilterTab.All
    }
    // When opened directly from Guide/On Demand with a single scope configured, pre-select it.
    LaunchedEffect(searchScope.live, searchScope.catalog, searchScope.onDemand) {
        selectedTab = when {
            searchScope.live && !searchScope.catalog && !searchScope.onDemand -> SearchFilterTab.LiveTv
            searchScope.onDemand && !searchScope.live && !searchScope.catalog -> SearchFilterTab.OnDemand
            else -> SearchFilterTab.All
        }
    }

    val showLiveSection = searchScope.live && (selectedTab == SearchFilterTab.All || selectedTab == SearchFilterTab.LiveTv)
    val showCatalogSection = searchScope.catalog && (selectedTab == SearchFilterTab.All || selectedTab == SearchFilterTab.Catalog)
    val showOnDemandSection = searchScope.onDemand && (selectedTab == SearchFilterTab.All || selectedTab == SearchFilterTab.OnDemand)

    // Live TV and On Demand search providers.
    val liveTvResults = rememberLiveTvSearchResults(
        query = trimmedSubmittedQuery,
        onOpened = onOpenLiveTv,
        enabled = searchScope.live
    )
    val onDemandResults = rememberOnDemandSearchResults(
        query = trimmedSubmittedQuery,
        enabled = searchScope.onDemand
    )

    // Real (non-placeholder) catalog rows so we never allocate or display fake shimmer cards.
    val realCatalogRows = remember(uiState.catalogRows, searchScope.catalog) {
        if (!searchScope.catalog) emptyList()
        else uiState.catalogRows.filter { row ->
            row.items.isNotEmpty() && row.items.firstOrNull()?.id?.startsWith("__placeholder_") != true
        }
    }

    val hasLiveTvResults = trimmedSubmittedQuery.length >= MIN_SEARCH_QUERY_LENGTH && liveTvResults.hits.isNotEmpty()
    val hasOnDemandResults = trimmedSubmittedQuery.length >= MIN_SEARCH_QUERY_LENGTH && onDemandResults.items.isNotEmpty()
    val hasCatalogResults = trimmedSubmittedQuery.length >= MIN_SEARCH_QUERY_LENGTH && realCatalogRows.isNotEmpty()

    val visibleLiveResults = showLiveSection && hasLiveTvResults
    val visibleOnDemandResults = showOnDemandSection && hasOnDemandResults
    val visibleCatalogRows = if (showCatalogSection) realCatalogRows else emptyList()

    val liveCount = if (hasLiveTvResults) liveTvResults.hits.size else 0
    val catalogCount = remember(realCatalogRows, hasCatalogResults) {
        if (hasCatalogResults) realCatalogRows.sumOf { it.items.size } else 0
    }
    val onDemandCount = if (hasOnDemandResults) onDemandResults.items.size else 0
    val totalMatchCount = liveCount + catalogCount + onDemandCount
    val hasAnyVisibleResults = visibleLiveResults || visibleOnDemandResults || visibleCatalogRows.isNotEmpty()

    val visibleRowKeys = remember(realCatalogRows) {
        realCatalogRows.mapTo(mutableSetOf()) { it.stableKey() }
    }
    LaunchedEffect(visibleRowKeys) {
        searchRowStates.keys.retainAll(visibleRowKeys)
        searchRowFocusedItemIndex.keys.retainAll(visibleRowKeys)
    }

    // Load Trending Now on entry whenever Discover is enabled (IN_SEARCH or SIDEBAR).
    LaunchedEffect(uiState.discoverLocation, hasActiveQuery) {
        if (!hasActiveQuery && uiState.discoverLocation != DiscoverLocation.OFF) {
            viewModel.ensureDiscoverLoaded()
        }
    }

    // Section ordering from Live TV settings (Search & Streams).
    val orderedSections = remember(searchScope.order, visibleLiveResults, visibleOnDemandResults, visibleCatalogRows) {
        searchScope.order.filter { kind ->
            when (kind) {
                "live" -> visibleLiveResults
                "ondemand" -> visibleOnDemandResults
                else -> visibleCatalogRows.isNotEmpty()
            }
        }
    }
    val catalogIndexInOrder = searchScope.order.indexOf("catalog").coerceAtLeast(0)
    val forkBeforeCatalog = remember(searchScope.order, catalogIndexInOrder) {
        searchScope.order.take(catalogIndexInOrder)
    }
    val forkAfterCatalog = remember(searchScope.order, catalogIndexInOrder) {
        searchScope.order.drop(catalogIndexInOrder + 1)
    }

    val submitCurrentQuery: (String) -> Unit = { submittedQuery ->
        viewModel.onEvent(SearchEvent.SubmitSearch)
        backToFieldLatched = false
        focusResults = false
        if (submittedQuery.length >= MIN_SEARCH_QUERY_LENGTH) {
            pendingFocusMoveToResultsQuery = submittedQuery
            pendingFocusMoveSawSearching = false
            pendingFocusMoveHadExistingRows = hasCatalogResults
        } else {
            pendingFocusMoveToResultsQuery = null
            pendingFocusMoveSawSearching = false
            pendingFocusMoveHadExistingRows = false
        }
    }

    // Voice recognition setup.
    val onVoiceQueryResultState = rememberUpdatedState<(String) -> Unit> { recognized ->
        if (recognized.isNotBlank()) {
            backToFieldLatched = false
            viewModel.onEvent(SearchEvent.QueryChanged(recognized))
            submitCurrentQuery(recognized)
        } else {
            Toast.makeText(context, strVoiceNoSpeech, Toast.LENGTH_SHORT).show()
        }
    }
    val isVoiceSearchAvailable = remember(context) { SpeechRecognizer.isRecognitionAvailable(context) }
    val speechRecognizer = remember(context, isVoiceSearchAvailable) {
        if (isVoiceSearchAvailable) {
            runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        } else {
            null
        }
    }
    val buildRecognizeIntent: () -> Intent = {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
    }
    var recordAudioPermissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val requestAudioPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        recordAudioPermissionGranted = granted
        if (granted) {
            isVoiceListening = true
            runCatching {
                speechRecognizer?.cancel()
                speechRecognizer?.startListening(buildRecognizeIntent())
            }.onFailure {
                isVoiceListening = false
                Toast.makeText(context, strVoiceUnavailable, Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(context, strVoiceMicPermission, Toast.LENGTH_SHORT).show()
        }
    }
    DisposableEffect(speechRecognizer) {
        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) {
                voiceRmsLevel = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onError(error: Int) {
                isVoiceListening = false
                voiceRmsLevel = 0f
                Log.w("SearchScreen", "Voice recognition error: $error")
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        Toast.makeText(context, strVoiceNoSpeech, Toast.LENGTH_SHORT).show()
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                    SpeechRecognizer.ERROR_CLIENT -> Unit
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        Toast.makeText(context, strVoiceMicPermission, Toast.LENGTH_SHORT).show()
                    else ->
                        Toast.makeText(context, strVoiceFailed, Toast.LENGTH_SHORT).show()
                }
            }

            override fun onResults(results: Bundle?) {
                isVoiceListening = false
                voiceRmsLevel = 0f
                val recognized = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                    .trim()
                onVoiceQueryResultState.value(recognized)
            }

            override fun onPartialResults(partialResults: Bundle?) = Unit
        }

        speechRecognizer?.setRecognitionListener(listener)
        onDispose {
            speechRecognizer?.setRecognitionListener(null)
            speechRecognizer?.destroy()
        }
    }
    val launchVoiceSearch: () -> Unit = {
        if (!isVoiceSearchAvailable || speechRecognizer == null) {
            Toast.makeText(context, strVoiceUnavailable, Toast.LENGTH_SHORT).show()
        } else if (!recordAudioPermissionGranted) {
            requestAudioPermission.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            isVoiceListening = true
            runCatching {
                speechRecognizer.cancel()
                speechRecognizer.startListening(buildRecognizeIntent())
            }.onFailure {
                isVoiceListening = false
                Toast.makeText(context, strVoiceUnavailable, Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Combined startup LaunchedEffect: pending guide query bridge + initial focus onto the Search pill.
    LaunchedEffect(Unit) {
        launch {
            LiveTvSearchBridge.pending.collect { title ->
                if (title == null) return@collect
                LiveTvSearchBridge.consume()
                viewModel.onEvent(SearchEvent.QueryChanged(title))
                submitCurrentQuery(title)
            }
        }
        if (!latestTopBarHasFocus && !viewModel.hasSavedSearchFocus) {
            repeat(2) { withFrameNanos { } }
            if (!latestTopBarHasFocus) runCatching { searchFocusRequester.requestFocus() }
        }
    }

    // Push live completions to Franklin Floating IME completion pill strip.
    LaunchedEffect(uiState.query, uiState.suggestions) {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            ?: return@LaunchedEffect
        val completions = uiState.suggestions.mapIndexed { index, name ->
            CompletionInfo(index.toLong(), index, name)
        }.toTypedArray()
        imm.displayCompletions(view, completions)
    }

    val handleQueryChanged: (String) -> Unit = { nextQuery ->
        if (nextQuery != uiState.query) backToFieldLatched = false
        val previousQuery = uiState.query.trim()
        val trimmedNext = nextQuery.trim()
        val selectedSuggestion = trimmedNext.length >= MIN_SEARCH_QUERY_LENGTH &&
            trimmedNext != trimmedSubmittedQuery &&
            uiState.suggestions.any { it.equals(trimmedNext, ignoreCase = true) } &&
            trimmedNext.startsWith(previousQuery, ignoreCase = true) &&
            trimmedNext.length - previousQuery.length > 1

        focusResults = false
        pendingFocusMoveToResultsQuery = null
        pendingFocusMoveSawSearching = false
        pendingFocusMoveHadExistingRows = false
        viewModel.onEvent(SearchEvent.QueryChanged(nextQuery))
        if (selectedSuggestion) {
            submitCurrentQuery(trimmedNext)
        }
    }

    val submitRecentSearch: (String) -> Unit = { recentQuery ->
        val trimmedRecent = recentQuery.trim()
        if (trimmedRecent.isNotEmpty()) {
            runCatching { searchFocusRequester.requestFocus() }
            viewModel.onEvent(SearchEvent.QueryChanged(trimmedRecent))
            submitCurrentQuery(trimmedRecent)
        }
    }

    val moveToFirstResult: () -> Unit = {
        viewModel.onEvent(SearchEvent.RememberSearchFromTextInput)
        keyboardController?.hide()
        val firstSection = orderedSections.firstOrNull()
        val target = when (firstSection) {
            "live" -> liveTvRowFocusRequester
            "ondemand" -> onDemandRowFocusRequester
            "catalog" -> firstCatalogEntryFocusRequester
            else -> null
        }
        if (target != null && runCatching { target.requestFocus() }.isSuccess) {
            focusResults = false
        } else if (visibleCatalogRows.isNotEmpty()) {
            focusResults = true
        }
    }

    // Frame-synced auto-focus into results after an explicit Submit or Voice search.
    LaunchedEffect(
        pendingFocusMoveToResultsQuery,
        pendingFocusMoveSawSearching,
        pendingFocusMoveHadExistingRows,
        uiState.isSearching,
        uiState.submittedQuery,
        hasAnyVisibleResults
    ) {
        val pendingQuery = pendingFocusMoveToResultsQuery ?: return@LaunchedEffect
        if (uiState.submittedQuery.trim() != pendingQuery) return@LaunchedEffect

        if (uiState.isSearching) {
            pendingFocusMoveSawSearching = true
            return@LaunchedEffect
        }
        if ((pendingFocusMoveHadExistingRows && !pendingFocusMoveSawSearching) || !hasAnyVisibleResults) {
            return@LaunchedEffect
        }

        repeat(2) { withFrameNanos { } }
        moveToFirstResult()
        pendingFocusMoveToResultsQuery = null
        pendingFocusMoveSawSearching = false
        pendingFocusMoveHadExistingRows = false
    }

    // Lifecycle hygiene: properly removes observer on dispose (fixes previous observer leak)
    // and resets LiveTvSearchBridge.origin when Search leaves the back stack permanently.
    val latestShouldKeepSearchFocus by rememberUpdatedState(
        focusResults || uiState.isSearching || isVoiceListening || isEditingField
    )
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isScreenActive = true
                    if (viewModel.hasSavedSearchFocus || didRestoreSearchFocus.value) {
                        didRestoreSearchFocus.value = false
                    } else if (!latestShouldKeepSearchFocus && !latestTopBarHasFocus) {
                        coroutineScope.launch {
                            repeat(2) { withFrameNanos { } }
                            if (!latestTopBarHasFocus) runCatching { searchFocusRequester.requestFocus() }
                        }
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isScreenActive = false
                    keyboardController?.hide()
                }
                Lifecycle.Event.ON_DESTROY -> {
                    LiveTvSearchBridge.origin.value = LiveTvSearchBridge.HOME
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val searchCacheWindow = remember {
        LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f)
    }
    val listState = rememberLazyListState()

    // Reset row scroll offsets on query change.
    var lastScrollResetQuery by remember { mutableStateOf(uiState.query) }
    LaunchedEffect(uiState.query) {
        if (uiState.query == lastScrollResetQuery) return@LaunchedEffect
        lastScrollResetQuery = uiState.query
        searchRowFocusedItemIndex.clear()
        viewModel.savedRowScrollPositions = emptyMap()
        listState.scrollToItem(0)
        searchRowStates.values.toList().forEach { it.scrollToItem(0) }
    }

    // Back from results / scope / recent returns focus cleanly to the Search pill without clearing query.
    BackHandler(enabled = !inputRowHasFocus && !backToFieldLatched && lowerContentHasFocus) {
        backToFieldLatched = true
        coroutineScope.launch {
            listState.scrollToItem(0)
            repeat(2) { withFrameNanos { } }
            runCatching { searchFocusRequester.requestFocus() }
            keyboardController?.hide()
        }
    }

    val entryTelemetry = remember(liveTvResults.totalChannelCount, uiState.installedAddons.size, searchScope.live) {
        val numberFmt = NumberFormat.getIntegerInstance(Locale.getDefault())
        buildList {
            if (searchScope.live && liveTvResults.totalChannelCount > 0) {
                add("${numberFmt.format(liveTvResults.totalChannelCount)} CH")
            }
            if (uiState.installedAddons.isNotEmpty()) {
                val n = uiState.installedAddons.size
                add("$n ${if (n == 1) "addon" else "addons"}")
            }
        }.joinToString(" · ")
    }

    val typingTrailingLabel = when {
        !hasActiveQuery -> null
        totalMatchCount > 0 -> stringResource(R.string.search_v2_matches_count, totalMatchCount)
        uiState.isSearching || onDemandResults.searching || hasPendingUnsubmittedQuery ->
            stringResource(R.string.search_v2_searching)
        else -> null
    }

    val showRecentSearches = !hasActiveQuery && uiState.recentSearches.isNotEmpty()
    val showScopeRow = availableTabs.size > 2
    val isWaitingForCatalogResults = showCatalogSection &&
        (hasPendingUnsubmittedQuery || uiState.isSearching) &&
        visibleCatalogRows.isEmpty()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key in NAVIGATION_COMPOSE_KEYS) {
                    backToFieldLatched = false
                }
                false
            }
            .background(colors.surface),
        contentAlignment = Alignment.TopCenter
    ) {
        // Live TV channel preview plays behind the results when preview mode is enabled.
        LiveTvSearchPreview(liveTvResults, Modifier.matchParentSize())

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .recompositionHighlighter()
                .dpadRepeatThrottle(),
            state = listState,
            cacheWindow = searchCacheWindow,
            contentPadding = PaddingValues(
                top = FranklinLayout.ScreenMarginTop,
                bottom = FranklinLayout.ScreenMarginBottom
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Search Input Pill + Clear + Voice
            item(key = "search_input", contentType = "search_input") {
                SearchInputRow(
                    modifier = Modifier
                        .focusRequester(contentFocusRequester)
                        .focusProperties { onEnter = { searchFocusRequester.requestFocus() } }
                        .focusGroup()
                        .onFocusChanged { inputRowHasFocus = it.hasFocus },
                    query = uiState.query,
                    trailingText = if (isEditingField) typingTrailingLabel else null,
                    canMoveToResults = hasAnyVisibleResults,
                    searchFocusRequester = searchFocusRequester,
                    voiceFocusRequester = if (isVoiceSearchAvailable) voiceFocusRequester else null,
                    showVoiceSearch = isVoiceSearchAvailable,
                    isVoiceListening = isVoiceListening,
                    voiceRmsLevel = voiceRmsLevel,
                    isScreenActive = isScreenActive,
                    onQueryChanged = handleQueryChanged,
                    onSubmit = { submitCurrentQuery(uiState.query.trim()) },
                    onEditingChanged = { isEditingField = it },
                    onVoiceSearch = launchVoiceSearch,
                    onMoveToResults = moveToFirstResult
                )
            }

            if (!hasActiveQuery) {
                // 2. Entry State: Recent searches BEFORE Scope filter row (matches Paper Search v2 · 01 Entry)
                if (showRecentSearches) {
                    item(key = "recent_searches", contentType = "recent_searches") {
                        RecentSearchesRow(
                            recentSearches = uiState.recentSearches,
                            onSearchSelected = submitRecentSearch,
                            onRemoveSearch = { q -> viewModel.onEvent(SearchEvent.RemoveRecentSearch(q)) },
                            onClearHistory = {
                                runCatching { searchFocusRequester.requestFocus() }
                                viewModel.onEvent(SearchEvent.ClearRecentSearches)
                            },
                            emptyFallbackFocusRequester = searchFocusRequester,
                            modifier = Modifier.onFocusChanged { if (it.hasFocus) lowerContentHasFocus = true }
                        )
                    }
                }

                // 3. Entry State: Connected Scope Filter Group
                if (showScopeRow) {
                    item(key = "scope_filter", contentType = "scope_filter") {
                        SearchScopeRow(
                            tabs = availableTabs,
                            selectedTab = selectedTab,
                            counts = null,
                            trailingText = entryTelemetry.takeIf { it.isNotBlank() },
                            onSelectTab = { selectedTab = it },
                            modifier = Modifier.onFocusChanged { if (it.hasFocus) lowerContentHasFocus = true }
                        )
                    }
                }

                // 4. Entry State: Trending Now poster row (or skeleton / empty state)
                when {
                    uiState.discoverResults.isNotEmpty() -> {
                        item(key = "trending_now", contentType = "trending_now") {
                            TrendingNowRow(
                                items = uiState.discoverResults,
                                context = context,
                                catalogLabel = uiState.discoverCatalogs
                                    .firstOrNull { it.key == uiState.selectedDiscoverCatalogKey }
                                    ?.let { "${it.catalogName} · ${it.addonName}" },
                                watchedMovieIds = watchedMovieIds,
                                watchedSeriesIds = watchedSeriesIds,
                                onItemFocused = { item ->
                                    lowerContentHasFocus = true
                                    viewModel.prefetchMetaOnFocus(item.id, item.rawType)
                                },
                                onItemClick = { item ->
                                    val catalog = uiState.discoverCatalogs
                                        .firstOrNull { it.key == uiState.selectedDiscoverCatalogKey }
                                    val backdrop = viewModel.getCachedBackdrop(item.id, item.apiType)
                                        ?: item.backdropUrl
                                    HeroBackdropState.update(backdrop)
                                    onNavigateToDetail(item.id, item.apiType, catalog?.addonBaseUrl.orEmpty())
                                },
                                onItemLongPress = { item ->
                                    val catalog = uiState.discoverCatalogs
                                        .firstOrNull { it.key == uiState.selectedDiscoverCatalogKey }
                                    viewModel.posterOptions.show(item, catalog?.addonBaseUrl.orEmpty())
                                }
                            )
                        }
                    }

                    uiState.discoverLoading && uiState.discoverLocation != DiscoverLocation.OFF -> {
                        item(key = "trending_skeleton", contentType = "search_skeleton") {
                            SearchSkeletonSection(rowCount = 1)
                        }
                    }

                    !showRecentSearches -> {
                        item(key = "search_start_empty", contentType = "empty_state") {
                            FranklinEmptyState(
                                icon = FranklinHugeIcons.Search,
                                title = stringResource(R.string.search_start_title),
                                message = if (uiState.discoverLocation == DiscoverLocation.OFF) {
                                    stringResource(R.string.search_start_subtitle_no_discover)
                                } else {
                                    stringResource(R.string.search_start_subtitle)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 72.dp)
                            )
                        }
                    }
                }
            } else {
                // Results State: Connected Scope Filter Group with live mono match counts
                if (showScopeRow) {
                    item(key = "scope_filter", contentType = "scope_filter") {
                        val counts = remember(totalMatchCount, liveCount, catalogCount, onDemandCount) {
                            mapOf(
                                SearchFilterTab.All to totalMatchCount,
                                SearchFilterTab.LiveTv to liveCount,
                                SearchFilterTab.Catalog to catalogCount,
                                SearchFilterTab.OnDemand to onDemandCount,
                            )
                        }
                        SearchScopeRow(
                            tabs = availableTabs,
                            selectedTab = selectedTab,
                            counts = counts,
                            trailingText = if (isEditingField) {
                                stringResource(R.string.search_v2_typing_hint)
                            } else {
                                stringResource(R.string.search_v2_results_hint)
                            },
                            onSelectTab = { selectedTab = it },
                            modifier = Modifier.onFocusChanged { if (it.hasFocus) lowerContentHasFocus = true }
                        )
                    }
                }

                // Result Sections in configured order
                fun androidx.compose.foundation.lazy.LazyListScope.forkSection(kind: String) {
                    when (kind) {
                        "live" -> if (visibleLiveResults) {
                            item(key = "live_tv_results", contentType = "live_tv_results") {
                                LiveTvSearchRow(
                                    results = liveTvResults,
                                    entryFocusRequester = liveTvRowFocusRequester,
                                    upFocusRequester = if (!showScopeRow) searchFocusRequester else null,
                                    onSectionFocusChanged = { if (it) lowerContentHasFocus = true }
                                )
                            }
                        }

                        "ondemand" -> if (visibleOnDemandResults) {
                            item(key = "on_demand_results", contentType = "on_demand_results") {
                                OnDemandSearchRow(
                                    results = onDemandResults,
                                    entryFocusRequester = onDemandRowFocusRequester,
                                    upFocusRequester = if (!showScopeRow && !visibleLiveResults) searchFocusRequester else null,
                                    onOpenDetail = onOpenOnDemand,
                                    onPlay = onPlayOnDemand,
                                    onSectionFocusChanged = { if (it) lowerContentHasFocus = true }
                                )
                            }
                        }
                    }
                }

                forkBeforeCatalog.forEach { forkSection(it) }

                when {
                    isWaitingForCatalogResults && !visibleLiveResults && !visibleOnDemandResults -> {
                        item(key = "search_skeleton_initial", contentType = "search_skeleton") {
                            SearchSkeletonSection(rowCount = SEARCH_SKELETON_ROW_COUNT)
                        }
                    }

                    showCatalogSection && uiState.error != null && visibleCatalogRows.isEmpty() && !visibleLiveResults && !visibleOnDemandResults -> {
                        item(key = "search_error", contentType = "error_state") {
                            FranklinErrorState(
                                message = uiState.error ?: stringResource(R.string.search_error_failed),
                                retryLabel = stringResource(R.string.action_retry),
                                onRetry = { viewModel.onEvent(SearchEvent.Retry) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 64.dp)
                            )
                        }
                    }

                    visibleCatalogRows.isNotEmpty() -> {
                        itemsIndexed(
                            items = visibleCatalogRows,
                            key = { index, item -> "${item.stableKey()}_$index" },
                            contentType = { _, _ -> "catalog_row" }
                        ) { index, catalogRow ->
                            val catalogKey = catalogRow.stableKey()
                            val rowState = searchRowStates.getOrPut(catalogKey) {
                                val saved = viewModel.savedRowScrollPositions[catalogKey]
                                LazyListState(
                                    firstVisibleItemIndex = saved?.first ?: 0,
                                    firstVisibleItemScrollOffset = saved?.second ?: 0
                                )
                            }
                            val shouldRestoreThisRow = restoringSearchFocus.value &&
                                catalogKey == viewModel.savedFocusRowKey
                            val targetRestoreIndex = when {
                                shouldRestoreThisRow -> viewModel.savedFocusItemIndex
                                focusResults && index == 0 -> searchRowFocusedItemIndex[catalogKey] ?: 0
                                else -> -1
                            }

                            FranklinSearchCatalogRow(
                                catalogRow = catalogRow,
                                context = context,
                                listState = rowState,
                                showAddonName = uiState.catalogAddonNameEnabled,
                                showCatalogTypeSuffix = uiState.catalogTypeSuffixEnabled,
                                watchedMovieIds = watchedMovieIds,
                                watchedSeriesIds = watchedSeriesIds,
                                entryFocusRequester = if (index == 0) firstCatalogEntryFocusRequester else null,
                                restoreFocusIndex = targetRestoreIndex,
                                onItemFocused = { itemIndex, item ->
                                    lowerContentHasFocus = true
                                    if (focusResults) focusResults = false
                                    if (restoringSearchFocus.value) {
                                        restoringSearchFocus.value = false
                                        didRestoreSearchFocus.value = true
                                        viewModel.hasSavedSearchFocus = false
                                    }
                                    pendingFocusMoveToResultsQuery = null
                                    searchRowFocusedItemIndex[catalogKey] = itemIndex
                                    viewModel.prefetchMetaOnFocus(item.id, item.rawType)
                                },
                                onItemClick = { item ->
                                    saveSearchFocusForDetail(catalogKey)
                                    val backdrop = viewModel.getCachedBackdrop(item.id, item.apiType)
                                        ?: item.backdropUrl
                                    HeroBackdropState.update(backdrop)
                                    onNavigateToDetail(item.id, item.apiType, catalogRow.addonBaseUrl)
                                },
                                onItemLongPress = { item ->
                                    posterOptionsRowKey = catalogKey
                                    viewModel.posterOptions.show(item, catalogRow.addonBaseUrl)
                                },
                                onSeeAll = {
                                    onNavigateToSeeAll(
                                        catalogRow.catalogId,
                                        catalogRow.addonId,
                                        catalogRow.apiType
                                    )
                                }
                            )
                        }

                        if (showCatalogSection && (uiState.isSearching || hasPendingUnsubmittedQuery)) {
                            item(key = "search_loading_more", contentType = "search_skeleton") {
                                SearchSkeletonSection(rowCount = 1)
                            }
                        }
                    }

                    isWaitingForCatalogResults -> {
                        item(key = "search_catalog_skeleton", contentType = "search_skeleton") {
                            SearchSkeletonSection(rowCount = 1)
                        }
                    }
                }

                forkAfterCatalog.forEach { forkSection(it) }

                // Empty / still-searching state when every enabled section in the current filter has 0 matches.
                val stillSearchingAny = (showCatalogSection && (uiState.isSearching || hasPendingUnsubmittedQuery)) ||
                    (showOnDemandSection && onDemandResults.searching)
                if (!hasAnyVisibleResults && !isWaitingForCatalogResults && uiState.error == null) {
                    if (stillSearchingAny) {
                        item(key = "search_still_searching", contentType = "empty_state") {
                            FranklinEmptyState(
                                icon = FranklinHugeIcons.Search,
                                title = stringResource(R.string.search_v2_still_searching_title),
                                message = stringResource(R.string.search_v2_still_searching_subtitle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 64.dp)
                            )
                        }
                    } else {
                        item(key = "search_no_results", contentType = "empty_state") {
                            FranklinEmptyState(
                                icon = FranklinHugeIcons.Search,
                                title = stringResource(R.string.search_no_results_title),
                                message = stringResource(R.string.search_no_results_subtitle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 64.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    val posterOptionsState by viewModel.posterOptions.state.collectAsState()
    PosterOptionsHost(
        calendarBell = true,
        state = posterOptionsState,
        controller = viewModel.posterOptions,
        onNavigateToDetail = { id, type, addonBaseUrl ->
            posterOptionsRowKey?.let(saveSearchFocusForDetail)
            posterOptionsRowKey = null
            val clickedItem = uiState.catalogRows
                .flatMap { it.items }
                .firstOrNull { it.id == id }
                ?: uiState.discoverResults.firstOrNull { it.id == id }
            HeroBackdropState.update(clickedItem?.backdropUrl)
            onNavigateToDetail(id, type, addonBaseUrl)
        }
    )
}

@Composable
private fun SearchInputRow(
    query: String,
    trailingText: String?,
    canMoveToResults: Boolean,
    searchFocusRequester: FocusRequester,
    voiceFocusRequester: FocusRequester?,
    showVoiceSearch: Boolean,
    isVoiceListening: Boolean,
    voiceRmsLevel: Float,
    isScreenActive: Boolean,
    onQueryChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onEditingChanged: (Boolean) -> Unit,
    onVoiceSearch: () -> Unit,
    onMoveToResults: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = FranklinLayout.ScreenMarginHorizontal),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FranklinTextField(
            value = query,
            onValueChange = onQueryChanged,
            placeholder = stringResource(R.string.search_v2_placeholder),
            leadingIcon = FranklinHugeIcons.Search,
            trailingText = trailingText,
            pill = true,
            requireOkToEdit = true,
            onEditingChanged = onEditingChanged,
            keyboardOptions = KeyboardOptions(
                imeAction = ImeAction.Search,
                autoCorrectEnabled = false,
            ),
            keyboardActions = KeyboardActions(
                onSearch = {
                    onSubmit()
                    keyboardController?.hide()
                },
                onDone = {
                    onSubmit()
                    keyboardController?.hide()
                },
            ),
            modifier = Modifier
                .weight(1f)
                .focusRequester(searchFocusRequester)
                .focusProperties { canFocus = isScreenActive }
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        keyEvent.key == Key.DirectionDown &&
                        canMoveToResults
                    ) {
                        keyboardController?.hide()
                        onMoveToResults()
                        true
                    } else {
                        false
                    }
                }
        )

        if (query.isNotEmpty()) {
            FranklinIconButton(
                icon = FranklinHugeIcons.Close,
                contentDescription = stringResource(R.string.cd_clear_search),
                diameter = SEARCH_PILL_HEIGHT_DP.dp,
                onClick = {
                    runCatching { searchFocusRequester.requestFocus() }
                    onQueryChanged("")
                }
            )
        }

        if (showVoiceSearch) {
            Box(contentAlignment = Alignment.Center) {
                // Only allocate infinite transition & draw-phase rings while actively listening.
                if (isVoiceListening) {
                    VoiceListeningRings(voiceRmsLevel = voiceRmsLevel)
                }
                FranklinIconButton(
                    icon = FranklinHugeIcons.Mic,
                    contentDescription = stringResource(R.string.cd_voice_search),
                    diameter = SEARCH_PILL_HEIGHT_DP.dp,
                    active = isVoiceListening,
                    onClick = onVoiceSearch,
                    modifier = if (voiceFocusRequester != null) {
                        Modifier.focusRequester(voiceFocusRequester)
                    } else {
                        Modifier
                    }
                )
            }
        }
    }
}

/**
 * Draw-phase voice pulse + RMS rings, composed strictly while [isVoiceListening] is true so zero
 * animations run while idle on Mali-G31.
 */
@Composable
private fun VoiceListeningRings(voiceRmsLevel: Float) {
    val accent = FranklinTheme.colors.secondaryContainer
    val transition = rememberInfiniteTransition(label = "voiceListeningPulse")
    val pulseScale = transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "voicePulseScale"
    )
    val pulseAlpha = transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "voicePulseAlpha"
    )
    val rms = animateFloatAsState(
        targetValue = voiceRmsLevel,
        animationSpec = tween(100),
        label = "voiceRms"
    )
    Spacer(
        modifier = Modifier
            .size(56.dp)
            .drawBehind {
                val baseRadius = (SEARCH_PILL_HEIGHT_DP.dp.toPx() / 2f)
                drawCircle(
                    color = accent.copy(alpha = pulseAlpha.value * 0.5f),
                    radius = baseRadius * pulseScale.value
                )
                val rmsVal = rms.value
                if (rmsVal > 0.01f) {
                    drawCircle(
                        color = accent.copy(alpha = 0.35f + rmsVal * 0.3f),
                        radius = baseRadius * (1f + rmsVal * 0.35f),
                        style = Stroke(width = 2.dp.toPx() + rmsVal * 2.dp.toPx())
                    )
                }
            }
    )
}

/**
 * Compact horizontal Recent searches row (Paper `Search v2 · 01 Entry`), placed BEFORE the scope
 * filter row. Uses a standard `Row` (bounded <= 8 items) with `horizontalScroll` + `focusRestorer`
 * instead of lazy virtualization overhead. OK searches immediately; Hold OK removes a chip.
 */
@Composable
private fun RecentSearchesRow(
    recentSearches: List<String>,
    onSearchSelected: (String) -> Unit,
    onRemoveSearch: (String) -> Unit,
    onClearHistory: () -> Unit,
    emptyFallbackFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val scrollState = rememberScrollState()
    val chipRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val pendingRemovalFocus = remember { mutableStateOf<PendingRemovalFocus?>(null) }
    FocusNeighborAfterRemoval(pendingRemovalFocus, recentSearches) { target ->
        chipRequesters[recentSearches[target]]?.requestFocusAfterFrames(1)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = FranklinLayout.ScreenMarginHorizontal),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.search_v2_recent_title),
                fontFamily = InterFamily,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                style = TextStyle(textMotion = TextMotion.Static)
            )
            Text(
                text = stringResource(R.string.search_v2_recent_hint),
                style = typography.caption,
                color = colors.onSurfaceMuted
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(scrollState)
                    // Restorer first: it configures the focus group that follows it.
                    .focusRestorer()
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                recentSearches.forEach { query ->
                    key(query) {
                        RecentSearchChip(
                            label = query,
                            modifier = Modifier.focusRequester(chipRequesters.getOrPut(query) { FocusRequester() }),
                            onClick = { onSearchSelected(query) },
                            onLongClick = {
                                if (recentSearches.size <= 1) {
                                    runCatching { emptyFallbackFocusRequester.requestFocus() }
                                } else {
                                    pendingRemovalFocus.value =
                                        PendingRemovalFocus(query, recentSearches.indexOf(query))
                                }
                                onRemoveSearch(query)
                            }
                        )
                    }
                }
            }

            Surface(
                onClick = onClearHistory,
                modifier = Modifier
                    .height(32.dp)
                    .tvPointerClick(shape = CircleShape, onClick = onClearHistory),
                shape = ClickableSurfaceDefaults.shape(CircleShape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = colors.surfaceContainerHigh,
                    contentColor = colors.onSurfaceVariant,
                    focusedContainerColor = colors.primary,
                    focusedContentColor = colors.onPrimary,
                    pressedContainerColor = colors.primary,
                    pressedContentColor = colors.onPrimary,
                ),
                border = ClickableSurfaceDefaults.border(border = Border.None, focusedBorder = Border.None),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.search_v2_recent_clear),
                        style = typography.buttonCompact,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentSearchChip(
    label: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val longClicked = remember { booleanArrayOf(false) }
    // Only a press that began on this chip counts: after a Hold OK removes its neighbour, the
    // rest of that press lands here and must not run this search.
    val pressed = remember { booleanArrayOf(false) }

    Row(
        modifier = modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(if (focused) colors.primary else colors.surfaceContainerLow)
            .onKeyEvent { event ->
                if (!event.key.isTvSelectKey()) return@onKeyEvent false
                when (event.type) {
                    KeyEventType.KeyDown -> when (event.nativeKeyEvent.repeatCount) {
                        0 -> {
                            pressed[0] = true
                            longClicked[0] = false
                        }
                        1 -> if (pressed[0]) {
                            longClicked[0] = true
                            onLongClick()
                        }
                    }
                    KeyEventType.KeyUp -> {
                        val click = pressed[0] && !longClicked[0]
                        pressed[0] = false
                        longClicked[0] = false
                        if (click) onClick()
                    }
                    else -> return@onKeyEvent false
                }
                true
            }
            .focusable(interactionSource = interactionSource)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick { onClick(); true }
                onLongClick { onLongClick(); true }
            }
            .tvPointerClick(shape = CircleShape, onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(
            imageVector = FranklinHugeIcons.Clock,
            contentDescription = null,
            tint = if (focused) colors.onPrimary.copy(alpha = 0.72f) else colors.onSurfaceMuted,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = label,
            style = typography.buttonCompact.copy(fontWeight = FontWeight.Medium),
            color = if (focused) colors.onPrimary else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 180.dp)
        )
    }
}

/**
 * Connected compact scope filter bar (`All | Live TV | Movies & Shows | On Demand`) using
 * `core-ui` [FranklinButtonGroup] + [FranklinConnectedButton] with sliding indicator and optional
 * inline monospace result counts.
 */
@Composable
private fun SearchScopeRow(
    tabs: List<SearchFilterTab>,
    selectedTab: SearchFilterTab,
    counts: Map<SearchFilterTab, Int>?,
    trailingText: String?,
    onSelectTab: (SearchFilterTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = FranklinLayout.ScreenMarginHorizontal),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        FranklinButtonGroup {
            tabs.forEachIndexed { index, tab ->
                val label = when (tab) {
                    SearchFilterTab.All -> stringResource(R.string.search_v2_scope_all)
                    SearchFilterTab.LiveTv -> stringResource(R.string.search_v2_scope_live)
                    SearchFilterTab.Catalog -> stringResource(R.string.search_v2_scope_catalog)
                    SearchFilterTab.OnDemand -> stringResource(R.string.search_v2_scope_ondemand)
                }
                val countText = counts?.get(tab)?.toString()
                FranklinConnectedButton(
                    text = label,
                    trailingText = countText,
                    position = FranklinShapes.groupPosition(index, tabs.size),
                    selected = tab == selectedTab,
                    emphasis = FranklinButtonEmphasis.Default,
                    size = FranklinButtonSize.Compact,
                    onClick = { onSelectTab(tab) }
                )
            }
        }
        if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                style = if (counts == null) typography.monoValue else typography.caption,
                color = colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrendingNowRow(
    items: List<MetaPreview>,
    context: Context,
    catalogLabel: String?,
    watchedMovieIds: Set<String>,
    watchedSeriesIds: Set<String>,
    onItemFocused: (MetaPreview) -> Unit,
    onItemClick: (MetaPreview) -> Unit,
    onItemLongPress: (MetaPreview) -> Unit,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    var focusedItem by remember(items) { mutableStateOf<MetaPreview?>(null) }
    val rowCacheWindow = remember {
        LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f)
    }
    val visibleItems = remember(items) { items.take(24) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FranklinLayout.ScreenMarginHorizontal),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.search_v2_trending_title),
                fontFamily = InterFamily,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                style = TextStyle(textMotion = TextMotion.Static)
            )
            val rightMeta = focusedItem?.let { item ->
                listOfNotNull(
                    item.name,
                    item.releaseInfo?.take(4)?.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
            } ?: catalogLabel
            if (!rightMeta.isNullOrBlank()) {
                Text(
                    text = rightMeta,
                    style = typography.caption,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 400.dp)
                )
            }
        }

        // A poster shelf: the focused tile is kept at the row's leading margin (FranklinScroll).
        CompositionLocalProvider(
            LocalBringIntoViewSpec provides rememberFranklinHorizontalShelfSpec(FranklinLayout.ScreenMarginHorizontal)
        ) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup()
                .focusRestorer(),
            cacheWindow = rowCacheWindow,
            contentPadding = PaddingValues(
                horizontal = FranklinLayout.ScreenMarginHorizontal,
                vertical = 6.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(FranklinLayout.TileGap)
        ) {
            itemsIndexed(
                items = visibleItems,
                key = { idx, item -> "trending_${item.apiType}_${item.id}_$idx" },
                contentType = { _, _ -> "poster_tile" }
            ) { _, item ->
                val isSeries = item.apiType.equals("series", ignoreCase = true) ||
                    item.apiType.equals("tv", ignoreCase = true)
                val watched = if (isSeries) item.id in watchedSeriesIds else item.id in watchedMovieIds
                FranklinSearchPosterTile(
                    item = item,
                    context = context,
                    watched = watched,
                    modifier = Modifier.width(FranklinLayout.PosterTileWidth),
                    onFocused = {
                        focusedItem = item
                        onItemFocused(item)
                    },
                    onClick = { onItemClick(item) },
                    onLongClick = { onItemLongPress(item) }
                )
            }
        }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FranklinSearchCatalogRow(
    catalogRow: CatalogRow,
    context: Context,
    listState: LazyListState,
    showAddonName: Boolean,
    showCatalogTypeSuffix: Boolean,
    watchedMovieIds: Set<String>,
    watchedSeriesIds: Set<String>,
    entryFocusRequester: FocusRequester?,
    restoreFocusIndex: Int,
    onItemFocused: (Int, MetaPreview) -> Unit,
    onItemClick: (MetaPreview) -> Unit,
    onItemLongPress: (MetaPreview) -> Unit,
    onSeeAll: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    val rowCacheWindow = remember {
        LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f)
    }
    val typePlural = when (catalogRow.type) {
        ContentType.MOVIE -> stringResource(R.string.type_movies)
        ContentType.SERIES -> stringResource(R.string.type_series_plural)
        else -> ""
    }
    val cleanTitle = remember(catalogRow.catalogName, catalogRow.addonName, typePlural, showCatalogTypeSuffix) {
        val base = catalogRow.catalogName.ifBlank { catalogRow.addonName }.trim()
            .replaceFirstChar { it.titlecase(Locale.US) }
        if (!showCatalogTypeSuffix || typePlural.isEmpty() || base.contains(typePlural, ignoreCase = true)) {
            base
        } else {
            "$base $typePlural"
        }
    }
    val hasSeeAll = catalogRow.hasMore || catalogRow.items.size >= 15
    val restoreFocusRequester = remember { FocusRequester() }

    LaunchedEffect(restoreFocusIndex) {
        if (restoreFocusIndex >= 0 && restoreFocusIndex < catalogRow.items.size) {
            repeat(2) { withFrameNanos { } }
            runCatching { restoreFocusRequester.requestFocus() }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                    text = cleanTitle,
                    fontFamily = InterFamily,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    style = TextStyle(textMotion = TextMotion.Static),
                    maxLines = 1
                )
                val subtitle = buildList {
                    if (showAddonName && catalogRow.addonName.isNotBlank() &&
                        !catalogRow.addonName.equals(cleanTitle, ignoreCase = true)
                    ) {
                        add(catalogRow.addonName)
                    }
                    add(stringResource(R.string.search_v2_matches_count, catalogRow.items.size))
                }.joinToString(" · ")
                Text(
                    text = subtitle,
                    style = typography.monoValue,
                    color = colors.onSurfaceMuted,
                    maxLines = 1
                )
            }

            if (hasSeeAll) {
                Surface(
                    onClick = onSeeAll,
                    modifier = Modifier
                        .height(26.dp)
                        .tvPointerClick(shape = CircleShape, onClick = onSeeAll),
                    shape = ClickableSurfaceDefaults.shape(CircleShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color.Transparent,
                        contentColor = colors.onSurfaceMuted,
                        focusedContainerColor = colors.primary,
                        focusedContentColor = colors.onPrimary,
                        pressedContainerColor = colors.primary,
                        pressedContentColor = colors.onPrimary,
                    ),
                    border = ClickableSurfaceDefaults.border(border = Border.None, focusedBorder = Border.None),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.search_v2_see_all),
                            style = typography.caption.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // A poster shelf: the focused tile is kept at the row's leading margin (FranklinScroll).
        CompositionLocalProvider(
            LocalBringIntoViewSpec provides rememberFranklinHorizontalShelfSpec(FranklinLayout.ScreenMarginHorizontal)
        ) {
        LazyRow(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup()
                .focusRestorer(),
            cacheWindow = rowCacheWindow,
            contentPadding = PaddingValues(
                horizontal = FranklinLayout.ScreenMarginHorizontal,
                vertical = 6.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(FranklinLayout.TileGap)
        ) {
            itemsIndexed(
                items = catalogRow.items,
                key = { idx, item -> "${catalogRow.catalogId}_${item.apiType}_${item.id}_$idx" },
                contentType = { _, _ -> "poster_tile" }
            ) { idx, item ->
                val isSeries = item.apiType.equals("series", ignoreCase = true) ||
                    item.apiType.equals("tv", ignoreCase = true)
                val watched = if (isSeries) item.id in watchedSeriesIds else item.id in watchedMovieIds
                val reqModifier = when {
                    idx == restoreFocusIndex -> Modifier.focusRequester(restoreFocusRequester)
                    idx == 0 && entryFocusRequester != null -> Modifier.focusRequester(entryFocusRequester)
                    else -> Modifier
                }
                FranklinSearchPosterTile(
                    item = item,
                    context = context,
                    watched = watched,
                    modifier = Modifier
                        .width(FranklinLayout.PosterTileWidth)
                        .then(reqModifier),
                    onFocused = { onItemFocused(idx, item) },
                    onClick = { onItemClick(item) },
                    onLongClick = { onItemLongPress(item) }
                )
            }
        }
        }
    }
}

@Composable
private fun FranklinSearchPosterTile(
    item: MetaPreview,
    context: Context,
    watched: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val imageUrl = item.poster?.takeIf { it.isNotBlank() } ?: item.background
    val request = remember(imageUrl, context) {
        ImageRequest.Builder(context)
            .data(imageUrl)
            .size(300, 450)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .crossfade(false)
            .build()
    }
    val caption = remember(item.releaseInfo, item.apiType, context) {
        listOfNotNull(
            item.releaseInfo?.take(4)?.takeIf { it.isNotBlank() },
            localizedContentType(context, item.apiType).takeIf { it.isNotBlank() }
        ).joinToString(" · ")
    }
    val rating = remember(item.imdbRating) {
        item.imdbRating?.takeIf { it > 0f }?.let { String.format(Locale.ROOT, "%.1f", it) }
    }
    val ageTag = remember(item.ageRating) {
        item.ageRating?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT)
    }

    FranklinPosterCard(
        title = item.name,
        caption = caption,
        tag = ageTag,
        rating = rating,
        aspectRatio = FranklinPosterAspect.Portrait,
        onClick = onClick,
        onLongClick = onLongClick,
        badge = if (watched) {
            { SearchWatchedBadge() }
        } else {
            null
        },
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocused() }
    ) {
        AsyncImage(
            model = request,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun SearchWatchedBadge() {
    Box(
        modifier = Modifier
            .size(18.dp)
            .background(FranklinTheme.colors.primary, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = FranklinHugeIcons.Check,
            contentDescription = null,
            tint = FranklinTheme.colors.onPrimary,
            modifier = Modifier.size(11.dp)
        )
    }
}

/**
 * Draw-phase skeleton rows shared across Trending loading and Search loading (1 shared pulse clock,
 * zero recompositions/frame, exact 6-column poster geometry so layout never jumps on arrival).
 */
@Composable
private fun SearchSkeletonSection(rowCount: Int) {
    FranklinSkeletonHost {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FranklinLayout.ScreenMarginHorizontal),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            repeat(rowCount) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FranklinSkeletonTextLine(width = 132.dp, height = 14.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FranklinLayout.TileGap)
                    ) {
                        repeat(FranklinLayout.PosterColumns) {
                            FranklinSkeletonBox(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(FranklinPosterAspect.Portrait),
                                shape = FranklinShapes.MediaCard
                            )
                        }
                    }
                }
            }
        }
    }
}
