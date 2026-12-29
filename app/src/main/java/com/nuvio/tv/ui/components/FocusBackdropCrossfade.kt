package com.nuvio.tv.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

/** Timing of a backdrop that follows the focused card (the Google TV launcher's values). */
object FocusBackdropMotion {
    /** The backdrop changes only once the focus has rested this long (key presses stopped). */
    const val SettleMillis: Long = 750L

    /** The new picture's fade-in over the old one. */
    const val FadeMillis: Int = 750

    /** cubic-bezier(0.2, 0.1, 0, 1). */
    val FadeEasing: Easing = CubicBezierEasing(0.2f, 0.1f, 0f, 1f)
}

/**
 * A large background picture that follows the focused card.
 *
 * - [target] is what the focus currently asks for (an image URL or request). It is taken up only
 *   after it has stayed the same for [settleMillis], so stepping through cards loads and draws
 *   nothing. The first picture is taken at once.
 * - The new picture is composed on top of the old one, invisible, and fades in over
 *   [FocusBackdropMotion.FadeMillis] once it reports it is ready ([content]'s `onReady`: call it
 *   from the image's onSuccess and onError). The old picture stays fully drawn underneath until
 *   the fade ends and is dropped then, so the screen never dips to the background between two
 *   pictures and at most two are alive.
 * - A null [target] fades the current picture out.
 *
 * The fade is a layer alpha read in the draw phase: no recomposition while it runs. If the
 * pictures are meant to be translucent, put that alpha on [modifier] (one layer around both),
 * not on the pictures, or the pair would be brighter mid-fade than either alone.
 */
@Composable
fun <T : Any> FocusBackdropCrossfade(
    target: T?,
    modifier: Modifier = Modifier,
    settleMillis: Long = FocusBackdropMotion.SettleMillis,
    content: @Composable (item: T, onReady: () -> Unit) -> Unit,
) {
    val latestTarget by rememberUpdatedState(target)
    // What the focus has rested on (the first target at once).
    var settled by remember { mutableStateOf(target) }
    // The picture fully drawn, and the one fading in over it (null between changes).
    var shown by remember { mutableStateOf<T?>(null) }
    var incoming by remember { mutableStateOf<T?>(null) }
    var incomingReady by remember { mutableStateOf(false) }
    val incomingAlpha = remember { Animatable(0f) }
    val shownAlpha = remember { Animatable(1f) }

    LaunchedEffect(settleMillis) {
        snapshotFlow { latestTarget }.collectLatest { wanted ->
            delay(settleMillis)
            settled = wanted
        }
    }
    LaunchedEffect(Unit) {
        val fade = tween<Float>(FocusBackdropMotion.FadeMillis, easing = FocusBackdropMotion.FadeEasing)
        // One change at a time: a fade that has started always finishes, and a target that
        // settles meanwhile is taken up after it (snapshotFlow hands over only the latest).
        snapshotFlow { settled }.collect { wanted ->
            if (wanted == shown) return@collect
            if (wanted == null) {
                shownAlpha.animateTo(0f, fade)
                shown = null
                shownAlpha.snapTo(1f)
                return@collect
            }
            incomingReady = false
            incoming = wanted
            // Still invisible while it loads; give it up if the focus settles elsewhere first.
            snapshotFlow { incomingReady || settled != wanted }.first { it }
            if (!incomingReady) {
                incoming = null
                return@collect
            }
            incomingAlpha.animateTo(1f, fade)
            shown = wanted
            incoming = null
            incomingAlpha.snapTo(0f)
        }
    }

    Box(modifier) {
        val below = shown
        val above = incoming.takeIf { it != below }
        // One keyed call site for both slots: when the incoming picture becomes the shown one,
        // its composition (and its loaded image) is kept; only the old picture is removed.
        listOfNotNull(below, above).forEach { item ->
            key(item) {
                Box(
                    Modifier
                        .fillMaxSize()
                        // Read in the draw phase: a running fade recomposes nothing.
                        .graphicsLayer { alpha = if (incoming == item) incomingAlpha.value else shownAlpha.value }
                ) {
                    content(item) { if (incoming == item) incomingReady = true }
                }
            }
        }
    }
}
