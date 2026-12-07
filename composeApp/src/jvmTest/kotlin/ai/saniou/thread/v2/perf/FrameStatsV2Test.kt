package ai.saniou.thread.v2.perf

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FrameStatsV2Test {

    @Test
    fun theBudgetComesFromTheRefreshRatePlusTheDocumentedSlack() {
        // 60 Hz → 16.67 ms + 1.7 ms slack.
        assertEquals(18_366_666L, FrameStatsAccumulatorV2.budgetNanosFor(60))
        assertEquals(10_033_333L, FrameStatsAccumulatorV2.budgetNanosFor(120))
    }

    @Test
    fun aFrameInsideTheBudgetIsNotJankAndOneOverItIs() {
        val budget = FrameStatsAccumulatorV2.budgetNanosFor(60)
        var stats = FrameStatsV2(budgetNanos = budget)
        stats = FrameStatsAccumulatorV2.record(stats, budget - 1_000_000L, budget - 1_000_000L, budget, 0)
        assertEquals(0, stats.jankCount)
        stats = FrameStatsAccumulatorV2.record(stats, budget + 1_000_000L, budget + 1_000_000L, budget, 1)
        assertEquals(1, stats.jankCount)
        assertEquals(2, stats.frameCount)
    }

    @Test
    fun theWorstFrameAndRatioAreDerivedFromTheRecordedSamples() {
        val budget = 10_000_000L
        var stats = FrameStatsV2(budgetNanos = budget)
        stats = FrameStatsAccumulatorV2.record(stats, 5_000_000L, 5_000_000L, budget, 0)
        stats = FrameStatsAccumulatorV2.record(stats, 20_000_000L, 20_000_000L, budget, 1)
        stats = FrameStatsAccumulatorV2.record(stats, 30_000_000L, 30_000_000L, budget, 2)

        assertEquals(30_000_000L, stats.worstFrameNanos)
        assertEquals(2, stats.jankCount)
        assertEquals(2f / 3f, stats.jankRatio)
    }

    @Test
    fun theSampleRingIsBoundedAndKeepsOnlyJankyFrames() {
        val budget = 10_000_000L
        var stats = FrameStatsV2(budgetNanos = budget)
        // A frame inside the budget is counted but not kept as a sample.
        stats = FrameStatsAccumulatorV2.record(stats, budget - 1L, budget - 1L, budget, 0)
        assertTrue(stats.recent.isEmpty())
        assertEquals(1, stats.frameCount)

        repeat(FrameStatsV2.MaxSamples + 10) { index ->
            stats = FrameStatsAccumulatorV2.record(
                stats,
                totalNanos = budget + 1L,
                workNanos = budget + 1L,
                budgetNanos = budget,
                index = (index + 1).toLong(),
            )
        }
        assertEquals(FrameStatsV2.MaxSamples, stats.recent.size)
        // The newest sample is the last one recorded.
        assertEquals((FrameStatsV2.MaxSamples + 10).toLong(), stats.recent.last().index)
    }

    @Test
    fun anEmptyMonitorReportsNothingRatherThanZeroFps() {
        val stats = FrameStatsV2()
        assertEquals(0L, stats.frameCount)
        assertFalse(stats.running)
        assertTrue(stats.recent.isEmpty())
        // With no frames, the ratio is defined as zero rather than NaN.
        assertEquals(0f, stats.jankRatio)
    }
}

class ShellDiagnosticsReducerV2Test {

    @Test
    fun theOverlayIsOffByDefaultAndTogglingPersistsTheNewValue() {
        val initial = ShellDiagnosticsStateV2()
        assertFalse(initial.perfOverlayEnabled)

        val on = ShellDiagnosticsReducerV2.reduce(
            initial,
            ShellDiagnosticsEventV2.TogglePerfOverlay,
        )
        assertTrue(on.state.perfOverlayEnabled)
        assertEquals(true, on.persistPerfOverlay)

        val off = ShellDiagnosticsReducerV2.reduce(
            on.state,
            ShellDiagnosticsEventV2.TogglePerfOverlay,
        )
        assertFalse(off.state.perfOverlayEnabled)
        assertEquals(false, off.persistPerfOverlay)
    }

    @Test
    fun aLateLoadDoesNotFlipTheSwitchTheUserJustSet() {
        val on = ShellDiagnosticsReducerV2.reduce(
            ShellDiagnosticsStateV2(),
            ShellDiagnosticsEventV2.TogglePerfOverlay,
        )
        val late = ShellDiagnosticsReducerV2.reduce(
            on.state,
            ShellDiagnosticsEventV2.Loaded(perfOverlayEnabled = false),
        )
        assertTrue(late.state.perfOverlayEnabled)
        assertEquals(null, late.persistPerfOverlay)
    }

    @Test
    fun thePersistedValueIsRestoredOnTheFirstLoad() {
        val loaded = ShellDiagnosticsReducerV2.reduce(
            ShellDiagnosticsStateV2(),
            ShellDiagnosticsEventV2.Loaded(perfOverlayEnabled = true),
        )
        assertTrue(loaded.state.perfOverlayEnabled)
        assertTrue(loaded.state.loaded)
        assertEquals(null, loaded.persistPerfOverlay)
    }
}
