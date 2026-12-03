package ai.saniou.coreui.v2.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Typography, spacing, radius, motion and elevation invariants.
 *
 * Scale monotonicity matters because the old system shipped three competing title
 * sizes and a 26sp page title next to a 22sp hero; v2 must have one readable ramp.
 */
class ThreadTokenInvariantsV2Test {

    @Test
    fun typeScaleIsMonotonic() {
        val t = ThreadTypographyV2.Default
        val ramp = listOf(
            "pageTitle" to t.pageTitle,
            "threadTitle" to t.threadTitle,
            "sectionTitle" to t.sectionTitle,
            "articleBody" to t.articleBody,
            "postBody" to t.postBody,
            "rowTitle" to t.rowTitle,
            "uiBody" to t.uiBody,
            "label" to t.label,
            "meta" to t.meta,
            "micro" to t.micro,
        )
        ramp.zipWithNext().forEach { (higher, lower) ->
            assertTrue(
                higher.second.fontSize.value >= lower.second.fontSize.value,
                "${higher.first} (${higher.second.fontSize}) must be >= ${lower.first} (${lower.second.fontSize})",
            )
        }
        assertTrue(t.pageTitle.fontSize.value >= 26f)
        assertTrue(t.micro.fontSize.value >= 11f)
    }

    @Test
    fun everyStyleHasUsableLineHeight() {
        styles().forEach { (name, style) ->
            assertTrue(
                style.lineHeight.value > style.fontSize.value,
                "$name lineHeight ${style.lineHeight} must exceed fontSize ${style.fontSize}",
            )
        }
    }

    @Test
    fun cjkBodyHasNoPositiveTracking() {
        styles().forEach { (name, style) ->
            assertEquals(
                0f,
                style.letterSpacing.value,
                "$name must not add letter-spacing for CJK",
            )
        }
        assertEquals(0.04f, ThreadTypographyV2.Default.microCaps().letterSpacing.value)
    }

    @Test
    fun numericUsesTabularFiguresAndPostBodyUsesPalt() {
        assertTrue(ThreadTypographyV2.Default.numeric.fontFeatureSettings.orEmpty().contains("tnum"))
        assertTrue(ThreadTypographyV2.Default.postBody.fontFeatureSettings.orEmpty().contains("palt"))
    }

    @Test
    fun titleWeightsAreHeavierThanBody() {
        val t = ThreadTypographyV2.Default
        assertTrue((t.pageTitle.fontWeight?.weight ?: 0) >= 600)
        assertTrue((t.sectionTitle.fontWeight?.weight ?: 0) >= 600)
        assertTrue((t.threadTitle.fontWeight?.weight ?: 0) >= 600)
        assertTrue((t.postBody.fontWeight?.weight ?: 1000) <= 400)
        assertTrue((t.uiBody.fontWeight?.weight ?: 1000) <= 400)
    }

    @Test
    fun spaceScaleIsStrictlyIncreasingAndHasTwelveSteps() {
        val spacing = ThreadSpacingV2.Default
        assertEquals(12, spacing.scale.size)
        spacing.scale.zipWithNext().forEach { (low, high) ->
            assertTrue(high > low, "space scale must increase: $low -> $high")
        }
        assertEquals(0.dp, spacing.s0)
        assertEquals(72.dp, spacing.s11)
    }

    @Test
    fun semanticAliasesResolveToScaleValues() {
        val s = ThreadSpacingV2.Default
        assertEquals(s.s5, s.gutterPagePhone)
        assertEquals(s.s7, s.gutterPageWide)
        assertEquals(s.s6, s.gutterPane)
        assertEquals(s.s4, s.gapRow)
        assertEquals(s.s8, s.gapSection)
        assertEquals(s.s5, s.insetCard)
        assertEquals(16.dp, s.pageGutter(ThreadWindowGeometryV2.Phone))
        assertEquals(24.dp, s.pageGutter(ThreadWindowGeometryV2.Desktop))
    }

    @Test
    fun densityPresetsIncreaseTogether() {
        val presets = ThreadDensityV2.entries
        assertEquals(
            listOf(56.dp, 72.dp, 88.dp),
            presets.map { it.topicRowHeight },
        )
        presets.zipWithNext().forEach { (compact, roomier) ->
            assertTrue(roomier.postVerticalPadding > compact.postVerticalPadding)
            assertTrue(roomier.listGap > compact.listGap)
            assertTrue(roomier.mediaThumb > compact.mediaThumb)
        }
    }

    @Test
    fun radiiAreOrderedAndPillsAreFull() {
        val r = ThreadRadiiV2()
        assertEquals(listOf(4.dp, 8.dp, 12.dp, 16.dp), listOf(r.xs, r.sm, r.md, r.lg))
        assertEquals(999.dp, r.full)
        assertEquals(10.dp, r.focusRadius(r.sm))
    }

    @Test
    fun motionDurationsAreOrderedAndReducedMotionClampsThem() {
        val m = ThreadMotionV2.Default
        val durations = listOf(m.pressMs, m.fadeMs, m.popMs, m.paneMs, m.routeMs)
        durations.zipWithNext().forEach { (short, long) ->
            assertTrue(long > short, "durations must increase: $short -> $long")
        }
        assertTrue(m.skeletonMs > m.routeMs)

        val reduced = ThreadMotionV2.Reduced
        assertEquals(120, reduced.durationMs(m.routeMs))
        assertEquals(90, reduced.durationMs(m.pressMs))
        assertTrue(!reduced.shimmerEnabled(ThreadColorsV2.Paper))
    }

    @Test
    fun elevationLevelsGrowAndAmoledUsesOutlines() {
        val e = ThreadElevationV2.Paper
        assertEquals(0.dp, e.e0.blur)
        assertTrue(e.e1.blur < e.e2.blur)
        assertTrue(e.e1.offsetY < e.e2.offsetY)
        assertTrue(!e.usesOutline(ThreadElevationLevelV2.E1))

        val amoled = ThreadElevationV2.Amoled
        assertTrue(!amoled.shadowsEnabled)
        assertTrue(amoled.usesOutline(ThreadElevationLevelV2.E1))
        assertTrue(amoled.usesOutline(ThreadElevationLevelV2.E2))
        assertTrue(!amoled.usesOutline(ThreadElevationLevelV2.E0))
    }

    private fun styles(): List<Pair<String, TextStyle>> {
        val t = ThreadTypographyV2.Default
        return listOf(
            "pageTitle" to t.pageTitle,
            "sectionTitle" to t.sectionTitle,
            "threadTitle" to t.threadTitle,
            "rowTitle" to t.rowTitle,
            "postBody" to t.postBody,
            "articleBody" to t.articleBody,
            "uiBody" to t.uiBody,
            "label" to t.label,
            "meta" to t.meta,
            "micro" to t.micro,
            "code" to t.code,
            "numeric" to t.numeric,
        )
    }
}
