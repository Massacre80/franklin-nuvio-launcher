package com.nuvio.tv.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay

/** How long a requested removal may take before its focus request is dropped. */
private const val REMOVAL_FOCUS_TIMEOUT_MS = 8_000L

/** An item whose removal was asked for, and where it sat in its list. */
internal data class PendingRemovalFocus(val key: String, val index: Int)

/**
 * Where focus goes once [pending] has left [keys]: the item that took its place, or the new last
 * one. Null while the item is still listed, and when nothing is left.
 */
internal fun removalFocusTarget(pending: PendingRemovalFocus, keys: List<String>): Int? = when {
    pending.key in keys || keys.isEmpty() -> null
    else -> pending.index.coerceIn(keys.indices)
}

/**
 * Compose drops focus when the focused item leaves the list, and it then lands at the top of the
 * screen. Asking for the neighbour before the item is gone doesn't help: the item still holds that
 * place, takes the focus and loses it again. So this waits until the item has really left [keys].
 *
 * An item that stays (a show whose card moved on to its next episode keeps its key) keeps its own
 * focus, and the request expires, so a later unrelated change can't pull focus back.
 *
 * @param hold true while a dialog over the list still has the focus.
 */
@Composable
internal fun FocusNeighborAfterRemoval(
    pending: MutableState<PendingRemovalFocus?>,
    keys: List<String>,
    hold: Boolean = false,
    onEmpty: suspend () -> Unit = {},
    focusAt: suspend (Int) -> Unit
) {
    val request = pending.value ?: return
    val currentFocusAt by rememberUpdatedState(focusAt)
    val currentOnEmpty by rememberUpdatedState(onEmpty)
    LaunchedEffect(request, hold) {
        if (hold) return@LaunchedEffect
        delay(REMOVAL_FOCUS_TIMEOUT_MS)
        if (pending.value === request) pending.value = null
    }
    LaunchedEffect(request, keys, hold) {
        if (hold || request.key in keys) return@LaunchedEffect
        val target = removalFocusTarget(request, keys)
        if (target != null) currentFocusAt(target) else currentOnEmpty()
        if (pending.value === request) pending.value = null
    }
}
