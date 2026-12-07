package ai.saniou.thread.v2.settings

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

class SettingsAppearanceMapperV2Test {

    @Test
    fun everyDomainCombinationMapsToTheExpectedV2Appearance() {
        for (theme in ThemeMode.entries) {
            for (density in InterfaceDensity.entries) {
                for (motion in MotionMode.entries) {
                    val preferences = AppearancePreferences(
                        themeMode = theme,
                        density = density,
                        motionMode = motion,
                    )
                    val appearance = SettingsAppearanceMapperV2.appearance(preferences)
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
            assertEquals(mode, ThemeChoiceV2.of(mode).persisted, "$mode")
        }
        for (choice in ThemeChoiceV2.entries) {
            assertEquals(choice, ThemeChoiceV2.of(choice.persisted), "$choice")
        }
    }

    @Test
    fun amoledPersistsAsAmoledAndIsNoLongerLossy() {
        val preferences = SettingsAppearanceMapperV2.withTheme(
            AppearancePreferences(themeMode = ThemeMode.DARK),
            ThemeChoiceV2.Amoled,
        )
        assertEquals(ThemeMode.AMOLED, preferences.themeMode)
        assertEquals(
            ThreadThemeModeV2.Amoled,
            SettingsAppearanceMapperV2.appearance(preferences).themeMode,
        )
        // A restart resolves the persisted value back to the same choice.
        assertEquals(
            ThemeChoiceV2.Amoled,
            SettingsAppearanceMapperV2.themeChoice(preferences.themeMode),
        )
    }

    @Test
    fun readingPreferencesFlowIntoTheShellAppearance() {
        val appearance = SettingsAppearanceMapperV2.appearance(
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
        assertEquals(ThemeMode.SYSTEM, ThemeChoiceV2.System.persisted)
        assertEquals(ThreadThemeModeV2.Paper, ThemeChoiceV2.System.resolve(systemDark = false))
        assertEquals(ThreadThemeModeV2.Graphite, ThemeChoiceV2.System.resolve(systemDark = true))
        // A host without the OS preference (test/preview) paints light.
        assertEquals(
            ThreadThemeModeV2.Paper,
            SettingsAppearanceMapperV2.appearance(
                AppearancePreferences(themeMode = ThemeMode.SYSTEM),
            ).themeMode,
        )
    }

    @Test
    fun concreteChoicesIgnoreThePlatformPreference() {
        for (choice in listOf(ThemeChoiceV2.Paper, ThemeChoiceV2.Graphite, ThemeChoiceV2.Amoled)) {
            assertEquals(choice.resolve(false), choice.resolve(true), "$choice")
        }
        assertFalse(ThemeChoiceV2.Paper.isDark(systemDark = true))
        assertTrue(ThemeChoiceV2.Graphite.isDark(systemDark = false))
    }

    @Test
    fun densityAndMotionInverseRoundTrip() {
        for (density in InterfaceDensity.entries) {
            val v2 = SettingsAppearanceMapperV2.density(density)
            assertEquals(density, SettingsAppearanceMapperV2.density(v2))
        }
        for (style in ThreadDensityV2.entries) {
            val domain = SettingsAppearanceMapperV2.density(style)
            assertEquals(style, SettingsAppearanceMapperV2.density(domain))
        }
        assertTrue(SettingsAppearanceMapperV2.reducedMotion(MotionMode.REDUCED))
        assertFalse(SettingsAppearanceMapperV2.reducedMotion(MotionMode.SYSTEM))
        assertEquals(
            MotionMode.REDUCED,
            SettingsAppearanceMapperV2.motionMode(reducedMotion = true),
        )
        assertEquals(MotionMode.SYSTEM, SettingsAppearanceMapperV2.motionMode(reducedMotion = false))
    }

    @Test
    fun readerWidthClampsAndSnapsToTheFortyDpGrid() {
        assertEquals(520, SettingsAppearanceMapperV2.clampReaderWidthDp(0))
        assertEquals(520, SettingsAppearanceMapperV2.clampReaderWidthDp(519))
        assertEquals(520, SettingsAppearanceMapperV2.clampReaderWidthDp(520))
        assertEquals(760, SettingsAppearanceMapperV2.clampReaderWidthDp(760))
        assertEquals(770, SettingsAppearanceMapperV2.clampReaderWidthDp(770))
        assertEquals(1_080, SettingsAppearanceMapperV2.clampReaderWidthDp(1_081))
        assertEquals(1_080, SettingsAppearanceMapperV2.clampReaderWidthDp(5_000))

        assertEquals(760, SettingsAppearanceMapperV2.snapReaderWidthDp(770))
        assertEquals(800, SettingsAppearanceMapperV2.snapReaderWidthDp(795))
        assertEquals(520, SettingsAppearanceMapperV2.snapReaderWidthDp(0))
        assertEquals(1_080, SettingsAppearanceMapperV2.snapReaderWidthDp(2_000))

        assertEquals(520, SettingsAppearanceMapperV2.stepReaderWidthDp(520, -1))
        assertEquals(560, SettingsAppearanceMapperV2.stepReaderWidthDp(520, 1))
        assertEquals(1_080, SettingsAppearanceMapperV2.stepReaderWidthDp(1_080, 1))
        assertEquals(1_040, SettingsAppearanceMapperV2.stepReaderWidthDp(1_080, -1))
        assertEquals(800, SettingsAppearanceMapperV2.stepReaderWidthDp(770, 1))
    }

    @Test
    fun readerLineHeightClampsAndSnapsToFiveHundredths() {
        assertEquals(1.2f, SettingsAppearanceMapperV2.clampReaderLineHeight(0f), 0.0001f)
        assertEquals(1.2f, SettingsAppearanceMapperV2.clampReaderLineHeight(1.19f), 0.0001f)
        assertEquals(1.2f, SettingsAppearanceMapperV2.clampReaderLineHeight(1.2f), 0.0001f)
        assertEquals(1.65f, SettingsAppearanceMapperV2.clampReaderLineHeight(1.65f), 0.0001f)
        assertEquals(2.2f, SettingsAppearanceMapperV2.clampReaderLineHeight(9f), 0.0001f)

        assertEquals(1.65f, SettingsAppearanceMapperV2.snapReaderLineHeight(1.63f), 0.0001f)
        assertEquals(1.65f, SettingsAppearanceMapperV2.snapReaderLineHeight(1.66f), 0.0001f)
        assertEquals(1.2f, SettingsAppearanceMapperV2.snapReaderLineHeight(0f), 0.0001f)
        assertEquals(2.2f, SettingsAppearanceMapperV2.snapReaderLineHeight(3f), 0.0001f)

        assertEquals(1.2f, SettingsAppearanceMapperV2.stepReaderLineHeight(1.2f, -1), 0.0001f)
        assertEquals(1.25f, SettingsAppearanceMapperV2.stepReaderLineHeight(1.2f, 1), 0.0001f)
        assertEquals(2.2f, SettingsAppearanceMapperV2.stepReaderLineHeight(2.2f, 1), 0.0001f)
        assertEquals(2.15f, SettingsAppearanceMapperV2.stepReaderLineHeight(2.2f, -1), 0.0001f)
    }

    @Test
    fun fontScaleClampsAndStepsByFivePercent() {
        assertEquals(85, SettingsAppearanceMapperV2.fontScalePercent(0.1f))
        assertEquals(140, SettingsAppearanceMapperV2.fontScalePercent(3f))
        assertEquals(100, SettingsAppearanceMapperV2.fontScalePercent(1f))
        assertEquals(0.85f, SettingsAppearanceMapperV2.clampFontScale(0.1f), 0.0001f)
        assertEquals(1.4f, SettingsAppearanceMapperV2.clampFontScale(2f), 0.0001f)

        assertEquals(0.9f, SettingsAppearanceMapperV2.stepFontScale(0.85f, 1), 0.0001f)
        assertEquals(0.85f, SettingsAppearanceMapperV2.stepFontScale(0.85f, -1), 0.0001f)
        assertEquals(1.4f, SettingsAppearanceMapperV2.stepFontScale(1.4f, 1), 0.0001f)
        assertEquals(1.35f, SettingsAppearanceMapperV2.stepFontScale(1.4f, -1), 0.0001f)
        assertEquals(1.05f, SettingsAppearanceMapperV2.stepFontScale(1f, 1), 0.0001f)
    }

    @Test
    fun preferenceTransformsStayInsideDomainValidation() {
        val base = AppearancePreferences()
        val theme = SettingsAppearanceMapperV2.withTheme(base, ThemeChoiceV2.Amoled)
        assertEquals(ThemeMode.AMOLED, theme.themeMode)

        val wide = SettingsAppearanceMapperV2.withReaderWidth(base, 5_000)
        assertEquals(1_080, wide.readerWidthDp)

        val tall = SettingsAppearanceMapperV2.withReaderLineHeight(base, 9f)
        assertEquals(2.2f, tall.readerLineHeight, 0.0001f)

        val large = SettingsAppearanceMapperV2.withFontScale(base, 999)
        assertEquals(1.4f, large.fontScale, 0.0001f)

        val sanitized = SettingsAppearanceMapperV2.sanitize(
            base.copy(readerWidthDp = 1_080, fontScale = 1.4f, readerLineHeight = 2.2f),
        )
        assertEquals(1_080, sanitized.readerWidthDp)
        assertEquals(1.4f, sanitized.fontScale, 0.0001f)
        assertEquals(2.2f, sanitized.readerLineHeight, 0.0001f)
    }

    private fun mapperTheme(mode: ThemeMode): ThreadThemeModeV2 =
        SettingsAppearanceMapperV2.themeChoice(mode).resolve(systemDark = false)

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
                SettingsAppearanceMapperV2.fontFamily(SettingsAppearanceMapperV2.fontFamily(font)),
                "$font",
            )
        }
        for (accent in AccentScheme.entries) {
            assertEquals(
                accent,
                SettingsAppearanceMapperV2.accent(SettingsAppearanceMapperV2.accent(accent)),
                "$accent",
            )
        }
        // The control writes the domain value, and the painted style is its mirror.
        val serif = SettingsAppearanceMapperV2.withFontFamily(
            AppearancePreferences(),
            ThreadFontFamilyV2.Serif,
        )
        assertEquals(InterfaceFont.SERIF, serif.fontFamily)
        val teal = SettingsAppearanceMapperV2.withAccent(serif, ThreadAccentV2.Teal)
        assertEquals(AccentScheme.TEAL, teal.accent)
        assertEquals(
            ThreadFontFamilyV2.Serif,
            SettingsAppearanceMapperV2.appearance(teal).fontFamily,
        )
        assertEquals(ThreadAccentV2.Teal, SettingsAppearanceMapperV2.appearance(teal).accent)
        assertEquals(ThreadAccentV2.Default, SettingsAppearanceMapperV2.accent(AccentScheme.INDIGO))
    }

