package ai.saniou.thread.feature.settings

import ai.saniou.coreui.v2.content.BodyEmojiSizeV2
import ai.saniou.coreui.v2.theme.ThreadAccentV2
import ai.saniou.coreui.v2.theme.ThreadDensityV2
import ai.saniou.coreui.v2.theme.ThreadFontFamilyV2
import ai.saniou.coreui.v2.theme.ThreadNavLayoutV2
import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import ai.saniou.thread.domain.model.settings.AccentScheme
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.InterfaceDensity
import ai.saniou.thread.domain.model.settings.InterfaceFont
import ai.saniou.thread.domain.model.settings.MotionMode
import ai.saniou.thread.domain.model.settings.NavigationLayout
import ai.saniou.thread.domain.model.settings.NestedTreeDefault
import ai.saniou.thread.domain.model.settings.PostEmojiSize
import ai.saniou.thread.domain.model.settings.ThemeMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsAppearanceMapperTest {

    @Test
    fun everyDomainCombinationMapsToTheExpectedAppearance() {
        for (theme in ThemeMode.entries) {
            for (density in InterfaceDensity.entries) {
                for (motion in MotionMode.entries) {
                    val preferences = AppearancePreferences(
                        themeMode = theme,
                        density = density,
                        motionMode = motion,
                    )
                    val appearance = SettingsAppearanceMapper.appearance(preferences)
                    assertEquals(expectedTheme(theme), appearance.themeMode, "$theme/$density/$motion")
                    assertEquals(expectedDensity(density), appearance.density, "$theme/$density/$motion")
                    assertEquals(
                        motion == MotionMode.REDUCED,
                        appearance.reducedMotion,
                        "$theme/$density/$motion",
                    )
                }
            }
        }
    }

    @Test
    fun themeChoiceRoundTripsLosslesslyThroughTheDomain() {
        for (mode in ThemeMode.entries) {
            assertEquals(mode, ThemeChoice.of(mode).persisted, "$mode")
        }
        for (choice in ThemeChoice.entries) {
            assertEquals(choice, ThemeChoice.of(choice.persisted), "$choice")
        }
    }

    @Test
    fun amoledPersistsAsAmoledAndIsNoLongerLossy() {
        val preferences = SettingsAppearanceMapper.withTheme(
            AppearancePreferences(themeMode = ThemeMode.DARK),
            ThemeChoice.Amoled,
        )
        assertEquals(ThemeMode.AMOLED, preferences.themeMode)
        assertEquals(
            ThreadThemeModeV2.Amoled,
            SettingsAppearanceMapper.appearance(preferences).themeMode,
        )
        // A restart resolves the persisted value back to the same choice.
        assertEquals(
            ThemeChoice.Amoled,
            SettingsAppearanceMapper.themeChoice(preferences.themeMode),
        )
    }

    @Test
    fun readingPreferencesFlowIntoTheShellAppearance() {
        val appearance = SettingsAppearanceMapper.appearance(
            AppearancePreferences(
                fontScale = 1.4f,
                readerWidthDp = 1_080,
                readerLineHeight = 2.2f,
            ),
        )
        assertEquals(1.4f, appearance.fontScale, 0.0001f)
        assertEquals(1_080, appearance.readerWidthDp)
        assertEquals(2.2f, appearance.readerLineHeight, 0.0001f)
    }

    @Test
    fun systemThemeFollowsThePlatformPreference() {
        // The persisted choice is SYSTEM; the palette is resolved at the root.
        assertEquals(ThemeMode.SYSTEM, ThemeChoice.System.persisted)
        assertEquals(ThreadThemeModeV2.Paper, ThemeChoice.System.resolve(systemDark = false))
        assertEquals(ThreadThemeModeV2.Graphite, ThemeChoice.System.resolve(systemDark = true))
        // A host without the OS preference (test/preview) paints light.
        assertEquals(
            ThreadThemeModeV2.Paper,
            SettingsAppearanceMapper.appearance(
                AppearancePreferences(themeMode = ThemeMode.SYSTEM),
            ).themeMode,
        )
    }

    @Test
    fun concreteChoicesIgnoreThePlatformPreference() {
        for (choice in listOf(ThemeChoice.Paper, ThemeChoice.Graphite, ThemeChoice.Amoled)) {
            assertEquals(choice.resolve(false), choice.resolve(true), "$choice")
        }
        assertFalse(ThemeChoice.Paper.isDark(systemDark = true))
        assertTrue(ThemeChoice.Graphite.isDark(systemDark = false))
    }

    @Test
    fun densityAndMotionInverseRoundTrip() {
        for (density in InterfaceDensity.entries) {
            val roundTripped = SettingsAppearanceMapper.density(density)
            assertEquals(density, SettingsAppearanceMapper.density(roundTripped))
        }
        for (style in ThreadDensityV2.entries) {
            val domain = SettingsAppearanceMapper.density(style)
            assertEquals(style, SettingsAppearanceMapper.density(domain))
        }
        assertTrue(SettingsAppearanceMapper.reducedMotion(MotionMode.REDUCED))
        assertFalse(SettingsAppearanceMapper.reducedMotion(MotionMode.SYSTEM))
        assertEquals(
            MotionMode.REDUCED,
            SettingsAppearanceMapper.motionMode(reducedMotion = true),
        )
        assertEquals(MotionMode.SYSTEM, SettingsAppearanceMapper.motionMode(reducedMotion = false))
    }

    @Test
    fun readerWidthClampsAndSnapsToTheFortyDpGrid() {
        assertEquals(520, SettingsAppearanceMapper.clampReaderWidthDp(0))
        assertEquals(520, SettingsAppearanceMapper.clampReaderWidthDp(519))
        assertEquals(520, SettingsAppearanceMapper.clampReaderWidthDp(520))
        assertEquals(760, SettingsAppearanceMapper.clampReaderWidthDp(760))
        assertEquals(770, SettingsAppearanceMapper.clampReaderWidthDp(770))
        assertEquals(1_080, SettingsAppearanceMapper.clampReaderWidthDp(1_081))
        assertEquals(1_080, SettingsAppearanceMapper.clampReaderWidthDp(5_000))

        assertEquals(760, SettingsAppearanceMapper.snapReaderWidthDp(770))
        assertEquals(800, SettingsAppearanceMapper.snapReaderWidthDp(795))
        assertEquals(520, SettingsAppearanceMapper.snapReaderWidthDp(0))
        assertEquals(1_080, SettingsAppearanceMapper.snapReaderWidthDp(2_000))

        assertEquals(520, SettingsAppearanceMapper.stepReaderWidthDp(520, -1))
        assertEquals(560, SettingsAppearanceMapper.stepReaderWidthDp(520, 1))
        assertEquals(1_080, SettingsAppearanceMapper.stepReaderWidthDp(1_080, 1))
        assertEquals(1_040, SettingsAppearanceMapper.stepReaderWidthDp(1_080, -1))
        assertEquals(800, SettingsAppearanceMapper.stepReaderWidthDp(770, 1))
    }

    @Test
    fun readerLineHeightClampsAndSnapsToFiveHundredths() {
        assertEquals(1.2f, SettingsAppearanceMapper.clampReaderLineHeight(0f), 0.0001f)
        assertEquals(1.2f, SettingsAppearanceMapper.clampReaderLineHeight(1.19f), 0.0001f)
        assertEquals(1.2f, SettingsAppearanceMapper.clampReaderLineHeight(1.2f), 0.0001f)
        assertEquals(1.65f, SettingsAppearanceMapper.clampReaderLineHeight(1.65f), 0.0001f)
        assertEquals(2.2f, SettingsAppearanceMapper.clampReaderLineHeight(9f), 0.0001f)

        assertEquals(1.65f, SettingsAppearanceMapper.snapReaderLineHeight(1.63f), 0.0001f)
        assertEquals(1.65f, SettingsAppearanceMapper.snapReaderLineHeight(1.66f), 0.0001f)
        assertEquals(1.2f, SettingsAppearanceMapper.snapReaderLineHeight(0f), 0.0001f)
        assertEquals(2.2f, SettingsAppearanceMapper.snapReaderLineHeight(3f), 0.0001f)

        assertEquals(1.2f, SettingsAppearanceMapper.stepReaderLineHeight(1.2f, -1), 0.0001f)
        assertEquals(1.25f, SettingsAppearanceMapper.stepReaderLineHeight(1.2f, 1), 0.0001f)
        assertEquals(2.2f, SettingsAppearanceMapper.stepReaderLineHeight(2.2f, 1), 0.0001f)
        assertEquals(2.15f, SettingsAppearanceMapper.stepReaderLineHeight(2.2f, -1), 0.0001f)
    }

    @Test
    fun fontScaleClampsAndStepsByFivePercent() {
        assertEquals(85, SettingsAppearanceMapper.fontScalePercent(0.1f))
        assertEquals(140, SettingsAppearanceMapper.fontScalePercent(3f))
        assertEquals(100, SettingsAppearanceMapper.fontScalePercent(1f))
        assertEquals(0.85f, SettingsAppearanceMapper.clampFontScale(0.1f), 0.0001f)
        assertEquals(1.4f, SettingsAppearanceMapper.clampFontScale(2f), 0.0001f)

        assertEquals(0.9f, SettingsAppearanceMapper.stepFontScale(0.85f, 1), 0.0001f)
        assertEquals(0.85f, SettingsAppearanceMapper.stepFontScale(0.85f, -1), 0.0001f)
        assertEquals(1.4f, SettingsAppearanceMapper.stepFontScale(1.4f, 1), 0.0001f)
        assertEquals(1.35f, SettingsAppearanceMapper.stepFontScale(1.4f, -1), 0.0001f)
        assertEquals(1.05f, SettingsAppearanceMapper.stepFontScale(1f, 1), 0.0001f)
    }

    @Test
    fun preferenceTransformsStayInsideDomainValidation() {
        val base = AppearancePreferences()
        val theme = SettingsAppearanceMapper.withTheme(base, ThemeChoice.Amoled)
        assertEquals(ThemeMode.AMOLED, theme.themeMode)

        val wide = SettingsAppearanceMapper.withReaderWidth(base, 5_000)
        assertEquals(1_080, wide.readerWidthDp)

        val tall = SettingsAppearanceMapper.withReaderLineHeight(base, 9f)
        assertEquals(2.2f, tall.readerLineHeight, 0.0001f)

        val large = SettingsAppearanceMapper.withFontScale(base, 999)
        assertEquals(1.4f, large.fontScale, 0.0001f)

        val sanitized = SettingsAppearanceMapper.sanitize(
            base.copy(readerWidthDp = 1_080, fontScale = 1.4f, readerLineHeight = 2.2f),
        )
        assertEquals(1_080, sanitized.readerWidthDp)
        assertEquals(1.4f, sanitized.fontScale, 0.0001f)
        assertEquals(2.2f, sanitized.readerLineHeight, 0.0001f)
    }

    private fun mapperTheme(mode: ThemeMode): ThreadThemeModeV2 =
        SettingsAppearanceMapper.themeChoice(mode).resolve(systemDark = false)

    private fun expectedTheme(mode: ThemeMode): ThreadThemeModeV2 = when (mode) {
        ThemeMode.SYSTEM, ThemeMode.LIGHT -> ThreadThemeModeV2.Paper
        ThemeMode.DARK -> ThreadThemeModeV2.Graphite
        ThemeMode.AMOLED -> ThreadThemeModeV2.Amoled
    }

    private fun expectedDensity(density: InterfaceDensity): ThreadDensityV2 = when (density) {
        InterfaceDensity.COMPACT -> ThreadDensityV2.Compact
        InterfaceDensity.COMFORTABLE -> ThreadDensityV2.Comfortable
        InterfaceDensity.SPACIOUS -> ThreadDensityV2.Spacious
    }

    @Test
    fun fontAndAccentChoicesRoundTripThroughTheDomain() {
        for (font in InterfaceFont.entries) {
            assertEquals(
                font,
                SettingsAppearanceMapper.fontFamily(SettingsAppearanceMapper.fontFamily(font)),
                "$font",
            )
        }
        for (accent in AccentScheme.entries) {
            assertEquals(
                accent,
                SettingsAppearanceMapper.accent(SettingsAppearanceMapper.accent(accent)),
                "$accent",
            )
        }
        // The control writes the domain value, and the painted style is its mirror.
        val serif = SettingsAppearanceMapper.withFontFamily(
            AppearancePreferences(),
            ThreadFontFamilyV2.Serif,
        )
        assertEquals(InterfaceFont.SERIF, serif.fontFamily)
        val teal = SettingsAppearanceMapper.withAccent(serif, ThreadAccentV2.Teal)
        assertEquals(AccentScheme.TEAL, teal.accent)
        assertEquals(
            ThreadFontFamilyV2.Serif,
            SettingsAppearanceMapper.appearance(teal).fontFamily,
        )
        assertEquals(ThreadAccentV2.Teal, SettingsAppearanceMapper.appearance(teal).accent)
        assertEquals(ThreadAccentV2.Default, SettingsAppearanceMapper.accent(AccentScheme.INDIGO))
    }

    @Test
    fun everyNavigationAndContentChoiceRoundTripsToThePresentationValue() {
        for (layout in NavigationLayout.entries) {
            assertEquals(
                layout,
                SettingsAppearanceMapper.navLayout(
                    SettingsAppearanceMapper.navLayout(layout),
                ),
            )
        }
        assertEquals(ThreadNavLayoutV2.BottomBar, SettingsAppearanceMapper.navLayout(NavigationLayout.BOTTOM_BAR))
        for (size in PostEmojiSize.entries) {
            assertEquals(
                size,
                SettingsAppearanceMapper.emojiSize(SettingsAppearanceMapper.emojiSize(size)),
            )
        }
        assertEquals(BodyEmojiSizeV2.Large, SettingsAppearanceMapper.emojiSize(PostEmojiSize.LARGE))

        val preferences = SettingsAppearanceMapper.withNestedTreeDefaultExpanded(
            AppearancePreferences(),
            expanded = true,
        )
        assertEquals(NestedTreeDefault.EXPANDED, preferences.nestedTreeDefault)
        assertTrue(SettingsAppearanceMapper.appearance(preferences).nestedTreeDefaultExpanded)
    }

    @Test
    fun appearanceCarriesEveryReadingAndShellField() {
        val preferences = AppearancePreferences(
            navLayout = NavigationLayout.RAIL,
            navOrder = listOf("feed", "home"),
            showPostImages = false,
            showPostVideo = false,
            showLinkPreviews = false,
            postEmojiSize = PostEmojiSize.SMALL,
            panguSpacing = true,
            nestedTreeDefault = NestedTreeDefault.EXPANDED,
            nestedTreeAutoLoad = false,
            shortcutOverrides = mapOf("palette" to "none+Q"),
            windowOpacityPercent = 80,
        )
        val appearance = SettingsAppearanceMapper.appearance(preferences)
        assertEquals(ThreadNavLayoutV2.Rail, appearance.navLayout)
        assertEquals(listOf("feed", "home"), appearance.navOrder)
        assertFalse(appearance.showImages)
        assertFalse(appearance.showVideo)
        assertFalse(appearance.showLinkPreviews)
        assertEquals(BodyEmojiSizeV2.Small, appearance.emojiSize)
        assertTrue(appearance.panguSpacing)
        assertTrue(appearance.nestedTreeDefaultExpanded)
        assertFalse(appearance.nestedTreeAutoLoad)
        assertEquals(mapOf("palette" to "none+Q"), appearance.shortcutOverrides)
        assertEquals(0.8f, appearance.windowOpacity)
    }

    @Test
    fun sanitizeClampsTheNewContractWithoutDroppingValidEntries() {
        val sanitized = SettingsAppearanceMapper.sanitize(
            AppearancePreferences(
                navOrder = listOf("home", "home", " ", "feed"),
                shortcutOverrides = mapOf("palette" to "none+Q", " " to "none+W", "rail" to ""),
                windowOpacityPercent = 70,
            ),
        )
        assertEquals(listOf("home", "feed"), sanitized.navOrder)
        assertEquals(mapOf("palette" to "none+Q"), sanitized.shortcutOverrides)
        assertEquals(70, sanitized.windowOpacityPercent)
        assertEquals(1f, SettingsAppearanceMapper.windowOpacity(100))
        assertEquals(0.7f, SettingsAppearanceMapper.windowOpacity(50))
    }
}
