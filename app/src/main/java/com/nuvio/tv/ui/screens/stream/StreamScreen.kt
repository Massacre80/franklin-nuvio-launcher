@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.stream

import com.nuvio.tv.ui.util.towardEnd
import com.nuvio.tv.ui.util.isRtlLayout
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import coil3.request.ImageRequest
import coil3.request.crossfade
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.nuvio.tv.core.party.PartySource
import com.nuvio.tv.core.party.matches
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.toAbsoluteAlignment
import com.nuvio.tv.ui.util.localizeEpisodeTitle
import androidx.tv.material3.Border
import com.nuvio.tv.ui.input.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.core.streams.StreamBadgePlacement
import com.nuvio.tv.core.streams.StreamBadgeSettings
import com.nuvio.tv.data.local.PlayerPreference
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.livetv.ondemand.rememberCatalogDownloadAction
import com.nuvio.tv.livetv.ondemand.rememberPlaylistDownloadAction
import com.nuvio.tv.ui.components.SourceChipItem
import com.nuvio.tv.ui.components.SourceChipStatus
import com.nuvio.tv.ui.components.P2pConsentDialog
import com.nuvio.tv.ui.components.RewatchPromptOverlay
import com.nuvio.tv.ui.components.StreamBadgeChips
import com.nuvio.tv.ui.screens.player.LoadingOverlay
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.navigation.sourceSelectionRestoreTarget
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay as coroutineDelay
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch as coroutineLaunch
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.produceState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import com.nuvio.tv.ui.input.Surface
import com.jio.franklin.ui.components.FranklinDropdownOption
import com.jio.franklin.ui.components.FranklinFilterDropdown
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.theme.InterFontFamily
import com.jio.franklin.ui.theme.JetBrainsMonoFontFamily
import com.nuvio.tv.ui.screens.player.StreamTagSet
import android.util.Log


