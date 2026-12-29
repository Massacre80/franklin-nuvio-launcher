package com.nuvio.tv.screensaver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.KeyEvent
import android.view.MotionEvent
import android.service.dreams.DreamService
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * The launcher's screensaver: artwork from what you follow and watch (or Nuvio's popular titles),
 * with the clock between the background and the subject (design 01 Depth), Cinematic when the art
 * has no usable cut-out, and the Scoreboard while a followed game is live (design 08).
 *
 * Compose needs a LifecycleOwner and a SavedStateRegistryOwner on the window's decor view; a
 * DreamService is neither, so it provides both itself: created in [onCreate], started/resumed while
 * dreaming, stopped in [onDreamingStopped], destroyed in [onDestroy].
 */
class ArtDreamService : DreamService(), LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    private var controller: ScreensaverController? = null
    private var composeView: ComposeView? = null
    private var tickRegistered = false

    private val tick = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            controller?.tick()
        }
    }

    override fun onCreate() {
        super.onCreate()
        savedState.performAttach()
        savedState.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Interactive only so D-pad Right can show the next artwork; every other key, touch or
        // mouse movement still wakes the TV (dispatch* below).
        isInteractive = true
        isFullscreen = true
        isScreenBright = true
        waking = false
        val c = ScreensaverController(this, lifecycleScope).also { controller = it }
        val view = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent { ScreensaverScreen(c) }
        }
        composeView = view
        setContentView(view)
        window?.let { w ->
            // The art covers the screen; no window background drawn underneath it.
            w.setBackgroundDrawable(null)
            w.decorView.setViewTreeLifecycleOwner(this)
            w.decorView.setViewTreeSavedStateRegistryOwner(this)
        }
    }

    private var waking = false

    /**
     * Waking: the art fades away over the app underneath (the system makes the dream see-through
     * for exactly this and allows about five seconds), then the dream ends. Without this it was a
     * hard cut.
     */
    override fun onWakeUp() {
        val c = controller
        val view = composeView
        if (waking || c == null || view == null) {
            if (!waking) finish()
            return
        }
        waking = true
        c.fadeOut()
        view.postDelayed({ finish() }, ScreensaverController.WAKE_FADE_MS + 40L)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (event.action == KeyEvent.ACTION_UP) controller?.skip()
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN) wakeUp()
        return true
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        wakeUp()
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        wakeUp()
        return true
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        registerReceiver(tick, IntentFilter(Intent.ACTION_TIME_TICK).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }, RECEIVER_NOT_EXPORTED)
        tickRegistered = true
        controller?.start()
    }

    override fun onDreamingStopped() {
        if (tickRegistered) {
            runCatching { unregisterReceiver(tick) }
            tickRegistered = false
        }
        controller?.stop()
        registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        composeView?.disposeComposition()
        composeView = null
        controller?.release()
        controller = null
        super.onDetachedFromWindow()
    }

    override fun onDestroy() {
        if (registry.currentState.isAtLeast(Lifecycle.State.CREATED)) {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
        super.onDestroy()
    }
}
