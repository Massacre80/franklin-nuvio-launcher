package com.nuvio.tv.ui.components

import android.content.res.Resources
import androidx.compose.foundation.gestures.BringIntoViewSpec
import com.jio.franklin.ui.motion.FranklinScroll

object NuvioScrollDefaults {
    /**
     * Legacy name for the scroll-to-focus behaviour. It is the design system's one spec
     * ([FranklinScroll]: critically damped glide, focused item kept an edge margin in), the same
     * the theme provides as `LocalBringIntoViewSpec`; prefer reading that local.
     */
    val smoothScrollSpec: BringIntoViewSpec by lazy {
        FranklinScroll.bringIntoViewSpec(edgeMaxPx = 56f * Resources.getSystem().displayMetrics.density)
    }
}