@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun StreamScreen(
    viewModel: StreamScreenViewModel = hiltViewModel(),
    startFromBeginning: Boolean = false,
    restoreSourceSelection: Boolean = false,
    onSourceSelectionRestoreHandled: () -> Unit = {},
    onBackPress: () -> Unit,
    onStreamSelected: (StreamPlaybackInfo) -> Unit,
    onAutoPlayResolved: (StreamPlaybackInfo) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val downloadMode = viewModel.downloadMode
    val downloadAction = if (downloadMode) rememberCatalogDownloadAction() else null
    val onDemandDownloadAction = if (downloadMode) rememberPlaylistDownloadAction("stream-list") else null
    val watchProgress = if (downloadMode) null else viewModel.watchProgress.collectAsStateWithLifecycle().value
    val resumeProgress = streamResumeProgress(watchProgress, startFromBeginning)
    val resumePositionMs = resumeProgress?.position?.takeIf { it > 0L }
    val resumePercent = resumeProgress?.progressPercentage?.takeIf { it > 0f }
    val resumeText = when {
        resumePositionMs != null -> stringResource(
            R.string.stream_resume_from_time,
            com.nuvio.tv.ui.screens.detail.formatPlaybackTime(resumePositionMs)
        )
        resumePercent != null -> stringResource(R.string.stream_resume_from_percent, (resumePercent * 100).toInt())
        else -> null
    }
    val sharedStream = if (downloadMode) null else viewModel.sharedStream.collectAsStateWithLifecycle().value
    val partySource = if (downloadMode) null else viewModel.partySource.collectAsStateWithLifecycle().value
    val playerPreference by viewModel.playerPreference.collectAsStateWithLifecycle(
        initialValue = null
    )
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    var focusedStreamIndex by rememberSaveable { mutableStateOf(0) }
    var restoreFocusedStream by rememberSaveable { mutableStateOf(false) }
    var pendingRestoreOnResume by rememberSaveable { mutableStateOf(false) }
    var showPlayerChoiceDialog by remember { mutableStateOf(false) }
    var pendingPlaybackInfo by remember { mutableStateOf<StreamPlaybackInfo?>(null) }
    var showP2pConsentDialog by remember { mutableStateOf(false) }
    var pendingTorrentPlaybackInfo by remember { mutableStateOf<StreamPlaybackInfo?>(null) }
    val p2pEnabled by viewModel.p2pEnabled.collectAsStateWithLifecycle(initialValue = false)
    val streamBadgeSettings by viewModel.streamBadgeSettings.collectAsStateWithLifecycle(
        initialValue = StreamBadgeSettings()
    )
    val scope = rememberCoroutineScope()

    /*
     * Host the question in this screen, beside the P2P consent dialog, instead of the activity
     * level overlay. The local host is what makes the dialog appear over the source list before the
     * player is navigated to; the activity host remains only as a fallback for questions raised
     * after this screen is gone.
     */
    if (!downloadMode) {
        DisposableEffect(viewModel.rewatchConsentRepository) {
            viewModel.rewatchConsentRepository.setLocalHostActive(true)
            onDispose {
                viewModel.rewatchConsentRepository.setLocalHostActive(false)
                if (viewModel.rewatchConsentRepository.question.value != null) {
                    viewModel.rewatchConsentRepository.dismiss()
                }
            }
        }
    }

    LaunchedEffect(restoreSourceSelection) {
        if (restoreSourceSelection) {
            pendingRestoreOnResume = false
            restoreFocusedStream = true
        }
    }

    fun launchExternalPlayer(playbackInfo: StreamPlaybackInfo) {
        val url = playbackInfo.url ?: if (playbackInfo.isTorrent) "torrent://${playbackInfo.infoHash}" else return
        scope.coroutineLaunch {
            viewModel.launchExternalPlayer(
                playbackInfo = playbackInfo,
                url = url,
                startFromBeginning = startFromBeginning,
                context = context
            )
        }
    }

    fun openExternalInBrowser(playbackInfo: StreamPlaybackInfo): Boolean {
        if (!playbackInfo.isExternal) return false
        val url = playbackInfo.url?.takeIf { it.isNotBlank() } ?: return false
        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val openedInBrowser = runCatching {
            context.startActivity(browserIntent)
        }.isSuccess
        if (!openedInBrowser) {
            // The external player records the provider after its own launch succeeds.
            launchExternalPlayer(playbackInfo)
            return true
        }
        viewModel.rememberPlayedPlugin(playbackInfo.bingeGroup)
        return true
    }

    fun launchInternalPlayer(playbackInfo: StreamPlaybackInfo) {
        scope.coroutineLaunch {
            viewModel.onInternalPlayerLaunching(playbackInfo)
            onStreamSelected(playbackInfo)
        }
    }

    fun routePlayback(playbackInfo: StreamPlaybackInfo) {
        if (openExternalInBrowser(playbackInfo)) {
            return
        }
        val preference = if (playbackInfo.forcesInternalPlayer) PlayerPreference.INTERNAL else playerPreference ?: return
        if (playbackInfo.isTorrent && !p2pEnabled) {
            pendingTorrentPlaybackInfo = playbackInfo
            showP2pConsentDialog = true
            return
        }
        when (preference) {
            PlayerPreference.INTERNAL -> {
                launchInternalPlayer(playbackInfo = playbackInfo)
            }
            PlayerPreference.EXTERNAL -> {
                if (playbackInfo.url != null || playbackInfo.isTorrent) {
                    launchExternalPlayer(playbackInfo)
                }
            }
            PlayerPreference.ASK_EVERY_TIME -> {
                pendingPlaybackInfo = playbackInfo
                showPlayerChoiceDialog = true
            }
        }
    }

    fun routeAutoPlay(playbackInfo: StreamPlaybackInfo) {
        if (openExternalInBrowser(playbackInfo)) {
            viewModel.onEvent(StreamScreenEvent.OnAutoPlayConsumed)
            return
        }
        // Always check P2P consent for torrents, even in direct auto-play flow
        if (playbackInfo.isTorrent && !p2pEnabled) {
            pendingTorrentPlaybackInfo = playbackInfo
            showP2pConsentDialog = true
            return
        }
        val preference = if (playbackInfo.forcesInternalPlayer) PlayerPreference.INTERNAL else playerPreference ?: return
        if (uiState.isDirectAutoPlayFlow) {
            // Respect player preference even in direct autoplay flow
            when (preference) {
                PlayerPreference.EXTERNAL -> {
                    val url = playbackInfo.url ?: if (playbackInfo.isTorrent) "torrent://${playbackInfo.infoHash}" else null
                    url?.let { urlString ->
                        scope.coroutineLaunch {
                            viewModel.launchExternalPlayer(
                                playbackInfo = playbackInfo,
                                url = urlString,
                                startFromBeginning = startFromBeginning,
                                autoLaunch = true,
                                context = context
                            )
                            // Delay pop so external player appears on top
                            coroutineDelay(1000)
                            viewModel.onEvent(StreamScreenEvent.OnAutoPlayConsumed)
                            onBackPress()
                        }
                    }
                }
                PlayerPreference.ASK_EVERY_TIME -> {
                    pendingPlaybackInfo = playbackInfo
                    showPlayerChoiceDialog = true
                    viewModel.onEvent(StreamScreenEvent.OnAutoPlayConsumed)
                }
                else -> {
                    scope.coroutineLaunch {
                        viewModel.onInternalPlayerLaunching(playbackInfo)
                        onAutoPlayResolved(playbackInfo)
                    }
                }
            }
            return
        } else {
            pendingRestoreOnResume = true
            routePlayback(playbackInfo)
            viewModel.onEvent(StreamScreenEvent.OnAutoPlayConsumed)
        }
    }

    BackHandler {
        onBackPress()
    }

    LaunchedEffect(uiState.autoPlayStream) {
        if (downloadMode) return@LaunchedEffect
        val stream = uiState.autoPlayStream ?: return@LaunchedEffect
        // User aborted the auto-next chain that navigated here — don't auto-launch; show the list.
        if (viewModel.isAutoNextContinuationAborted()) {
            viewModel.consumeAbortedAutoNextContinuation()
            viewModel.onEvent(StreamScreenEvent.OnAutoPlayConsumed)
            return@LaunchedEffect
        }
        val playbackInfo = viewModel.resolveAutoPlayStreamForPlayback(
            stream = stream,
            progressPercent = (resumePercent?.toDouble() ?: 0.0) * 100.0
        )
        if (playbackInfo == null) {
            viewModel.onEvent(StreamScreenEvent.OnAutoPlayConsumed)
            return@LaunchedEffect
        }
        // Torrent streams have url == null but carry an infoHash; navigation
        // builds a torrent:// sentinel URL downstream.
        if (playbackInfo.url != null || (playbackInfo.isTorrent && playbackInfo.infoHash != null)) {
            viewModel.awaitStreamLinkCacheSave()
            routeAutoPlay(playbackInfo)
        }
    }

    LaunchedEffect(uiState.playbackErrorMessage) {
        val message = uiState.playbackErrorMessage ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.onPlaybackErrorShown()
    }

    // Once streams are resolved, release the MainActivity auto-next loader so it doesn't
    // mask this screen (whether it auto-launches a player or shows the manual list).
    LaunchedEffect(uiState.isLoading) {
        if (!downloadMode && !uiState.isLoading) {
            viewModel.dismissExternalAutoNextOverlay(
                forceRelease = !uiState.isDirectAutoPlayFlow ||
                    playerPreference != PlayerPreference.EXTERNAL
            )
        }
    }

    LaunchedEffect(uiState.autoPlayPlaybackInfo) {
        if (downloadMode) return@LaunchedEffect
        val playbackInfo = uiState.autoPlayPlaybackInfo ?: return@LaunchedEffect
        // User aborted the auto-next chain that navigated here — don't auto-launch; show the list.
        if (viewModel.isAutoNextContinuationAborted()) {
            viewModel.consumeAbortedAutoNextContinuation()
            viewModel.onEvent(StreamScreenEvent.OnAutoPlayConsumed)
            return@LaunchedEffect
        }
        if (playbackInfo.url != null || (playbackInfo.isTorrent && playbackInfo.infoHash != null)) {
            // Torrent cached links still need P2P consent
            if (playbackInfo.isTorrent && !p2pEnabled) {
                pendingTorrentPlaybackInfo = playbackInfo
                showP2pConsentDialog = true
                return@LaunchedEffect
            }
            // Cached last links do not pass through resolveStreamForPlayback, so ask here too.
            viewModel.preparePlayback(
                playbackInfo,
                (resumePercent?.toDouble() ?: 0.0) * 100.0
            )
            // Respect player preference for cached links too
            when (if (playbackInfo.forcesInternalPlayer) PlayerPreference.INTERNAL else playerPreference ?: return@LaunchedEffect) {
                PlayerPreference.EXTERNAL -> {
                    val url = playbackInfo.url ?: if (playbackInfo.isTorrent) "torrent://${playbackInfo.infoHash}" else null
                    url?.let { urlString ->
                        Log.d("StreamScreen", "autoPlayPlaybackInfo EXTERNAL: launching player, will pop after 800ms")
                        viewModel.launchExternalPlayer(
                            playbackInfo = playbackInfo,
                            url = urlString,
                            startFromBeginning = startFromBeginning,
                            autoLaunch = true,
                            context = context
                        )
                    }
                    // Delay pop so external player appears on top, keep overlay visible
                    coroutineDelay(1000)
                    Log.d("StreamScreen", "autoPlayPlaybackInfo EXTERNAL: popping now")
                    viewModel.onEvent(StreamScreenEvent.OnAutoPlayConsumed)
                    onBackPress()
                }
                PlayerPreference.ASK_EVERY_TIME -> {
                    pendingPlaybackInfo = playbackInfo
                    showPlayerChoiceDialog = true
                    viewModel.onEvent(StreamScreenEvent.OnAutoPlayConsumed)
                }
                else -> {
                    viewModel.onInternalPlayerLaunching(playbackInfo)
                    onAutoPlayResolved(playbackInfo)
                    viewModel.onEvent(StreamScreenEvent.OnAutoPlayConsumed)
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // Always dismiss overlay and stop tracking on resume
                // covers both ActivityResult path and fire-and-forget path.
                if (!downloadMode) viewModel.stopExternalPlayerTracking()
                viewModel.onEvent(StreamScreenEvent.OnResume)
                if (pendingRestoreOnResume) {
                    restoreFocusedStream = true
                    pendingRestoreOnResume = false
                }
            } else if (event == Lifecycle.Event.ON_STOP) {
                // Backgrounded by the external player: playback behind it is healthy,
                // so the stuck-loader timeout must not treat it as stuck.
                viewModel.onHostStopped()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (!downloadMode) viewModel.abandonPendingUsenetPlayback()
        }
    }

    val showOverlay = uiState.showDirectAutoPlayOverlay || uiState.externalPlayerOverlayVisible

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        // Full screen backdrop
        StreamBackdrop(
            backdrop = uiState.backdrop ?: uiState.poster,
            isLoading = uiState.isLoading,
            modifier = Modifier
        )

        if (!uiState.autoPlayDecided) {
            LoadingOverlay(
                visible = true,
                backdropUrl = uiState.backdrop ?: uiState.poster,
                logoUrl = uiState.logo,
                title = uiState.title,
                message = stringResource(R.string.stream_finding_source),
                modifier = Modifier.fillMaxSize()
            )
        } else if (showOverlay) {
            LoadingOverlay(
                visible = true,
                backdropUrl = uiState.backdrop ?: uiState.poster,
                logoUrl = uiState.logo,
                title = uiState.title,
                message = if (uiState.directAutoPlayMessage != null) {
                    uiState.directAutoPlayMessage
                } else {
                    null
                },
                progress = uiState.directAutoPlayProgress,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Content overlay: the title on the left, the stream sheet on the right (Paper 11).
            var qualityFilter by rememberSaveable { mutableStateOf<String?>(null) }
            val allStreams = uiState.filteredStreams
            val displayStreams by produceState(allStreams, allStreams, qualityFilter) {
                val filter = qualityFilter
                value = if (filter == null) {
                    allStreams
                } else {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        allStreams.filter { streamQualityBucket(it) == filter }
                    }
                }
            }
            val episodeCode = if (uiState.isEpisode && uiState.season != null && uiState.episode != null) {
                stringResource(R.string.stream_episode_label, uiState.season!!, uiState.episode!!)
            } else {
                null
            }
            val contextLine = if (episodeCode != null) {
                listOfNotNull(episodeCode, uiState.episodeName?.localizeEpisodeTitle(LocalContext.current)).joinToString(" · ")
            } else {
                uiState.title
            }
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                // Left side - Title/Logo (centered vertically)
                LeftContentSection(
                    title = uiState.title,
                    logo = uiState.logo,
                    isEpisode = uiState.isEpisode,
                    season = uiState.season,
                    episode = uiState.episode,
                    episodeName = uiState.episodeName,
                    runtime = uiState.runtime,
                    genres = uiState.genres,
                    year = uiState.year,
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth()
                        .padding(end = 452.dp)
                )

                // Right side - Streams container
                RightStreamSection(
                    downloadMode = downloadMode,
                    isLoading = uiState.isLoading,
                    resumeText = resumeText,
                    error = uiState.error,
                    sourceNotice = uiState.sourceNotice,
                    streams = displayStreams,
                    availableAddons = uiState.availableAddons,
                    sourceChips = uiState.sourceChips,
                    selectedAddonFilter = uiState.selectedAddonFilter,
                    showFileSizeBadges = streamBadgeSettings.showFileSizeBadges,
                    showAddonLogo = streamBadgeSettings.showAddonLogo,
                    badgePlacement = streamBadgeSettings.badgePlacement,
                    hasBadgeRules = streamBadgeSettings.rules.hasImport,
                    onAddonFilterSelected = { viewModel.onEvent(StreamScreenEvent.OnAddonFilterSelected(it)) },
                    onRefresh = { viewModel.onEvent(StreamScreenEvent.OnRefresh) },
                    sharedStream = sharedStream,
                    rememberedStream = uiState.rememberedStream.takeIf { !downloadMode },
                    rememberedExact = uiState.rememberedExact,
                    rememberedFromOtherEpisode = uiState.rememberedFromOtherEpisode,
                    partySource = partySource,
                    onSharedStreamSelected = { stream ->
                        scope.coroutineLaunch {
                            val playbackInfo = viewModel.resolveStreamForPlayback(
                                stream = stream,
                                saveLastLink = false,
                                progressPercent = (resumePercent?.toDouble() ?: 0.0) * 100.0
                            )
                            if (playbackInfo != null) {
                                pendingRestoreOnResume = true
                                routePlayback(playbackInfo)
                                viewModel.onEvent(StreamScreenEvent.OnAutoPlayConsumed)
                            }
                        }
                    },
                    onStreamSelected = { stream ->
                        val currentIndex = displayStreams.indexOfFirst {
                            it.url == stream.url &&
                                it.infoHash == stream.infoHash &&
                                it.ytId == stream.ytId &&
                                it.serverTarget == stream.serverTarget &&
                                it.addonName == stream.addonName
                        }
                        if (currentIndex >= 0) {
                            focusedStreamIndex = currentIndex
                        }
                        if (downloadAction != null) {
                            val onDemandPick = viewModel.onDemandDownloadPick(stream)
                            if (onDemandPick != null) onDemandDownloadAction?.invoke(onDemandPick)
                            else viewModel.catalogDownloadPick(stream)?.let(downloadAction)
                        } else {
                            scope.coroutineLaunch {
                                val playbackInfo = viewModel.resolveStreamForPlayback(
                                    stream = stream,
                                    progressPercent = (resumePercent?.toDouble() ?: 0.0) * 100.0
                                )
                                if (playbackInfo != null) {
                                    viewModel.persistBingeGroupForStream(stream)
                                    pendingRestoreOnResume = true
                                    routePlayback(playbackInfo)
                                    viewModel.onEvent(StreamScreenEvent.OnAutoPlayConsumed)
                                }
                            }
                        }
                    },
                    focusedStreamIndex = focusedStreamIndex,
                    shouldRestoreFocusedStream = restoreFocusedStream,
                    onRestoreFocusedStreamHandled = {
                        restoreFocusedStream = false
                        if (restoreSourceSelection) {
                            onSourceSelectionRestoreHandled()
                        }
                    },
                    onRetry = { viewModel.onEvent(StreamScreenEvent.OnRetry) },
                    onExpandStreams = { viewModel.expandFilteredStreamsIfNeeded() },
                    contextLine = contextLine,
                    qualityFilter = qualityFilter,
                    onQualityFilterSelected = { qualityFilter = it },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .fillMaxHeight()
                )
            }
        }

        if (!downloadMode) {
            RewatchPromptOverlay(
                repository = viewModel.rewatchConsentRepository,
                isLocalHost = true
            )
        }

        // Player choice dialog for "Ask every time" preference
        if (showPlayerChoiceDialog && pendingPlaybackInfo != null) {
            PlayerChoiceDialog(
                onInternalSelected = {
                    showPlayerChoiceDialog = false
                    pendingPlaybackInfo?.let { launchInternalPlayer(it) }
                    pendingPlaybackInfo = null
                },
                onExternalSelected = {
                    showPlayerChoiceDialog = false
                    pendingPlaybackInfo?.let { info ->
                        if (info.url != null || info.isTorrent) {
                            launchExternalPlayer(info)
                        }
                    }
                    pendingPlaybackInfo = null
                },
                onDismiss = {
                    viewModel.abandonPendingUsenetPlayback()
                    showPlayerChoiceDialog = false
                    pendingPlaybackInfo = null
                }
            )
        }

        if (showP2pConsentDialog && pendingTorrentPlaybackInfo != null) {
            P2pConsentDialog(
                onEnableP2p = {
                    viewModel.enableP2p()
                    showP2pConsentDialog = false
                    val info = pendingTorrentPlaybackInfo!!
                    pendingTorrentPlaybackInfo = null
                    routePlayback(info)
                },
                onDismiss = {
                    showP2pConsentDialog = false
                    pendingTorrentPlaybackInfo = null
                    // Cancelled P2P consent — fall back to manual stream selection
                    viewModel.onEvent(StreamScreenEvent.OnAutoPlayConsumed)
                }
            )
        }

    }
}

