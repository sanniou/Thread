package ai.saniou.coreui.v3

import ai.saniou.coreui.v3.tokens.ThreadV3AccentSeed
import ai.saniou.coreui.v3.tokens.ThreadV3ColorScheme
import ai.saniou.coreui.v3.tokens.ThreadV3Density
import ai.saniou.coreui.v3.tokens.ThreadV3Motion
import ai.saniou.coreui.v3.tokens.ThreadV3Radius
import ai.saniou.coreui.v3.tokens.ThreadV3Spacing
import ai.saniou.coreui.v3.tokens.ThreadV3ThemeMode
import ai.saniou.coreui.v3.tokens.ThreadV3Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Parity gate for the v3 token set (contract §2, §3, §5, §6).
 *
 * The 24 schemes are derived from authored seeds, so a seed that looks fine on
 * Paper can fail on Solaris (or a dark theme). This test walks all of them and
 * asserts the same six contrast promises the contract makes, instead of trusting
 * one authored sample.
 */
class V3TokenParityTest {

    @Test
    fun everySchemeKeepsTheContrastContract() {
        ThreadV3ColorScheme.all.forEach { scheme ->
            val label = "${scheme.mode}/${scheme.seed}"
            assertContrastAtLeast("$label accent/surface", scheme.accent, scheme.surface, 4.5)
            assertContrastAtLeast("$label onAccent/accent", scheme.onAccent, scheme.accent, 4.5)
            assertContrastAtLeast("$label onAccentSoft/accentSoft", scheme.onAccentSoft, scheme.accentSoft, 4.5)
            assertContrastAtLeast("$label unread/surface", scheme.unread, scheme.surface, 4.5)
            assertContrastAtLeast("$label ink/selection", scheme.ink, scheme.selection, 4.5)
        }
    }

    @Test
    fun everySchemeKeepsTheFocusRingVisibleOnAllSurfaceLevels() {
        ThreadV3ColorScheme.all.forEach { scheme ->
            val label = "${scheme.mode}/${scheme.seed}"
            assertContrastAtLeast("$label focusRing/surface", scheme.focusRing, scheme.surface, 3.0)
            assertContrastAtLeast("$label focusRing/surfaceRaised", scheme.focusRing, scheme.surfaceRaised, 3.0)
            assertContrastAtLeast("$label focusRing/surfaceSunken", scheme.focusRing, scheme.surfaceSunken, 3.0)
        }
    }

    @Test
    fun allTwentyFourSchemesExistAndEachThemeCarriesSixDistinctSeeds() {
        assertEquals(24, ThreadV3ColorScheme.all.size)
        ThreadV3ThemeMode.entries.forEach { mode ->
            val schemes = ThreadV3ColorScheme.all.filter { it.mode == mode }
            assertEquals(6, schemes.size, "$mode must carry all six seeds")
            assertEquals(ThreadV3AccentSeed.entries.toSet(), schemes.map { it.seed }.toSet())
            assertEquals(
                6,
                schemes.map { it.accent }.distinct().size,
                "$mode must not alias two seeds to the same accent",
            )
            assertTrue(
                schemes.all { it.isDark == mode.isDark },
                "$mode polarity must not flip between seeds",
            )
        }
    }

    @Test
    fun typographyMatchesTheSevenStepContract() {
        val type = ThreadV3Typography.Default
        // Board-measured ramp (docs/design/thread-3.0-board-reference.md §7): 30 / 22 / 16 / 15 / 12 / 11.
        assertStep("display", type.display, 30f, 38f, FontWeight.Bold)
        assertStep("title", type.title, 22f, 30f, FontWeight.SemiBold)
        assertStep("heading", type.heading, 16f, 24f, FontWeight.SemiBold)
        assertStep("body", type.body, 15f, 26f, FontWeight.Normal)
        assertStep("bodyStrong", type.bodyStrong, 15f, 24f, FontWeight.SemiBold)
        assertStep("meta", type.meta, 12f, 18f, FontWeight.Normal)
        assertStep("label", type.label, 11f, 16f, FontWeight.Medium)
    }

    @Test
    fun bodyAndMetaKeepTheCjkOneAndAHalfLineHeight() {
        val type = ThreadV3Typography.Default
        listOf("body" to type.body, "bodyStrong" to type.bodyStrong, "meta" to type.meta)
            .forEach { (name, style) ->
                val ratio = style.lineHeight.value / style.fontSize.value
                assertTrue(ratio >= 1.5f, "$name line-height ratio $ratio must be ≥ 1.5 for CJK")
            }
    }

    @Test
    fun spacingOnlyAllowsTheContractScale() {
        assertEquals(
            listOf(2f, 4f, 6f, 8f, 12f, 16f, 20f, 24f, 32f, 40f, 48f),
            ThreadV3Spacing.Default.scale.map { it.value },
        )
    }

    @Test
    fun radiusAndDensityMatchTheContract() {
        assertEquals(listOf(6f, 10f, 12f, 14f, 999f), ThreadV3Radius().scale.map { it.value })
        assertEquals(64f, ThreadV3Density.Comfortable.rowHeight.value)
        assertEquals(52f, ThreadV3Density.Compact.rowHeight.value)
    }

    @Test
    fun motionMatchesTheContractTableAndReducedVariantOnlyFades() {
        val motion = ThreadV3Motion.Default
        assertEquals(80, motion.feedbackMs)
        assertEquals(120, motion.quickMs)
        assertEquals(180, motion.standardMs)
        assertEquals(240, motion.sheetMs)
        assertEquals(320, motion.slowMs)
        assertEquals(2400, motion.toastDwellMs)

        val reduced = ThreadV3Motion.Reduced
        assertTrue(reduced.reducedMotion)
        listOf(motion.feedbackMs, motion.quickMs, motion.standardMs, motion.sheetMs, motion.slowMs)
            .forEach { preferred ->
                assertEquals(0, reduced.durationMs(preferred), "reduced motion must not displace")
                assertTrue(reduced.fadeMs(preferred) <= 80, "reduced motion may only fade ≤ 80ms")
            }
        assertTrue(!reduced.shimmerEnabled, "reduced motion must stop the skeleton loop")
        assertTrue(motion.shimmerEnabled)
    }
}

private fun assertStep(
    name: String,
    style: androidx.compose.ui.text.TextStyle,
    size: Float,
    lineHeight: Float,
    weight: FontWeight,
) {
    assertEquals(size, style.fontSize.value, "$name size")
    assertEquals(lineHeight, style.lineHeight.value, "$name line-height")
    assertEquals(weight, style.fontWeight, "$name weight")
}

private fun assertContrastAtLeast(label: String, foreground: Color, background: Color, minimum: Double) {
    val ratio = contrastRatio(foreground, background)
    assertTrue(ratio >= minimum, "$label is $ratio:1, needs $minimum:1")
}

private fun contrastRatio(a: Color, b: Color): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    val lighter = if (la > lb) la else lb
    val darker = if (la > lb) lb else la
    return (lighter + 0.05) / (darker + 0.05)
}

private fun relativeLuminance(color: Color): Double {
    fun channel(component: Float): Double {
        val c = component.toDouble()
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
}
