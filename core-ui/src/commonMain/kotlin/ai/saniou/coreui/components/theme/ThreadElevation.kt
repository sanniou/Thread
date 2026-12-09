package ai.saniou.coreui.components.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The four elevation levels from spec §2.7. */
enum class ThreadElevationLevel { E0, E1, E2, E3 }

/**
 * A translucent drop shadow. [shadow] color (ambient alpha included) comes from
 * [ThreadColors.shadow]; Compose approximates CSS `offsetY blur` with a blur
 * elevation equal to `blur / 2`.
 */
@Immutable
data class ThreadShadow(
    val offsetY: Dp,
    val blur: Dp,
)

/**
 * Elevation tokens: `e0` flat, `e1` popover/menu, `e2` sheet/dialog/palette,
 * `e3` scrim-only (media viewer, full-screen composer).
 *
 * On AMOLED [shadowsEnabled] is false; `e1`/`e2` swap the shadow for a 1dp
 * [ThreadColors.lineStrong] outline, exactly as the spec requires.
 */
@Immutable
data class ThreadElevation(
    val shadowsEnabled: Boolean = true,
    val e0: ThreadShadow = ThreadShadow(offsetY = 0.dp, blur = 0.dp),
    val e1: ThreadShadow = ThreadShadow(offsetY = 2.dp, blur = 8.dp),
    val e2: ThreadShadow = ThreadShadow(offsetY = 12.dp, blur = 32.dp),
    val e3IsScrimOnly: Boolean = true,
) {
    fun shadowFor(level: ThreadElevationLevel): ThreadShadow = when (level) {
        ThreadElevationLevel.E0 -> e0
        ThreadElevationLevel.E1 -> e1
        ThreadElevationLevel.E2 -> e2
        ThreadElevationLevel.E3 -> e0
    }

    /** True when an overlay must draw a 1dp outline instead of a shadow. */
    fun usesOutline(level: ThreadElevationLevel): Boolean =
        !shadowsEnabled && (level == ThreadElevationLevel.E1 || level == ThreadElevationLevel.E2)

    companion object {
        val Paper: ThreadElevation = ThreadElevation()
        val Graphite: ThreadElevation = ThreadElevation()
        val Amoled: ThreadElevation = ThreadElevation(shadowsEnabled = false)
    }
}

/** Provides the active elevation scale; installed exactly once by [ThreadTheme]. */
val LocalThreadElevation = staticCompositionLocalOf { ThreadElevation.Paper }