@Composable
internal fun StreamBackdrop(
    backdrop: String?,
    isLoading: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val backgroundColor = NuvioTheme.colors.Background
    val backdropModel = remember(context, backdrop) {
        backdrop?.let { image ->
            ImageRequest.Builder(context)
                .data(image)
                .crossfade(false)
                .build()
        }
    }
    val imageAlpha by animateFloatAsState(
        targetValue = if (isLoading) 0.7f else 0.5f,
        animationSpec = tween(500),
        label = "backdrop_image_alpha"
    )

    Box(modifier = modifier
        .fillMaxSize()
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    ) {
        // Backdrop image
        if (backdropModel != null) {
            AsyncImage(
                model = backdropModel,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = imageAlpha },
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopEnd
            )
        }

        StreamGradientLayer(
            bgColor = backgroundColor,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun StreamGradientLayer(
    bgColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .drawWithCache {
                val combinedGradient = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.0f to bgColor,
                        0.15f to bgColor.copy(alpha = 0.85f),
                        0.30f to bgColor.copy(alpha = 0.40f),
                        0.50f to bgColor.copy(alpha = 0.15f),
                        0.70f to bgColor.copy(alpha = 0.40f),
                        0.85f to bgColor.copy(alpha = 0.85f),
                        1.0f to bgColor
                    ),
                    startX = 0f,
                    endX = size.width
                )
                onDrawBehind {
                    drawRect(brush = combinedGradient)
                }
            }
    )
}

