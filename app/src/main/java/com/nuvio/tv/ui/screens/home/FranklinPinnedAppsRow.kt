package com.nuvio.tv.ui.screens.home

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.components.LocalFranklinSlideIndicator
import com.jio.franklin.ui.components.franklinSlideIndicatorHost
import com.jio.franklin.ui.components.rememberFranklinSlideIndicator
import com.jio.franklin.ui.motion.rememberFranklinHorizontalShelfSpec
import com.jio.franklin.ui.theme.FranklinLayout
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppTileVisual
import com.nuvio.tv.core.apps.InstalledApp
import com.nuvio.tv.core.apps.InstalledAppsViewModel
import com.nuvio.tv.ui.components.FranklinAppTile
import com.nuvio.tv.ui.components.FranklinAppTileDefaults
import com.nuvio.tv.ui.components.FranklinAppMenu
import com.nuvio.tv.ui.components.appMoveKeys
import com.nuvio.tv.ui.components.clampedStep
import com.nuvio.tv.ui.components.rememberAppMoveState

/**
 * Home's "Pinned Apps" row (Paper "Pinned app" tiles). Long-press an app: open it, unpin it from
 * Home, move it along the row (the D-pad carries it, OK drops it), rename it, change its icon,
 * uninstall it or open its system page.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun FranklinPinnedAppsRow(
    apps: List<InstalledApp>,
    viewModel: InstalledAppsViewModel,
    upTarget: FocusRequester,
) {
    val context = LocalContext.current
    var actionsFor by remember { mutableStateOf<InstalledApp?>(null) }
    val move = rememberAppMoveState()
    // Tiles half a screen either side stay composed, so stepping along the row composes nothing.
    val cacheWindow = remember { LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f) }
    val listState = rememberLazyListState()
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    fun requester(pkg: String) = requesters.getOrPut(pkg) { FocusRequester() }

    // After each step the carried app keeps the focus and stays on screen.
    val carriedIndex = apps.indexOfFirst { it.packageName == move.carrying }
    LaunchedEffect(move.carrying, carriedIndex) {
        val pkg = move.carrying ?: return@LaunchedEffect
        if (carriedIndex < 0) return@LaunchedEffect
        val visible = listState.layoutInfo.visibleItemsInfo
        if (visible.none { it.index == carriedIndex } ||
            carriedIndex == visible.first().index || carriedIndex == visible.last().index
        ) listState.animateScrollToItem((carriedIndex - 1).coerceAtLeast(0))
        repeat(6) {
            if (runCatching { requester(pkg).requestFocus() }.isSuccess) return@LaunchedEffect
            kotlinx.coroutines.delay(40)
        }
    }

    val horizontalPivotSpec = rememberFranklinHorizontalShelfSpec(FranklinLayout.ScreenMarginHorizontal)
    val pinnedIndicator = rememberFranklinSlideIndicator(
        selectedColor = Color.Transparent,
        focusScale = 1.045f,
    )
    CompositionLocalProvider(
        LocalBringIntoViewSpec provides horizontalPivotSpec,
        LocalFranklinSlideIndicator provides pinnedIndicator,
    ) {
    LazyRow(
        state = listState,
        cacheWindow = cacheWindow,
        modifier = Modifier
            .clipToBounds()
            .franklinSlideIndicatorHost(pinnedIndicator)
            .focusRestorer()
            .appMoveKeys(move) { delta ->
                val carried = apps.firstOrNull { it.packageName == move.carrying } ?: return@appMoveKeys
                val step = clampedStep(apps.indexOf(carried), delta, apps.lastIndex)
                if (step != 0) viewModel.move(carried, step)
            },
        contentPadding = PaddingValues(horizontal = FranklinLayout.ScreenMarginHorizontal, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(FranklinAppTileDefaults.Gap)
    ) {
        items(apps, key = { it.packageName }, contentType = { "app_tile" }) { app ->
            val visual by produceState<AppTileVisual?>(initialValue = null, app.packageName, app.iconKey) {
                value = viewModel.tileVisual(app)
            }
            // No animateItem(): the slide-indicator host draws each tile's fill and the focus
            // highlight from layout bounds; a layer-only item animation would leave them behind.
            androidx.compose.foundation.layout.Box {
                FranklinAppTile(
                    app = app,
                    visual = visual,
                    onClick = { if (move.carrying != null) move.drop() else viewModel.launch(app) },
                    onLongClick = { if (move.carrying == null) actionsFor = app },
                    moving = move.carrying == app.packageName,
                    modifier = Modifier
                        .focusRequester(requester(app.packageName))
                        .focusProperties { up = upTarget }
                        .width(FranklinAppTileDefaults.Width)
                )
                // The long-press menu opens right beside this tile.
                if (actionsFor?.packageName == app.packageName) FranklinAppMenu(
                    app = app,
                    canMove = apps.size > 1,
                    onDismiss = { actionsFor = null },
                    onOpen = { viewModel.launch(app) },
                    onMove = {
                        move.pickUp(app.packageName)
                        Toast.makeText(context, R.string.app_move_hint, Toast.LENGTH_SHORT).show()
                    },
                    onSetOnHome = { viewModel.setOnHome(app, it) },
                    onUninstall = { viewModel.uninstall(app) },
                    onRename = { viewModel.rename(app, it) },
                    onAppInfo = { viewModel.openAppInfo(app) },
                    iconChooser = viewModel.iconChooser(app)
                )
            }
        }
    }
    }

}
