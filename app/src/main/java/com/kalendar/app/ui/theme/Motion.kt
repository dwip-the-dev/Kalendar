package com.kalendar.app.ui.theme

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.abs

/**
 * Shared motion tokens for Kalendar.
 *
 * Everything is tuned for 120 Hz displays: short durations, spring physics and
 * render-thread friendly transforms. Whenever a value is only used by
 * [graphicsLayer] it is read from a lambda so animation frames never trigger
 * recomposition or layout — only a GPU layer update.
 */
object Motion {

    /** One 120 Hz frame in milliseconds (~8.33 ms). */
    const val FRAME_MS_120 = 1000f / 120f

    /** Small, immediate state feedback (press, toggles). */
    val pressSpring = spring<Float>(
        dampingRatio = 0.9f,
        stiffness = 1600f,
        visibilityThreshold = 0.001f
    )

    /** Standard settle motion for cards and sheets. */
    val settleSpring = spring<Float>(
        dampingRatio = 0.85f,
        stiffness = 620f,
        visibilityThreshold = 0.001f
    )

    /** Playful, slightly overshooting motion for accents. */
    val bouncySpring = spring<Float>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    val quickTween = tween<Float>(durationMillis = 150, easing = FastOutLinearInEasing)
    val standardTween = tween<Float>(durationMillis = 240, easing = FastOutSlowInEasing)
    val entranceTween = tween<Float>(durationMillis = 280, easing = FastOutSlowInEasing)
}

/**
 * Subtle depth effect for pager pages: the further a page is from the snap
 * position, the smaller and more transparent it becomes.
 *
 * [offset] is evaluated inside the [graphicsLayer] block, so the transform is
 * applied on the render thread and does **not** cause recomposition during a
 * 120 Hz fling.
 */
fun Modifier.pagerDepth(
    offset: () -> Float,
    maxScaleReduction: Float = 0.07f,
    minAlpha: Float = 0.6f
): Modifier = graphicsLayer {
    val distance = abs(offset()).coerceIn(0f, 1f)
    val scale = 1f - maxScaleReduction * distance
    scaleX = scale
    scaleY = scale
    alpha = 1f - (1f - minAlpha) * distance
}