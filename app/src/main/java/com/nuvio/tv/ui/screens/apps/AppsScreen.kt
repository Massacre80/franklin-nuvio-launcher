package com.nuvio.tv.ui.screens.apps

import androidx.compose.runtime.setValue
import com.nuvio.tv.ui.components.FranklinAppTileDefaults
import com.nuvio.tv.ui.components.FranklinAppTile
import com.jio.franklin.ui.theme.FranklinLayout
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.foundation.shape.CircleShape
import com.jio.franklin.ui.theme.FranklinTheme
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Environment
import android.os.StatFs
import android.widget.Toast
import androidx.compose.animation.Animatable as ColorAnimatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import com.nuvio.tv.core.apps.AppTileVisual
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.jio.franklin.ui.motion.FranklinMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.InstalledApp
import com.nuvio.tv.core.apps.InstalledAppsViewModel
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinButtonSize
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.LocalFranklinSlideIndicator
import com.jio.franklin.ui.components.franklinSlideIndicatorHost
import com.jio.franklin.ui.components.rememberFranklinSlideIndicator
import com.jio.franklin.ui.theme.FranklinShapes
import com.nuvio.tv.ui.components.InstalledAppActionsDialog
import com.nuvio.tv.ui.components.appMoveKeys
import com.nuvio.tv.ui.components.clampedStep
import com.nuvio.tv.ui.components.rememberAppMoveState
import java.util.Locale

private enum class AppHubCategory(val id: String, val label: String) {
    ALL("all", "All Apps"),
    STREAMING("streaming", "Streaming"),
    MEDIA("media", "Media & IPTV"),
    MUSIC("music", "Music"),
    SYSTEM("system", "System")
}

private data class StorageSummary(
    val usedGb: Double,
    val totalGb: Double,
    val freeGb: Double,
    val usedFraction: Float
)

