package ai.saniou.coreui.v2.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The four elevation levels from spec §2.7. */
enum class ThreadElevationLevelV2 { E0, E1, E2, E3 }

/**
 * A translucent drop shadow. [shadow] color (ambient alpha included) comes from
 * [ThreadColorsV2.shadow]; Compose approximates CSS `offsetY blur` with a blur
 * elevation equal to `blur / 2`.
 */
@Immutable
data class ThreadShadowV2(
    val offsetY: Dp,
    val blur: Dp,
)

/**
 * Elevation tokens: `e0` flat, `e1` popover/menu, `e2` sheet/dialog/palette,
 * `e3` scrim-only (media viewer, full-screen composer).
 *
 * On AMOLED [shadowsEnabled] is false; `e1`/`e2` swap the shadow for a 1dp
 * [ThreadColorsV2.lineStrong] outline, exactly as the spec requires.
 */
@Immutable
data class ThreadElevationV2(
    val shadowsEnabled: Boolean = true,
    val e0: ThreadShadowV2 = ThreadShadowV2(offsetY = 0.dp, blur = 0.dp),
    val e1: ThreadShadowV2 = ThreadShadowV2(offsetY = 2.dp, blur = 8.dp),
    val e2: ThreadShadowV2 = ThreadShadowV2(offsetY = 12.dp, blur = 32.dp),
    val e3IsScrimOnly: Boolean = true,
) {
    fun shadowFor(level: ThreadElevationLevelV2): ThreadShadowV2 = when (level) {
        ThreadElevationLevelV2.E0 -> e0
        ThreadElevationLevelV2.E1 -> e1
        ThreadElevationLevelV2.E2 -> e2
        ThreadElevationLevelV2.E3 -> e0
    }

    /** True when an overlay must draw a 1dp outline instead of a shadow. */
    fun usesOutline(level: ThreadElevationLevelV2): Boolean =
        !shadowsEnabled && (level == ThreadElevationLevelV2.E1 || level == ThreadElevationLevelV2.E2)

    companion object {
        val Paper: ThreadElevationV2 = ThreadElevationV2()
        val Graphite: ThreadElevationV2 = ThreadElevationV2()
        val Amoled: ThreadElevationV2 = ThreadElevationV2(shadowsEnabled = false)
    }
}

/** Provides the active elevation scale; installed exactly once by [ThreadThemeV2]. */
val LocalThreadElevationV2 = staticCompositionLocalOf { ThreadElevationV2.Paper }
