@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.ui.util.towardEnd
import com.nuvio.tv.ui.util.isRtlLayout
import com.nuvio.tv.ui.theme.NuvioMotion


import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import com.nuvio.tv.ui.input.Surface
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.theme.JetBrainsMonoFontFamily
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusRequester.Companion.Cancel
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.ui.util.localizeEpisodeTitle
import androidx.tv.material3.Border
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.transformations
import com.nuvio.tv.R
import com.nuvio.tv.ui.util.BlurTransformation

/** Paper 12 · 06's button corners inside the 20dp card: 12 outside, 6 at the 3dp seam. */
private val CardButtonStart = RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp, topEnd = 6.dp, bottomEnd = 6.dp)
private val CardButtonEnd = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 12.dp, bottomEnd = 12.dp)

/**
 * Up next / Still watching (Paper 12 · Player 06): a 340dp surface-container card at the bottom
 * right — thumbnail, kicker, title, status — over a connected Play now · Cancel pair. Play now
 * fills from the left as the countdown runs.
 */
@Composable
fun PostPlayOverlay(
    mode: PostPlayMode?,
    controlsVisible: Boolean,
    blurUnwatchedEpisodes: Boolean,
    nextEpisodeFocusRequester: FocusRequester,
    progressBarFocusRequester: FocusRequester?,
    leftFocusRequester: FocusRequester?,
    onPlayNext: () -> Unit,
    onContinueStillWatching: () -> Unit,
    onDismissStillWatching: () -> Unit,
    modifier: Modifier = Modifier,
    /** Cancel on the Up next card: the same as Back (stops the autoplay countdown). */
    onDismissNextEpisode: () -> Unit = {},
    /** Whether focus is on one of the card's buttons (so Left/Right move between them, not seek). */
    onFocusWithinChanged: (Boolean) -> Unit = {},
) {
    val isAutoPlay = mode is PostPlayMode.AutoPlay

    var placedFocused by remember(isAutoPlay, controlsVisible) { mutableStateOf(false) }

    val slideRtl = isRtlLayout()
    val transition = updateTransition(targetState = mode, label = "PostPlayMode")

    transition.AnimatedVisibility(
        visible = { it != null },
        enter = slideInHorizontally(animationSpec = tween(260), initialOffsetX = { (it / 2).towardEnd(slideRtl) }) +
            fadeIn(animationSpec = tween(220)),
        exit = slideOutHorizontally(animationSpec = tween(200), targetOffsetX = { (it / 2).towardEnd(slideRtl) }) +
            fadeOut(animationSpec = tween(160)),
        modifier = modifier,
    ) {
        val colors = FranklinTheme.colors
        Column(
            modifier = Modifier
                .width(340.dp)
                .background(colors.surfaceContainer, RoundedCornerShape(20.dp))
                .border(BorderStroke(1.dp, colors.outline), RoundedCornerShape(20.dp))
                .padding(8.dp)
                .onFocusChanged { onFocusWithinChanged(it.hasFocus) }
                .focusGroup(),
        ) {
            transition.AnimatedContent(
                transitionSpec = {
                    fadeIn(animationSpec = tween(NuvioMotion.tokens.durations.fast)) togetherWith
                        fadeOut(animationSpec = tween(120))
                },
                contentKey = { it?.let { current -> current::class } },
            ) { current ->
                when (current) {
                    is PostPlayMode.AutoPlay -> AutoPlayBody(
                        mode = current,
                        blurUnwatchedEpisodes = blurUnwatchedEpisodes,
                        playFocusRequester = nextEpisodeFocusRequester,
                        downFocusRequester = progressBarFocusRequester,
                        leftFocusRequester = leftFocusRequester,
                        onPlace = {
                            if (!controlsVisible && !placedFocused) {
                                placedFocused = true
                                runCatching { nextEpisodeFocusRequester.requestFocus() }
                            }
                        },
                        onPlay = onPlayNext,
                        onCancel = onDismissNextEpisode,
                    )
                    is PostPlayMode.StillWatching -> StillWatchingBody(
                        mode = current,
                        blurUnwatchedEpisodes = blurUnwatchedEpisodes,
                        continueFocusRequester = nextEpisodeFocusRequester,
                        onContinue = onContinueStillWatching,
                        onDismiss = onDismissStillWatching,
                    )
                    null -> Unit
                }
            }
        }
    }
}

