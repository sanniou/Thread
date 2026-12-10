package ai.saniou.coreui.components.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/**
 * Installs the complete token set exactly once.
 *
 * The shell must classify the window **above** this call and provide
 * [LocalThreadWindowGeometry]; the theme consumes the geometry instead of
 * recomputing it. Only the component set reads these locals — the legacy
 * `foundation`/`theme` stack stays untouched so old pages keep compiling.
 *
 * @param mode Paper / Graphite / Amoled. Defaults to the system dark setting.
 * @param density moves row heights, gaps and media sizes together (spec §2.10).
 * @param typeScale 0.85 / 1.00 / 1.15 … 1.40; scales sp only, never dp.
 * @param reducedMotion clamps every duration to <=120ms and disables shimmer.
 *
 * The accent hue and the text family come from [ThreadThemeStyleStore], the
 * process-wide channel the composition root installs from the persisted
 * `AppearancePreferences` (the same mapping that feeds `ThreadWorkspace`'s
 * `fontFamily`/`accent` parameters, so both stacks paint one decoded value).
 * Collecting it here means a font/accent change repaints without the composition
 * root passing a new parameter.
 */
@Composable
fun ThreadTheme(
    mode: ThreadThemeMode = threadDefaultThemeMode(),
    density: ThreadDensity = ThreadDensity.Comfortable,
    typeScale: Float = 1f,
    reducedMotion: Boolean = false,
    typography: ThreadTypography = ThreadTypography.Default,
    content: @Composable () -> Unit,
) {
    val style by ThreadThemeStyleStore.state.collectAsState()
    val colors = ThreadColors.of(mode).withAccent(style.accent)
    val effectiveTypography = style.customFontFamily
        ?.let { typography.withFontFamilyOverride(it) }
        ?: typography.withFontFamily(style.fontFamily)
    val spacing = ThreadSpacing.Default.withDensity(density)
    val motion = ThreadMotion.Default.copy(reducedMotion = reducedMotion)
    val elevation = when (mode) {
        ThreadThemeMode.Amoled -> ThreadElevation.Amoled
        ThreadThemeMode.Paper, ThreadThemeMode.Graphite -> ThreadElevation.Paper
    }
    val currentDensity = LocalDensity.current
    val scaledDensity = Density(
        density = currentDensity.density,
        fontScale = currentDensity.fontScale * threadTypeScale(typeScale),
    )

    CompositionLocalProvider(
        LocalThreadColors provides colors,
        LocalThreadTypography provides effectiveTypography,
        LocalThreadSpacing provides spacing,
        LocalThreadRadii provides ThreadRadii(),
        LocalThreadMotion provides motion,
        LocalThreadElevation provides elevation,
        LocalDensity provides scaledDensity,
        content = content,
    )
}

/** The platform default theme mode, for previews that have no persisted preference. */
@Composable
@ReadOnlyComposable
fun threadDefaultThemeMode(): ThreadThemeMode =
    if (isSystemInDarkTheme()) ThreadThemeMode.Graphite else ThreadThemeMode.Paper

/**
 * Bounds the UI type scale. This is the whole range the Settings stepper persists
 * (85–140 %), so 85–89 % and 116–140 % must actually paint differently; the earlier
 * 0.90–1.15 clamp silently discarded four fifths of the setting.
 *
 * Values outside the range are clamped, not rejected: a hand-edited preferences
 * file must not render unreadable text, and [clamped] keeps the caller honest.
 */
fun threadTypeScale(typeScale: Float): Float =
    if (typeScale.isNaN()) 1f else typeScale.coerceIn(MIN_TYPE_SCALE_, MAX_TYPE_SCALE_)

const val MIN_TYPE_SCALE_: Float = 0.85f
const val MAX_TYPE_SCALE_: Float = 1.40f

/**
 * Single accessor for the token set, mirroring `MaterialTheme` ergonomics.
 * Product code reads `ThreadTheme.colors.ink`, never a raw `Color(0x…)`.
 */
object ThreadTheme {
    val colors: ThreadColors
        @Composable @ReadOnlyComposable get() = LocalThreadColors.current

    val typography: ThreadTypography
        @Composable @ReadOnlyComposable get() = LocalThreadTypography.current

    val spacing: ThreadSpacing
        @Composable @ReadOnlyComposable get() = LocalThreadSpacing.current

    val radii: ThreadRadii
        @Composable @ReadOnlyComposable get() = LocalThreadRadii.current

    val motion: ThreadMotion
        @Composable @ReadOnlyComposable get() = LocalThreadMotion.current

    val elevation: ThreadElevation
        @Composable @ReadOnlyComposable get() = LocalThreadElevation.current

    val window: ThreadWindowGeometry
        @Composable @ReadOnlyComposable get() = LocalThreadWindowGeometry.current
}