    @Test
    fun everyNavigationAndContentChoiceRoundTripsToThePresentationValue() {
        for (layout in NavigationLayout.entries) {
            assertEquals(
                layout,
                SettingsAppearanceMapperV2.navLayout(
                    SettingsAppearanceMapperV2.navLayout(layout),
                ),
            )
        }
        assertEquals(ThreadNavLayoutV2.BottomBar, SettingsAppearanceMapperV2.navLayout(NavigationLayout.BOTTOM_BAR))
        for (size in PostEmojiSize.entries) {
            assertEquals(
                size,
                SettingsAppearanceMapperV2.emojiSize(SettingsAppearanceMapperV2.emojiSize(size)),
            )
        }
        assertEquals(BodyEmojiSizeV2.Large, SettingsAppearanceMapperV2.emojiSize(PostEmojiSize.LARGE))

        val preferences = SettingsAppearanceMapperV2.withNestedTreeDefaultExpanded(
            AppearancePreferences(),
            expanded = true,
        )
        assertEquals(NestedTreeDefault.EXPANDED, preferences.nestedTreeDefault)
        assertTrue(SettingsAppearanceMapperV2.appearance(preferences).nestedTreeDefaultExpanded)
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
        val appearance = SettingsAppearanceMapperV2.appearance(preferences)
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
        val sanitized = SettingsAppearanceMapperV2.sanitize(
            AppearancePreferences(
                navOrder = listOf("home", "home", " ", "feed"),
                shortcutOverrides = mapOf("palette" to "none+Q", " " to "none+W", "rail" to ""),
                windowOpacityPercent = 70,
            ),
        )
        assertEquals(listOf("home", "feed"), sanitized.navOrder)
        assertEquals(mapOf("palette" to "none+Q"), sanitized.shortcutOverrides)
        assertEquals(70, sanitized.windowOpacityPercent)
        assertEquals(1f, SettingsAppearanceMapperV2.windowOpacity(100))
        assertEquals(0.7f, SettingsAppearanceMapperV2.windowOpacity(50))
    }
}