@Composable
private fun AutoPlayBody(
    mode: PostPlayMode.AutoPlay,
    blurUnwatchedEpisodes: Boolean,
    playFocusRequester: FocusRequester,
    downFocusRequester: FocusRequester?,
    leftFocusRequester: FocusRequester?,
    onPlace: () -> Unit,
    onPlay: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val nextEpisode = mode.nextEpisode
    val isPlayable = nextEpisode.hasAired
    val cancelFocusRequester = remember { FocusRequester() }
    // The countdown starts at its highest value; Play now fills toward 1 as it runs out.
    var countdownFrom by remember { mutableStateOf(0) }
    val countdown = mode.countdownSec
    if (countdown != null && countdown > countdownFrom) countdownFrom = countdown
    val fillTarget = if (countdown != null && countdownFrom > 0) (countdownFrom - countdown + 1).toFloat() / countdownFrom else 0f
    val fill = animateFloatAsState(
        targetValue = fillTarget,
        animationSpec = tween(durationMillis = if (countdown != null) 1000 else 0, easing = LinearEasing),
        label = "upNextFill",
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CardHeader(
            thumbnail = nextEpisode.thumbnail,
            blurred = blurUnwatchedEpisodes,
            kicker = stringResource(R.string.player_ui_up_next),
            code = episodeCode(nextEpisode),
            title = episodeTitle(nextEpisode),
            status = {
                when {
                    !isPlayable && !nextEpisode.unairedMessage.isNullOrBlank() -> StatusText(nextEpisode.unairedMessage)
                    mode.searching -> StatusText(stringResource(R.string.next_episode_finding_source))
                    countdown != null -> {
                        val playsIn = stringResource(R.string.player_ui_plays_in)
                        val seconds = stringResource(R.string.player_ui_seconds_short, countdown)
                        val via = mode.sourceName?.takeIf { it.isNotBlank() }
                        Text(
                            text = buildAnnotatedString {
                                append(playsIn)
                                append(' ')
                                withStyle(SpanStyle(color = colors.onSurface, fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp)) {
                                    append(seconds)
                                }
                                if (via != null) { append(" · "); append(via) }
                            },
                            style = PlayerType.body(11.sp, lineHeight = 14.sp),
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    else -> Unit
                }
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap)) {
            CardButton(
                label = stringResource(if (isPlayable) R.string.player_ui_play_now else R.string.next_episode_unaired),
                icon = PlayerIcons.PlaySolid,
                shape = CardButtonStart,
                onClick = { if (isPlayable) onPlay() },
                fill = { fill.value },
                focusRequester = playFocusRequester,
                modifier = Modifier
                    .weight(1f)
                    .onPlaced { onPlace() }
                    .focusProperties {
                        downFocusRequester?.let { down = it }
                        left = leftFocusRequester ?: Cancel
                        right = cancelFocusRequester
                    },
            )
            CardButton(
                label = stringResource(R.string.action_cancel),
                shape = CardButtonEnd,
                onClick = onCancel,
                focusRequester = cancelFocusRequester,
                modifier = Modifier.focusProperties {
                    downFocusRequester?.let { down = it }
                    left = playFocusRequester
                    right = Cancel
                },
            )
        }
    }
}

@Composable
private fun StillWatchingBody(
    mode: PostPlayMode.StillWatching,
    blurUnwatchedEpisodes: Boolean,
    continueFocusRequester: FocusRequester,
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
) {
    val exitFocusRequester = remember { FocusRequester() }
    var continueFocused by remember { mutableStateOf(false) }
    val colors = FranklinTheme.colors
    val nextEpisode = mode.nextEpisode
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CardHeader(
            thumbnail = nextEpisode.thumbnail,
            blurred = blurUnwatchedEpisodes,
            kicker = stringResource(R.string.still_watching_title),
            code = null,
            title = episodeLine(nextEpisode),
            status = {
                if (mode.countdownSec != null) {
                    Text(
                        text = stringResource(R.string.still_watching_countdown, mode.countdownSec),
                        style = PlayerType.body(11.sp, lineHeight = 14.sp),
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap)) {
            CardButton(
                label = stringResource(R.string.still_watching_continue),
                icon = PlayerIcons.PlaySolid,
                shape = CardButtonStart,
                onClick = onContinue,
                focusRequester = continueFocusRequester,
                modifier = Modifier
                    .weight(1f)
                    .onPlaced {
                        if (!continueFocused) {
                            continueFocused = true
                            runCatching { continueFocusRequester.requestFocus() }
                        }
                    }
                    .focusProperties {
                        right = exitFocusRequester
                        left = Cancel
                    },
            )
            CardButton(
                label = stringResource(R.string.still_watching_exit),
                shape = CardButtonEnd,
                onClick = onDismiss,
                focusRequester = exitFocusRequester,
                modifier = Modifier.focusProperties {
                    left = continueFocusRequester
                    right = Cancel
                },
            )
        }
    }
}

@Composable
private fun CardHeader(
    thumbnail: String?,
    blurred: Boolean,
    kicker: String,
    code: String?,
    title: String,
    status: @Composable () -> Unit,
) {
    val colors = FranklinTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (thumbnail != null) {
            NextEpisodeThumbnail(
                thumbnail = thumbnail,
                contentDescription = stringResource(R.string.cd_next_episode_thumbnail),
                blurred = blurred,
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = buildAnnotatedString {
                    append(kicker)
                    if (code != null) {
                        append(" · ")
                        withStyle(SpanStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp)) { append(code) }
                    }
                },
                style = PlayerType.body(11.sp, FontWeight.Medium, 14.sp),
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = title,
                style = PlayerType.body(16.sp, FontWeight.SemiBold, 20.sp, tracking = (-0.015).em),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            status()
        }
    }
}

@Composable
private fun StatusText(text: String) {
    Text(
        text = text,
        style = PlayerType.body(11.sp, lineHeight = 14.sp),
        color = FranklinTheme.colors.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * One of the card's two 36dp buttons: surface-container-high at rest, white while focused.
 * [fill] (0..1, read in the draw phase) shades the button from the left — the countdown.
 */
@Composable
private fun CardButton(
    label: String,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    fill: (() -> Float)? = null,
) {
    val colors = FranklinTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val content = if (focused) colors.onPrimary else colors.onSurface
    val fillColor = if (focused) colors.onPrimary.copy(alpha = 0x14 / 255f) else colors.onSurface.copy(alpha = 0x14 / 255f)
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        modifier = modifier
            .height(36.dp)
            .focusRequester(focusRequester),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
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
        Row(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (fill != null) {
                        Modifier.drawBehind {
                            val w = size.width * fill().coerceIn(0f, 1f)
                            if (w > 0f) drawRect(fillColor, size = Size(w, size.height))
                        }
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        ) {
            if (icon != null) Icon(imageVector = icon, contentDescription = null, tint = content, modifier = Modifier.size(12.dp))
            Text(
                text = label,
                style = PlayerType.body(12.sp, if (icon != null || focused) FontWeight.SemiBold else FontWeight.Medium, 16.sp),
                color = content,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun NextEpisodeThumbnail(
    thumbnail: String?,
    contentDescription: String?,
    blurred: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val imageRequest = remember(context, thumbnail, blurred) {
        ImageRequest.Builder(context)
            .data(thumbnail)
            .crossfade(true)
            .apply {
                if (blurred) transformations(BlurTransformation())
            }
            .build()
    }
    AsyncImage(
        model = imageRequest,
        contentDescription = contentDescription,
        modifier = modifier
            .size(width = 128.dp, height = 72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(FranklinTheme.colors.surfaceContainerHigh),
        contentScale = ContentScale.Crop,
    )
}

@Composable
private fun episodeCode(nextEpisode: NextEpisodeInfo): String? =
    if (nextEpisode.isOtherType) null else "S${nextEpisode.season} E${nextEpisode.episode}"

@Composable
private fun episodeTitle(nextEpisode: NextEpisodeInfo): String {
    if (nextEpisode.isOtherType) return nextEpisode.title
    val context = LocalContext.current
    return nextEpisode.title.localizeEpisodeTitle(context)
}

@Composable
private fun episodeLine(nextEpisode: NextEpisodeInfo): String {
    val code = episodeCode(nextEpisode) ?: return nextEpisode.title
    return "$code · ${episodeTitle(nextEpisode)}"
}
