package ai.saniou.coreui.v2.theme

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.font.FontFamily
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The accent hue and text family are the two v2 options that do not need a new
 * palette. This pins the contract the Settings controls rely on:
 *
 * - every accent keeps the accent-family contrast pairs at AA on all three palettes;
 * - accents are actually distinct (otherwise the picker would paint one color);
 * - the default choice returns the authored palette unchanged;
 * - a change installed into the style channel repaints an already-installed theme.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadThemeStyleV2Test {

    @AfterTest
    fun resetStyleChannel() {
        ThreadThemeStyleStoreV2.reset()
    }

    @Test
    fun everyAccentKeepsTheAccentContrastPairsAtAa() {
        ThreadThemeModeV2.entries.forEach { mode ->
            ThreadAccentV2.entries.forEach { accent ->
                val colors = ThreadColorsV2.of(mode).withAccent(accent)
                assertContrastAtLeast("$mode/$accent accent/canvas", colors.accent, colors.canvas, 4.5)
                assertContrastAtLeast("$mode/$accent accent/surface", colors.accent, colors.surface, 4.5)
                assertContrastAtLeast("$mode/$accent onAccent/accent", colors.onAccent, colors.accent, 4.5)
                assertContrastAtLeast(
                    "$mode/$accent onAccentSoft/accentSoft",
                    colors.onAccentSoft,
                    colors.accentSoft,
                    4.5,
                )
            }
        }
    }

    @Test
    fun everyAccentPaintsADistinctAccentAndLeavesSurfacesAlone() {
        ThreadThemeModeV2.entries.forEach { mode ->
            val base = ThreadColorsV2.of(mode)
            val accents = ThreadAccentV2.entries.map { base.withAccent(it) }
            assertEquals(
                accents.size,
                accents.map { it.accent }.distinct().size,
                "$mode accents are not pairwise distinct",
            )
            accents.forEach { colors ->
                assertEquals(base.canvas, colors.canvas)
                assertEquals(base.surface, colors.surface)
                assertEquals(base.ink, colors.ink)
                assertEquals(base.danger, colors.danger)
            }
        }
    }

    @Test
    fun theDefaultAccentReturnsTheAuthoredPalette() {
        ThreadThemeModeV2.entries.forEach { mode ->
            assertEquals(ThreadColorsV2.of(mode), ThreadColorsV2.of(mode).withAccent(ThreadAccentV2.Default))
        }
    }

    @Test
    fun fontChoiceRefacesTextRolesAndKeepsCodeMonospace() {
        val stock = ThreadTypographyV2.Default
        assertEquals(stock, stock.withFontFamily(ThreadFontFamilyV2.System))

        val serif = stock.withFontFamily(ThreadFontFamilyV2.Serif)
        assertEquals(FontFamily.Serif, serif.uiBody.fontFamily)
        assertEquals(FontFamily.Serif, serif.postBody.fontFamily)
        assertEquals(FontFamily.Serif, serif.articleBody.fontFamily)
        assertEquals(stock.code, serif.code)

        val mono = stock.withFontFamily(ThreadFontFamilyV2.Mono)
        assertEquals(FontFamily.Monospace, mono.uiBody.fontFamily)
        assertEquals(FontFamily.Monospace, mono.code.fontFamily)
    }

    @Test
    fun installedStyleRepaintsAnAlreadyInstalledTheme() = runComposeUiTest {
        ThreadThemeStyleStoreV2.install(
            ThreadThemeStyleV2(accent = ThreadAccentV2.Teal, fontFamily = ThreadFontFamilyV2.Serif),
        )
        var accent: Color? = null
        var family: FontFamily? = null
        setContent {
            ThreadThemeV2(mode = ThreadThemeModeV2.Paper) {
                val currentColors = ThreadThemeV2.colors
                val currentTypography = ThreadThemeV2.typography
                SideEffect {
                    accent = currentColors.accent
                    family = currentTypography.uiBody.fontFamily
                }
            }
        }
        waitForIdle()
        assertEquals(ThreadAccentV2.Teal.lightSeed, accent)
        assertEquals(FontFamily.Serif, family)

        // A style change after installation must reach the composed theme without
        // the caller recomposing ThreadThemeV2 with new parameters.
        ThreadThemeStyleStoreV2.install(
            ThreadThemeStyleV2(accent = ThreadAccentV2.Rose, fontFamily = ThreadFontFamilyV2.System),
        )
        waitForIdle()
        assertEquals(ThreadAccentV2.Rose.lightSeed, accent)
        assertEquals(ThreadTypographyV2.Default.uiBody.fontFamily, family)
    }
}
