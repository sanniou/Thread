package ai.saniou.thread.feature.perf

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FrameStatsTest {

    @Test
    fun theBudgetComesFromTheRefreshRatePlusTheDocumentedSlack() {
        // 60 Hz → 16.67 ms + 1.7 ms slack.
        assertEquals(18_366_666L, FrameStatsAccumulator.budgetNanosFor(60))
        assertEquals(10_033_333L, FrameStatsAccumulator.budgetNanosFor(120))
    }

    @Test
    fun aFrameInsideTheBudgetIsNotJankAndOneOverItIs() {
        val budget = FrameStatsAccumulator.budgetNanosFor(60)
        var stats = FrameStats(budgetNanos = budget)
        stats = FrameStatsAccumulator.record(stats, budget - 1_000_000L, budget - 1_000_000L, budget, 0)
        assertEquals(0, stats.jankCount)
        stats = FrameStatsAccumulator.record(stats, budget + 1_000_000L, budget + 1_000_000L, budget, 1)
        assertEquals(1, stats.jankCount)
        assertEquals(2, stats.frameCount)
    }

    @Test
    fun theWorstFrameAndRatioAreDerivedFromTheRecordedSamples() {
        val budget = 10_000_000L
        var stats = FrameStats(budgetNanos = budget)
        stats = FrameStatsAccumulator.record(stats, 5_000_000L, 5_000_000L, budget, 0)
        stats = FrameStatsAccumulator.record(stats, 20_000_000L, 20_000_000L, budget, 1)
        stats = FrameStatsAccumulator.record(stats, 30_000_000L, 30_000_000L, budget, 2)

        assertEquals(30_000_000L, stats.worstFrameNanos)
        assertEquals(2, stats.jankCount)
        assertEquals(2f / 3f, stats.jankRatio)
    }

    @Test
    fun theSampleRingIsBoundedAndKeepsOnlyJankyFrames() {
        val budget = 10_000_000L
        var stats = FrameStats(budgetNanos = budget)
        // A frame inside the budget is counted but not kept as a sample.
        stats = FrameStatsAccumulator.record(stats, budget - 1L, budget - 1L, budget, 0)
        assertTrue(stats.recent.isEmpty())
        assertEquals(1, stats.frameCount)

        repeat(FrameStats.MaxSamples + 10) { index ->
            stats = FrameStatsAccumulator.record(
                stats,
                totalNanos = budget + 1L,
                workNanos = budget + 1L,
                budgetNanos = budget,
                index = (index + 1).toLong(),
            )
        }
        assertEquals(FrameStats.MaxSamples, stats.recent.size)
        // The newest sample is the last one recorded.
        assertEquals((FrameStats.MaxSamples + 10).toLong(), stats.recent.last().index)
    }

    @Test
    fun anEmptyMonitorReportsNothingRatherThanZeroFps() {
        val stats = FrameStats()
        assertEquals(0L, stats.frameCount)
        assertFalse(stats.running)
        assertTrue(stats.recent.isEmpty())
        // With no frames, the ratio is defined as zero rather than NaN.
        assertEquals(0f, stats.jankRatio)
    }
}

class ShellDiagnosticsReducerTest {

    @Test
    fun theOverlayIsOffByDefaultAndTogglingPersistsTheNewValue() {
        val initial = ShellDiagnosticsState()
        assertFalse(initial.perfOverlayEnabled)

        val on = ShellDiagnosticsReducer.reduce(
            initial,
            ShellDiagnosticsEvent.TogglePerfOverlay,
        )
        assertTrue(on.state.perfOverlayEnabled)
        assertEquals(true, on.persistPerfOverlay)

        val off = ShellDiagnosticsReducer.reduce(
            on.state,
            ShellDiagnosticsEvent.TogglePerfOverlay,
        )
        assertFalse(off.state.perfOverlayEnabled)
        assertEquals(false, off.persistPerfOverlay)
    }

    @Test
    fun aLateLoadDoesNotFlipTheSwitchTheUserJustSet() {
        val on = ShellDiagnosticsReducer.reduce(
            ShellDiagnosticsState(),
            ShellDiagnosticsEvent.TogglePerfOverlay,
        )
        val late = ShellDiagnosticsReducer.reduce(
            on.state,
            ShellDiagnosticsEvent.Loaded(perfOverlayEnabled = false),
        )
        assertTrue(late.state.perfOverlayEnabled)
        assertEquals(null, late.persistPerfOverlay)
    }

    @Test
    fun thePersistedValueIsRestoredOnTheFirstLoad() {
        val loaded = ShellDiagnosticsReducer.reduce(
            ShellDiagnosticsState(),
            ShellDiagnosticsEvent.Loaded(perfOverlayEnabled = true),
        )
        assertTrue(loaded.state.perfOverlayEnabled)
        assertTrue(loaded.state.loaded)
        assertEquals(null, loaded.persistPerfOverlay)
    }
}
