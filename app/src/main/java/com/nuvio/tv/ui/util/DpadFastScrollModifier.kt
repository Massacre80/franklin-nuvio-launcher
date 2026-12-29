package com.nuvio.tv.ui.util

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DEFAULT_VERTICAL_VELOCITY_DP_PER_SEC = 3200f
private const val DEFAULT_END_TIMEOUT_MS = 160L
private const val DEFAULT_MAX_FRAME_DT_SEC = 0.048f

private enum class FastScrollMode { None, Vertical }

/**
 * Adds Modern-home fast-scroll behaviour to any scrollable container, implemented as a
 * [Modifier.Node] (zero `Modifier.composed` subcomposition overhead, automatic coroutine teardown
 * on detach).
 */
fun Modifier.dpadVerticalFastScroll(
    scrollableState: ScrollableState,
    resolveVerticalLanding: (sign: Int) -> String?,
    onFastScrollingChanged: (Boolean) -> Unit = {},
    shouldHaltForward: () -> Boolean = { false },
    horizontalGateMs: Long = 80L,
    verticalVelocityDpPerSec: Float = DEFAULT_VERTICAL_VELOCITY_DP_PER_SEC,
    endTimeoutMs: Long = DEFAULT_END_TIMEOUT_MS,
    maxFrameDtSec: Float = DEFAULT_MAX_FRAME_DT_SEC,
    throttleHorizontalRepeats: Boolean = true,
): Modifier {
    val fastScroll = this then DpadFastScrollElement(
        scrollableState = scrollableState,
        resolveVerticalLanding = resolveVerticalLanding,
        onFastScrollingChanged = onFastScrollingChanged,
        shouldHaltForward = shouldHaltForward,
        verticalVelocityDpPerSec = verticalVelocityDpPerSec,
        endTimeoutMs = endTimeoutMs,
        maxFrameDtSec = maxFrameDtSec,
    )
    return if (throttleHorizontalRepeats) {
        fastScroll.dpadRepeatThrottle(
            horizontalGateMs = horizontalGateMs,
            verticalGateMs = Long.MAX_VALUE,
        )
    } else {
        fastScroll
    }
}

private data class DpadFastScrollElement(
    val scrollableState: ScrollableState,
    val resolveVerticalLanding: (sign: Int) -> String?,
    val onFastScrollingChanged: (Boolean) -> Unit,
    val shouldHaltForward: () -> Boolean,
    val verticalVelocityDpPerSec: Float,
    val endTimeoutMs: Long,
    val maxFrameDtSec: Float,
) : ModifierNodeElement<DpadFastScrollNode>() {
    override fun create() = DpadFastScrollNode(
        scrollableState = scrollableState,
        resolveVerticalLanding = resolveVerticalLanding,
        onFastScrollingChanged = onFastScrollingChanged,
        shouldHaltForward = shouldHaltForward,
        verticalVelocityDpPerSec = verticalVelocityDpPerSec,
        endTimeoutMs = endTimeoutMs,
        maxFrameDtSec = maxFrameDtSec,
    )

    override fun update(node: DpadFastScrollNode) {
        node.scrollableState = scrollableState
        node.resolveVerticalLanding = resolveVerticalLanding
        node.onFastScrollingChanged = onFastScrollingChanged
        node.shouldHaltForward = shouldHaltForward
        node.verticalVelocityDpPerSec = verticalVelocityDpPerSec
        node.endTimeoutMs = endTimeoutMs
        node.maxFrameDtSec = maxFrameDtSec
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "dpadVerticalFastScroll"
        properties["verticalVelocityDpPerSec"] = verticalVelocityDpPerSec
        properties["endTimeoutMs"] = endTimeoutMs
    }
}

