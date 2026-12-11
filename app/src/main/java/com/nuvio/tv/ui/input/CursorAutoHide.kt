package com.nuvio.tv.ui.input

import android.content.Context
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.ViewGroup
import android.widget.FrameLayout

/**
 * Hides the mouse arrow (the Jio remote's air mouse, or a real mouse) once you're back on the
 * D-pad: the remote stays connected as a mouse, so Android keeps the arrow on screen where it
 * was last left. A remote key or [IDLE_MS] without moving hides it; moving the mouse shows it.
 *
 * The app's ComposeView sits inside [Frame], which answers the pointer icon for the whole
 * window (an empty icon while hidden).
 */
object CursorAutoHide {
    private const val IDLE_MS = 6_000L
    @Volatile private var hidden = false
    private var frame: Frame? = null
    private val hideLater = Runnable { setHidden(true) }

    /** Puts the activity's content (the ComposeView) inside a [Frame]. Call after setContent. */
    fun install(activity: android.app.Activity) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val child = content.getChildAt(0) ?: return
        if (child is Frame) { frame = child; return }
        content.removeView(child)
        val f = Frame(activity)
        f.addView(child, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        content.addView(f, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame = f
    }

    /** A key from the remote or a keyboard (not a mouse button): hide the arrow. */
    fun onKey(event: KeyEvent) {
        if (event.action != KeyEvent.ACTION_DOWN || hidden) return
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) return
        setHidden(true)
    }

    /** Mouse movement: show the arrow, and hide it again after a while without moving. */
    fun onMotion(event: MotionEvent) {
        if (!event.isFromSource(InputDevice.SOURCE_MOUSE)) return
        val f = frame ?: return
        if (hidden) setHidden(false)
        f.removeCallbacks(hideLater)
        f.postDelayed(hideLater, IDLE_MS)
    }

    private fun setHidden(value: Boolean) {
        hidden = value
        val f = frame ?: return
        if (value) f.removeCallbacks(hideLater)
        // Setting the frame's own icon makes the window ask for the pointer icon again now
        // (not only at the next mouse movement), so the arrow disappears straight away.
        f.pointerIcon = if (value) PointerIcon.getSystemIcon(f.context, PointerIcon.TYPE_NULL) else null
    }

    class Frame(context: Context) : FrameLayout(context) {
        override fun onResolvePointerIcon(event: MotionEvent, pointerIndex: Int): PointerIcon? =
            if (hidden) PointerIcon.getSystemIcon(context, PointerIcon.TYPE_NULL)
            else super.onResolvePointerIcon(event, pointerIndex)

        override fun onDetachedFromWindow() {
            removeCallbacks(hideLater)
            super.onDetachedFromWindow()
        }
    }

}
