package ai.saniou.coreui.v2.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/**
 * Installs the complete Thread 2.0 token set exactly once.
 *
 * The shell must classify the window **above** this call and provide
 * [LocalThreadWindowGeometry]; the theme consumes the geometry instead of
 * recomputing it. Only the v2 component set reads these locals — the legacy
 * `foundation`/`theme` stack stays untouched so old pages keep compiling.
 *
 * @param mode Paper / Graphite / Amoled. Defaults to the system dark setting.
 * @param density moves row heights, gaps and media sizes together (spec §2.10).
 * @param typeScale 0.85 / 1.00 / 1.15 … 1.40; scales sp only, never dp.
 * @param reducedMotion clamps every duration to <=120ms and disables shimmer.
 *
 * The accent hue and the text family come from [ThreadThemeStyleStoreV2], the
 * process-wide channel the appearance repository installs from the persisted
 * `AppearancePreferences`. Collecting it here means a font/accent change repaints
 * without the composition root passing a new parameter.
 */
@Composable
fun ThreadThemeV2(
    mode: ThreadThemeModeV2 = threadDefaultThemeModeV2(),
    density: ThreadDensityV2 = ThreadDensityV2.Comfortable,
    typeScale: Float = 1f,
    reducedMotion: Boolean = false,
    typography: ThreadTypographyV2 = ThreadTypographyV2.Default,
    content: @Composable () -> Unit,
) {
    val style by ThreadThemeStyleStoreV2.state.collectAsState()
    val colors = ThreadColorsV2.of(mode).withAccent(style.accent)
    val effectiveTypography = typography.withFontFamily(style.fontFamily)
    val spacing = ThreadSpacingV2.Default.withDensity(density)
    val motion = ThreadMotionV2.Default.copy(reducedMotion = reducedMotion)
    val elevation = when (mode) {
        ThreadThemeModeV2.Amoled -> ThreadElevationV2.Amoled
        ThreadThemeModeV2.Paper, ThreadThemeModeV2.Graphite -> ThreadElevationV2.Paper
    }
    val currentDensity = LocalDensity.current
    val scaledDensity = Density(
        density = currentDensity.density,
        fontScale = currentDensity.fontScale * threadTypeScaleV2(typeScale),
    )

    CompositionLocalProvider(
        LocalThreadColorsV2 provides colors,
        LocalThreadTypographyV2 provides effectiveTypography,
        LocalThreadSpacingV2 provides spacing,
        LocalThreadRadiiV2 provides ThreadRadiiV2(),
        LocalThreadMotionV2 provides motion,
        LocalThreadElevationV2 provides elevation,
        LocalDensity provides scaledDensity,
        content = content,
    )
}

/** The platform default theme mode, for previews that have no persisted preference. */
@Composable
@ReadOnlyComposable
fun threadDefaultThemeModeV2(): ThreadThemeModeV2 =
    if (isSystemInDarkTheme()) ThreadThemeModeV2.Graphite else ThreadThemeModeV2.Paper

/**
 * Bounds the UI type scale. This is the whole range the Settings stepper persists
 * (85–140 %), so 85–89 % and 116–140 % must actually paint differently; the earlier
 * 0.90–1.15 clamp silently discarded four fifths of the setting.
 *
 * Values outside the range are clamped, not rejected: a hand-edited preferences
 * file must not render unreadable text, and [clamped] keeps the caller honest.
 */
fun threadTypeScaleV2(typeScale: Float): Float =
    if (typeScale.isNaN()) 1f else typeScale.coerceIn(MIN_TYPE_SCALE_V2, MAX_TYPE_SCALE_V2)

const val MIN_TYPE_SCALE_V2: Float = 0.85f
const val MAX_TYPE_SCALE_V2: Float = 1.40f

/**
 * Single accessor for the v2 token set, mirroring `MaterialTheme` ergonomics.
 * Product code reads `ThreadThemeV2.colors.ink`, never a raw `Color(0x…)`.
 */
object ThreadThemeV2 {
    val colors: ThreadColorsV2
        @Composable @ReadOnlyComposable get() = LocalThreadColorsV2.current

    val typography: ThreadTypographyV2
        @Composable @ReadOnlyComposable get() = LocalThreadTypographyV2.current

    val spacing: ThreadSpacingV2
        @Composable @ReadOnlyComposable get() = LocalThreadSpacingV2.current

    val radii: ThreadRadiiV2
        @Composable @ReadOnlyComposable get() = LocalThreadRadiiV2.current

    val motion: ThreadMotionV2
        @Composable @ReadOnlyComposable get() = LocalThreadMotionV2.current

    val elevation: ThreadElevationV2
        @Composable @ReadOnlyComposable get() = LocalThreadElevationV2.current

    val window: ThreadWindowGeometryV2
        @Composable @ReadOnlyComposable get() = LocalThreadWindowGeometry.current
}