/**
 * Apps hub:
 * - one header row: connected category tabs with counts on the left, the storage pill right;
 * - a grid of app tiles, the same tile as Home's pinned apps (logo and name on the logo's tint,
 *   filled white when focused, a small pin when the app is pinned to Home), five across;
 * - long-press opens the app's menu right beside its tile (open, pin to / unpin from Home, move,
 *   rename, icon, hide from this page, uninstall, app info).
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AppsScreen(
    viewModel: InstalledAppsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val apps by viewModel.pageApps.collectAsStateWithLifecycle()
    var selectedCategory by remember { mutableStateOf(AppHubCategory.ALL) }
    var actionsFor by remember { mutableStateOf<InstalledApp?>(null) }
    val move = rememberAppMoveState()
    val gridState = rememberLazyGridState()
    val gridCacheWindow = remember { LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f) }
    val first = remember { FocusRequester() }
    var refocus by remember { mutableIntStateOf(0) }

    val categorized = remember(apps) {
        apps.associateWith { classifyApp(context, it) }
    }

    val visibleApps = remember(apps, categorized, selectedCategory) {
        if (selectedCategory == AppHubCategory.ALL) apps
        else apps.filter { categorized[it] == selectedCategory }
    }

    // Offload StatFs disk I/O off the main thread.
    val storage by produceState<StorageSummary?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { readStorageSummary() }
    }

    // Paper Apps Hub: All + one tab per category that has apps (no "0" tabs).
    val categoryCounts = remember(apps, categorized) {
        val counts = categorized.values.groupingBy { it }.eachCount()
        listOf(AppHubCategory.ALL to apps.size) +
            AppHubCategory.entries.filter { it != AppHubCategory.ALL && (counts[it] ?: 0) > 0 }
                .map { it to counts.getValue(it) }
    }
    LaunchedEffect(categoryCounts) {
        if (categoryCounts.none { it.first == selectedCategory }) selectedCategory = AppHubCategory.ALL
    }
    val contentFocusRequester = com.nuvio.tv.LocalContentFocusRequester.current

    val topBarHasFocus = com.nuvio.tv.LocalTopBarHasFocus.current
    LaunchedEffect(visibleApps.isNotEmpty()) {
        if (visibleApps.isNotEmpty() && !topBarHasFocus) runCatching { first.requestFocus() }
    }
    LaunchedEffect(refocus) {
        if (refocus == 0) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        runCatching { first.requestFocus() }
    }

    val surfaceColor = FranklinTheme.colors.surface
    var focusedTint by remember { mutableStateOf<Color?>(null) }
    val ambientColor = remember(surfaceColor) { ColorAnimatable(surfaceColor) }
    LaunchedEffect(focusedTint, surfaceColor) {
        delay(80L)
        ambientColor.animateTo(
            targetValue = focusedTint ?: surfaceColor,
            animationSpec = FranklinMotion.tween(FranklinMotion.Duration.Slow, FranklinMotion.Ease.Standard)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaceColor)
            .drawBehind {
                // Draw-phase ambient tint wash behind the Apps Hub matching the focused app's
                // brand colour (0 recompositions per frame).
                val tint = ambientColor.value
                if (tint != surfaceColor) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(tint.copy(alpha = 0.34f), Color.Transparent),
                            center = Offset(size.width * 0.5f, 0f),
                            radius = size.width * 0.75f
                        )
                    )
                }
            }
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(com.nuvio.tv.LocalLauncherScreenPadding.current)
    ) {
        // Filter bar + compact 34.dp Settings-style storage bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Paper: Apps Hub "Connected Category Tabs" (34dp, label + mono count).
            FranklinButtonGroup {
                categoryCounts.forEachIndexed { index, (category, count) ->
                    FranklinConnectedButton(
                        text = category.label,
                        trailingText = count.toString(),
                        position = FranklinShapes.groupPosition(index, categoryCounts.size),
                        selected = category == selectedCategory,
                        size = FranklinButtonSize.Compact,
                        onClick = { selectedCategory = category },
                        // D-pad Down from the top bar lands on the selected category.
                        modifier = if (category == selectedCategory) {
                            Modifier.focusRequester(contentFocusRequester)
                        } else Modifier
                    )
                }
            }

            storage?.let { CompactStorageBar(storage = it) }
        }

        Spacer(modifier = Modifier.height(FranklinLayout.SectionGap))

        if (visibleApps.isEmpty()) {
            com.jio.franklin.ui.components.FranklinEmptyState(
                title = stringResource(R.string.apps_empty),
                icon = com.jio.franklin.ui.icons.FranklinHugeIcons.Apps,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val appsIndicator = rememberFranklinSlideIndicator(
                selectedColor = Color.Transparent,
                focusScale = 1.045f,
            )
            androidx.compose.runtime.CompositionLocalProvider(
                LocalFranklinSlideIndicator provides appsIndicator
            ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(FranklinAppTileDefaults.Columns),
                state = gridState,
                cacheWindow = gridCacheWindow,
                contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 8.dp, bottom = FranklinLayout.ScreenMarginBottom),
                horizontalArrangement = Arrangement.spacedBy(FranklinAppTileDefaults.Gap),
                verticalArrangement = Arrangement.spacedBy(FranklinAppTileDefaults.Gap),
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .franklinSlideIndicatorHost(appsIndicator)
                    .focusGroup()
                    .focusRestorer()
                    .appMoveKeys(
                        state = move,
                        rowSize = { FranklinAppTileDefaults.Columns },
                        onStep = { step ->
                            val carried = visibleApps.firstOrNull { it.packageName == move.carrying } ?: return@appMoveKeys
                            val idx = visibleApps.indexOfFirst { it.packageName == carried.packageName }
                            if (idx < 0) return@appMoveKeys
                            val delta = clampedStep(idx, step, visibleApps.lastIndex)
                            if (delta != 0) viewModel.moveOnPage(carried, delta)
                        }
                    )
            ) {
                itemsIndexed(
                    items = visibleApps,
                    key = { _, app -> app.packageName },
                    contentType = { _, _ -> "app_tile" }
                ) { index, app ->
                    val isCarried = move.carrying == app.packageName
                    val visual by produceState<AppTileVisual?>(initialValue = null, app.packageName, app.iconKey) {
                        value = viewModel.tileVisual(app)
                    }
                    // No animateItem(): the tile's resting fill and the focus highlight are drawn by
                    // the grid's slide-indicator host from layout bounds, which a layer-only item
                    // animation does not move, so the fill and the logo would come apart.
                    androidx.compose.foundation.layout.Box {
                        FranklinAppTile(
                            app = app,
                            visual = visual,
                            onClick = {
                                if (move.carrying != null) move.drop() else viewModel.launch(app)
                            },
                            onFocused = {
                                focusedTint = visual?.tintColor?.let { Color(it) }
                            },
                            onLongClick = { if (move.carrying == null) actionsFor = app },
                            moving = isCarried,
                            showPin = app.onHome,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (index == 0) Modifier.focusRequester(first) else Modifier)
                        )
                        // The long-press menu opens right beside this tile.
                        if (actionsFor?.packageName == app.packageName) com.nuvio.tv.ui.components.FranklinAppMenu(
                            app = app,
                            canMove = visibleApps.size > 1,
                            onDismiss = { actionsFor = null },
                            onOpen = { viewModel.launch(app) },
                            onMove = {
                                move.pickUp(app.packageName)
                                Toast.makeText(context, "Use D-pad to move, OK to drop", Toast.LENGTH_SHORT).show()
                            },
                            onSetOnHome = { viewModel.setOnHome(app, it) },
                            onUninstall = { viewModel.uninstall(app) },
                            onRename = { viewModel.rename(app, it) },
                            onSetHiddenOnPage = { hidden ->
                                viewModel.setHiddenOnPage(app, hidden)
                                refocus++
                            },
                            onAppInfo = { viewModel.openAppInfo(app) },
                            iconChooser = viewModel.iconChooser(app)
                        )
                    }
                }
            }
            }
        }
    }
    }

}

/** Storage pill: "2.0 / 3.9 GB" and a usage bar, the height and shape of the header's pills. */
@Composable
private fun CompactStorageBar(storage: StorageSummary) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    Row(
        modifier = Modifier
            .height(FranklinButtonSize.Compact.height)
            .background(colors.surfaceContainerHigh, CircleShape)
            .padding(horizontal = FranklinButtonSize.Compact.horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = buildAnnotatedString {
                append(String.format(Locale.US, "%.1f", storage.usedGb))
                withStyle(SpanStyle(color = colors.onSurfaceMuted, fontWeight = FontWeight.Medium)) {
                    append(String.format(Locale.US, " / %.1f GB", storage.totalGb))
                }
            },
            style = type.buttonCompact,
            color = colors.onSurface,
            maxLines = 1
        )
        com.jio.franklin.ui.components.FranklinStorageBar(
            segments = listOf(storage.usedFraction to colors.primary),
            modifier = Modifier.width(96.dp),
            trackColor = colors.surfaceContainerHighest
        )
    }
}

