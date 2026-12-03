package ai.saniou.coreui.v2.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Persisted reading typography handed to the v2 reading pages.
 *
 * [maxWidthDp] is the centered reading measure; [lineHeightMultiplier] scales body
 * line height relative to the font size. The shell provides the persisted
 * `AppearancePreferences` values once, so Article/Reader pages read one local
 * instead of re-deriving a measure per page.
 *
 * The constructor validates, so a bad value fails at the provider rather than
 * rendering an unreadable column. [of] clamps instead, for host-supplied values.
 */
@Immutable
data class ReadingMeasureV2(
    val maxWidthDp: Int = DEFAULT_MAX_WIDTH_DP,
    val lineHeightMultiplier: Float = DEFAULT_LINE_HEIGHT_MULTIPLIER,
) {
    init {
        require(maxWidthDp in MIN_MAX_WIDTH_DP..MAX_MAX_WIDTH_DP) {
            "maxWidthDp $maxWidthDp outside $MIN_MAX_WIDTH_DP..$MAX_MAX_WIDTH_DP"
        }
        require(lineHeightMultiplier in MIN_LINE_HEIGHT_MULTIPLIER..MAX_LINE_HEIGHT_MULTIPLIER) {
            "lineHeightMultiplier $lineHeightMultiplier outside " +
                "$MIN_LINE_HEIGHT_MULTIPLIER..$MAX_LINE_HEIGHT_MULTIPLIER"
        }
    }

    companion object {
        const val MIN_MAX_WIDTH_DP: Int = 520
        const val MAX_MAX_WIDTH_DP: Int = 1_080
        const val MIN_LINE_HEIGHT_MULTIPLIER: Float = 1.2f
        const val MAX_LINE_HEIGHT_MULTIPLIER: Float = 2.2f

        /** The v2 article measure before persisted preferences are known. */
        const val DEFAULT_MAX_WIDTH_DP: Int = 720
        const val DEFAULT_LINE_HEIGHT_MULTIPLIER: Float = 1.65f

        val Default: ReadingMeasureV2 = ReadingMeasureV2()

        /** Clamping factory for persisted or host-supplied values. */
        fun of(maxWidthDp: Int, lineHeightMultiplier: Float): ReadingMeasureV2 = ReadingMeasureV2(
            maxWidthDp = maxWidthDp.coerceIn(MIN_MAX_WIDTH_DP, MAX_MAX_WIDTH_DP),
            lineHeightMultiplier = lineHeightMultiplier.coerceIn(
                MIN_LINE_HEIGHT_MULTIPLIER,
                MAX_LINE_HEIGHT_MULTIPLIER,
            ),
        )
    }
}

/**
 * Reading measure in effect for the current subtree.
 *
 * Pages hosted without the shell (previews, isolated tests) get [ReadingMeasureV2.Default],
 * which is the 720dp/1.65 measure the v2 article page was designed with.
 */
val LocalReadingMeasureV2 = staticCompositionLocalOf { ReadingMeasureV2.Default }
