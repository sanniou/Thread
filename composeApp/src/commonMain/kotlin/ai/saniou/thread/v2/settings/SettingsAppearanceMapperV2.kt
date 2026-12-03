package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.theme.ThreadDensityV2
import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.InterfaceDensity
import ai.saniou.thread.domain.model.settings.MotionMode
import ai.saniou.thread.domain.model.settings.ThemeMode
import kotlin.math.roundToInt

/**
 * Pure domain -> v2 appearance mapping.
 *
 * Limitations, stated instead of faked:
 * - [ThemeMode.SYSTEM] resolves to [ThreadThemeModeV2.Paper]. v2 Settings has no
 *   platform-theme listener wired to the persisted preference, so a legacy
 *   "follow system" value is shown and painted as Paper. The saved value stays
 *   [ThemeMode.SYSTEM], but a restart renders it as Paper again;
 *   `threadDefaultThemeModeV2()` still exists for previews that do not read
 *   persisted preferences.
 * - [MotionMode.SYSTEM] maps to motion enabled. v2 does not read the platform
 *   "reduce motion" setting, so SYSTEM is not the same as "follow the OS".
 *
 * Theme round-trips are lossless except for [ThemeMode.SYSTEM]:
 * LIGHT <-> Paper, DARK <-> Graphite, AMOLED <-> Amoled.
 */
object SettingsAppearanceMapperV2 {
    const val FONT_SCALE_MIN_PERCENT: Int = 85
    const val FONT_SCALE_MAX_PERCENT: Int = 140
    const val FONT_SCALE_STEP_PERCENT: Int = 5

    const val READER_WIDTH_MIN_DP: Int = 520
    const val READER_WIDTH_MAX_DP: Int = 1_080
    const val READER_WIDTH_STEP_DP: Int = 40

    const val READER_LINE_HEIGHT_MIN_PERCENT: Int = 120
    const val READER_LINE_HEIGHT_MAX_PERCENT: Int = 220
    const val READER_LINE_HEIGHT_STEP_PERCENT: Int = 5

    fun themeMode(mode: ThemeMode): ThreadThemeModeV2 = when (mode) {
        ThemeMode.SYSTEM -> ThreadThemeModeV2.Paper
        ThemeMode.LIGHT -> ThreadThemeModeV2.Paper
        ThemeMode.DARK -> ThreadThemeModeV2.Graphite
        ThemeMode.AMOLED -> ThreadThemeModeV2.Amoled
    }

    /** Lossless except [ThreadThemeModeV2.Paper] -> [ThemeMode.LIGHT] (SYSTEM is not re-derivable). */
    fun themeMode(mode: ThreadThemeModeV2): ThemeMode = when (mode) {
        ThreadThemeModeV2.Paper -> ThemeMode.LIGHT
        ThreadThemeModeV2.Graphite -> ThemeMode.DARK
        ThreadThemeModeV2.Amoled -> ThemeMode.AMOLED
    }

    fun density(density: InterfaceDensity): ThreadDensityV2 = when (density) {
        InterfaceDensity.COMPACT -> ThreadDensityV2.Compact
        InterfaceDensity.COMFORTABLE -> ThreadDensityV2.Comfortable
        InterfaceDensity.SPACIOUS -> ThreadDensityV2.Spacious
    }

    fun density(density: ThreadDensityV2): InterfaceDensity = when (density) {
        ThreadDensityV2.Compact -> InterfaceDensity.COMPACT
        ThreadDensityV2.Comfortable -> InterfaceDensity.COMFORTABLE
        ThreadDensityV2.Spacious -> InterfaceDensity.SPACIOUS
    }

    fun reducedMotion(mode: MotionMode): Boolean = mode == MotionMode.REDUCED

    fun motionMode(reducedMotion: Boolean): MotionMode =
        if (reducedMotion) MotionMode.REDUCED else MotionMode.SYSTEM

    fun appearance(preferences: AppearancePreferences): SettingsAppearanceV2 =
        SettingsAppearanceV2(
            themeMode = themeMode(preferences.themeMode),
            density = density(preferences.density),
            reducedMotion = reducedMotion(preferences.motionMode),
            fontScale = clampFontScale(preferences.fontScale),
            readerWidthDp = clampReaderWidthDp(preferences.readerWidthDp),
            readerLineHeight = clampReaderLineHeight(preferences.readerLineHeight),
        )

    fun withTheme(
        preferences: AppearancePreferences,
        theme: ThreadThemeModeV2,
    ): AppearancePreferences = preferences.copy(themeMode = themeMode(theme))

