package com.nuvio.tv.ui.screens.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.theme.JetBrainsMonoFontFamily
import com.nuvio.tv.R

/** Surface `#191A1E`, the loading screen's ground (Paper 12 · 01). */
private val LoadingGround = Color(0xFF191A1E)

/**
 * The player's loading screen (Paper 12 · Player 01 direct, 02 P2P): the title's art on the
 * right, faded into the surface; the logo (or title), "Resuming at", and what the stream is on
 * the left; the current step, its percent and a 4dp bar at the bottom left.
 */
@Composable
fun LoadingOverlay(
    visible: Boolean,
    backdropUrl: String?,
    logoUrl: String?,
    title: String? = null,
    message: String? = null,
    progress: Float? = null,
    modifier: Modifier = Modifier,
    /** Where playback picks up, when it resumes; null or 0 when it starts at the beginning. */
    resumePositionMs: Long? = null,
    /** The stream's name / description, read for its tags (4K, DV, ATMOS 7.1, Web-DL, size). */
    streamName: String? = null,
    streamDescription: String? = null,
    /** Who the stream is from (AIOStreams, Torrentio…). */
    streamAddon: String? = null,
    /** P2P: what the swarm is doing now ("38 peers · 4.2 MB/s"), shown under the bar. */
    detailLine: String? = null,
    /** True when Back goes to the stream list: shows "BACK  Choose another stream" bottom right. */
    backToStreams: Boolean = false,
) {
    var logoLoadFailed by remember(logoUrl) { mutableStateOf(false) }
    val showLogo = !logoUrl.isNullOrBlank() && !logoLoadFailed

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(250)),
        exit = fadeOut(animationSpec = tween(200)),
        modifier = modifier
    ) {
        val colors = FranklinTheme.colors
        val context = LocalContext.current
        val backdropRequest = remember(context, backdropUrl) {
            backdropUrl?.takeIf { it.isNotBlank() }?.let { url ->
                ImageRequest.Builder(context).data(url).crossfade(true).build()
            }
        }
        val logoRequest = remember(context, logoUrl) {
            logoUrl?.takeIf { it.isNotBlank() }?.let { url ->
                ImageRequest.Builder(context).data(url).crossfade(true).build()
            }
        }
        val tagSet = remember(streamName, streamDescription) { StreamTagSet.of(streamName, streamDescription) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LoadingGround)
        ) {
            if (backdropRequest != null) {
                // Paper: the art at 70%, right-top. No blur (Mali-G31): the scrims do the softening.
                AsyncImage(
                    model = backdropRequest,
                    contentDescription = stringResource(R.string.cd_loading_backdrop),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 0.7f },
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopEnd
                )
            }

            // Both Paper scrims (left→right and bottom→top) in one draw node, brushes cached.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val across = Brush.horizontalGradient(
                            0f to LoadingGround,
                            0.30f to LoadingGround.copy(alpha = 0xE6 / 255f),
                            0.55f to LoadingGround.copy(alpha = 0x99 / 255f),
                            0.80f to LoadingGround.copy(alpha = 0x40 / 255f),
                            1f to LoadingGround.copy(alpha = 0x40 / 255f),
                            startX = 0f,
                            endX = size.width
                        )
                        val upTop = size.height * 0.30f
                        val up = Brush.verticalGradient(
                            0f to LoadingGround.copy(alpha = 0f),
                            (0.70f - 0.45f) / 0.70f to LoadingGround.copy(alpha = 0x80 / 255f),
                            (0.70f - 0.22f) / 0.70f to LoadingGround.copy(alpha = 0xE0 / 255f),
                            1f to LoadingGround,
                            startY = upTop,
                            endY = size.height
                        )
                        onDrawBehind {
                            drawRect(across)
                            drawRect(up, topLeft = Offset(0f, upTop), size = Size(size.width, size.height - upTop))
                        }
                    }
            )

            // ---- What's loading: logo or title, resume point, the stream's tags
            Column(
                modifier = Modifier
                    .padding(start = 32.dp, top = 164.dp)
                    .width(440.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (showLogo) {
                    AsyncImage(
                        model = logoRequest,
                        contentDescription = stringResource(R.string.cd_loading_logo),
                        onError = { logoLoadFailed = true },
                        modifier = Modifier
                            .width(196.dp)
                            .height(76.dp),
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.CenterStart
                    )
                } else if (!title.isNullOrBlank()) {
                    Text(
                        text = title,
                        style = PlayerType.body(28.sp, FontWeight.SemiBold, 34.sp),
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val resumeMs = resumePositionMs?.takeIf { it > 0L }
                if (resumeMs != null || !tagSet.isEmpty || !streamAddon.isNullOrBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (resumeMs != null) {
                            val resuming = stringResource(R.string.player_ui_resuming_at)
                            Text(
                                text = buildAnnotatedString {
                                    append(resuming)
                                    append(' ')
                                    withStyle(SpanStyle(color = colors.onSurface, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp)) {
                                        append(formatTime(resumeMs))
                                    }
                                },
                                style = PlayerType.body(12.sp, lineHeight = 16.sp),
                                color = colors.onSurfaceVariant
                            )
                        }
                        val meta = listOfNotNull(tagSet.quality, tagSet.size, streamAddon?.takeIf { it.isNotBlank() })
                        if (tagSet.chips.isNotEmpty() || meta.isNotEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                tagSet.chips.forEachIndexed { i, chip -> PlayerTagChip(chip, strong = i == 0 && tagSet.resolution != null) }
                                if (meta.isNotEmpty()) {
                                    Text(
                                        text = buildAnnotatedString {
                                            meta.forEachIndexed { i, part ->
                                                if (i > 0) append(" · ")
                                                if (part == tagSet.size) {
                                                    withStyle(SpanStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp)) { append(part) }
                                                } else {
                                                    append(part)
                                                }
                                            }
                                        },
                                        style = PlayerType.body(11.sp, lineHeight = 14.sp),
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = if (tagSet.chips.isNotEmpty()) 6.dp else 0.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (backToStreams) {
                Row(
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 32.dp, bottom = 40.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .height(20.dp)
                            .background(colors.onSurface.copy(alpha = 0x1A / 255f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.player_ui_back_key),
                            style = PlayerType.mono(9.sp, FontWeight.SemiBold, 12.sp).copy(letterSpacing = androidx.compose.ui.unit.TextUnit(0.04f, androidx.compose.ui.unit.TextUnitType.Em)),
                            color = colors.onSurfaceVariant
                        )
                    }
                    Text(
                        text = stringResource(R.string.player_ui_choose_another_stream),
                        style = PlayerType.body(11.sp, lineHeight = 14.sp),
                        color = colors.onSurfaceVariant
                    )
                }
            }

            // ---- The step it's on: spinner, message, percent, the bar, the P2P line
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 32.dp, bottom = 40.dp)
                    .width(340.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LoadingSpinner()
                        Crossfade(
                            targetState = message?.trim()?.trimEnd('…', '.')?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.player_loading_preparing).trimEnd('…'),
                            animationSpec = tween(durationMillis = 200),
                            label = "loadingMessage"
                        ) { text ->
                            Text(
                                text = text,
                                style = PlayerType.body(14.sp, FontWeight.Medium, 18.sp),
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(260.dp)
                            )
                        }
                    }
                    if (progress != null) {
                        Text(
                            text = "${(progress.coerceIn(0f, 1f) * 100).toInt()}%",
                            style = PlayerType.mono(11.sp, lineHeight = 14.sp),
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                if (progress != null) {
                    val animatedProgress by animateFloatAsState(
                        targetValue = progress.coerceIn(0f, 1f),
                        animationSpec = tween(durationMillis = if (progress >= 0.999f) 160 else 400, easing = LinearEasing),
                        label = "loadingProgress"
                    )
                    val track = colors.onSurface
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(track.copy(alpha = 0x1F / 255f), RoundedCornerShape(50))
                            .drawWithCache {
                                val radius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                                onDrawBehind {
                                    val w = size.width * animatedProgress
                                    if (w > 0f) drawRoundRect(track, size = Size(w, size.height), cornerRadius = radius)
                                }
                            }
                    )
                }
                if (!detailLine.isNullOrBlank()) {
                    Text(
                        text = detailLine,
                        style = PlayerType.body(11.sp, lineHeight = 14.sp),
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** Paper's 18dp ring: a faint track and a turning ~110° arc (rotation read in the draw phase). */
@Composable
private fun LoadingSpinner() {
    val colors = FranklinTheme.colors
    val turn = rememberInfiniteTransition(label = "loadingSpinner").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900, easing = LinearEasing), RepeatMode.Restart),
        label = "loadingSpinnerTurn"
    )
    val arc = colors.onSurface
    val trackColor = colors.onSurface.copy(alpha = 0x24 / 255f)
    Canvas(
        modifier = Modifier
            .size(18.dp)
            .graphicsLayer { rotationZ = turn.value }
    ) {
        // Paper draws it in a 24-unit viewBox: r = 9 (3 units in), stroke 2.6 units.
        val u = size.minDimension / 24f
        val stroke = 2.6f * u
        val inset = 3f * u
        val ring = Size(size.width - inset * 2, size.height - inset * 2)
        drawArc(trackColor, 0f, 360f, false, topLeft = Offset(inset, inset), size = ring, style = Stroke(stroke))
        drawArc(arc, -90f, 110f, false, topLeft = Offset(inset, inset), size = ring, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}
