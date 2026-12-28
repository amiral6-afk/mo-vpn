package com.v2ray.ang.ui.compose

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Motion shared by every MO screen, tuned to feel like UIKit rather than Material: most of the
 * travel happens in the first third of the animation and the rest settles slowly, so screens glide
 * instead of snapping.
 *
 * The curves are the ones UIKit uses for navigation pushes, sheets and ambient motion; the
 * durations stay inside the 200-600ms range where a transition reads as smooth instead of slow.
 */
object MoMotion {

    /**
     * Master switch of every animation in the app. It is off by default, because a weak phone
     * stays smooth without them, and the theme settings let the user turn it back on. When it is
     * off the specs below collapse to [snap], so callers need no branch of their own.
     */
    @Volatile
    var enabled: Boolean = false

    /** Push/pop curve of `UINavigationController`: quick start, long soft landing. */
    val EaseOut: Easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    /** Symmetric curve for opacity and sheets: no overshoot, no hard stop. */
    val EaseInOut: Easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

    /** Very soft curve for repeating, ambient motion such as the breathing logo. */
    val EaseAmbient: Easing = CubicBezierEasing(0.37f, 0f, 0.63f, 1f)

    const val DURATION_FAST = 220
    const val DURATION_MEDIUM = 340
    const val DURATION_SLOW = 480
    const val DURATION_ENTER = 560

    /** Content entering the screen; paired with [slideOut] on the page that leaves. */
    fun <T> slide(): FiniteAnimationSpec<T> =
        if (enabled) tween(DURATION_MEDIUM, easing = EaseOut) else snap()

    /** Content leaving the screen: the page that leaves is always a little quicker than the one arriving. */
    fun <T> slideOut(): FiniteAnimationSpec<T> =
        if (enabled) tween(DURATION_FAST, easing = EaseOut) else snap()

    /** Opacity rides slightly ahead of the movement it accompanies. */
    fun <T> fade(): FiniteAnimationSpec<T> =
        if (enabled) tween(DURATION_MEDIUM, easing = EaseInOut) else snap()

    /** Slower fade for large surfaces that must not look like they flash in. */
    fun <T> fadeSlow(): FiniteAnimationSpec<T> =
        if (enabled) tween(DURATION_SLOW, easing = EaseInOut) else snap()

    /** Values that settle in place (scale, progress, color): a spring without visible bounce. */
    fun <T> settle(stiffness: Float = Spring.StiffnessMediumLow): AnimationSpec<T> =
        if (enabled) spring(dampingRatio = 0.9f, stiffness = stiffness) else snap()

    /**
     * Touch-down shrink of a tappable surface: fast in, softly back out, the way UIKit controls
     * respond under the finger.
     */
    fun <T> press(): AnimationSpec<T> =
        if (enabled) spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessHigh) else snap()

    /** How far a pressed control shrinks; big surfaces move less so they do not wobble. */
    const val PRESS_SCALE_CONTROL = 0.96f
    const val PRESS_SCALE_SURFACE = 0.985f
}

/**
 * UIKit-style press feedback: the node shrinks slightly while the finger is down and springs back on
 * release. Pass the same [interactionSource] the click/ripple uses so both stay in sync.
 */
@Composable
fun Modifier.moPressScale(
    interactionSource: MutableInteractionSource? = null,
    pressedScale: Float = MoMotion.PRESS_SCALE_CONTROL,
): Modifier {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        // No motion: the surface keeps its size, so a tap gives the ripple only.
        targetValue = if (pressed && MoMotion.enabled) pressedScale else 1f,
        animationSpec = MoMotion.press(),
        label = "mo-press-scale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
