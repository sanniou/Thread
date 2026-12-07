package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.content.BodyEmojiSizeV2
import ai.saniou.coreui.v2.theme.ThreadAccentV2
import ai.saniou.coreui.v2.theme.ThreadDensityV2
import ai.saniou.coreui.v2.theme.ThreadFontFamilyV2
import ai.saniou.coreui.v2.theme.ThreadNavLayoutV2
import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import ai.saniou.coreui.v2.theme.ThreadThemeStyleV2
import ai.saniou.thread.domain.model.settings.AccentScheme
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.InterfaceDensity
import ai.saniou.thread.domain.model.settings.InterfaceFont
import ai.saniou.thread.domain.model.settings.MotionMode
import ai.saniou.thread.domain.model.settings.NavigationLayout
import ai.saniou.thread.domain.model.settings.NestedTreeDefault
import ai.saniou.thread.domain.model.settings.PostEmojiSize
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

    const val WINDOW_OPACITY_MIN_PERCENT: Int = 70
    const val WINDOW_OPACITY_MAX_PERCENT: Int = 100
    const val WINDOW_OPACITY_STEP_PERCENT: Int = 5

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

    fun navLayout(layout: NavigationLayout): ThreadNavLayoutV2 = when (layout) {
        NavigationLayout.AUTO -> ThreadNavLayoutV2.Auto
        NavigationLayout.RAIL -> ThreadNavLayoutV2.Rail
        NavigationLayout.BOTTOM_BAR -> ThreadNavLayoutV2.BottomBar
    }

    fun navLayout(layout: ThreadNavLayoutV2): NavigationLayout = when (layout) {
        ThreadNavLayoutV2.Auto -> NavigationLayout.AUTO
        ThreadNavLayoutV2.Rail -> NavigationLayout.RAIL
        ThreadNavLayoutV2.BottomBar -> NavigationLayout.BOTTOM_BAR
    }

    fun emojiSize(size: PostEmojiSize): BodyEmojiSizeV2 = when (size) {
        PostEmojiSize.SMALL -> BodyEmojiSizeV2.Small
        PostEmojiSize.NORMAL -> BodyEmojiSizeV2.Normal
        PostEmojiSize.LARGE -> BodyEmojiSizeV2.Large
    }

    fun emojiSize(size: BodyEmojiSizeV2): PostEmojiSize = when (size) {
        BodyEmojiSizeV2.Small -> PostEmojiSize.SMALL
        BodyEmojiSizeV2.Normal -> PostEmojiSize.NORMAL
        BodyEmojiSizeV2.Large -> PostEmojiSize.LARGE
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
            navLayout = navLayout(preferences.navLayout),
            navOrder = preferences.navOrder,
            showImages = preferences.showPostImages,
            showVideo = preferences.showPostVideo,
            showLinkPreviews = preferences.showLinkPreviews,
            emojiSize = emojiSize(preferences.postEmojiSize),
            panguSpacing = preferences.panguSpacing,
            nestedTreeDefaultExpanded =
                preferences.nestedTreeDefault == NestedTreeDefault.EXPANDED,
            nestedTreeAutoLoad = preferences.nestedTreeAutoLoad,
            shortcutOverrides = preferences.shortcutOverrides,
            windowOpacity = windowOpacity(preferences.windowOpacityPercent),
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

    fun withNavLayout(
        preferences: AppearancePreferences,
        layout: ThreadNavLayoutV2,
    ): AppearancePreferences = preferences.copy(navLayout = navLayout(layout))

    /** Persists the reader's order; the shell expands/validates it on read. */
    fun withNavOrder(
        preferences: AppearancePreferences,
        order: List<String>,
    ): AppearancePreferences = preferences.copy(navOrder = sanitizeOrderV2(order))

    fun withShowImages(preferences: AppearancePreferences, show: Boolean): AppearancePreferences =
        preferences.copy(showPostImages = show)

    fun withShowVideo(preferences: AppearancePreferences, show: Boolean): AppearancePreferences =
        preferences.copy(showPostVideo = show)

    fun withLinkPreviews(preferences: AppearancePreferences, show: Boolean): AppearancePreferences =
        preferences.copy(showLinkPreviews = show)

    fun withEmojiSize(
        preferences: AppearancePreferences,
        size: BodyEmojiSizeV2,
    ): AppearancePreferences = preferences.copy(postEmojiSize = emojiSize(size))

    fun withPanguSpacing(
        preferences: AppearancePreferences,
        enabled: Boolean,
    ): AppearancePreferences = preferences.copy(panguSpacing = enabled)

    fun withNestedTreeDefaultExpanded(
        preferences: AppearancePreferences,
        expanded: Boolean,
    ): AppearancePreferences = preferences.copy(
        nestedTreeDefault = if (expanded) NestedTreeDefault.EXPANDED else NestedTreeDefault.COLLAPSED,
    )

    fun withNestedTreeAutoLoad(
        preferences: AppearancePreferences,
        enabled: Boolean,
    ): AppearancePreferences = preferences.copy(nestedTreeAutoLoad = enabled)

    /**
     * Replaces one rebind row. A null [slot] means the whole action (its chord list
     * becomes this one chord); a slot replaces one entry of the chord list, which is
     * how the five destination chords stay independently rebindable.
     */
    fun withShortcutOverride(
        preferences: AppearancePreferences,
        key: String,
        chordSpec: String,
    ): AppearancePreferences = preferences.copy(
        shortcutOverrides = (preferences.shortcutOverrides + (key to chordSpec))
            .filterValues { it.isNotBlank() }
            .entries
            .take(64)
            .associate { it.toPair() },
    )

    /**
     * Removes one action's overrides (all slots), one slot, or every override when
     * [actionId] is null. A destination slot reset leaves the other four intact.
     */
    fun withoutShortcutOverrides(
        preferences: AppearancePreferences,
        actionId: String? = null,
        slot: Int? = null,
    ): AppearancePreferences = preferences.copy(
        shortcutOverrides = when {
            actionId == null -> emptyMap()
            slot != null -> preferences.shortcutOverrides - "$actionId#$slot"
            else -> preferences.shortcutOverrides.filterKeys { key ->
                key != actionId && !key.startsWith("$actionId#")
            }
        },
    )

    fun windowOpacityPercent(preferences: AppearancePreferences): Int =
        preferences.windowOpacityPercent.coerceIn(
            WINDOW_OPACITY_MIN_PERCENT,
            WINDOW_OPACITY_MAX_PERCENT,
        )

    fun withWindowOpacityPercent(
        preferences: AppearancePreferences,
        percent: Int,
    ): AppearancePreferences = preferences.copy(
        windowOpacityPercent = percent.coerceIn(
            WINDOW_OPACITY_MIN_PERCENT,
            WINDOW_OPACITY_MAX_PERCENT,
        ),
    )

    fun stepWindowOpacityPercent(percent: Int, direction: Int): Int {
        if (direction == 0) return percent
        val next = percent + (if (direction > 0) 1 else -1) * WINDOW_OPACITY_STEP_PERCENT
        return next.coerceIn(WINDOW_OPACITY_MIN_PERCENT, WINDOW_OPACITY_MAX_PERCENT)
    }

    /** 0.70..1.0, the value the window port applies. */
    fun windowOpacity(percent: Int): Float =
        percent.coerceIn(WINDOW_OPACITY_MIN_PERCENT, WINDOW_OPACITY_MAX_PERCENT) / 100f

    /** Coerces every field into the contract [AppearancePreferences] requires. */
    fun sanitize(preferences: AppearancePreferences): AppearancePreferences = preferences.copy(
        fontScale = clampFontScale(preferences.fontScale),
        readerWidthDp = snapReaderWidthDp(preferences.readerWidthDp),
        readerLineHeight = snapReaderLineHeight(preferences.readerLineHeight),
        navOrder = sanitizeOrderV2(preferences.navOrder),
        shortcutOverrides = preferences.shortcutOverrides
            .filterKeys { it.isNotBlank() }
            .filterValues { it.isNotBlank() }
            .entries
            .take(64)
            .associate { it.toPair() },
        windowOpacityPercent = windowOpacityPercent(preferences),
    )

    fun sanitizeOrderV2(order: List<String>): List<String> =
        order.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(8)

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
