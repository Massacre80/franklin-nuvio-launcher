package com.nuvio.tv.ui.screens.detail

import androidx.compose.material.icons.rounded.GetApp
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import com.jio.franklin.ui.icons.FranklinIcons
import androidx.compose.ui.platform.LocalDensity
import com.nuvio.tv.core.util.formatRuntimeMinutes
import com.nuvio.tv.ui.theme.NuvioMotion

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.tv.material3.Border
import com.nuvio.tv.ui.input.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import com.nuvio.tv.ui.input.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import com.nuvio.tv.R
import androidx.compose.ui.graphics.Shape
import androidx.tv.material3.Glow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.res.pluralStringResource
import com.nuvio.tv.domain.model.WatchProgress
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.InterFontFamily
import com.jio.franklin.ui.theme.JetBrainsMonoFontFamily
import com.nuvio.tv.core.tracking.TrackingRatingState
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MDBListRatings
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.NextToWatch
import com.nuvio.tv.domain.model.isSeriesWithWatchableEpisodes
import com.nuvio.tv.domain.model.isWatchedAsOneItem
import com.nuvio.tv.ui.components.ImdbRatingSourceLabel
import com.nuvio.tv.ui.components.MDBListRatingsRow
import com.nuvio.tv.ui.components.SynopsisDescription
import com.nuvio.tv.ui.theme.NuvioTheme
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GetApp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.painter.Painter
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nuvio.tv.ui.util.localizedGenreLabel
import com.nuvio.tv.ui.util.rememberLongPressKeyTracker
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.rememberRawSvgPainter
import java.util.Locale


