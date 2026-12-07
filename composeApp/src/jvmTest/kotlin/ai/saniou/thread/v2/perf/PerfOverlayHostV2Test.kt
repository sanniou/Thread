package ai.saniou.thread.v2.perf

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import ai.saniou.thread.v2.V2TestTheme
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
class PerfOverlayHostV2Test {

    @Test
    fun theOverlayIsAbsentWhenTheSwitchIsOff() = runComposeUiTest {
        setContent { V2TestTheme { PerfOverlayHostV2(enabled = false) } }
        waitForIdle()
        onNodeWithTag(PERF_OVERLAY_TAG).assertDoesNotExist()
    }

    @Test
    fun togglingTheSwitchMountsTheMonitor() = runComposeUiTest {
        mainClock.autoAdvance = false
        setContent { V2TestTheme { PerfOverlayHostV2(enabled = true) } }
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()

        onNodeWithTag(PERF_OVERLAY_TAG).assertExists()
    }

    @Test
    fun theFreshOverlaySaysItIsWaitingForAFrameInsteadOfShowingZeroFps() = runComposeUiTest {
        // A monitor that has observed no frame must not claim "0 fps": that reads as
        // a measurement when it is the absence of one.
        val fresh = FrameStatsV2()
        assertTrue(fresh.frameCount == 0L)
        assertTrue(fresh.recent.isEmpty())
        assertTrue(fresh.jankRatio == 0f)

        mainClock.autoAdvance = false
        setContent { V2TestTheme { FrameStatsOverlayV2(stats = fresh) } }
        mainClock.advanceTimeByFrame()
        onNodeWithText("等待第一帧…").assertExists()
    }

    @Test
    fun aMonitorWithRealSamplesRendersThemInsteadOfTheWaitingCopy() = runComposeUiTest {
        val budget = FrameStatsAccumulatorV2.budgetNanosFor(60)
        val stats = FrameStatsAccumulatorV2.record(
            stats = FrameStatsV2(budgetNanos = budget, running = true),
            totalNanos = budget + 5_000_000L,
            workNanos = budget + 5_000_000L,
            budgetNanos = budget,
            index = 0,
        )
        mainClock.autoAdvance = false
        setContent { V2TestTheme { FrameStatsOverlayV2(stats = stats) } }
        mainClock.advanceTimeByFrame()

        onNodeWithText("等待第一帧…").assertDoesNotExist()
        // The worst frame is reported from the recorded sample, not invented.
        onNodeWithText("23.3 ms").assertExists()
    }
}
