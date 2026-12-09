package ai.saniou.thread.feature.perf

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import ai.saniou.thread.feature.TestTheme
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The overlay must be *off* by default and must actually mount a monitor when the
 * switch is on. The second half is what stops this from being a decorative flag:
 * the monitor's `withFrameNanos` loop only exists while the host is enabled.
 *
 * The clock is driven by hand here because an infinite frame loop never lets an
 * auto-advancing clock go idle — which is itself the proof that the loop is real.
 */
@OptIn(ExperimentalTestApi::class)
class PerfOverlayHostTest {

    @Test
    fun theOverlayIsAbsentWhenTheSwitchIsOff() = runComposeUiTest {
        setContent { TestTheme { PerfOverlayHost(enabled = false) } }
        waitForIdle()
        onNodeWithTag(PERF_OVERLAY_TAG).assertDoesNotExist()
    }

    @Test
    fun togglingTheSwitchMountsTheMonitor() = runComposeUiTest {
        mainClock.autoAdvance = false
        setContent { TestTheme { PerfOverlayHost(enabled = true) } }
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()

        onNodeWithTag(PERF_OVERLAY_TAG).assertExists()
    }

    @Test
    fun theFreshOverlaySaysItIsWaitingForAFrameInsteadOfShowingZeroFps() = runComposeUiTest {
        // A monitor that has observed no frame must not claim "0 fps": that reads as
        // a measurement when it is the absence of one.
        val fresh = FrameStats()
        assertTrue(fresh.frameCount == 0L)
        assertTrue(fresh.recent.isEmpty())
        assertTrue(fresh.jankRatio == 0f)

        mainClock.autoAdvance = false
        setContent { TestTheme { FrameStatsOverlay(stats = fresh) } }
        mainClock.advanceTimeByFrame()
        onNodeWithText("等待第一帧…").assertExists()
    }

    @Test
    fun aMonitorWithRealSamplesRendersThemInsteadOfTheWaitingCopy() = runComposeUiTest {
        val budget = FrameStatsAccumulator.budgetNanosFor(60)
        val stats = FrameStatsAccumulator.record(
            stats = FrameStats(budgetNanos = budget, running = true),
            totalNanos = budget + 5_000_000L,
            workNanos = budget + 5_000_000L,
            budgetNanos = budget,
            index = 0,
        )
        mainClock.autoAdvance = false
        setContent { TestTheme { FrameStatsOverlay(stats = stats) } }
        mainClock.advanceTimeByFrame()

        onNodeWithText("等待第一帧…").assertDoesNotExist()
        // The worst frame is reported from the recorded sample, not invented.
        onNodeWithText("23.3 ms").assertExists()
    }
}
