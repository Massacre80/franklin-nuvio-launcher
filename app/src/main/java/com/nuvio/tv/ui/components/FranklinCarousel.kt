package com.nuvio.tv.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.nuvio.tv.ui.theme.FranklinColors
import com.nuvio.tv.ui.theme.FranklinDimens
import com.nuvio.tv.ui.theme.FranklinMotion
import kotlinx.coroutines.delay

/**
 * Page state of a Franklin carousel. Unlike androidx.tv Carousel, it owns no focus: the host keeps
 * its focusable actions outside the paged content, so a page change never moves or rebuilds the
 * focused node. Paging wraps around in both directions.
 */
@Stable
class FranklinCarouselState(initialPage: Int = 0) {
    var pageCount by mutableIntStateOf(0)
        internal set

    private var rawPage by mutableIntStateOf(initialPage)

    /** Current page, always valid for [pageCount] (0 when empty). */
    val activePage: Int
        get() = if (pageCount == 0) 0 else rawPage.coerceIn(0, pageCount - 1)

    /** Moves to the next page; false when there is nothing to page to. */
    fun next(): Boolean = step(+1)

    /** Moves to the previous page; false when there is nothing to page to. */
    fun previous(): Boolean = step(-1)

    private fun step(delta: Int): Boolean {
        if (pageCount <= 1) return false
        rawPage = (activePage + delta + pageCount) % pageCount
        return true
    }

    companion object {
        val Saver: Saver<FranklinCarouselState, Int> = Saver(
            save = { it.activePage },
            restore = { FranklinCarouselState(it) }
        )
    }
}

@Composable
fun rememberFranklinCarouselState(): FranklinCarouselState =
    rememberSaveable(saver = FranklinCarouselState.Saver) { FranklinCarouselState() }

/**
 * Hero carousel container (Paper Home · 01 hero).
 *
 * - [background] and [content] are paged and crossfade on page change.
 * - [actions] and [indicator] are NOT paged: they stay composed across pages, which is what keeps
 *   D-pad focus steady. Wire the actions' edge callbacks to [FranklinCarouselState.next]/previous.
 * - Auto-advance restarts its timer on every page change, so it never flips right after a press;
 *   pass [autoAdvanceMillis] = null to pause it (e.g. while the hero is scrolled away).
 */
@Composable
fun FranklinHeroCarousel(
    state: FranklinCarouselState,
    pageCount: Int,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    autoAdvanceMillis: Long? = FranklinMotion.carouselAutoAdvanceMillis,
    background: @Composable (page: Int) -> Unit,
    content: @Composable (page: Int) -> Unit,
    actions: @Composable () -> Unit,
    indicator: @Composable () -> Unit = {
        if (pageCount > 1) FranklinPageIndicator(pageCount = pageCount, activePage = state.activePage)
    },
) {
    state.pageCount = pageCount
    val page = state.activePage

    LaunchedEffect(state, page, pageCount, autoAdvanceMillis) {
        if (autoAdvanceMillis != null && pageCount > 1) {
            delay(autoAdvanceMillis)
            state.next()
        }
    }

    Box(modifier = modifier) {
        Crossfade(
            targetState = page,
            animationSpec = tween(FranklinMotion.carouselCrossfadeMillis),
            label = "franklinCarouselBackground"
        ) { background(it) }

        Column(
            modifier = Modifier
                .matchParentSize()
                .padding(contentPadding),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Crossfade(
                targetState = page,
                animationSpec = tween(FranklinMotion.carouselCrossfadeMillis),
                label = "franklinCarouselContent"
            ) { content(it) }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                actions()
                indicator()
            }
        }
    }
}

/**
 * Carousel page indicator (Paper Home · 01): dots on a pill. The pill is the opaque surface colour
 * with a hairline edge so it reads the same over any artwork; only the dots change between pages.
 * Display-only, never focusable.
 */
@Composable
fun FranklinPageIndicator(
    pageCount: Int,
    activePage: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(FranklinColors.surface)
            .border(FranklinDimens.hairline, FranklinColors.outlineHairline, CircleShape)
            .padding(horizontal = FranklinDimens.indicatorPaddingH, vertical = FranklinDimens.indicatorPaddingV),
        horizontalArrangement = Arrangement.spacedBy(FranklinDimens.indicatorGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(pageCount) { i ->
            val active = i == activePage
            Box(
                modifier = Modifier
                    .size(
                        width = if (active) FranklinDimens.indicatorDotActiveWidth else FranklinDimens.indicatorDot,
                        height = FranklinDimens.indicatorDot
                    )
                    .clip(CircleShape)
                    .background(if (active) FranklinColors.primary else FranklinColors.indicatorInactive)
            )
        }
    }
}
