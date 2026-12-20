package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.content.BodyEmojiSize
import ai.saniou.coreui.components.theme.ThreadAccent
import ai.saniou.coreui.components.theme.ThreadDensity
import ai.saniou.coreui.components.theme.ThreadFontFamily
import ai.saniou.coreui.components.theme.ThreadNavLayout
import ai.saniou.coreui.components.theme.ThreadThemeMode
import ai.saniou.coreui.components.theme.ThreadThemeStyle
import ai.saniou.coreui.design.tokens.ThreadAccent as DesignAccent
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
 * Pure domain -> appearance mapping.
 *
 * Theme follows the system when [ThemeMode.SYSTEM] is stored: [ThemeChoice.System]
 * resolves through `isSystemInDarkTheme()` at the composition root
 * ([appearanceFor]), so the persisted value, the control and the painted palette
 * agree. The round-trip is lossless for all four values.
 *
 * Limitation, stated instead of faked: [MotionMode.SYSTEM] maps to motion enabled.
 * The mapper does not read the platform "reduce motion" setting, so SYSTEM is not the same
 * as "follow the OS".
 */
object SettingsAppearanceMapper {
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

    fun themeChoice(mode: ThemeMode): ThemeChoice = ThemeChoice.of(mode)

    /** The palette [choice] paints for the current platform preference. */
    fun themeMode(choice: ThemeChoice, systemDark: Boolean): ThreadThemeMode =
        choice.resolve(systemDark)

    fun density(density: InterfaceDensity): ThreadDensity = when (density) {
        InterfaceDensity.COMPACT -> ThreadDensity.Compact
        InterfaceDensity.COMFORTABLE -> ThreadDensity.Comfortable
        InterfaceDensity.SPACIOUS -> ThreadDensity.Spacious
    }

    fun density(density: ThreadDensity): InterfaceDensity = when (density) {
        ThreadDensity.Compact -> InterfaceDensity.COMPACT
        ThreadDensity.Comfortable -> InterfaceDensity.COMFORTABLE
        ThreadDensity.Spacious -> InterfaceDensity.SPACIOUS
    }

    fun reducedMotion(mode: MotionMode): Boolean = mode == MotionMode.REDUCED

    fun fontFamily(font: InterfaceFont): ThreadFontFamily = when (font) {
        InterfaceFont.SYSTEM -> ThreadFontFamily.System
        InterfaceFont.SERIF -> ThreadFontFamily.Serif
        InterfaceFont.MONO -> ThreadFontFamily.Mono
        InterfaceFont.CUSTOM -> ThreadFontFamily.Custom
    }

    fun fontFamily(font: ThreadFontFamily): InterfaceFont = when (font) {
        ThreadFontFamily.System -> InterfaceFont.SYSTEM
        ThreadFontFamily.Serif -> InterfaceFont.SERIF
        ThreadFontFamily.Mono -> InterfaceFont.MONO
        ThreadFontFamily.Custom -> InterfaceFont.CUSTOM
    }

    /**
     * The same hue for the design-token theme the workspace installs.
     *
     * The component set and the token set each own a `ThreadAccent`; the composition root
     * passes the token one to `ThreadWorkspace`, so both stacks must decode the persisted
     * value identically. `INDIGO` is the token default, not a separate hue.
     */
    fun designAccent(accent: AccentScheme): DesignAccent = when (accent) {
        AccentScheme.INDIGO -> DesignAccent.Indigo
        AccentScheme.TEAL -> DesignAccent.Teal
        AccentScheme.GREEN -> DesignAccent.Green
        AccentScheme.AMBER -> DesignAccent.Amber
        AccentScheme.ROSE -> DesignAccent.Rose
        AccentScheme.VIOLET -> DesignAccent.Violet
    }

    fun accent(accent: AccentScheme): ThreadAccent = when (accent) {
        AccentScheme.INDIGO -> ThreadAccent.Default
        AccentScheme.TEAL -> ThreadAccent.Teal
        AccentScheme.GREEN -> ThreadAccent.Green
        AccentScheme.AMBER -> ThreadAccent.Amber
        AccentScheme.ROSE -> ThreadAccent.Rose
        AccentScheme.VIOLET -> ThreadAccent.Violet
    }

    fun navLayout(layout: NavigationLayout): ThreadNavLayout = when (layout) {
        NavigationLayout.AUTO -> ThreadNavLayout.Auto
        NavigationLayout.RAIL -> ThreadNavLayout.Rail
        NavigationLayout.BOTTOM_BAR -> ThreadNavLayout.BottomBar
    }

    fun navLayout(layout: ThreadNavLayout): NavigationLayout = when (layout) {
        ThreadNavLayout.Auto -> NavigationLayout.AUTO
        ThreadNavLayout.Rail -> NavigationLayout.RAIL
        ThreadNavLayout.BottomBar -> NavigationLayout.BOTTOM_BAR
    }

    fun emojiSize(size: PostEmojiSize): BodyEmojiSize = when (size) {
        PostEmojiSize.SMALL -> BodyEmojiSize.Small
        PostEmojiSize.NORMAL -> BodyEmojiSize.Normal
        PostEmojiSize.LARGE -> BodyEmojiSize.Large
    }

