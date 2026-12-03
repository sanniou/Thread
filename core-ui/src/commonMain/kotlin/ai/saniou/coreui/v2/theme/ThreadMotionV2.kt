package ai.saniou.coreui.v2.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Motion tokens (spec §2.8), including the reduced-motion contract.
 *
 * Under [reducedMotion] every duration collapses to at most [fadeMs] (120ms),
 * the shimmer becomes a static fill, pane slides become fades and drag settle
 * has no spring. Components must use [durationMs] / [tweenSpec] / [springSpec]
 * instead of constructing their own specs.
 */
@Immutable
data class ThreadMotionV2(
    val reducedMotion: Boolean = false,
    val pressMs: Int = 90,
    val fadeMs: Int = 120,
    val popMs: Int = 160,
    val paneMs: Int = 220,
    val routeMs: Int = 280,
    val skeletonMs: Int = 1200,
    val standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f),
    val decelerate: Easing = CubicBezierEasing(0f, 0f, 0f, 1f),
    val accelerate: Easing = CubicBezierEasing(0.3f, 0f, 1f, 1f),
    val springStiffness: Float = 900f,
    val springDamping: Float = 0.9f,
) {
    /** Effective duration: reduced motion clamps everything to a short crossfade. */
    fun durationMs(preferredMs: Int): Int =
        if (reducedMotion) minOf(preferredMs, fadeMs) else preferredMs

    fun <T> tweenSpec(
        preferredMs: Int,
        easing: Easing = standard,
    ): TweenSpec<T> = tween(
        durationMillis = durationMs(preferredMs),
        easing = if (reducedMotion) LinearEasing else easing,
    )

    fun springSpec(): androidx.compose.animation.core.FiniteAnimationSpec<Float> =
        if (reducedMotion) snap() else spring(dampingRatio = springDamping, stiffness = springStiffness)

    /** Skeleton shimmer runs only when motion is allowed and the palette permits gradients. */
    fun shimmerEnabled(colors: ThreadColorsV2): Boolean =
        !reducedMotion && colors.shimmerEnabled

    companion object {
        val Default: ThreadMotionV2 = ThreadMotionV2()
        val Reduced: ThreadMotionV2 = ThreadMotionV2(reducedMotion = true)
    }
}

/**
 * The one motion provider. A finite spec factory is exposed so components never
 * need to branch on reduced motion themselves.
 */
fun <T> ThreadMotionV2.specFor(
    preferredMs: Int,
    easing: Easing = standard,
): FiniteAnimationSpec<T> = tweenSpec(preferredMs, easing)

/** Provides the active motion tokens; installed exactly once by [ThreadThemeV2]. */
val LocalThreadMotionV2 = staticCompositionLocalOf { ThreadMotionV2.Default }
