package com.nuvio.tv.livetv.ui

import android.view.ViewConfiguration
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo

/**
 * OK pressed and let go -> [onTap]; OK held -> [onHold] once, and letting go afterwards does nothing.
 * Handled here instead of leaving it to combinedClickable, which on some remotes ran the press
 * before the hold (Recordings opened a recording before its menu came up).
 * The Menu button counts as a hold too.
 *
 * Implemented as a [Modifier.Node] (zero `Modifier.composed` subcomposition overhead).
 */
internal fun Modifier.okTapOrHold(onTap: () -> Unit, onHold: () -> Unit): Modifier =
    this then OkTapOrHoldElement(onTap, onHold)

private class OkTapOrHoldElement(
    val onTap: () -> Unit,
    val onHold: () -> Unit,
) : ModifierNodeElement<OkTapOrHoldNode>() {
    override fun create() = OkTapOrHoldNode(onTap, onHold)

    override fun update(node: OkTapOrHoldNode) {
        node.onTap = onTap
        node.onHold = onHold
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "okTapOrHold"
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is OkTapOrHoldElement && onTap === other.onTap && onHold === other.onHold)

    override fun hashCode(): Int = 31 * System.identityHashCode(onTap) + System.identityHashCode(onHold)
}

private class OkTapOrHoldNode(
    var onTap: () -> Unit,
    var onHold: () -> Unit,
) : Modifier.Node(), KeyInputModifierNode {
    private var okDownHere = false
    private var holdConsumed = false

    override fun onReset() {
        okDownHere = false
        holdConsumed = false
    }

    override fun onPreKeyEvent(event: KeyEvent): Boolean {
        if (event.key == Key.Menu) {
            if (event.type == KeyEventType.KeyDown) onHold()
            return true
        }
        if (event.key != Key.DirectionCenter && event.key != Key.Enter && event.key != Key.NumPadEnter) {
            return false
        }
        val native = event.nativeKeyEvent
        return when (event.type) {
            KeyEventType.KeyDown -> {
                if (native.repeatCount == 0) {
                    okDownHere = true
                    holdConsumed = false
                } else if (okDownHere && !holdConsumed && (native.repeatCount > 0 || native.isLongPress)) {
                    holdConsumed = true
                    onHold()
                }
                true
            }
            KeyEventType.KeyUp -> {
                val fresh = okDownHere && !holdConsumed
                okDownHere = false
                holdConsumed = false
                // Remotes that send no repeats while held: judge the hold by how long OK was down.
                if (fresh) {
                    if (native.eventTime - native.downTime >= ViewConfiguration.getLongPressTimeout()) {
                        onHold()
                    } else {
                        onTap()
                    }
                }
                true
            }
            else -> false
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean = false
}