@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HeroContentSection(
    meta: Meta,
    nextEpisode: Video?,
    nextToWatch: NextToWatch?,
    onPlayClick: () -> Unit,
    isPlayEnabled: Boolean = true,
    onPlayLongPress: (() -> Unit)? = null,
    /** The source Play / Resume uses ("4K · Web-DL · AIOStreams"), when one is remembered. */
    sourceLabel: String? = null,
    /** Opens the source list for what Play would play; shown only with [sourceLabel]. */
    onChangeSource: (() -> Unit)? = null,
    onDownloadMovie: (() -> Unit)? = null,
    isInLibrary: Boolean,
    onToggleLibrary: () -> Unit,
    onLibraryLongPress: () -> Unit,
    isMovieWatched: Boolean,
    isMovieWatchedPending: Boolean,
    onToggleMovieWatched: () -> Unit,
    ratingState: TrackingRatingState = TrackingRatingState(),
    onRateClick: () -> Unit = {},
    trailerAvailable: Boolean = false,
    onTrailerClick: () -> Unit = {},
    showRandomEpisodeButton: Boolean = false,
    episodeShuffle: com.nuvio.tv.domain.model.EpisodeShuffleSettings = com.nuvio.tv.domain.model.EpisodeShuffleSettings(),
    shuffleActionPending: Boolean = false,
    onRandomEpisodeClick: () -> Unit = {},
    randomEpisodeFocusRequester: FocusRequester? = null,
    hideLogoDuringTrailer: Boolean = false,
    mdbListRatings: MDBListRatings? = null,
    mdbListRatingOrder: List<String> = com.nuvio.tv.domain.model.MDBListSettings.DEFAULT_RATING_ORDER,
    hideMetaInfoImdb: Boolean = false,
    tmdbRating: Float? = null,
    showFullReleaseDate: Boolean = true,
    isTrailerPlaying: Boolean = false,
    playButtonFocusRequester: FocusRequester? = null,
    restorePlayFocusToken: Int = 0,
    onHeroActionFocused: () -> Unit = {},
    onPlayFocusRestored: () -> Unit = {},
    onShowFullDescription: () -> Unit = {},
    onTruncationChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val isSeriesApi = remember(meta.apiType) {
        meta.apiType.equals("series", ignoreCase = true) || meta.apiType.equals("tv", ignoreCase = true)
    }
    val canToggleWatched = remember(meta) {
        meta.isWatchedAsOneItem() || meta.isSeriesWithWatchableEpisodes()
    }
    val logoModel =remember(context, meta.logo) {
        meta.logo?.let { logo ->
            ImageRequest.Builder(context)
                .data(logo)
                .crossfade(true)
                .build()
        }
    }
    var logoLoadFailed by remember(meta.logo) { mutableStateOf(false) }
    val shouldShowLogo =
        !meta.logo.isNullOrBlank() &&
            !logoLoadFailed &&
            !(isTrailerPlaying && hideLogoDuringTrailer)
    val libraryAddPainter = rememberRawSvgPainter(rawIconRes = com.nuvio.tv.R.raw.library_add_plus)
    val trailerPainter = rememberRawSvgPainter(rawIconRes = com.nuvio.tv.R.raw.trailer_play_button)
    val strCreator = stringResource(R.string.hero_creator)
    val strDirector = stringResource(R.string.hero_director)
    val strWriter = stringResource(R.string.hero_writer)
    val creditLine = remember(meta.director, meta.writer, isSeriesApi) {
        val directorLine = meta.director.takeIf { it.isNotEmpty() }?.joinToString(", ")
        val writerLine = meta.writer.takeIf { it.isNotEmpty() }?.joinToString(", ")
        when {
            !directorLine.isNullOrBlank() -> {
                if (isSeriesApi) strCreator.format(directorLine) else strDirector.format(directorLine)
            }
            !writerLine.isNullOrBlank() -> strWriter.format(writerLine)
            else -> null
        }
    }

    // Animate logo properties for trailer mode
    val logoHeight by animateDpAsState(
        targetValue = if (isTrailerPlaying) 60.dp else 88.dp,
        animationSpec = tween(600),
        label = "logoHeight"
    )
    val logoBottomPadding by animateDpAsState(
        targetValue = if (isTrailerPlaying) NuvioTheme.spacing.xl else 12.dp,
        animationSpec = tween(600),
        label = "logoPadding"
    )
    val logoMaxWidth by animateDpAsState(
        targetValue = if (isTrailerPlaying) 160.dp else 196.dp,
        animationSpec = tween(600),
        label = "logoWidth"
    )
    // During a trailer the hero fills the screen so the logo sits at the bottom
    // on screens taller than the hero (lower-density TV boxes).
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val heroHeight by animateDpAsState(
        targetValue = if (isTrailerPlaying) maxOf(540.dp, screenHeight) else 540.dp,
        animationSpec = tween(600),
        label = "heroHeight"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight),
        verticalArrangement = Arrangement.Bottom
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = tween(600)
                )
                .padding(start = com.jio.franklin.ui.theme.FranklinLayout.ScreenMarginHorizontal, end = com.jio.franklin.ui.theme.FranklinLayout.ScreenMarginHorizontal, bottom = NuvioTheme.spacing.lg),
            verticalArrangement = Arrangement.Bottom
        ) {
            // Paper 11: type pill and one meta line above the title.
            AnimatedVisibility(
                visible = !isTrailerPlaying,
                enter = fadeIn(tween(NuvioMotion.tokens.durations.overlay)),
                exit = fadeOut(tween(NuvioMotion.tokens.durations.overlay))
            ) {
                HeroMetaHeader(
                    meta = meta,
                    hideImdbRating = hideMetaInfoImdb,
                    showFullReleaseDate = showFullReleaseDate,
                    tmdbRating = tmdbRating,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }

            // Logo/Title — always visible during trailer, animates size
            if (shouldShowLogo) {
                AsyncImage(
                    model = logoModel,
                    contentDescription = meta.name,
                    onError = { logoLoadFailed = true },
                    modifier = Modifier
                        .height(logoHeight)
                        .width(logoMaxWidth)
                        .padding(bottom = logoBottomPadding),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart
                )
            } else {
                // Text title hides entirely during trailer
                AnimatedVisibility(
                    visible = !isTrailerPlaying,
                    enter = fadeIn(tween(NuvioMotion.tokens.durations.overlay)),
                    exit = fadeOut(tween(NuvioMotion.tokens.durations.overlay))
                ) {
                    Text(
                        text = meta.name,
                        style = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 40.sp),
                        color = FranklinTheme.colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 520.dp).padding(bottom = 12.dp)
                    )
                }
            }

            // Everything below the logo fades out during trailer
            AnimatedVisibility(
                visible = isTrailerPlaying && !hideLogoDuringTrailer,
                enter = fadeIn(tween(600)),
                exit = fadeOut(tween(300))
            ) {
                Text(
                    text = stringResource(R.string.hero_press_back_trailer),
                    style = MaterialTheme.typography.labelMedium,
                    color = NuvioTheme.colors.TextTertiary,
                    modifier = Modifier.padding(bottom = NuvioTheme.spacing.sm)
                )
            }

            // Everything below the logo fades out during trailer
            AnimatedVisibility(
                visible = !isTrailerPlaying,
                enter = fadeIn(tween(NuvioMotion.tokens.durations.overlay)),
                exit = fadeOut(tween(NuvioMotion.tokens.durations.overlay))
            ) {
                Column {
                    val synopsisFocusRequester = remember { FocusRequester() }
                    var synopsisFocusable by remember(meta.description) { mutableStateOf(false) }
                    meta.description?.let { description ->
                        SynopsisDescription(
                            description = description,
                            onShowFullDescription = onShowFullDescription,
                            focusRequester = synopsisFocusRequester,
                            downFocusRequester = playButtonFocusRequester,
                            onFocused = onHeroActionFocused,
                            onTruncationChanged = {
                                synopsisFocusable = it
                                onTruncationChanged(it)
                            },
                            maxLines = 3,
                            textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 12.sp, lineHeight = 18.sp),
                            textColor = FranklinTheme.colors.onSurfaceVariant,
                            modifier = Modifier
                                .widthIn(max = 400.dp)
                                .padding(bottom = 12.dp)
                        )
                    }

                    // Paper 11 · Detail 02: how far in, and how much is left.
                    val resumeProgress = nextToWatch?.takeIf { it.isResume }?.watchProgress
                    if (resumeProgress != null) {
                        HeroResumeLine(progress = resumeProgress, source = sourceLabel, modifier = Modifier.padding(start = 2.dp, bottom = 12.dp))
                    } else if (sourceLabel != null && isPlayEnabled) {
                        // Paper 11 · Detail 03: what Play uses (the release of the last episode).
                        HeroSourceText(sourceLabel, modifier = Modifier.padding(start = 2.dp, bottom = 12.dp))
                    }

                    // One connected group of 36dp buttons (Paper: Play · Trailer · Watchlist · …).
                    // Up goes to the synopsis only when it is truncated (it is focusable only then).
                    val upTarget = if (synopsisFocusable && meta.description != null) synopsisFocusRequester else FocusRequester.Cancel
                    val bell = com.nuvio.tv.livetv.calendar.rememberCalendarBell(meta)
                    // The rest (watched, rating, bell, download, shuffle) sits behind "…" in the
                    // launcher's menu when there are two or more of them; a single one stays a button.
                    val extras = buildList {
                        if (canToggleWatched) add(HeroAction.Watched)
                        if (ratingState.isAvailable) add(HeroAction.Rating)
                        if (bell != null) add(HeroAction.Bell)
                        if (onDownloadMovie != null) add(HeroAction.Download)
                        if (showRandomEpisodeButton) add(HeroAction.Shuffle)
                    }
                    val folded = extras.size >= 2
                    val showSource = sourceLabel != null && onChangeSource != null && isPlayEnabled
                    val actionKeys = buildList {
                        add(HeroAction.Play)
                        if (showSource) add(HeroAction.Source)
                        if (trailerAvailable) add(HeroAction.Trailer)
                        add(HeroAction.Library)
                        if (folded) add(HeroAction.More) else addAll(extras)
                    }
                    var moreOpen by remember { mutableStateOf(false) }
                    fun shapeOf(action: HeroAction) = FranklinShapes.connectedButton(
                        FranklinShapes.groupPosition(actionKeys.indexOf(action), actionKeys.size),
                        HeroButtonHeight
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        PlayButton(
                            text = if (isPlayEnabled) nextToWatch?.displayText else stringResource(R.string.playback_unavailable),
                            enabled = isPlayEnabled,
                            onClick = onPlayClick,
                            onLongPress = onPlayLongPress,
                            focusRequester = playButtonFocusRequester,
                            restoreFocusToken = restorePlayFocusToken,
                            onFocusRestored = {
                                onHeroActionFocused()
                                onPlayFocusRestored()
                            },
                            connectedShape = shapeOf(HeroAction.Play),
                            upFocusRequester = upTarget
                        )

                        if (showSource && onChangeSource != null) {
                            ActionIconButton(
                                icon = Icons.Rounded.SwapHoriz,
                                label = stringResource(R.string.detail_btn_source),
                                contentDescription = stringResource(R.string.stream_ui_change_source),
                                onClick = onChangeSource,
                                onFocused = onHeroActionFocused,
                                shape = shapeOf(HeroAction.Source),
                                upFocusRequester = upTarget
                            )
                        }

                        if (trailerAvailable) {
                            ActionIconButton(
                                painter = trailerPainter,
                                label = stringResource(R.string.detail_tab_trailer),
                                contentDescription = stringResource(R.string.hero_play_trailer),
                                onClick = onTrailerClick,
                                onFocused = onHeroActionFocused,
                                shape = shapeOf(HeroAction.Trailer),
                                upFocusRequester = upTarget
                            )
                        }

                        ActionIconButton(
                            icon = if (isInLibrary) Icons.Default.Check else null,
                            painter = if (!isInLibrary) libraryAddPainter else null,
                            label = stringResource(R.string.library_title),
                            contentDescription = if (isInLibrary) stringResource(R.string.hero_remove_from_library) else stringResource(R.string.hero_add_to_library),
                            onClick = onToggleLibrary,
                            onLongPress = onLibraryLongPress,
                            selected = isInLibrary,
                            onFocused = onHeroActionFocused,
                            shape = shapeOf(HeroAction.Library),
                            upFocusRequester = upTarget
                        )

                        if (!folded && canToggleWatched) {
                            ActionIconButton(
                                icon = if (isMovieWatched) {
                                    Icons.Default.Visibility
                                } else {
                                    Icons.Default.VisibilityOff
                                },
                                contentDescription = if (isMovieWatched) {
                                    stringResource(R.string.hero_mark_unwatched)
                                } else {
                                    stringResource(R.string.hero_mark_watched)
                                },
                                onClick = onToggleMovieWatched,
                                enabled = !isMovieWatchedPending,
                                selected = isMovieWatched,
                                toggleable = true,
                                onFocused = onHeroActionFocused,
                                shape = shapeOf(HeroAction.Watched),
                                upFocusRequester = upTarget
                            )
                        }

                        if (!folded && ratingState.isAvailable) {
                            RatingActionButton(
                                rating = ratingState.rating,
                                onClick = onRateClick,
                                onFocused = onHeroActionFocused,
                                shape = shapeOf(HeroAction.Rating),
                                upFocusRequester = upTarget
                            )
                        }

                        // Live TV fork: the bell puts it on your Calendar (new episodes on Home).
                        if (!folded) bell?.let {
                            ActionIconButton(
                                icon = if (it.on) Icons.Default.NotificationsActive
                                else Icons.Default.NotificationsNone,
                                contentDescription = if (it.on) "Turn off the bell" else "Ring the bell: new episodes on Home and in your Calendar",
                                onClick = it.toggle,
                                selected = it.on,
                                onFocused = onHeroActionFocused,
                                shape = shapeOf(HeroAction.Bell),
                                upFocusRequester = upTarget
                            )
                        }

                        if (!folded) onDownloadMovie?.let {
                            ActionIconButton(
                                icon = Icons.Default.GetApp,
                                contentDescription = "Download movie",
                                onClick = it,
                                onFocused = onHeroActionFocused,
                                shape = shapeOf(HeroAction.Download),
                                upFocusRequester = upTarget
                            )
                        }

                        if (!folded && showRandomEpisodeButton) {
                            ActionIconButton(
                                icon = if (episodeShuffle.enabled) Icons.Default.Stop else Icons.Default.Shuffle,
                                contentDescription = stringResource(
                                    if (episodeShuffle.enabled) R.string.shuffle_stop else R.string.random_episode_title
                                ),
                                onClick = { if (!shuffleActionPending) onRandomEpisodeClick() },
                                focusRequester = randomEpisodeFocusRequester,
                                onFocused = onHeroActionFocused,
                                shape = shapeOf(HeroAction.Shuffle),
                                upFocusRequester = upTarget
                            )
                        }

                        if (folded) Box {
                            ActionIconButton(
                                icon = com.nuvio.tv.ui.screens.player.PlayerIcons.More,
                                contentDescription = stringResource(R.string.detail_ui_more_actions),
                                onClick = { moreOpen = true },
                                // Shuffle lives in this menu: its dialog hands focus back to "…".
                                focusRequester = if (showRandomEpisodeButton) randomEpisodeFocusRequester else null,
                                onFocused = onHeroActionFocused,
                                shape = shapeOf(HeroAction.More),
                                upFocusRequester = upTarget
                            )
                            if (moreOpen) HeroMoreMenu(
                                onDismiss = { moreOpen = false },
                                watched = if (canToggleWatched) isMovieWatched else null,
                                watchedPending = isMovieWatchedPending,
                                onToggleWatched = onToggleMovieWatched,
                                rating = if (ratingState.isAvailable) ratingState else null,
                                onRate = onRateClick,
                                bellOn = bell?.on,
                                onBell = { bell?.toggle?.invoke() },
                                onDownload = onDownloadMovie,
                                shuffle = if (showRandomEpisodeButton) episodeShuffle.enabled else null,
                                onShuffle = { if (!shuffleActionPending) onRandomEpisodeClick() }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Live TV fork: when the next episode airs (and Record, when it's in your guide).
                    com.nuvio.tv.livetv.calendar.CalendarNextLine(meta = meta, onFocused = onHeroActionFocused)

                    // Director/Writer line
                    if (!creditLine.isNullOrBlank()) {
                        Text(
                            text = creditLine,
                            style = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, lineHeight = 14.sp, textDirection = creditLine.contentTextDirection()),
                            color = FranklinTheme.colors.onSurfaceMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 400.dp).padding(bottom = 8.dp)
                        )
                    }

                    if (mdbListRatings?.isEmpty() == false) {
                        MDBListRatingsRow(ratings = mdbListRatings, order = mdbListRatingOrder)
                    }
                }
            }
        }
    }
}

