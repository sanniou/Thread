package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.theme.ThreadAccentV2
import ai.saniou.coreui.v2.theme.ThreadDensityV2
import ai.saniou.coreui.v2.theme.ThreadFontFamilyV2
import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import ai.saniou.coreui.v2.theme.ThreadThemeStyleV2
import ai.saniou.thread.domain.model.settings.AccentScheme
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.InterfaceDensity
import ai.saniou.thread.domain.model.settings.InterfaceFont
import ai.saniou.thread.domain.model.settings.MotionMode
import ai.saniou.thread.domain.model.settings.ThemeMode
import kotlin.math.roundToInt

/**
 * Pure domain -> v2 appearance mapping.
 *
 * Theme follows the system when [ThemeMode.SYSTEM] is stored: [ThemeChoiceV2.System]
 * resolves through `isSystemInDarkTheme()` at the composition root
 * ([appearanceFor]), so the persisted value, the control and the painted palette
 * agree. The round-trip is lossless for all four values.
 *
 * Limitation, stated instead of faked: [MotionMode.SYSTEM] maps to motion enabled.
 * v2 does not read the platform "reduce motion" setting, so SYSTEM is not the same
 * as "follow the OS".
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

    fun themeChoice(mode: ThemeMode): ThemeChoiceV2 = ThemeChoiceV2.of(mode)

    /** The palette [choice] paints for the current platform preference. */
    fun themeMode(choice: ThemeChoiceV2, systemDark: Boolean): ThreadThemeModeV2 =
        choice.resolve(systemDark)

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

    fun fontFamily(font: InterfaceFont): ThreadFontFamilyV2 = when (font) {
        InterfaceFont.SYSTEM -> ThreadFontFamilyV2.System
        InterfaceFont.SERIF -> ThreadFontFamilyV2.Serif
        InterfaceFont.MONO -> ThreadFontFamilyV2.Mono
    }

    fun fontFamily(font: ThreadFontFamilyV2): InterfaceFont = when (font) {
        ThreadFontFamilyV2.System -> InterfaceFont.SYSTEM
        ThreadFontFamilyV2.Serif -> InterfaceFont.SERIF
        ThreadFontFamilyV2.Mono -> InterfaceFont.MONO
    }

    fun accent(accent: AccentScheme): ThreadAccentV2 = when (accent) {
        AccentScheme.INDIGO -> ThreadAccentV2.Default
        AccentScheme.TEAL -> ThreadAccentV2.Teal
        AccentScheme.GREEN -> ThreadAccentV2.Green
        AccentScheme.AMBER -> ThreadAccentV2.Amber
        AccentScheme.ROSE -> ThreadAccentV2.Rose
        AccentScheme.VIOLET -> ThreadAccentV2.Violet
    }

    fun accent(accent: ThreadAccentV2): AccentScheme = when (accent) {
        ThreadAccentV2.Default -> AccentScheme.INDIGO
        ThreadAccentV2.Teal -> AccentScheme.TEAL
        ThreadAccentV2.Green -> AccentScheme.GREEN
        ThreadAccentV2.Amber -> AccentScheme.AMBER
        ThreadAccentV2.Rose -> AccentScheme.ROSE
        ThreadAccentV2.Violet -> AccentScheme.VIOLET
    }

    /**
     * The style the theme channel paints: an accent hue and a text family.
     * Restarting the app re-derives it from the persisted preferences.
     */
    fun themeStyle(preferences: AppearancePreferences): ThreadThemeStyleV2 =
        ThreadThemeStyleV2(
            accent = accent(preferences.accent),
            fontFamily = fontFamily(preferences.fontFamily),
        )

    fun motionMode(reducedMotion: Boolean): MotionMode =
        if (reducedMotion) MotionMode.REDUCED else MotionMode.SYSTEM

    fun appearance(preferences: AppearancePreferences): SettingsAppearanceV2 =
        SettingsAppearanceV2(
            // A host without the OS preference (previews, tests) paints the light palette.
            themeMode = themeChoice(preferences.themeMode).resolve(systemDark = false),
            density = density(preferences.density),
            reducedMotion = reducedMotion(preferences.motionMode),
            fontScale = clampFontScale(preferences.fontScale),
            readerWidthDp = clampReaderWidthDp(preferences.readerWidthDp),
            readerLineHeight = clampReaderLineHeight(preferences.readerLineHeight),
            fontFamily = fontFamily(preferences.fontFamily),
            accent = accent(preferences.accent),
        )

    fun withTheme(
        preferences: AppearancePreferences,
        choice: ThemeChoiceV2,
    ): AppearancePreferences = preferences.copy(themeMode = choice.persisted)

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

    fun withFontFamily(
        preferences: AppearancePreferences,
        font: ThreadFontFamilyV2,
    ): AppearancePreferences = preferences.copy(fontFamily = fontFamily(font))

    fun withAccent(
        preferences: AppearancePreferences,
        accent: ThreadAccentV2,
    ): AppearancePreferences = preferences.copy(accent = accent(accent))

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