@Composable
private fun LeftContentSection(
    title: String,
    logo: String?,
    isEpisode: Boolean,
    season: Int?,
    episode: Int?,
    episodeName: String?,
    runtime: Int?,
    genres: String?,
    year: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var logoLoadFailed by remember(logo) { mutableStateOf(false) }
    val density = LocalDensity.current
    val logoModel = remember(context, logo) {
        logo?.let { image ->
            ImageRequest.Builder(context)
                .data(image)
                .crossfade(false)
                .build()
        }
    }
    val infoText = remember(genres, year) {
        listOfNotNull(genres, year).joinToString(" • ")
    }
    Box(
        modifier = modifier.padding(start = NuvioTheme.spacing.xxxl, end = NuvioTheme.spacing.xl),
        contentAlignment = Alignment.CenterStart
    ) {
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(0.8f)
        ) {
            if (logoModel != null && !logoLoadFailed) {
                AsyncImage(
                    model = logoModel,
                    contentDescription = title,
                    onError = { logoLoadFailed = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.Center
                )
            } else {
                Text(
                    text = title,
                    style = MaterialTheme.typography.displaySmall,
                    color = NuvioTheme.colors.TextPrimary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            // Show episode info or movie info
            if (isEpisode && season != null && episode != null) {
                // Episode info
                Spacer(modifier = Modifier.height(NuvioTheme.spacing.sm))
                Text(
                    text = stringResource(R.string.stream_episode_label, season, episode),
                    style = MaterialTheme.typography.titleLarge,
                    color = NuvioTheme.extendedColors.textSecondary,
                    textAlign = TextAlign.Center
                )
                if (episodeName != null) {
                    Spacer(modifier = Modifier.height(NuvioTheme.spacing.xs))
                    Text(
                        text = episodeName.localizeEpisodeTitle(LocalContext.current),
                        style = MaterialTheme.typography.bodyLarge,
                        color = NuvioTheme.colors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
                if (runtime != null) {
                    Spacer(modifier = Modifier.height(NuvioTheme.spacing.xs))
                    val runtimeText = if (runtime >= 60) {
                        val hours = runtime / 60
                        val mins = runtime % 60
                        if (mins > 0) "${hours}h ${mins}m" else "${hours}h"
                    } else {
                        "${runtime}m"
                    }
                    Text(
                        text = runtimeText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.extendedColors.textSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                // Movie info - genres and year
                Spacer(modifier = Modifier.height(NuvioTheme.spacing.sm))
                if (infoText.isNotEmpty()) {
                    Text(
                        text = infoText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = NuvioTheme.extendedColors.textSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RightStreamSection(
    downloadMode: Boolean,
    isLoading: Boolean,
    resumeText: String?,
    error: String?,
    sourceNotice: Int? = null,
    streams: List<Stream>,
    availableAddons: List<String>,
    sourceChips: List<SourceChipItem>,
    selectedAddonFilter: String?,
    showFileSizeBadges: Boolean,
    showAddonLogo: Boolean,
    badgePlacement: StreamBadgePlacement,
    hasBadgeRules: Boolean = false,
    onAddonFilterSelected: (String?) -> Unit,
    onRefresh: () -> Unit,
    sharedStream: SharedStream?,
    rememberedStream: Stream? = null,
    rememberedExact: Boolean = true,
    rememberedFromOtherEpisode: Boolean = false,
    partySource: PartySource?,
    onSharedStreamSelected: (Stream) -> Unit,
    onStreamSelected: (Stream) -> Unit,
    focusedStreamIndex: Int,
    shouldRestoreFocusedStream: Boolean,
    onRestoreFocusedStreamHandled: () -> Unit,
    onRetry: () -> Unit,
    onExpandStreams: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** "S1 E1 · Brothers" or the title: the sheet's subline before the count. */
    contextLine: String? = null,
    qualityFilter: String? = null,
    onQualityFilterSelected: (String?) -> Unit = {},
) {
    var firstStreamFocusRequestId by remember { mutableStateOf(0) }
    var listHasFocus by remember { mutableStateOf(false) }
    var focusedStreamKeyInList by remember { mutableStateOf<String?>(null) }
    var userMovedFromFirstResult by remember { mutableStateOf(shouldRestoreFocusedStream) }
    var firstResultFocusAssigned by remember { mutableStateOf(shouldRestoreFocusedStream) }
    val scope = rememberCoroutineScope()
    var focusJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val orderedAddonNames = remember(availableAddons, sourceChips) {
        buildList {
            addAll(availableAddons)
            sourceChips.forEach { if (it.name !in this) add(it.name) }
        }
    }
    val firstStreamKey = streams.firstOrNull()?.stableKey(0)
    val addonPillFocusRequester = remember { FocusRequester() }
    var addonMenuOpen by remember { mutableStateOf(false) }
    var qualityMenuOpen by remember { mutableStateOf(false) }
    val stillChecking = sourceChips.count { it.status == SourceChipStatus.LOADING }

    fun focusAddonPill() {
        userMovedFromFirstResult = true
        focusJob?.cancel()
        focusJob = scope.coroutineLaunch {
            repeat(4) {
                withFrameNanos { }
                if (runCatching { addonPillFocusRequester.requestFocus() }.getOrDefault(false)) return@coroutineLaunch
            }
        }
    }
    fun onAddonFilterSelectedGuarded(addon: String?) {
        // Focus the pill before the results change: once the focused row is gone, Compose
        // would otherwise park focus somewhere else first.
        focusAddonPill()
        onAddonFilterSelected(addon)
    }

    LaunchedEffect(shouldRestoreFocusedStream) {
        if (shouldRestoreFocusedStream) {
            userMovedFromFirstResult = true
        }
    }
    LaunchedEffect(isLoading, firstStreamKey, userMovedFromFirstResult, firstResultFocusAssigned) {
        if (!isLoading && firstStreamKey != null && !userMovedFromFirstResult && !firstResultFocusAssigned) {
            firstResultFocusAssigned = true
            firstStreamFocusRequestId += 1
        }
    }
    var trackedFirstStreamKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(firstStreamKey, selectedAddonFilter, listHasFocus) {
        if (selectedAddonFilter != null) {
            trackedFirstStreamKey = firstStreamKey
            return@LaunchedEffect
        }
        val focusWasOnFirst = trackedFirstStreamKey != null &&
            focusedStreamKeyInList == trackedFirstStreamKey
        if (firstStreamKey != null && trackedFirstStreamKey != null &&
            firstStreamKey != trackedFirstStreamKey &&
            listHasFocus && focusWasOnFirst
        ) {
            firstStreamFocusRequestId += 1
        }
        trackedFirstStreamKey = firstStreamKey
    }

    val colors = FranklinTheme.colors
    val allLabel = stringResource(R.string.stream_ui_all)
    // Paper 11 · Sources 01/02: a 420dp sheet on the right — title, count, refresh; Addon and
    // Quality dropdown pills; the streams grouped by addon, scrolled rather than paged.
    Column(
        modifier = modifier
            .padding(16.dp)
            .width(420.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(36.dp))
            .background(colors.surfaceContainer)
            .border(1.dp, colors.outline, RoundedCornerShape(36.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 2.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val finding = isLoading || stillChecking > 0
                Text(
                    text = when {
                        downloadMode -> stringResource(R.string.catalog_download_choose_source)
                        finding && streams.isEmpty() -> stringResource(R.string.stream_ui_finding)
                        rememberedStream != null -> stringResource(R.string.stream_ui_change_source)
                        else -> stringResource(R.string.stream_ui_choose)
                    },
                    style = SheetType.title,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val found = stringResource(R.string.stream_ui_found)
                val checking = if (stillChecking > 0) stringResource(R.string.stream_ui_still_checking, stillChecking) else null
                Text(
                    text = buildAnnotatedString {
                        val lead = listOfNotNull(contextLine, resumeText.takeIf { !downloadMode }).joinToString(" · ")
                        if (lead.isNotEmpty()) append(lead)
                        if (streams.isNotEmpty()) {
                            if (lead.isNotEmpty()) append(" · ")
                            withStyle(SpanStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp)) { append(streams.size.toString()) }
                            append(' ')
                            append(found)
                        }
                        if (checking != null) {
                            if (length > 0) append(" · ")
                            append(checking)
                        }
                    },
                    style = SheetType.body(11.sp, 14.sp),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isLoading || stillChecking > 0) {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { SheetSpinner(22.dp, 2.4f) }
            } else {
                SheetIconButton(
                    icon = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.stream_ui_refresh),
                    onClick = {
                        userMovedFromFirstResult = false
                        firstResultFocusAssigned = false
                        onRefresh()
                    }
                )
            }
        }

        if (downloadMode || orderedAddonNames.isNotEmpty() || streams.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val addonOptions = remember(orderedAddonNames, sourceChips, allLabel) {
                    listOf(FranklinDropdownOption(allLabel, "")) + orderedAddonNames.map { name ->
                        val status = sourceChips.firstOrNull { it.name == name }?.status
                        FranklinDropdownOption(
                            label = name,
                            value = name,
                            trailing = when (status) {
                                SourceChipStatus.LOADING -> "…"
                                SourceChipStatus.ERROR -> "!"
                                else -> null
                            }
                        )
                    }
                }
                FranklinFilterDropdown(
                    label = stringResource(R.string.stream_ui_addon),
                    value = selectedAddonFilter ?: allLabel,
                    options = addonOptions,
                    selectedValue = selectedAddonFilter ?: "",
                    expanded = addonMenuOpen,
                    onExpandedChange = { addonMenuOpen = it; if (it) qualityMenuOpen = false },
                    onSelect = { option ->
                        addonMenuOpen = false
                        onAddonFilterSelectedGuarded(option.value.ifEmpty { null })
                    },
                    height = 34.dp,
                    modifier = Modifier.focusRequester(addonPillFocusRequester)
                )
                val qualityOptions = remember(allLabel) {
                    listOf(FranklinDropdownOption(allLabel, "")) + StreamQualityBuckets.map { FranklinDropdownOption(it, it) }
                }
                FranklinFilterDropdown(
                    label = stringResource(R.string.stream_ui_quality),
                    value = qualityFilter ?: allLabel,
                    options = qualityOptions,
                    selectedValue = qualityFilter ?: "",
                    expanded = qualityMenuOpen,
                    onExpandedChange = { qualityMenuOpen = it; if (it) addonMenuOpen = false },
                    onSelect = { option ->
                        qualityMenuOpen = false
                        userMovedFromFirstResult = true
                        onQualityFilterSelected(option.value.ifEmpty { null })
                    },
                    height = 34.dp
                )
            }
        }

        if (sourceNotice != null) {
            Text(
                text = stringResource(sourceNotice),
                style = SheetType.body(11.sp, 14.sp),
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.TopCenter
        ) {
            when {
                sharedStream == null && isLoading && streams.isEmpty() -> LoadingState(showAddonLogo = showAddonLogo)
                sharedStream == null && error != null -> ErrorState(message = error, onRetry = onRetry)
                sharedStream == null && streams.isEmpty() -> EmptyState(downloadMode)
                else -> {
                    val pinned = rememberedStream.takeIf { sharedStream == null }
                    StreamsList(
                        streams = if (pinned == null) streams else streams.filterNot { it.isSameStreamAs(pinned) },
                        sharedStream = sharedStream,
                        rememberedStream = pinned,
                        rememberedTitle = stringResource(
                            if (rememberedExact) R.string.stream_ui_your_source else R.string.stream_ui_closest_source
                        ),
                        rememberedHint = stringResource(
                            if (rememberedFromOtherEpisode) R.string.stream_ui_your_source_last_episode
                            else R.string.stream_ui_your_source_hint
                        ),
                        partySource = partySource,
                        onSharedStreamSelected = onSharedStreamSelected,
                        onStreamSelected = onStreamSelected,
                        focusedStreamIndex = focusedStreamIndex,
                        shouldRestoreFocusedStream = shouldRestoreFocusedStream,
                        onRestoreFocusedStreamHandled = onRestoreFocusedStreamHandled,
                        firstStreamFocusRequestId = firstStreamFocusRequestId,
                        availableAddons = availableAddons,
                        selectedAddonFilter = selectedAddonFilter,
                        showFileSizeBadges = showFileSizeBadges,
                        showAddonLogo = showAddonLogo,
                        badgePlacement = badgePlacement,
                        hasBadgeRules = hasBadgeRules,
                        onAddonFilterSelected = { onAddonFilterSelectedGuarded(it) },
                        orderedAddonNames = orderedAddonNames,
                        onRequestChipFocus = { focusAddonPill() },
                        onUserNavigatedFromFirstResult = {
                            userMovedFromFirstResult = true
                        },
                        onFocusedStreamKeyChanged = { focusedStreamKeyInList = it },
                        onFocusChanged = { listHasFocus = it },
                        onExpandStreams = onExpandStreams,
                        checkingAddons = sourceChips.filter { it.status == SourceChipStatus.LOADING }.map { it.name }
                    )
                }
            }
        }
    }
}

/** The quality pill's buckets, from the resolution a stream's name gives. */
private val StreamQualityBuckets = listOf("4K", "1080p", "720p", "SD")

internal fun streamQualityBucket(stream: Stream): String? {
    val text = listOfNotNull(stream.name, stream.title, stream.description).joinToString(" ").take(2048)
    val pixels = runCatching { com.nuvio.tv.core.streams.StreamRankingFacts.parse(text).resolution }.getOrDefault(0)
    return when {
        pixels >= 2160 -> "4K"
        pixels >= 1080 -> "1080p"
        pixels >= 720 -> "720p"
        pixels > 0 -> "SD"
        else -> null
    }
}

/** Paper's type steps for the sheet: Inter title 18/22 SemiBold, body sizes. */
private object SheetType {
    val title = TextStyle(fontFamily = InterFontFamily, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.015).em)
    fun body(size: androidx.compose.ui.unit.TextUnit, lineHeight: androidx.compose.ui.unit.TextUnit, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = InterFontFamily, fontSize = size, lineHeight = lineHeight, fontWeight = weight)
    fun mono(size: androidx.compose.ui.unit.TextUnit, lineHeight: androidx.compose.ui.unit.TextUnit, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = size, lineHeight = lineHeight, fontWeight = weight)
}

/** Paper's ring spinner: a surface-container-highest track and a turning arc (rotation in the draw phase). */
@Composable
private fun SheetSpinner(size: androidx.compose.ui.unit.Dp, strokeUnits: Float, arcColor: Color = FranklinTheme.colors.onSurface) {
    val colors = FranklinTheme.colors
    val turn = rememberInfiniteTransition(label = "sheetSpinner").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900, easing = LinearEasing), RepeatMode.Restart),
        label = "sheetSpinnerTurn"
    )
    val track = colors.surfaceContainerHighest
    Canvas(
        modifier = Modifier
            .size(size)
            .graphicsLayer { rotationZ = turn.value }
    ) {
        val u = this.size.minDimension / 24f
        val inset = 3f * u
        val ring = Size(this.size.width - inset * 2, this.size.height - inset * 2)
        drawArc(track, 0f, 360f, false, topLeft = Offset(inset, inset), size = ring, style = Stroke(strokeUnits * u))
        drawArc(arcColor, -90f, 110f, false, topLeft = Offset(inset, inset), size = ring, style = Stroke(strokeUnits * u, cap = StrokeCap.Round))
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SheetIconButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit) {
    val colors = FranklinTheme.colors
    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(36.dp)
            .semantics { this.contentDescription = contentDescription },
        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(border = Border.None, focusedBorder = Border.None),
        glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(15.dp))
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LoadingState(showAddonLogo: Boolean = true) {
    // Paper 11 · Sources 01: rows shaped like results, in surface-container-high bars.
    val colors = FranklinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
        val positions = listOf(StreamRowPosition.First, StreamRowPosition.Middle, StreamRowPosition.Middle, StreamRowPosition.Last)
        positions.forEach { position ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .background(colors.surfaceContainerLow, position.shape())
                    .padding(start = 16.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(Modifier.width(38.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(30.dp, 11.dp).background(colors.surfaceContainerHigh, RoundedCornerShape(3.dp)))
                    Box(Modifier.size(20.dp, 7.dp).graphicsLayer { alpha = 0.6f }.background(colors.surfaceContainerHigh, RoundedCornerShape(3.dp)))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.size(150.dp, 11.dp).background(colors.surfaceContainerHigh, CircleShape))
                    Box(Modifier.size(104.dp, 9.dp).graphicsLayer { alpha = 0.6f }.background(colors.surfaceContainerHigh, CircleShape))
                }
                Box(Modifier.size(44.dp, 9.dp).graphicsLayer { alpha = 0.6f }.background(colors.surfaceContainerHigh, CircleShape))
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ErrorState(
    message: String,
    onRetry: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(NuvioTheme.spacing.xxl)
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = null,
            modifier = Modifier.size(NuvioTheme.spacing.xxxl),
            tint = NuvioTheme.colors.Error
        )

        Spacer(modifier = Modifier.height(NuvioTheme.spacing.lg))

        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = NuvioTheme.extendedColors.textSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(NuvioTheme.spacing.xl))

        var isFocused by remember { mutableStateOf(false) }
        Card(
            onClick = onRetry,
            modifier = Modifier.onFocusChanged { isFocused = it.isFocused },
            colors = CardDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundCard,
                focusedContainerColor = NuvioTheme.colors.Secondary
            ),
            border = CardDefaults.border(
                focusedBorder = Border(
                    border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                    shape = RoundedCornerShape(NuvioTheme.radii.sm)
                )
            ),
            shape = CardDefaults.shape(shape = RoundedCornerShape(NuvioTheme.radii.sm)),
            scale = CardDefaults.scale(focusedScale = 1.02f)
        ) {
            Text(
                text = stringResource(R.string.stream_retry),
                style = MaterialTheme.typography.labelLarge,
                color = if (isFocused) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.TextPrimary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun EmptyState(downloadMode: Boolean) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(NuvioTheme.spacing.xxl)
    ) {
        Text(
            text = stringResource(
                if (downloadMode) R.string.catalog_download_no_sources else R.string.stream_no_streams
            ),
            style = MaterialTheme.typography.bodyLarge,
            color = NuvioTheme.extendedColors.textSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(NuvioTheme.spacing.md))

        Text(
            text = stringResource(
                if (downloadMode) R.string.catalog_download_no_sources_hint else R.string.stream_no_streams_hint
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = NuvioTheme.extendedColors.textSecondary,
            textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun StreamsList(
    streams: List<Stream>,
    sharedStream: SharedStream?,
    /** "Your source", pinned above the list and focused first (Paper 11 · Sources 03). */
    rememberedStream: Stream? = null,
    rememberedTitle: String = "",
    rememberedHint: String = "",
    partySource: PartySource?,
    onSharedStreamSelected: (Stream) -> Unit,
    onStreamSelected: (Stream) -> Unit,
    focusedStreamIndex: Int = 0,
    shouldRestoreFocusedStream: Boolean = false,
    onRestoreFocusedStreamHandled: () -> Unit = {},
    firstStreamFocusRequestId: Int = 0,
    availableAddons: List<String> = emptyList(),
    selectedAddonFilter: String? = null,
    showFileSizeBadges: Boolean = true,
    showAddonLogo: Boolean = true,
    badgePlacement: StreamBadgePlacement = StreamBadgePlacement.BOTTOM,
    hasBadgeRules: Boolean = false,
    onAddonFilterSelected: (String?) -> Unit = {},
    orderedAddonNames: List<String> = emptyList(),
    onRequestChipFocus: (Int) -> Unit = {},
    onUserNavigatedFromFirstResult: () -> Unit = {},
    onFocusedStreamKeyChanged: (String?) -> Unit = {},
    onFocusChanged: (Boolean) -> Unit = {},
    onExpandStreams: () -> Unit = {},
    /** Addons still fetching: their group header says "N so far" with a spinner. */
    checkingAddons: List<String> = emptyList()
) {
    val isRtl = isRtlLayout()
    // Contiguous runs of one addon: each shows a header with its size.
    val runLengths = remember(streams) {
        val out = IntArray(streams.size)
        var i = 0
        while (i < streams.size) {
            var j = i
            while (j + 1 < streams.size && streams[j + 1].addonName == streams[i].addonName) j++
            for (k in i..j) out[k] = j - i + 1
            i = j + 1
        }
        out
    }
    val lastKeyRepeatDispatchRef = remember { java.util.concurrent.atomic.AtomicLong(0L) }
    val restoreFocusRequester = remember { FocusRequester() }
    val streamListState = rememberLazyListState()
    val streamKeys = remember(streams) {
        val seen = mutableMapOf<String, Int>()
        streams.map { stream ->
            val base = stream.stableKey(0)
            val occurrence = seen.getOrDefault(base, 0)
            seen[base] = occurrence + 1
            stream.stableKey(occurrence)
        }
    }
    val firstStreamKey = streamKeys.firstOrNull()
    val streamFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    remember(streamKeys) {
        val validKeys = streamKeys.toHashSet()
        streamFocusRequesters.keys.retainAll(validKeys)
    }
    var firstCardHasFocus by remember(firstStreamKey) { mutableStateOf(false) }
    val sharedFocusRequester = remember { FocusRequester() }
    val rememberedFocusRequester = remember { FocusRequester() }
    var rememberedCardHasFocus by remember { mutableStateOf(false) }
    var sharedCardHasFocus by remember { mutableStateOf(false) }
    val partySourceLabel = stringResource(R.string.party_source)

    var focusedStreamKey by remember { mutableStateOf<String?>(null) }
    val prevStreamKeysRef = remember { mutableStateOf(streamKeys) }

    LaunchedEffect(streamKeys) {
        val prevKeys = prevStreamKeysRef.value
        prevStreamKeysRef.value = streamKeys
        val key = focusedStreamKey
        if (key != null && prevKeys !== streamKeys) {
            val oldIndex = prevKeys.indexOf(key)
            val newIndex = streamKeys.indexOf(key)
            if (oldIndex >= 0 && newIndex >= 0 && oldIndex != newIndex && oldIndex > 0) {
                val shift = newIndex - oldIndex
                val correctedFirst = (streamListState.firstVisibleItemIndex + shift)
                    .coerceIn(0, (streamKeys.size - 1).coerceAtLeast(0))
                try {
                    streamListState.scrollToItem(correctedFirst, streamListState.firstVisibleItemScrollOffset)
                } catch (_: Exception) { }
                withFrameNanos { }
                runCatching { streamFocusRequesters[key]?.requestFocus() }
            }
        }
    }

    // Reset scroll position to the top when the addon filter changes (#2538).
    LaunchedEffect(selectedAddonFilter) {
        streamListState.scrollToItem(0)
    }

    LaunchedEffect(firstStreamFocusRequestId) {
        val requestedKey = firstStreamKey
        if (firstStreamFocusRequestId <= 0 || (requestedKey == null && rememberedStream == null)) return@LaunchedEffect
        streamListState.scrollToItem(0)
        repeat(30) {
            withFrameNanos { }
            if (firstCardHasFocus || sharedCardHasFocus || rememberedCardHasFocus) return@LaunchedEffect
            runCatching {
                if (sharedStream != null) sharedFocusRequester.requestFocus()
                else if (rememberedStream != null) rememberedFocusRequester.requestFocus()
                else streamFocusRequesters.getValue(requestedKey!!).requestFocus()
            }
        }
    }

    val sharedStreamUrl = sharedStream?.stream?.url
    LaunchedEffect(sharedStreamUrl) {
        if (sharedStreamUrl == null || shouldRestoreFocusedStream) return@LaunchedEffect
        streamListState.scrollToItem(0)
        repeat(30) {
            withFrameNanos { }
            if (sharedCardHasFocus) return@LaunchedEffect
            runCatching { sharedFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(shouldRestoreFocusedStream, focusedStreamIndex, streams.size) {
        if (!shouldRestoreFocusedStream) return@LaunchedEffect
        val targetIndex = sourceSelectionRestoreTarget(focusedStreamIndex, streams.size)
        if (targetIndex == null) {
            onRestoreFocusedStreamHandled()
            return@LaunchedEffect
        }
        repeat(2) { withFrameNanos { } }
        try {
            streamListState.scrollToItem(targetIndex)
            withFrameNanos { }
            restoreFocusRequester.requestFocus()
        } catch (_: Exception) {
        }
        onRestoreFocusedStreamHandled()
    }

    // Load more streams when scrolling near the bottom of the current page.
    val lastVisibleIndex = remember(streamListState) {
        androidx.compose.runtime.derivedStateOf {
            streamListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        }
    }
    LaunchedEffect(lastVisibleIndex.value, streams.size) {
        if (lastVisibleIndex.value >= streams.size - 20) {
            onExpandStreams()
        }
    }

    LazyColumn(
        state = streamListState,
        modifier = Modifier
            .fillMaxSize()
            .onFocusChanged { onFocusChanged(it.hasFocus) }
            .onKeyEvent { event ->
                if (event.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onKeyEvent false

                // Throttle rapid key repeats (long-press)
                if (event.nativeKeyEvent.repeatCount > 0) {
                    val now = android.os.SystemClock.uptimeMillis()
                    if (now - lastKeyRepeatDispatchRef.get() < 112L) return@onKeyEvent true
                    lastKeyRepeatDispatchRef.set(now)
                }
                if (event.key == Key.DirectionDown) {
                    onUserNavigatedFromFirstResult()
                }
                if (orderedAddonNames.isEmpty()) return@onKeyEvent false
                val allOptions = listOf<String?>(null) + orderedAddonNames
                val currentIdx = allOptions.indexOf(selectedAddonFilter)
                when (event.key) {
                    Key.DirectionLeft -> {
                        if (isRtl) {
                            if (currentIdx < allOptions.lastIndex) { onAddonFilterSelected(allOptions[currentIdx + 1]); true } else true
                        } else {
                            if (currentIdx > 0) { onAddonFilterSelected(allOptions[currentIdx - 1]); true }
                            else { true }
                        }
                    }
                    Key.DirectionRight -> {
                        if (isRtl) {
                            if (currentIdx > 0) { onAddonFilterSelected(allOptions[currentIdx - 1]); true }
                            else { true }
                        } else {
                            if (currentIdx < allOptions.lastIndex) { onAddonFilterSelected(allOptions[currentIdx + 1]); true } else true
                        }
                    }
                    else -> false
                }
            },
        verticalArrangement = Arrangement.spacedBy(2.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        sharedStream?.let { shared ->
            item(key = "party_shared_stream") {
                Column(
                    modifier = Modifier.padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    StreamGroupHeader(
                        addon = stringResource(R.string.party_shared_by, shared.hostName),
                        count = 1,
                        checking = false,
                        plugin = streamProviderHeader(shared.stream)
                    )
                    StreamCard(
                        stream = shared.stream,
                        showFileSizeBadges = showFileSizeBadges,
                        showAddonLogo = showAddonLogo,
                        badgePlacement = badgePlacement,
                        onClick = { onSharedStreamSelected(shared.stream) },
                        focusRequester = sharedFocusRequester,
                        onFocusChanged = { focused -> sharedCardHasFocus = focused },
                        onUpKey = {
                            val idx = if (selectedAddonFilter == null) 1
                                      else orderedAddonNames.indexOf(selectedAddonFilter) + 2
                            onRequestChipFocus(idx)
                        },
                        outlined = true
                    )
                }
            }
        }
        if (sharedStream == null && rememberedStream != null) {
            item(key = "remembered_stream") {
                Column(
                    modifier = Modifier.padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    RememberedSourceHeader(title = rememberedTitle, hint = rememberedHint)
                    StreamCard(
                        stream = rememberedStream,
                        showFileSizeBadges = showFileSizeBadges,
                        showAddonLogo = showAddonLogo,
                        badgePlacement = badgePlacement,
                        onClick = { onStreamSelected(rememberedStream) },
                        focusRequester = rememberedFocusRequester,
                        onFocusChanged = { focused -> rememberedCardHasFocus = focused },
                        onUpKey = {
                            val idx = if (selectedAddonFilter == null) 1
                                      else orderedAddonNames.indexOf(selectedAddonFilter) + 2
                            onRequestChipFocus(idx)
                        }
                    )
                }
            }
        }
        itemsIndexed(streams, key = { index, _ ->
            streamKeys[index]
        }) { index, stream ->
            val position = streamRowPosition(streams, index)
            val startsGroup = position == StreamRowPosition.First || position == StreamRowPosition.Single
            Column(
                modifier = Modifier.padding(top = if (startsGroup && index > 0) 12.dp else 0.dp)
            ) {
                if (startsGroup) {
                    StreamGroupHeader(
                        addon = stream.addonName,
                        count = runLengths[index],
                        checking = stream.addonName in checkingAddons,
                        plugin = streamProviderHeader(stream, streams.getOrNull(index - 1))
                    )
                } else {
                    streamProviderHeader(stream, streams.getOrNull(index - 1))?.let { plugin ->
                        Text(
                            text = plugin,
                            style = SheetType.body(10.sp, 12.sp),
                            color = FranklinTheme.colors.onSurfaceMuted,
                            modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp)
                        )
                    }
                }
                val isPartySource = partySource?.matches(stream) == true
                StreamCard(
                    position = position,
                    stream = stream,
                    showFileSizeBadges = showFileSizeBadges,
                    showAddonLogo = showAddonLogo,
                    badgePlacement = badgePlacement,
                    reserveBadgeSpace = hasBadgeRules && stream.badges.isEmpty(),
                    label = partySourceLabel.takeIf { isPartySource },
                    onClick = { onStreamSelected(stream) },
                    focusRequester = when {
                        shouldRestoreFocusedStream && index == focusedStreamIndex.coerceIn(0, (streams.lastIndex).coerceAtLeast(0)) -> restoreFocusRequester
                        else -> streamFocusRequesters.getOrPut(streamKeys[index]) { FocusRequester() }
                    },
                    onFocusChanged = { focused ->
                        if (focused) {
                            focusedStreamKey = streamKeys.getOrNull(index)
                            onFocusedStreamKeyChanged(focusedStreamKey)
                        }
                        if (index == 0) {
                            firstCardHasFocus = focused
                        }
                    },
                    onUpKey = if (index == 0 && sharedStream == null && rememberedStream == null) {{
                        val idx = if (selectedAddonFilter == null) 1
                                  else orderedAddonNames.indexOf(selectedAddonFilter) + 2
                        onRequestChipFocus(idx)
                    }} else null
                )
            }
        }
    }
}

private enum class StreamRowPosition { First, Middle, Last, Single }

/** Paper's list corners: 20 at a group's ends, 4 between rows. */
private fun StreamRowPosition.shape(): RoundedCornerShape = when (this) {
    StreamRowPosition.First -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
    StreamRowPosition.Middle -> RoundedCornerShape(4.dp)
    StreamRowPosition.Last -> RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
    StreamRowPosition.Single -> RoundedCornerShape(20.dp)
}

/** Where row [index] sits in its run of same-addon rows. */
private fun streamRowPosition(streams: List<Stream>, index: Int): StreamRowPosition {
    val addon = streams[index].addonName
    val first = index == 0 || streams[index - 1].addonName != addon
    val last = index == streams.lastIndex || streams[index + 1].addonName != addon
    return when {
        first && last -> StreamRowPosition.Single
        first -> StreamRowPosition.First
        last -> StreamRowPosition.Last
        else -> StreamRowPosition.Middle
    }
}

/** On white: the focused row's quiet text and chips (Paper #5B5E68, #2A2C33 on #0E0F14 8%). */
private val StreamRowFocusedMuted = Color(0xFF5B5E68)
private val StreamRowFocusedChipText = Color(0xFF2A2C33)
private val StreamRowFocusedChip = Color(0x140E0F14)
/** "Instant": tertiary at rest, a darker green on the white row (Paper #0E7A3A). */
private val StreamInstantOnWhite = Color(0xFF0E7A3A)

/** The group header: addon name, and how many streams it has (or that it is still checking). */
/** "Your source" over the pinned row, and what it is used for. */
@Composable
private fun RememberedSourceHeader(title: String, hint: String) {
    val colors = FranklinTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = SheetType.body(11.sp, 14.sp, FontWeight.Medium).copy(letterSpacing = 0.01.em),
            color = colors.focusSurface,
            maxLines = 1
        )
        Text(
            text = hint,
            style = SheetType.body(11.sp, 14.sp),
            color = colors.onSurfaceMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp)
        )
    }
}

/** The same result, also after the list re-emitted it with new badges. */
private fun Stream.isSameStreamAs(other: Stream): Boolean =
    addonName == other.addonName && url == other.url && infoHash == other.infoHash &&
        fileIdx == other.fileIdx && name == other.name && description == other.description

@Composable
private fun StreamGroupHeader(addon: String, count: Int, checking: Boolean, plugin: String?) {
    val colors = FranklinTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = listOfNotNull(addon, plugin).joinToString(" · "),
            style = SheetType.body(11.sp, 14.sp, FontWeight.Medium).copy(
                letterSpacing = 0.01.em,
                textDirection = addon.contentTextDirection()
            ),
            color = colors.focusSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (checking) SheetSpinner(11.dp, 3.5f, colors.onSurfaceVariant)
            Text(
                text = if (checking) {
                    stringResource(R.string.stream_ui_so_far, count)
                } else {
                    pluralStringResource(R.plurals.stream_ui_streams, count, count)
                },
                style = SheetType.body(11.sp, 14.sp),
                color = colors.onSurfaceMuted,
                maxLines = 1
            )
        }
    }
}

/**
 * One stream (Paper 11 · Sources 02): resolution and language codes on the left; what it is
 * ("Web-DL · HEVC") and its picture/sound chips in the middle — and, while focused, its full
 * audio languages and subtitle count; size and "Instant" on the right. Everything is read from
 * the stream's own name/description ([StreamTagSet]); when they give nothing, the addon's own
 * text is shown instead.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun StreamCard(
    stream: Stream,
    showFileSizeBadges: Boolean,
    showAddonLogo: Boolean,
    badgePlacement: StreamBadgePlacement,
    reserveBadgeSpace: Boolean = false,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    onUpKey: (() -> Unit)? = null,
    outlined: Boolean = false,
    label: String? = null,
    position: StreamRowPosition = StreamRowPosition.Single,
) {
    val colors = FranklinTheme.colors
    val unknownStreamLabel = stringResource(R.string.stream_unknown)
    val streamName = remember(stream, unknownStreamLabel) { stream.getDisplayNameOrNull() ?: unknownStreamLabel }
    val streamDescription = remember(stream) { stream.getDisplayDescription() }
    val tags = remember(stream.name, stream.title, stream.description) {
        StreamTagSet.of(stream.name, stream.title, stream.description)
    }
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val shape = position.shape()
    val content = if (isFocused) colors.onPrimary else colors.onSurface
    val muted = if (isFocused) StreamRowFocusedMuted else colors.onSurfaceVariant
    val headline = remember(tags, streamName) {
        listOfNotNull(tags.quality, tags.tags.lastOrNull { it == it.uppercase() && it.length <= 5 && it !in setOf("DV", "HDR", "HLG", "IMAX") && !it.startsWith("HDR") })
            .joinToString(" · ")
            .ifEmpty { streamName.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: streamName }
    }
    val chipTags = remember(tags) { tags.tags.filter { it in setOf("DV", "HDR10+", "HDR10", "HDR", "HLG", "IMAX") } + listOfNotNull(tags.audio) }
    val parsedNothing = tags.quality == null && chipTags.isEmpty()
    val sizeText = remember(tags, stream.behaviorHints?.videoSize, showFileSizeBadges) {
        tags.size ?: stream.behaviorHints?.videoSize?.takeIf { showFileSizeBadges && it > 0 }?.let { formatStreamSize(it) }
    }
    val instant = stream.debridCacheStatus?.state == com.nuvio.tv.domain.model.StreamDebridCacheState.CACHED ||
        streamName.contains('⚡')
    val languageCodes = remember(tags) {
        val codes = tags.languages.filter { it.length == 2 }
        when {
            codes.isEmpty() -> null
            codes.size == 1 -> codes[0]
            codes.size == 2 -> "${codes[0]} ${codes[1]}"
            else -> "${codes[0]} +${codes.size - 1}"
        }
    }

    Surface(
        onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { onFocusChanged?.invoke(it.isFocused) }
            .then(if (onUpKey != null) Modifier.onKeyEvent { event ->
                if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN && event.key == Key.DirectionUp) {
                    onUpKey(); true
                } else false
            } else Modifier),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainerLow,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(
            border = if (outlined) Border(BorderStroke(1.dp, colors.onSurfaceVariant), shape = shape) else Border.None,
            focusedBorder = Border.None
        ),
        glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(modifier = Modifier.width(38.dp), verticalArrangement = Arrangement.Center) {
                Text(
                    text = tags.resolution ?: "—",
                    style = SheetType.mono(if ((tags.resolution?.length ?: 1) > 3) 13.sp else 14.sp, 16.sp, FontWeight.Bold),
                    color = content,
                    maxLines = 1
                )
                if (languageCodes != null) {
                    Text(text = languageCodes, style = SheetType.mono(9.sp, 12.sp), color = muted, maxLines = 1)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = headline,
                        style = SheetType.body(14.sp, 18.sp, FontWeight.Medium).copy(textDirection = headline.contentTextDirection()),
                        color = content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (label != null) {
                        Text(text = label, style = SheetType.body(10.sp, 12.sp, FontWeight.SemiBold), color = muted, maxLines = 1)
                    }
                }
                if (chipTags.isNotEmpty() || stream.badges.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        chipTags.forEach { chip ->
                            Box(
                                modifier = Modifier
                                    .height(16.dp)
                                    .background(if (isFocused) StreamRowFocusedChip else colors.surfaceContainerHigh, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = chip,
                                    style = SheetType.mono(9.sp, 12.sp, FontWeight.SemiBold).copy(letterSpacing = 0.02.em),
                                    color = if (isFocused) StreamRowFocusedChipText else colors.onSurface,
                                    maxLines = 1
                                )
                            }
                        }
                        if (stream.badges.isNotEmpty()) {
                            // The user's own badge rules, as before.
                            StreamBadgeChips(badges = stream.badges, focused = isFocused)
                        }
                    }
                }
                if (parsedNothing) {
                    streamDescription?.takeIf { it.isNotBlank() && it != streamName }?.let { description ->
                        Text(
                            text = description,
                            style = SheetType.body(11.sp, 14.sp).copy(textDirection = description.contentTextDirection()),
                            color = muted,
                            maxLines = if (isFocused) 4 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else if (isFocused) {
                    val audio = remember(tags) {
                        tags.languages.filter { it.length == 2 }
                            .map { java.util.Locale(it).getDisplayLanguage(java.util.Locale.getDefault()) }
                            .filter { it.isNotBlank() }
                    }
                    val subtitleCount = stream.subtitles.size
                    if (audio.isNotEmpty() || subtitleCount > 0) {
                        val audioLabel = stringResource(R.string.stream_ui_audio_languages, audio.joinToString(", "))
                        val subtitlesLabel = pluralStringResource(R.plurals.stream_ui_subtitles, subtitleCount)
                        Text(
                            text = buildAnnotatedString {
                                if (audio.isNotEmpty()) append(audioLabel)
                                if (subtitleCount > 0) {
                                    if (audio.isNotEmpty()) append(" · ")
                                    withStyle(SpanStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp)) { append(subtitleCount.toString()) }
                                    append(' ')
                                    append(subtitlesLabel)
                                }
                            },
                            style = SheetType.body(11.sp, 14.sp),
                            color = StreamRowFocusedMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
            if (sizeText != null || instant) {
                Column(modifier = Modifier.width(64.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (sizeText != null) {
                        Text(text = sizeText, style = SheetType.mono(11.sp, 14.sp), color = if (isFocused) content else colors.onSurfaceVariant, maxLines = 1)
                    }
                    if (instant) {
                        val tone = if (isFocused) StreamInstantOnWhite else colors.success
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Icon(imageVector = Icons.Default.Bolt, contentDescription = null, tint = tone, modifier = Modifier.size(9.dp))
                            Text(text = stringResource(R.string.stream_ui_instant), style = SheetType.body(10.sp, 12.sp, FontWeight.SemiBold), color = tone, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** "8.8 GB" from bytes. */
private fun formatStreamSize(bytes: Long): String {
    val gb = bytes / 1_073_741_824.0
    return if (gb >= 1) String.format(java.util.Locale.ROOT, "%.1f GB", gb)
    else String.format(java.util.Locale.ROOT, "%.0f MB", bytes / 1_048_576.0)
}

@Composable
internal fun PlayerChoiceDialog(
    onInternalSelected: () -> Unit,
    onExternalSelected: () -> Unit,
    onDismiss: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(NuvioTheme.radii.xl))
                .background(NuvioTheme.colors.BackgroundCard)
        ) {
            Column(
                modifier = Modifier
                    .width(400.dp)
                    .padding(NuvioTheme.spacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.stream_player_picker_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = NuvioTheme.colors.TextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(NuvioTheme.spacing.xl))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    var internalFocused by remember { mutableStateOf(false) }
                    Card(
                        onClick = onInternalSelected,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester)
                            .onFocusChanged { internalFocused = it.isFocused },
                        colors = CardDefaults.colors(
                            containerColor = NuvioTheme.colors.BackgroundElevated,
                            focusedContainerColor = NuvioTheme.colors.Secondary
                        ),
                        border = CardDefaults.border(
                            focusedBorder = Border(
                                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                                shape = RoundedCornerShape(NuvioTheme.radii.md)
                            )
                        ),
                        shape = CardDefaults.shape(shape = RoundedCornerShape(NuvioTheme.radii.md)),
                        scale = CardDefaults.scale(focusedScale = 1.05f)
                    ) {
                        Text(
                            text = stringResource(R.string.stream_player_internal),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (internalFocused) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.TextPrimary,
                            modifier = Modifier
                                .padding(horizontal = NuvioTheme.spacing.lg, vertical = 14.dp)
                                .fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                    }

                    var externalFocused by remember { mutableStateOf(false) }
                    Card(
                        onClick = onExternalSelected,
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { externalFocused = it.isFocused },
                        colors = CardDefaults.colors(
                            containerColor = NuvioTheme.colors.BackgroundElevated,
                            focusedContainerColor = NuvioTheme.colors.Secondary
                        ),
                        border = CardDefaults.border(
                            focusedBorder = Border(
                                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                                shape = RoundedCornerShape(NuvioTheme.radii.md)
                            )
                        ),
                        shape = CardDefaults.shape(shape = RoundedCornerShape(NuvioTheme.radii.md)),
                        scale = CardDefaults.scale(focusedScale = 1.05f)
                    ) {
                        Text(
                            text = stringResource(R.string.stream_player_external),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (externalFocused) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.TextPrimary,
                            modifier = Modifier
                                .padding(horizontal = NuvioTheme.spacing.lg, vertical = 14.dp)
                                .fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
