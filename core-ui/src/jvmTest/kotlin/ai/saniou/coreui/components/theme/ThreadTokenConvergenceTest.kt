package ai.saniou.coreui.components.theme

import ai.saniou.coreui.design.tokens.ThreadAccent as DesignAccent
import ai.saniou.coreui.design.tokens.ThreadColorScheme
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadRadius
import ai.saniou.coreui.design.tokens.ThreadSpacing as DesignSpacing
import ai.saniou.coreui.design.tokens.ThreadThemeMode as DesignMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Convergence gate for the two live token stacks (slice E3).
 *
 * `components.theme` and `design.tokens` both still ship, so the only safe way to keep
 * them from drifting apart again is to assert the parity of every value a screen paints:
 * the spacing ladder, the radius ladder, the canvas and the accent plate. The board is
 * `docs/design/thread-3.0-board-reference.md` (m30296–m30298); the literals below are its
 * samples, so a future "tidy up" of either palette has to change this test on purpose.
 */
class ThreadTokenConvergenceTest {

    @Test
    fun spacingLadderIsTheDesignScale() {
        val component = ThreadSpacing.Default
        val canonical = DesignSpacing.Default
        // s0 is the zero gap; s1…s11 must be exactly the board's eleven steps.
        assertEquals(
            canonical.scale.map { it.value },
            component.scale.drop(1).map { it.value },
            "components spacing must be the canonical 2/4/6/8/12/16/20/24/32/40/48 ladder",
        )
        assertEquals(0.dp, component.s0)
    }

    @Test
    fun semanticSpacingAliasesAgreeWithTheDesignAliases() {
        val component = ThreadSpacing.Default
        val canonical = DesignSpacing.Default
        assertEquals(canonical.pageGutterNarrow, component.gutterPagePhone)
        assertEquals(canonical.pageGutterWide, component.gutterPageWide)
        assertEquals(canonical.s20, component.gutterPane)
        assertEquals(canonical.rowGap, component.gapRow)
        assertEquals(canonical.sectionGap, component.gapSection)
        assertEquals(canonical.s16, component.insetCard)
        assertEquals(canonical.controlGap, component.s4)
        assertEquals(canonical.iconTextGap, component.gapRow)
    }

    @Test
    fun radiusLadderIsTheBoardLadder() {
        val component = ThreadRadii()
        val canonical = ThreadRadius()
        assertEquals(listOf(6f, 10f, 12f, 14f, 999f), canonical.scale.map { it.value })
        // Same five rungs, component names on the left, board names on the right.
        assertEquals(canonical.sm, component.xs)
        assertEquals(canonical.md, component.sm)
        assertEquals(canonical.panel, component.md)
        assertEquals(canonical.lg, component.lg)
        assertEquals(canonical.full, component.full)
        assertEquals(canonical.focusRadius(canonical.md), component.focusRadius(component.sm))
    }

    @Test
    fun canvasAndAccentPlateMatchTheCanonicalScheme() {
        canonicalPairs().forEach { (mode, designMode) ->
            val component = ThreadColors.of(mode)
            val scheme = ThreadColorScheme.of(designMode, DesignAccent.Indigo)
            val label = "$mode/${designMode}"
            assertEquals(scheme.canvas, component.canvas, "$label canvas")
            assertEquals(scheme.surface, component.surface, "$label surface")
            assertEquals(scheme.surfaceRaised, component.surfaceRaised, "$label surfaceRaised")
            assertEquals(scheme.surfaceSunken, component.surfaceSunken, "$label surfaceSunken")
            assertEquals(scheme.hairline, component.hairline, "$label hairline")
            assertEquals(scheme.ink, component.ink, "$label ink")
            assertEquals(scheme.inkSecondary, component.inkSecondary, "$label inkSecondary")
            assertEquals(scheme.inkMuted, component.inkMuted, "$label inkMuted")
            assertEquals(scheme.accent, component.accent, "$label accent")
            assertEquals(scheme.accentSoft, component.accentSoft, "$label accentSoft")
            assertEquals(scheme.onAccentSoft, component.onAccentSoft, "$label onAccentSoft")
            assertEquals(scheme.selection, component.selection, "$label selection")
            assertEquals(scheme.focusRing, component.focusRing, "$label focusRing")
            assertEquals(scheme.unread, component.unread, "$label unread")
        }
    }

    @Test
    fun boardSamplesAreAuthoredInsteadOfGuessed() {
        // m30296–m30298 desktop canvas, and the selected nav pill / poll wash.
        assertEquals(Color(0xFFE8E8FB), ThreadColors.Paper.canvas)
        assertEquals(Color(0xFFE8EBFE), ThreadColors.Paper.accentSoft)
        // The dark window body is #202534 and the rail in front of it #1F2434.
        assertEquals(Color(0xFF202534), ThreadColors.Graphite.surface)
        assertEquals(Color(0xFF1A1F2B), ThreadColors.Graphite.canvas)
        // AMOLED has no board frame: spec §2.3 keeps pure black and its authored plate.
        assertEquals(Color.Black, ThreadColors.Amoled.canvas)
        assertEquals(Color(0xFF141A2E), ThreadColors.Amoled.accentSoft)
    }

    @Test
    fun paneCornerMatchesTheSharedRadius() {
        // The workspace window is the pane's 12dp plate on both stacks (was 14dp).
        assertEquals(ThreadRadius().panel, ThreadLayout.paneRadius)
        assertEquals(12.dp, ThreadLayout.paneRadius)
        assertEquals(ThreadRadii().md, ThreadLayout.paneRadius)
    }

    /** Modes both stacks ship: Paper and Graphite. AMOLED is component-only by spec. */
    private fun canonicalPairs(): List<Pair<ThreadThemeMode, DesignMode>> = listOf(
        ThreadThemeMode.Paper to DesignMode.Paper,
        ThreadThemeMode.Graphite to DesignMode.Graphite,
    )
}
