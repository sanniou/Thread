package ai.saniou.coreui.v2.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Contrast and palette invariants from spec §2.4.
 *
 * Ratios are computed here rather than copied from the document so a token edit
 * cannot silently break accessibility. Thresholds:
 * - text on canvas/surface/readingSurface >= 4.5:1 (AA)
 * - control outlines >= 3:1 (WCAG 1.4.11)
 * - decorative hairlines < 3:1 (nothing may depend on them)
 * - surface/canvas separation < 1.2:1 (hierarchy is not tonal)
 */
class ThreadColorsV2Test {

    @Test
    fun textOnCanvasMeetsAaForEveryPalette() {
        ThreadThemeModeV2.entries.forEach { mode ->
            val c = ThreadColorsV2.of(mode)
            assertContrastAtLeast("$mode ink/canvas", c.ink, c.canvas, 4.5)
            assertContrastAtLeast("$mode inkSecondary/canvas", c.inkSecondary, c.canvas, 4.5)
            assertContrastAtLeast("$mode inkMuted/canvas", c.inkMuted, c.canvas, 4.5)
            assertContrastAtLeast("$mode ink/surface", c.ink, c.surface, 4.5)
            assertContrastAtLeast("$mode ink/surfaceRaised", c.ink, c.surfaceRaised, 4.5)
            assertContrastAtLeast("$mode ink/readingSurface", c.ink, c.readingSurface, 4.5)
            assertContrastAtLeast("$mode inkSecondary/readingSurface", c.inkSecondary, c.readingSurface, 4.5)
        }
    }

    @Test
    fun accentPairsMeetAaForEveryPalette() {
        ThreadThemeModeV2.entries.forEach { mode ->
            val c = ThreadColorsV2.of(mode)
            assertContrastAtLeast("$mode accent/canvas", c.accent, c.canvas, 4.5)
            assertContrastAtLeast("$mode onAccent/accent", c.onAccent, c.accent, 4.5)
            assertContrastAtLeast("$mode onAccentSoft/accentSoft", c.onAccentSoft, c.accentSoft, 4.5)
            assertContrastAtLeast("$mode unread/canvas", c.unread, c.canvas, 4.5)
        }
    }

    @Test
    fun statusColorsMeetAaOnCanvas() {
        ThreadThemeModeV2.entries.forEach { mode ->
            val c = ThreadColorsV2.of(mode)
            assertContrastAtLeast("$mode ok/canvas", c.ok, c.canvas, 4.5)
            assertContrastAtLeast("$mode warn/canvas", c.warn, c.canvas, 4.5)
            assertContrastAtLeast("$mode danger/canvas", c.danger, c.canvas, 4.5)
            assertContrastAtLeast("$mode info/canvas", c.info, c.canvas, 4.5)
        }
    }

    @Test
    fun controlOutlinePassesNonTextContrast() {
        ThreadThemeModeV2.entries.forEach { mode ->
            val c = ThreadColorsV2.of(mode)
            assertContrastAtLeast("$mode controlLine/surface", c.controlLine, c.surface, 3.0)
            assertContrastAtLeast("$mode focusRing/surface", c.focusRing, c.surface, 3.0)
        }
    }

    @Test
    fun decorativeLinesAndTonalStepsStayLowContrast() {
        ThreadThemeModeV2.entries.forEach { mode ->
            val c = ThreadColorsV2.of(mode)
            val hairline = contrastRatio(c.hairline, c.canvas)
            assertTrue(hairline < 3.0, "$mode hairline/canvas must stay decorative, was $hairline")
            val surfaceStep = contrastRatio(c.surface, c.canvas)
            assertTrue(surfaceStep < 1.2, "$mode surface/canvas must stay < 1.2:1, was $surfaceStep")
        }
    }

    @Test
    fun sourceAccentsAreReadableAndDistinct() {
        ThreadThemeModeV2.entries.forEach { mode ->
            val c = ThreadColorsV2.of(mode)
            c.sourceAccents.all.forEachIndexed { index, accent ->
                assertContrastAtLeast("$mode source[$index]/canvas", accent.color, c.canvas, 4.5)
            }
            val distinct = c.sourceAccents.all.map { it.color }.toSet()
            assertEquals(5, distinct.size, "$mode source accents must be distinct")
        }
    }

    @Test
    fun amoledDisablesShadowAndShimmer() {
        val amoled = ThreadColorsV2.Amoled
        assertTrue(!amoled.shadowsEnabled)
        assertTrue(!amoled.shimmerEnabled)
        assertEquals(0f, amoled.shadow.alpha)
        assertTrue(ThreadColorsV2.Paper.shadowsEnabled)
        assertTrue(ThreadColorsV2.Graphite.shadowsEnabled)
    }

    @Test
    fun disabledTextIsNeverAsStrongAsMutedText() {
        ThreadThemeModeV2.entries.forEach { mode ->
            val c = ThreadColorsV2.of(mode)
            assertTrue(
                contrastRatio(c.inkDisabled, c.canvas) <
                    contrastRatio(c.inkMuted, c.canvas),
                "$mode inkDisabled must stay weaker than inkMuted",
            )
        }
    }
}

internal fun assertContrastAtLeast(
    label: String,
    foreground: Color,
    background: Color,
    minimum: Double,
) {
    val ratio = contrastRatio(foreground, background)
    assertTrue(ratio >= minimum, "$label expected >= $minimum, was $ratio")
}

internal fun contrastRatio(a: Color, b: Color): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    val hi = maxOf(la, lb)
    val lo = minOf(la, lb)
    return (hi + 0.05) / (lo + 0.05)
}

private fun relativeLuminance(color: Color): Double {
    fun channel(value: Float): Double {
        val v = value.toDouble()
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(color.red) +
        0.7152 * channel(color.green) +
        0.0722 * channel(color.blue)
}
