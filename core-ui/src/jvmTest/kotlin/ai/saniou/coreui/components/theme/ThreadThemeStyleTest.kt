package ai.saniou.coreui.components.theme

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.font.FontFamily
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The accent hue and text family are the two options that do not need a new
 * palette. This pins the contract the Settings controls rely on:
 *
 * - every accent keeps the accent-family contrast pairs at AA on all three palettes;
 * - accents are actually distinct (otherwise the picker would paint one color);
 * - the default choice returns the authored palette unchanged;
 * - a change installed into the style channel repaints an already-installed theme.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadThemeStyleTest {

    @AfterTest
    fun resetStyleChannel() {
        ThreadThemeStyleStore.reset()
    }

    @Test
    fun everyAccentKeepsTheAccentContrastPairsAtAa() {
        ThreadThemeMode.entries.forEach { mode ->
            ThreadAccent.entries.forEach { accent ->
                val colors = ThreadColors.of(mode).withAccent(accent)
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
        ThreadThemeMode.entries.forEach { mode ->
            val base = ThreadColors.of(mode)
            val accents = ThreadAccent.entries.map { base.withAccent(it) }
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
        ThreadThemeMode.entries.forEach { mode ->
            assertEquals(ThreadColors.of(mode), ThreadColors.of(mode).withAccent(ThreadAccent.Default))
        }
    }

    @Test
    fun fontChoiceRefacesTextRolesAndKeepsCodeMonospace() {
        val stock = ThreadTypography.Default
        assertEquals(stock, stock.withFontFamily(ThreadFontFamily.System))

        val serif = stock.withFontFamily(ThreadFontFamily.Serif)
        assertEquals(FontFamily.Serif, serif.uiBody.fontFamily)
        assertEquals(FontFamily.Serif, serif.postBody.fontFamily)
        assertEquals(FontFamily.Serif, serif.articleBody.fontFamily)
        assertEquals(stock.code, serif.code)

        val mono = stock.withFontFamily(ThreadFontFamily.Mono)
        assertEquals(FontFamily.Monospace, mono.uiBody.fontFamily)
        assertEquals(FontFamily.Monospace, mono.code.fontFamily)
    }

    @Test
    fun installedStyleRepaintsAnAlreadyInstalledTheme() = runComposeUiTest {
        ThreadThemeStyleStore.install(
            ThreadThemeStyle(accent = ThreadAccent.Teal, fontFamily = ThreadFontFamily.Serif),
        )
        var accent: Color? = null
        var family: FontFamily? = null
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper) {
                val currentColors = ThreadTheme.colors
                val currentTypography = ThreadTheme.typography
                SideEffect {
                    accent = currentColors.accent
                    family = currentTypography.uiBody.fontFamily
                }
            }
        }
        waitForIdle()
        assertEquals(ThreadAccent.Teal.lightSeed, accent)
        assertEquals(FontFamily.Serif, family)

        // A style change after installation must reach the composed theme without
        // the caller recomposing ThreadTheme with new parameters.
        ThreadThemeStyleStore.install(
            ThreadThemeStyle(accent = ThreadAccent.Rose, fontFamily = ThreadFontFamily.System),
        )
        waitForIdle()
        assertEquals(ThreadAccent.Rose.lightSeed, accent)
        assertEquals(ThreadTypography.Default.uiBody.fontFamily, family)
    }
}