    fun withDensity(
        preferences: AppearancePreferences,
        density: ThreadDensityV2,
    ): AppearancePreferences = preferences.copy(density = density(density))

    fun withReducedMotion(
        preferences: AppearancePreferences,
        reducedMotion: Boolean,
    ): AppearancePreferences = preferences.copy(motionMode = motionMode(reducedMotion))

    fun withFontScale(preferences: AppearancePreferences, percent: Int): AppearancePreferences =
        preferences.copy(fontScale = fontScaleFromPercent(percent))

    fun withReaderWidth(preferences: AppearancePreferences, widthDp: Int): AppearancePreferences =
        preferences.copy(readerWidthDp = clampReaderWidthDp(widthDp))

    fun withReaderLineHeight(
        preferences: AppearancePreferences,
        lineHeight: Float,
    ): AppearancePreferences = preferences.copy(readerLineHeight = clampReaderLineHeight(lineHeight))

    /** Coerces every numeric field into the range [AppearancePreferences] requires. */
    fun sanitize(preferences: AppearancePreferences): AppearancePreferences = preferences.copy(
        fontScale = clampFontScale(preferences.fontScale),
        readerWidthDp = snapReaderWidthDp(preferences.readerWidthDp),
        readerLineHeight = snapReaderLineHeight(preferences.readerLineHeight),
    )

    fun fontScalePercent(value: Float): Int =
        (value * 100).roundToInt().coerceIn(FONT_SCALE_MIN_PERCENT, FONT_SCALE_MAX_PERCENT)

    fun fontScaleFromPercent(percent: Int): Float =
        percent.coerceIn(FONT_SCALE_MIN_PERCENT, FONT_SCALE_MAX_PERCENT) / 100f

    fun clampFontScale(value: Float): Float = fontScaleFromPercent(fontScalePercent(value))

    fun stepFontScale(value: Float, direction: Int): Float {
        if (direction == 0) return clampFontScale(value)
        val next = fontScalePercent(value) + step(direction) * FONT_SCALE_STEP_PERCENT
        return fontScaleFromPercent(next)
    }

    fun clampReaderWidthDp(value: Int): Int =
        value.coerceIn(READER_WIDTH_MIN_DP, READER_WIDTH_MAX_DP)

    /** Rounds to the 40dp grid anchored at [READER_WIDTH_MIN_DP]. */
    fun snapReaderWidthDp(value: Int): Int {
        val clamped = clampReaderWidthDp(value)
        val steps = ((clamped - READER_WIDTH_MIN_DP).toFloat() / READER_WIDTH_STEP_DP).roundToInt()
        return (READER_WIDTH_MIN_DP + steps * READER_WIDTH_STEP_DP)
            .coerceIn(READER_WIDTH_MIN_DP, READER_WIDTH_MAX_DP)
    }

    fun stepReaderWidthDp(value: Int, direction: Int): Int {
        if (direction == 0) return snapReaderWidthDp(value)
        return snapReaderWidthDp(snapReaderWidthDp(value) + step(direction) * READER_WIDTH_STEP_DP)
    }

    fun readerLineHeightPercent(value: Float): Int =
        (value * 100).roundToInt()
            .coerceIn(READER_LINE_HEIGHT_MIN_PERCENT, READER_LINE_HEIGHT_MAX_PERCENT)

    /** Rounds to the 0.05 grid anchored at 1.20. */
    fun snapReaderLineHeight(value: Float): Float {
        val percent = readerLineHeightPercent(value)
        val steps = ((percent - READER_LINE_HEIGHT_MIN_PERCENT).toFloat() /
            READER_LINE_HEIGHT_STEP_PERCENT).roundToInt()
        val snapped = READER_LINE_HEIGHT_MIN_PERCENT +
            steps * READER_LINE_HEIGHT_STEP_PERCENT
        return snapped.coerceIn(
            READER_LINE_HEIGHT_MIN_PERCENT,
            READER_LINE_HEIGHT_MAX_PERCENT,
        ) / 100f
    }

    fun clampReaderLineHeight(value: Float): Float = snapReaderLineHeight(value)

    fun stepReaderLineHeight(value: Float, direction: Int): Float {
        if (direction == 0) return snapReaderLineHeight(value)
        val current = (snapReaderLineHeight(value) * 100).roundToInt()
        val next = current + step(direction) * READER_LINE_HEIGHT_STEP_PERCENT
        return next.coerceIn(
            READER_LINE_HEIGHT_MIN_PERCENT,
            READER_LINE_HEIGHT_MAX_PERCENT,
        ) / 100f
    }

    private fun step(direction: Int): Int = if (direction > 0) 1 else -1
}