    fun emojiSize(size: BodyEmojiSize): PostEmojiSize = when (size) {
        BodyEmojiSize.Small -> PostEmojiSize.SMALL
        BodyEmojiSize.Normal -> PostEmojiSize.NORMAL
        BodyEmojiSize.Large -> PostEmojiSize.LARGE
    }

    fun accent(accent: ThreadAccent): AccentScheme = when (accent) {
        ThreadAccent.Default -> AccentScheme.INDIGO
        ThreadAccent.Teal -> AccentScheme.TEAL
        ThreadAccent.Green -> AccentScheme.GREEN
        ThreadAccent.Amber -> AccentScheme.AMBER
        ThreadAccent.Rose -> AccentScheme.ROSE
        ThreadAccent.Violet -> AccentScheme.VIOLET
    }

    /**
     * The style the theme channel paints: an accent hue and a text family.
     * Restarting the app re-derives it from the persisted preferences.
     */
    fun themeStyle(preferences: AppearancePreferences): ThreadThemeStyle =
        themeStyle(preferences, resolveCustomFont = { null })

    /**
     * Resolves the imported face without touching the filesystem itself.
     *
     * `CUSTOM` with a readable [resolveCustomFont] result paints the imported face;
     * a missing path, a deleted file or a resolver returning null falls back to
     * [ThreadFontFamily.System] *and* clears the loaded family, so the control can
     * report the fallback instead of pretending the custom face is active.
     */
    fun themeStyle(
        preferences: AppearancePreferences,
        resolveCustomFont: (String) -> androidx.compose.ui.text.font.FontFamily?,
    ): ThreadThemeStyle {
        val requested = fontFamily(preferences.fontFamily)
        val loaded = if (requested == ThreadFontFamily.Custom) {
            preferences.customFontPath?.takeIf(String::isNotBlank)?.let(resolveCustomFont)
        } else {
            null
        }
        return if (requested == ThreadFontFamily.Custom && loaded == null) {
            ThreadThemeStyle(accent = accent(preferences.accent))
        } else {
            ThreadThemeStyle(
                accent = accent(preferences.accent),
                fontFamily = requested,
                customFontFamily = loaded,
            )
        }
    }

    fun motionMode(reducedMotion: Boolean): MotionMode =
        if (reducedMotion) MotionMode.REDUCED else MotionMode.SYSTEM

    fun appearance(preferences: AppearancePreferences): SettingsAppearance =
        SettingsAppearance(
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
        choice: ThemeChoice,
    ): AppearancePreferences = preferences.copy(themeMode = choice.persisted)

    fun withDensity(
        preferences: AppearancePreferences,
        density: ThreadDensity,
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
        font: ThreadFontFamily,
    ): AppearancePreferences {
        val domain = fontFamily(font)
        return if (domain == InterfaceFont.CUSTOM) {
            preferences.copy(fontFamily = domain)
        } else {
            // A stock face makes the imported path dead weight; drop it so a later
            // re-selection cannot silently resurrect a removed file.
            preferences.copy(
                fontFamily = domain,
                customFontPath = null,
                customFontName = null,
            )
        }
    }

    fun withAccent(
        preferences: AppearancePreferences,
        accent: ThreadAccent,
    ): AppearancePreferences = preferences.copy(accent = accent(accent))

    fun withNavLayout(
        preferences: AppearancePreferences,
        layout: ThreadNavLayout,
    ): AppearancePreferences = preferences.copy(navLayout = navLayout(layout))

    /** Persists the reader's order; the shell expands/validates it on read. */
    fun withNavOrder(
        preferences: AppearancePreferences,
        order: List<String>,
    ): AppearancePreferences = preferences.copy(navOrder = sanitizeOrder(order))

    fun withShowImages(preferences: AppearancePreferences, show: Boolean): AppearancePreferences =
        preferences.copy(showPostImages = show)

    fun withShowVideo(preferences: AppearancePreferences, show: Boolean): AppearancePreferences =
        preferences.copy(showPostVideo = show)

    fun withLinkPreviews(preferences: AppearancePreferences, show: Boolean): AppearancePreferences =
        preferences.copy(showLinkPreviews = show)

    fun withEmojiSize(
        preferences: AppearancePreferences,
        size: BodyEmojiSize,
    ): AppearancePreferences = preferences.copy(postEmojiSize = emojiSize(size))

    fun withPanguSpacing(
        preferences: AppearancePreferences,
        enabled: Boolean,
    ): AppearancePreferences = preferences.copy(panguSpacing = enabled)

    fun withClipboardIntakeEnabled(
        preferences: AppearancePreferences,
        enabled: Boolean,
    ): AppearancePreferences = preferences.copy(clipboardIntakeEnabled = enabled)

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
        navOrder = sanitizeOrder(preferences.navOrder),
        shortcutOverrides = preferences.shortcutOverrides
            .filterKeys { it.isNotBlank() }
            .filterValues { it.isNotBlank() }
            .entries
            .take(64)
            .associate { it.toPair() },
        windowOpacityPercent = windowOpacityPercent(preferences),
    )

    fun sanitizeOrder(order: List<String>): List<String> =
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