private val STREAMING_PACKAGES = listOf(
    "netflix", "youtube", "hotstar", "amazon.avod", "primevideo", "disney", "jiocinema", "jio.media",
    "jiotv", "sonyliv", "zee5", "crunchyroll", "twitch", "appletv", "com.hbo", "com.wbd", "mubi",
    "smarttube", "airtelxstream", "sunnxt", "voot", "erosnow"
)
private val MEDIA_PACKAGES = listOf(
    "kodi", "xbmc", "vlc", "plex", "jellyfin", "emby", "stremio", "tivimate", "iptv", "mpv",
    "nova", "mxtech", "nuvio", "justplayer", "kodinerds"
)
private val MUSIC_PACKAGES = listOf(
    "spotify", "music", "gaana", "saavn", "wynk", "tidal", "deezer", "soundcloud", "pandora", "audible"
)

/**
 * Category for the Apps hub. Known packages first, then the category the app declares in its
 * manifest, then system apps; anything else is a user-installed TV app, shown as Streaming.
 * The launcher itself (Nuvio + IPTV, com.franklin.tv[.dev]) is Media & IPTV.
 */
private fun classifyApp(context: Context, app: InstalledApp): AppHubCategory {
    val pkg = app.packageName.lowercase(Locale.US)
    if (pkg == context.packageName.lowercase(Locale.US) || pkg.startsWith("com.franklin.tv")) {
        return AppHubCategory.MEDIA
    }
    if (MEDIA_PACKAGES.any { pkg.contains(it) }) return AppHubCategory.MEDIA
    if (STREAMING_PACKAGES.any { pkg.contains(it) }) return AppHubCategory.STREAMING
    if (MUSIC_PACKAGES.any { pkg.contains(it) }) return AppHubCategory.MUSIC
    val info = runCatching { context.packageManager.getApplicationInfo(app.packageName, 0) }.getOrNull()
    when (info?.category) {
        ApplicationInfo.CATEGORY_AUDIO -> return AppHubCategory.MUSIC
        ApplicationInfo.CATEGORY_VIDEO -> return AppHubCategory.STREAMING
    }
    val isSystem = info != null && (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
    return if (isSystem || pkg.contains("settings") || pkg.contains("vending")) {
        AppHubCategory.SYSTEM
    } else {
        AppHubCategory.STREAMING
    }
}

private fun readStorageSummary(): StorageSummary = runCatching {
    val stat = StatFs(Environment.getDataDirectory().path)
    val totalBytes = stat.totalBytes.coerceAtLeast(1L)
    val freeBytes = stat.availableBytes.coerceAtLeast(0L)
    val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
    val gb = 1024.0 * 1024.0 * 1024.0
    StorageSummary(
        usedGb = usedBytes / gb,
        totalGb = totalBytes / gb,
        freeGb = freeBytes / gb,
        usedFraction = (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    )
}.getOrDefault(StorageSummary(0.0, 1.0, 0.0, 0f))
