package com.nuvio.tv.ui.util

import android.os.SystemClock
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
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
import androidx.compose.ui.platform.LocalFocusManager

val LocalFastHorizontalNavigationEnabled = compositionLocalOf { false }

/**
 * Throttles D-pad key repeats to prevent HWUI overload and focus jank when a directional key is
 * held down. Implemented as a [Modifier.Node] (zero `Modifier.composed` subcomposition overhead).
 *
 * @param horizontalGateMs minimum interval between horizontal repeats
 * @param verticalGateMs   minimum interval between vertical repeats
 */
fun Modifier.dpadRepeatThrottle(
    horizontalGateMs: Long = 80L,
    verticalGateMs: Long = 112L
): Modifier = this then DpadThrottleElement(
    horizontalGateMs = horizontalGateMs,
    verticalGateMs = verticalGateMs,
)

private data class DpadThrottleElement(
    val horizontalGateMs: Long,
    val verticalGateMs: Long,
) : ModifierNodeElement<DpadThrottleNode>() {
    override fun create() = DpadThrottleNode(horizontalGateMs, verticalGateMs)

    override fun update(node: DpadThrottleNode) {
        node.horizontalGateMs = horizontalGateMs
        node.verticalGateMs = verticalGateMs
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "dpadRepeatThrottle"
        properties["horizontalGateMs"] = horizontalGateMs
        properties["verticalGateMs"] = verticalGateMs
    }
}

private class DpadThrottleNode(
    var horizontalGateMs: Long,
    var verticalGateMs: Long,
) : Modifier.Node(), KeyInputModifierNode, CompositionLocalConsumerModifierNode {

    private var lastRepeatTimeMs: Long = 0L

    override fun onReset() {
        lastRepeatTimeMs = 0L
    }

    override fun onPreKeyEvent(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown || event.nativeKeyEvent.repeatCount <= 0) {
            return false
        }
        val direction = when (event.key) {
            Key.DirectionDown -> FocusDirection.Down
            Key.DirectionUp -> FocusDirection.Up
            Key.DirectionLeft -> FocusDirection.Left
            Key.DirectionRight -> FocusDirection.Right
            else -> return false
        }
        val isVertical = direction == FocusDirection.Down || direction == FocusDirection.Up
        val gateMs = when {
            isVertical -> verticalGateMs
            currentValueOf(LocalFastHorizontalNavigationEnabled) -> 48L
            else -> horizontalGateMs
        }
        val now = SystemClock.uptimeMillis()
        if (now - lastRepeatTimeMs < gateMs) {
            return true
        }
        lastRepeatTimeMs = now
        currentValueOf(LocalFocusManager).moveFocus(direction)
        return true
    }

    override fun onKeyEvent(event: KeyEvent): Boolean = false
}