private enum class HeroAction { Play, Source, Trailer, Library, Watched, Rating, Bell, Download, Shuffle, More }

/**
 * The hero's "…" menu (Paper 11 · Detail: Play · Trailer · Watchlist · …): the launcher's menu
 * (the same component as the player's More menu) just under the button. Picking an item closes it;
 * Back closes it and leaves the highlight on "…".
 */
@Composable
private fun HeroMoreMenu(
    onDismiss: () -> Unit,
    watched: Boolean?,
    watchedPending: Boolean,
    onToggleWatched: () -> Unit,
    rating: TrackingRatingState?,
    onRate: () -> Unit,
    bellOn: Boolean?,
    onBell: () -> Unit,
    onDownload: (() -> Unit)?,
    shuffle: Boolean?,
    onShuffle: () -> Unit
) {
    val first = remember { FocusRequester() }
    val offsetY = with(LocalDensity.current) { (HeroButtonHeight + 8.dp).roundToPx() }
    androidx.compose.ui.window.Popup(
        alignment = Alignment.TopStart,
        offset = androidx.compose.ui.unit.IntOffset(0, offsetY),
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.PopupProperties(focusable = true)
    ) {
        LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
        com.nuvio.tv.ui.screens.player.PlayerMenuSurface(Modifier.width(260.dp)) {
            var firstSet = false
            fun f(): FocusRequester? = if (!firstSet) { firstSet = true; first } else null
            fun pick(action: () -> Unit) { onDismiss(); action() }
            watched?.let {
                com.nuvio.tv.ui.screens.player.PlayerMenuRow(
                    label = stringResource(if (it) R.string.hero_mark_unwatched else R.string.hero_mark_watched),
                    icon = if (it) FranklinIcons.Eye else FranklinIcons.EyeOff,
                    enabled = !watchedPending,
                    onClick = { pick(onToggleWatched) },
                    focusRequester = f()
                )
            }
            rating?.let {
                com.nuvio.tv.ui.screens.player.PlayerMenuRow(
                    label = stringResource(R.string.rating_your_rating),
                    icon = Icons.Rounded.StarOutline,
                    value = it.rating?.let { r -> formatRating(r) } ?: stringResource(R.string.rating_rate),
                    valueMono = it.rating != null,
                    onClick = { pick(onRate) },
                    focusRequester = f()
                )
            }
            bellOn?.let {
                com.nuvio.tv.ui.screens.player.PlayerMenuRow(
                    label = stringResource(if (it) R.string.detail_ui_bell_off else R.string.detail_ui_bell_on),
                    icon = if (it) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                    onClick = { pick(onBell) },
                    focusRequester = f()
                )
            }
            onDownload?.let {
                com.nuvio.tv.ui.screens.player.PlayerMenuRow(
                    label = stringResource(R.string.detail_ui_download),
                    icon = Icons.Rounded.GetApp,
                    onClick = { pick(it) },
                    focusRequester = f()
                )
            }
            shuffle?.let {
                com.nuvio.tv.ui.screens.player.PlayerMenuRow(
                    label = stringResource(if (it) R.string.shuffle_stop else R.string.random_episode_title),
                    icon = if (it) Icons.Rounded.Stop else Icons.Rounded.Shuffle,
                    onClick = { pick(onShuffle) },
                    focusRequester = f()
                )
            }
        }
    }
}

