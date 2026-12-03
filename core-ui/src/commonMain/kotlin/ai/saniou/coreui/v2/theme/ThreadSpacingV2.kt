package ai.saniou.coreui.v2.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The three density presets from spec §2.10.
 *
 * A density moves row heights, paddings and media sizes together. Row heights
 * are minimums: components must use `heightIn(min = ...)` so a larger type scale
 * grows the row instead of clipping it.
 */
enum class ThreadDensityV2(
    val topicRowHeight: Dp,
    val postVerticalPadding: Dp,
    val listGap: Dp,
    val mediaThumb: Dp,
) {
    Compact(topicRowHeight = 56.dp, postVerticalPadding = 12.dp, listGap = 8.dp, mediaThumb = 88.dp),
    Comfortable(topicRowHeight = 72.dp, postVerticalPadding = 16.dp, listGap = 12.dp, mediaThumb = 112.dp),
    Spacious(topicRowHeight = 88.dp, postVerticalPadding = 24.dp, listGap = 20.dp, mediaThumb = 132.dp),
}

/**
 * The 12-step space scale plus semantic aliases (spec §2.7).
 *
 * `s0…s11` are the only allowed numeric steps. Aliases resolve to scale values;
 * they are not extra steps. Use [pageGutter] for page padding so phone (16) and
 * every wider class (24) stay consistent.
 */
@Immutable
data class ThreadSpacingV2(
    val s0: Dp = 0.dp,
    val s1: Dp = 2.dp,
    val s2: Dp = 4.dp,
    val s3: Dp = 8.dp,
    val s4: Dp = 12.dp,
    val s5: Dp = 16.dp,
    val s6: Dp = 20.dp,
    val s7: Dp = 24.dp,
    val s8: Dp = 32.dp,
    val s9: Dp = 40.dp,
    val s10: Dp = 56.dp,
    val s11: Dp = 72.dp,
    val gutterPagePhone: Dp = 16.dp,
    val gutterPageWide: Dp = 24.dp,
    val gutterPane: Dp = 20.dp,
    val gapRow: Dp = 12.dp,
    val gapSection: Dp = 32.dp,
    val insetCard: Dp = 16.dp,
    val density: ThreadDensityV2 = ThreadDensityV2.Comfortable,
) {
    /** All twelve numeric steps in ascending order (tests / lint helpers). */
    val scale: List<Dp>
        get() = listOf(s0, s1, s2, s3, s4, s5, s6, s7, s8, s9, s10, s11)

    /** Page gutter for a geometry: 16 on phone, 24 on tablet and wider. */
    fun pageGutter(window: ThreadWindowGeometryV2): Dp =
        if (window.widthClass == ThreadWidthClassV2.Phone) gutterPagePhone else gutterPageWide

    fun withDensity(density: ThreadDensityV2): ThreadSpacingV2 = copy(density = density)

    companion object {
        val Default: ThreadSpacingV2 = ThreadSpacingV2()
    }
}

/** Provides the active spacing scale; installed exactly once by [ThreadThemeV2]. */
val LocalThreadSpacingV2 = staticCompositionLocalOf { ThreadSpacingV2.Default }
