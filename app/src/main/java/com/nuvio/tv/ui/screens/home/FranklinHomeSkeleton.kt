package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.components.FranklinButtonSize
import com.jio.franklin.ui.components.FranklinCarouselDefaults
import com.jio.franklin.ui.components.FranklinPosterAspect
import com.jio.franklin.ui.components.FranklinSkeletonBox
import com.jio.franklin.ui.components.FranklinSkeletonHost
import com.jio.franklin.ui.components.FranklinSkeletonTextLine
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.ui.components.FranklinAppTileDefaults

/**
 * Monochrome Graphite skeleton for [FranklinHomeDashboard], matching its exact hero, pinned-apps,
 * and first-row geometry so startup reveals content with zero layout jump and zero blank gray wait.
 *
 * Uses a single [FranklinSkeletonHost] pulse read strictly in the Draw phase (0 recompositions,
 * 0 relayouts, 0 gradient shader allocations per frame, 0% overhead once disposed).
 */
@Composable
fun FranklinHomeSkeleton(
    modifier: Modifier = Modifier,
    landscape: Boolean = false,
    showTopBarPlaceholder: Boolean = false,
) {
    val heroHeight = franklinHomeHeroHeight(LocalConfiguration.current.screenHeightDp)
    val tileWidth = if (landscape) FranklinLayout.LandscapeTileWidth else FranklinLayout.PosterTileWidth
    val tileAspect = if (landscape) FranklinPosterAspect.Landscape else FranklinPosterAspect.Portrait
    val tileCount = if (landscape) FranklinLayout.LandscapeColumns else FranklinLayout.PosterColumns
    val appTileShape = RoundedCornerShape(FranklinAppTileDefaults.Radius)

    FranklinSkeletonHost {
        Box(
            modifier = modifier
                .fillMaxSize()
                .clipToBounds()
                .background(FranklinTheme.colors.surface)
        ) {
            // Unbounded vertical height mirrors FranklinHomeDashboard's LazyColumn so the third
            // (peeking) poster row measures at its full aspect-ratio height and clips cleanly at
            // the bottom edge instead of overflowing upward into the Pinned Apps row.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(align = Alignment.Top, unbounded = true),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Hero section (matches FranklinHeroCarousel bottom-anchored content + dots)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(heroHeight)
                        .padding(
                            start = FranklinLayout.ScreenMarginHorizontal,
                            end = FranklinLayout.ScreenMarginHorizontal,
                            top = FranklinLayout.ContentTop,
                            bottom = FranklinCarouselDefaults.ContentBottomPadding
                        )
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(FranklinCarouselDefaults.ContentSpacing)
                        ) {
                            // Metadata chips row (Series / PG-13 / runtime)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FranklinSkeletonTextLine(width = 48.dp, height = 18.dp, shape = ChipSkeletonShape)
                                FranklinSkeletonTextLine(width = 38.dp, height = 18.dp, shape = ChipSkeletonShape)
                                FranklinSkeletonTextLine(width = 96.dp, height = 12.dp)
                            }
                            // Hero title
                            FranklinSkeletonTextLine(
                                width = 270.dp,
                                height = 28.dp,
                                shape = TitleSkeletonShape,
                                baseColor = FranklinTheme.colors.surfaceContainer,
                            )
                            // Two-line synopsis
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                FranklinSkeletonTextLine(width = 370.dp, height = 11.dp)
                                FranklinSkeletonTextLine(width = 250.dp, height = 11.dp)
                            }
                            // Connected action button group
                            FranklinSkeletonBox(
                                modifier = Modifier
                                    .width(276.dp)
                                    .height(FranklinButtonSize.Compact.height),
                                shape = CircleShape,
                                baseColor = FranklinTheme.colors.surfaceContainer,
                            )
                        }
                        // Page indicator pill
                        FranklinSkeletonBox(
                            modifier = Modifier
                                .width(52.dp)
                                .height(16.dp),
                            shape = CircleShape,
                        )
                    }
                }

                // 2. Pinned Apps row (matches FranklinPinnedAppsRow 5 × 62dp Graphite tiles)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = FranklinLayout.ScreenMarginHorizontal),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FranklinSkeletonTextLine(width = 92.dp, height = 13.dp)
                        FranklinSkeletonTextLine(width = 48.dp, height = 10.dp)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = FranklinLayout.ScreenMarginHorizontal),
                        horizontalArrangement = Arrangement.spacedBy(FranklinAppTileDefaults.Gap)
                    ) {
                        repeat(FranklinAppTileDefaults.Columns) {
                            FranklinSkeletonBox(
                                modifier = Modifier
                                    .width(FranklinAppTileDefaults.Width)
                                    .height(FranklinAppTileDefaults.Height),
                                shape = appTileShape,
                            )
                        }
                    }
                }

                // 3. First content row peeking above the bottom edge
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FranklinSkeletonTextLine(
                        width = 136.dp,
                        height = 13.dp,
                        modifier = Modifier.padding(horizontal = FranklinLayout.ScreenMarginHorizontal)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = FranklinLayout.ScreenMarginHorizontal),
                        horizontalArrangement = Arrangement.spacedBy(FranklinLayout.TileGap)
                    ) {
                        repeat(tileCount) {
                            FranklinSkeletonBox(
                                modifier = Modifier
                                    .width(tileWidth)
                                    .aspectRatio(tileAspect),
                                shape = FranklinShapes.MediaCard,
                            )
                        }
                    }
                }
            }

            // Optional top bar placeholder when rendered before LauncherScaffold mounts
            if (showTopBarPlaceholder) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(
                            start = FranklinLayout.ScreenMarginHorizontal,
                            end = FranklinLayout.ScreenMarginHorizontal,
                            top = FranklinLayout.ScreenMarginTop
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FranklinSkeletonBox(
                        modifier = Modifier
                            .width(260.dp)
                            .height(FranklinLayout.TopBarHeight),
                        shape = CircleShape,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FranklinSkeletonBox(
                            modifier = Modifier.size(FranklinLayout.TopBarHeight),
                            shape = CircleShape,
                        )
                        FranklinSkeletonBox(
                            modifier = Modifier.size(FranklinLayout.TopBarHeight),
                            shape = CircleShape,
                        )
                    }
                }
            }
        }
    }
}

private val ChipSkeletonShape = RoundedCornerShape(4.dp)
private val TitleSkeletonShape = RoundedCornerShape(8.dp)