private class DpadFastScrollNode(
    var scrollableState: ScrollableState,
    var resolveVerticalLanding: (sign: Int) -> String?,
    var onFastScrollingChanged: (Boolean) -> Unit,
    var shouldHaltForward: () -> Boolean,
    var verticalVelocityDpPerSec: Float,
    var endTimeoutMs: Long,
    var maxFrameDtSec: Float,
) : Modifier.Node(), KeyInputModifierNode, CompositionLocalConsumerModifierNode {

    private var scrollJob: Job? = null
    private var endTimerJob: Job? = null
    private var mode: FastScrollMode = FastScrollMode.None
    private var direction: Int = 0
    private var isActive: Boolean = false

    override fun onDetach() {
        cancelJobs()
        if (isActive) {
            isActive = false
            onFastScrollingChanged(false)
        }
        mode = FastScrollMode.None
        direction = 0
    }

    override fun onReset() {
        cancelJobs()
        mode = FastScrollMode.None
        direction = 0
        isActive = false
    }

    private fun cancelJobs() {
        scrollJob?.cancel()
        scrollJob = null
        endTimerJob?.cancel()
        endTimerJob = null
    }

    private fun setActive(value: Boolean) {
        if (isActive != value) {
            isActive = value
            onFastScrollingChanged(value)
        }
    }

    private fun endFastScroll() {
        val prevMode = mode
        val prevDirection = direction
        mode = FastScrollMode.None
        direction = 0
        cancelJobs()
        setActive(false)
        if (prevMode == FastScrollMode.Vertical) {
            resolveVerticalLanding(if (prevDirection == 0) 1 else prevDirection)
        }
    }

    override fun onPreKeyEvent(event: KeyEvent): Boolean {
        val key = event.key
        val isHoriz = key == Key.DirectionLeft || key == Key.DirectionRight
        val isVert = key == Key.DirectionUp || key == Key.DirectionDown
        if (!isHoriz && !isVert) return false

        if (event.type == KeyEventType.KeyUp) {
            if (mode != FastScrollMode.None) endFastScroll()
            return false
        }
        if (event.type != KeyEventType.KeyDown) return false
        if (event.nativeKeyEvent.repeatCount == 0) return false

        if (isHoriz) {
            if (mode != FastScrollMode.None) endFastScroll()
            return false
        }

        val sign = if (key == Key.DirectionUp) -1 else 1
        val needsStart = mode != FastScrollMode.Vertical ||
            direction != sign ||
            scrollJob?.isActive != true

        if (needsStart) {
            scrollJob?.cancel()
            scrollJob = null

            val atScrollEdge = (sign > 0 && !scrollableState.canScrollForward) ||
                (sign < 0 && !scrollableState.canScrollBackward)
            val halted = sign > 0 && shouldHaltForward()
            if (atScrollEdge || halted) {
                if (mode != FastScrollMode.None) endFastScroll()
                return true
            }

            mode = FastScrollMode.Vertical
            direction = sign
            setActive(true)

            val density = currentValueOf(LocalDensity)
            val velocityPxPerSec = with(density) { verticalVelocityDpPerSec.dp.toPx() }

            scrollJob = coroutineScope.launch {
                try {
                    scrollableState.scroll {
                        var lastFrame = withFrameNanos { it }
                        while (true) {
                            val now = withFrameNanos { it }
                            val dtSec = ((now - lastFrame) / 1_000_000_000f)
                                .coerceAtMost(maxFrameDtSec)
                            lastFrame = now

                            if (sign > 0 && shouldHaltForward()) break

                            val delta = sign * velocityPxPerSec * dtSec
                            val consumed = scrollBy(delta)
                            if (consumed == 0f && delta != 0f) break
                        }
                    }
                    endFastScroll()
                } catch (_: CancellationException) {
                    // expected on release / axis change / detach
                }
            }
        }

        endTimerJob?.cancel()
        endTimerJob = coroutineScope.launch {
            delay(endTimeoutMs)
            endFastScroll()
        }
        return true
    }

    override fun onKeyEvent(event: KeyEvent): Boolean = false
}