private val HeroButtonHeight = 36.dp
/** Paper's resting button: surface-container-high at 85%. */
private val HeroButtonResting = Color(0xD931343D)

/** Paper 11 · Detail 02: a 108dp bar and "1h 12m left". */
@Composable
private fun HeroResumeLine(progress: WatchProgress, source: String? = null, modifier: Modifier = Modifier) {
    val fraction = remember(progress) {
        when {
            progress.duration > 0 -> (progress.position.toFloat() / progress.duration).coerceIn(0f, 1f)
            progress.progressPercent != null -> (progress.progressPercent / 100f).coerceIn(0f, 1f)
            else -> 0f
        }
    }
    if (fraction <= 0f) return
    val leftText = remember(progress) {
        val leftMs = (progress.duration - progress.position).takeIf { progress.duration > 0 && it > 0 }
        leftMs?.let { formatRuntimeMinutes(((it + 59_999) / 60_000).toInt()) }
    }
    val colors = FranklinTheme.colors
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .width(108.dp)
                .height(3.dp)
                .drawWithCache {
                    val track = colors.onSurface.copy(alpha = 0.18f)
                    val fill = colors.onSurface
                    val radius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                    onDrawBehind {
                        drawRoundRect(track, cornerRadius = radius)
                        drawRoundRect(fill, size = Size(size.width * fraction, size.height), cornerRadius = radius)
                    }
                }
        )
        if (leftText != null) {
            val left = stringResource(R.string.detail_ui_left)
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp)) { append(leftText) }
                    append(' ')
                    append(left)
                },
                style = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, lineHeight = 14.sp),
                color = colors.onSurfaceVariant,
                maxLines = 1
            )
        }
        if (source != null) {
            Box(Modifier.size(3.dp).background(colors.onSurfaceMuted, CircleShape))
            HeroSourceText(source)
        }
    }
}

