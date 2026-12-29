package com.nuvio.tv.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import com.jio.franklin.ui.motion.FranklinMotion

@Immutable
data class NuvioMotionDurations(
    val instant: Int,
    val quick: Int,
    val fast: Int,
    val medium: Int,
    val slow: Int,
    val overlay: Int,
    val sidebarLabelIn: Int,
    val sidebarLabelOut: Int,
    val sidebarPanelIn: Int,
    val sidebarPanelOut: Int,
    val sidebarBloomOut: Int,
    val sidebarEnter: Int,
    val sidebarExit: Int,
    val hero: Int,
    val shimmer: Int
)

@Immutable
data class NuvioMotionEasings(
    val standard: Easing,
    val emphasized: Easing,
    val decelerate: Easing,
    val accelerate: Easing
)

@Immutable
data class NuvioMotionTokens(
    val durations: NuvioMotionDurations,
    val easings: NuvioMotionEasings,
    val focusScale: Float,
    val selectedScale: Float,
    val pressedScale: Float,
    val reducedMotionScale: Float
)

@Immutable
data class NuvioFocusTokens(
    val scale: Float,
    val subtleScale: Float,
    val pressedScale: Float,
    val disabledScale: Float,
    val scrollViewportTarget: Float,
    val longPressInitialDelayMillis: Long,
    val longPressRepeatMillis: Long
)

/**
 * Legacy launcher motion facade bridged onto [FranklinMotion] so every remaining screen still
 * referencing [NuvioMotion] shares the exact same crisp TV durations and front-loaded curves.
 */
object NuvioMotion {
    val tokens = NuvioMotionTokens(
        durations = NuvioMotionDurations(
            instant = 0,
            quick = FranklinMotion.Duration.ExitFast,
            fast = FranklinMotion.Duration.Instant,
            medium = FranklinMotion.Duration.Quick,
            slow = FranklinMotion.Duration.Base,
            overlay = FranklinMotion.Duration.Quick,
            sidebarLabelIn = FranklinMotion.Duration.ExitFast,
            sidebarLabelOut = FranklinMotion.Duration.ExitFast,
            sidebarPanelIn = FranklinMotion.Duration.Base,
            sidebarPanelOut = FranklinMotion.Duration.Instant,
            sidebarBloomOut = FranklinMotion.Duration.Instant,
            sidebarEnter = FranklinMotion.Duration.Base,
            sidebarExit = FranklinMotion.Duration.ExitFast,
            hero = FranklinMotion.Duration.Slow,
            shimmer = 1200
        ),
        easings = NuvioMotionEasings(
            standard = FranklinMotion.Ease.Standard,
            emphasized = FranklinMotion.Ease.Snappy,
            decelerate = FranklinMotion.Ease.Entrance,
            accelerate = CubicBezierEasing(0.4f, 0f, 1f, 1f)
        ),
        focusScale = 1.04f,
        selectedScale = 1.02f,
        pressedScale = 0.96f,
        reducedMotionScale = 1f
    )

    fun <T> quickTween(): TweenSpec<T> = tween(tokens.durations.quick, easing = tokens.easings.emphasized)

    fun <T> focusTween(): TweenSpec<T> = tween(tokens.durations.fast, easing = tokens.easings.emphasized)

    fun <T> mediumTween(): TweenSpec<T> = tween(tokens.durations.medium, easing = tokens.easings.standard)

    fun <T> slowTween(): TweenSpec<T> = tween(tokens.durations.slow, easing = tokens.easings.decelerate)

    fun <T> focusSpring(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium
    )
}

object NuvioFocus {
    val tokens = NuvioFocusTokens(
        scale = 1.02f,
        subtleScale = 1.01f,
        pressedScale = 0.98f,
        disabledScale = 1f,
        scrollViewportTarget = 0.42f,
        longPressInitialDelayMillis = 360L,
        longPressRepeatMillis = 72L
    )
}