/** "on 4K · Web-DL · AIOStreams": the source Play / Resume uses. */
@Composable
private fun HeroSourceText(source: String, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.detail_source_line, source),
        style = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, lineHeight = 14.sp),
        color = FranklinTheme.colors.onSurfaceVariant,
        maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = modifier.widthIn(max = 360.dp)
    )
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
internal fun PlayButton(
    text: String?,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    restoreFocusToken: Int = 0,
    onFocusRestored: () -> Unit = {},
    /** Paper 11's connected hero group: 36dp, resting grey, white only when focused. */
    connectedShape: Shape? = null,
    upFocusRequester: FocusRequester = FocusRequester.Cancel
) {
    var longPressTriggered by remember { mutableStateOf(false) }
    val longPressKeyTracker = rememberLongPressKeyTracker()
    val playFallbackLabel = stringResource(R.string.hero_play)

    LaunchedEffect(restoreFocusToken) {
        if (restoreFocusToken > 0 && focusRequester != null) {
            focusRequester.requestFocusAfterFrames()
        }
    }
    val playPainter = rememberRawSvgPainter(rawIconRes = com.nuvio.tv.R.raw.ic_player_play)

    Button(
        enabled = enabled,
        onClick = {
            if (longPressTriggered) {
                longPressTriggered = false
            } else {
                onClick()
            }
        },
        modifier = modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                if (it.isFocused) {
                    onFocusRestored()
                }
            }
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.action == AndroidKeyEvent.ACTION_DOWN && native.repeatCount == 0 && isSelectKey(native.keyCode)) {
                    longPressTriggered = false
                }
                if (enabled && onLongPress != null && native.action == AndroidKeyEvent.ACTION_DOWN) {
                    if (native.keyCode == AndroidKeyEvent.KEYCODE_MENU) {
                        longPressTriggered = true
                        if (native.repeatCount == 0) onLongPress()
                        return@onPreviewKeyEvent true
                    }
                }
                if (enabled && onLongPress != null &&
                    longPressKeyTracker.handle(native, ::isSelectKey) {
                        longPressTriggered = true
                        onLongPress()
                    }
                ) {
                    if (native.action == AndroidKeyEvent.ACTION_UP) {
                        longPressTriggered = false
                    }
                    return@onPreviewKeyEvent true
                }

                if (native.action == AndroidKeyEvent.ACTION_UP && longPressTriggered) {
                    if (isSelectOrMenuKey(native.keyCode)) {
                        longPressTriggered = false
                        return@onPreviewKeyEvent true
                    }
                }
                false
            }
            .focusProperties { up = upFocusRequester }
            .then(if (connectedShape != null) Modifier.height(HeroButtonHeight) else Modifier)
            .then(
                if (text == null) {
                    Modifier.semantics { this.contentDescription = playFallbackLabel }
                } else {
                    Modifier
                }
            ),
        colors = if (connectedShape != null) {
            ButtonDefaults.colors(
                containerColor = HeroButtonResting,
                contentColor = FranklinTheme.colors.onSurface,
                focusedContainerColor = FranklinTheme.colors.primary,
                focusedContentColor = FranklinTheme.colors.onPrimary,
                pressedContainerColor = FranklinTheme.colors.primary,
                pressedContentColor = FranklinTheme.colors.onPrimary,
                disabledContainerColor = HeroButtonResting,
                disabledContentColor = FranklinTheme.colors.onSurfaceMuted
            )
        } else {
            ButtonDefaults.colors(
                containerColor = androidx.compose.ui.graphics.Color.White,
                focusedContainerColor = androidx.compose.ui.graphics.Color.White,
                contentColor = androidx.compose.ui.graphics.Color.Black,
                focusedContentColor = androidx.compose.ui.graphics.Color.Black
            )
        },
        shape = ButtonDefaults.shape(
            shape = connectedShape ?: RoundedCornerShape(NuvioTheme.spacing.xxl)
        ),
        scale = if (connectedShape != null) ButtonDefaults.scale(focusedScale = 1f) else ButtonDefaults.scale(),
        glow = if (connectedShape != null) ButtonDefaults.glow(glow = Glow.None, focusedGlow = Glow.None) else ButtonDefaults.glow(),
        border = if (connectedShape != null) {
            ButtonDefaults.border(border = Border.None, focusedBorder = Border.None)
        } else {
            ButtonDefaults.border(
                focusedBorder = Border(
                    border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                    shape = RoundedCornerShape(NuvioTheme.spacing.xxl)
                )
            )
        },
        contentPadding = if (connectedShape != null) {
            PaddingValues(horizontal = 18.dp)
        } else {
            PaddingValues(horizontal = NuvioTheme.spacing.xl, vertical = 14.dp)
        }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (connectedShape != null) 6.dp else NuvioTheme.spacing.sm),
            modifier = Modifier.animateContentSize(
                animationSpec = tween(
                    durationMillis = NuvioMotion.tokens.durations.fast,
                    easing = NuvioMotion.tokens.easings.standard
                )
            )
        ) {
            Icon(
                painter = playPainter,
                contentDescription = null,
                modifier = Modifier.size(if (connectedShape != null) 13.dp else 18.dp)
            )
            AnimatedVisibility(
                visible = text != null,
                enter = fadeIn(animationSpec = tween(NuvioMotion.tokens.durations.fast)),
                exit = fadeOut(animationSpec = tween(NuvioMotion.tokens.durations.quick))
            ) {
                Text(
                    text = text ?: "",
                    style = if (connectedShape != null) {
                        TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp)
                    } else {
                        MaterialTheme.typography.labelLarge
                    },
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * A button in the hero's connected group (Paper 11): 36dp, resting grey at 85%, white only while
 * focused. With a [label] it reads "icon  Trailer"; without, it is a 40dp icon button.
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun ActionIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    painter: Painter? = null,
    contentDescription: String,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    // When true this icon button is a state toggle (watched/unwatched) and announces itself as
    // such; the library add/remove button is a plain action and leaves this off.
    toggleable: Boolean = false,
    onFocused: () -> Unit = {},
    focusRequester: FocusRequester? = null,
    label: String? = null,
    shape: Shape = RoundedCornerShape(6.dp),
    upFocusRequester: FocusRequester = FocusRequester.Cancel
) {
    var longPressTriggered by remember { mutableStateOf(false) }
    val longPressKeyTracker = rememberLongPressKeyTracker()
    val colors = FranklinTheme.colors

    Button(
        onClick = {
            if (longPressTriggered) {
                longPressTriggered = false
            } else {
                onClick()
            }
        },
        enabled = enabled,
        modifier = Modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .height(HeroButtonHeight)
            .defaultMinSize(minWidth = 40.dp)
            .onFocusChanged { state ->
                if (state.isFocused) onFocused()
            }
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.action == AndroidKeyEvent.ACTION_DOWN && native.repeatCount == 0 && isSelectKey(native.keyCode)) {
                    longPressTriggered = false
                }
                if (onLongPress != null && native.action == AndroidKeyEvent.ACTION_DOWN) {
                    if (native.keyCode == AndroidKeyEvent.KEYCODE_MENU) {
                        longPressTriggered = true
                        if (native.repeatCount == 0) onLongPress()
                        return@onPreviewKeyEvent true
                    }
                }
                if (onLongPress != null &&
                    longPressKeyTracker.handle(native, ::isSelectKey) {
                        longPressTriggered = true
                        onLongPress()
                    }
                ) {
                    if (native.action == AndroidKeyEvent.ACTION_UP) {
                        longPressTriggered = false
                    }
                    return@onPreviewKeyEvent true
                }

                if (native.action == AndroidKeyEvent.ACTION_UP && longPressTriggered) {
                    if (isSelectOrMenuKey(native.keyCode)) {
                        longPressTriggered = false
                        return@onPreviewKeyEvent true
                    }
                }
                false
            }
            .focusProperties { up = upFocusRequester }
            .semantics {
                this.contentDescription = contentDescription
                if (toggleable) {
                    role = Role.Checkbox
                    toggleableState = if (selected) ToggleableState.On else ToggleableState.Off
                }
            },
        shape = ButtonDefaults.shape(shape = shape),
        colors = ButtonDefaults.colors(
            containerColor = HeroButtonResting,
            contentColor = if (selected) colors.onSurface else colors.onSurfaceVariant,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
            disabledContainerColor = HeroButtonResting,
            disabledContentColor = colors.onSurfaceMuted
        ),
        scale = ButtonDefaults.scale(focusedScale = 1f),
        glow = ButtonDefaults.glow(glow = Glow.None, focusedGlow = Glow.None),
        border = ButtonDefaults.border(border = Border.None, focusedBorder = Border.None),
        contentPadding = PaddingValues(horizontal = if (label != null) 15.dp else 0.dp)
    ) {
        Row(
            modifier = if (label == null) Modifier.width(40.dp) else Modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
        ) {
            val iconSize = if (label != null) 13.dp else 14.dp
            when {
                painter != null -> Icon(painter = painter, contentDescription = null, modifier = Modifier.size(iconSize))
                icon != null -> Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(iconSize))
            }
            if (label != null) {
                Text(
                    text = label,
                    style = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Paper 11's meta line: a type pill, then "2026 · Drama · 1 season · 59m · ★ 8.1" (numbers in
 * mono) and the age rating as a small mono chip. Release status follows as plain text.
 */
@Composable
private fun HeroMetaHeader(
    meta: Meta,
    hideImdbRating: Boolean,
    showFullReleaseDate: Boolean = true,
    tmdbRating: Float? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = FranklinTheme.colors
    val isSeries = meta.type == ContentType.SERIES || meta.type == ContentType.TV
    val genresText = remember(meta.genres) {
        meta.genres.take(2).joinToString(", ") { localizedGenreLabel(context, it) }
    }
    val runtimeText = remember(meta.runtime) { meta.runtime?.let { formatRuntime(it) } }
    val yearText = remember(meta.releaseInfo, meta.released, meta.type, showFullReleaseDate) {
        if (showFullReleaseDate && meta.type == ContentType.MOVIE) {
            meta.released
                ?.let { runCatching { java.time.OffsetDateTime.parse(it).toLocalDate() }.getOrNull() }
                ?.let { val locale = java.util.Locale.getDefault(); java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMMMy"), locale).format(java.util.Date(it.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())) }
                ?: formatYearRange(meta.releaseInfo)
        } else {
            formatYearRange(meta.releaseInfo)
        }
    }
    val seasonCount = remember(meta.videos, isSeries) {
        if (isSeries) meta.videos.mapNotNull { it.season }.filter { it > 0 }.distinct().size else 0
    }
    val seasonsText = if (seasonCount > 0) pluralStringResource(R.plurals.detail_ui_seasons, seasonCount, seasonCount) else null
    val ratingText = remember(hideImdbRating, meta.imdbRating, tmdbRating) {
        val imdb = if (hideImdbRating) null else meta.imdbRating
        when {
            imdb != null -> String.format(Locale.ROOT, "%.1f", imdb)
            tmdbRating != null -> String.format(Locale.ROOT, "%.1f", tmdbRating)
            else -> null
        }
    }
    val ageRating = remember(meta.ageRating) { meta.ageRating?.trim()?.takeIf { it.isNotBlank() } }
    val strStatusEnded = stringResource(if (isSeries) R.string.series_status_ended else R.string.movie_status_ended)
    val strStatusContinuing = stringResource(if (isSeries) R.string.series_status_continuing else R.string.movie_status_continuing)
    val strStatusCurrent = stringResource(if (isSeries) R.string.series_status_current else R.string.movie_status_current)
    val strStatusCancelled = stringResource(if (isSeries) R.string.series_status_cancelled else R.string.movie_status_cancelled)
    val strStatusReleased = stringResource(if (isSeries) R.string.series_status_released else R.string.movie_status_released)
    val strStatusPlanned = stringResource(if (isSeries) R.string.series_status_planned else R.string.movie_status_planned)
    val strStatusRumored = stringResource(if (isSeries) R.string.series_status_rumored else R.string.movie_status_rumored)
    val strStatusInProduction = stringResource(if (isSeries) R.string.series_status_in_production else R.string.movie_status_in_production)
    val strStatusPostProduction = stringResource(if (isSeries) R.string.series_status_post_production else R.string.movie_status_post_production)
    val statusText = when (meta.status?.trim()?.lowercase()) {
        null, "" -> null
        "ended" -> strStatusEnded
        "continuing", "returning series" -> strStatusContinuing
        "current" -> strStatusCurrent
        "cancelled", "canceled" -> strStatusCancelled
        // A released movie says nothing the year does not.
        "released" -> if (isSeries) strStatusReleased else null
        "planned" -> strStatusPlanned
        "rumored" -> strStatusRumored
        "in production" -> strStatusInProduction
        "post production" -> strStatusPostProduction
        else -> meta.status?.trim()
    }
    val typeLabel = when (meta.type) {
        ContentType.MOVIE -> stringResource(R.string.type_movie)
        ContentType.SERIES, ContentType.TV -> stringResource(R.string.type_series)
        else -> null
    }
    val mono = SpanStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp)
    val line = buildAnnotatedString {
        fun sep() { if (length > 0) append(" · ") }
        yearText?.let { sep(); withStyle(mono) { append(it) } }
        if (genresText.isNotBlank()) { sep(); append(genresText) }
        seasonsText?.let { sep(); append(it) }
        runtimeText?.takeIf { it.isNotBlank() }?.let { sep(); withStyle(mono) { append(it) } }
        ratingText?.let { sep(); append("★ "); withStyle(mono) { append(it) } }
        statusText?.let { sep(); append(it) }
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (typeLabel != null) {
            Box(
                modifier = Modifier
                    .background(colors.onSurface.copy(alpha = 0.14f), CircleShape)
                    .border(1.dp, colors.onSurface.copy(alpha = 0.16f), CircleShape)
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text(
                    text = typeLabel,
                    style = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, lineHeight = 12.sp),
                    color = colors.onSurface
                )
            }
        }
        if (line.isNotEmpty()) {
            Text(
                text = line,
                style = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, lineHeight = 14.sp),
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        if (ageRating != null) {
            Box(
                modifier = Modifier
                    .background(colors.surfaceContainerHighest.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = ageRating,
                    style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp, lineHeight = 12.sp),
                    color = colors.onSurface,
                    maxLines = 1
                )
            }
        }
    }
}

private fun isSelectKey(keyCode: Int): Boolean {
    return keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_ENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
}

private fun isSelectOrMenuKey(keyCode: Int): Boolean {
    return isSelectKey(keyCode) || keyCode == AndroidKeyEvent.KEYCODE_MENU
}


private fun formatYearRange(releaseInfo: String?): String? {
    if (releaseInfo.isNullOrBlank()) return null
    return releaseInfo.trim()
}

/**
 * Null when the runtime is zero or unparseable-as-positive.
 *
 * TMDB answers with runtime 0, not null, for a title whose length it does not know yet, so
 * every branch below could reach the end with a total of zero and render a literal "0m" in the
 * metadata row. The caller already drops a null.
 */
private fun formatRuntime(runtime: String): String? {
    val trimmed = runtime.trim()
    // Already in "Xh Ym" or "Xh" format
    if (trimmed.contains('h') || trimmed.contains('m')) {
        val hours = Regex("(\\d+)\\s*h").find(trimmed)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val mins = Regex("(\\d+)\\s*m").find(trimmed)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        formatRuntimeMinutes(hours * 60 + mins)?.let { return it }
    }
    // "H:MM" or "HH:MM" format
    if (trimmed.contains(':')) {
        val parts = trimmed.split(':')
        val hours = parts.getOrNull(0)?.toIntOrNull() ?: 0
        val mins = parts.getOrNull(1)?.toIntOrNull() ?: 0
        formatRuntimeMinutes(hours * 60 + mins)?.let { return it }
    }
    // Plain number (minutes)
    val minutes = trimmed.filter { it.isDigit() }.toIntOrNull() ?: return runtime
    return formatRuntimeMinutes(minutes)
}
